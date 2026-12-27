package com.x8bit.bitwarden.multiwarden

import android.content.SharedPreferences
import androidx.core.content.edit
import com.x8bit.bitwarden.data.auth.repository.AuthRepository
import com.x8bit.bitwarden.data.autofill.model.AutofillSaveItem
import com.x8bit.bitwarden.data.platform.repository.EnvironmentRepository
import com.x8bit.bitwarden.data.vault.datasource.disk.VaultDiskSource
import kotlinx.coroutines.TimeoutCancellationException
import timber.log.Timber

/**
 * Where the account to return to is stored, in case the app is closed before it does.
 */
private const val HOME_USER_ID_KEY: String = "multiwarden:homeUserId"

/**
 * Multiwarden: the default [MultiwardenActiveAccount].
 */
@Suppress("TooManyFunctions", "LongParameterList")
class MultiwardenActiveAccountImpl(
    private val authRepository: AuthRepository,
    private val multiAccountVault: MultiAccountVault,
    private val combinedVault: MultiwardenCombinedVault,
    private val session: MultiwardenAccountSession,
    private val vaultDiskSource: VaultDiskSource,
    private val sharedPreferences: SharedPreferences,
    private val saveAccounts: MultiwardenSaveAccounts,
    private val environmentRepository: EnvironmentRepository,
) : MultiwardenActiveAccount {
    override fun holdOwnerOf(holder: Any, vararg itemIds: String?) {
        val userId = itemIds
            .firstNotNullOfOrNull { itemId ->
                itemId?.let { combinedVault.otherOwnerOf(itemId = it) }
            }
            ?.userId
            // A screen opened from another account's screen stays in that account.
            ?: session.heldUserId
            ?: return
        hold(holder = holder, userId = userId)
    }

    @Synchronized
    override fun hold(holder: Any, userId: String): Boolean {
        val activeUserId = authRepository.activeUserId ?: return false
        if (userId != activeUserId &&
            multiAccountVault.otherUnlockedAccounts().none { it.userId == userId }
        ) {
            return false
        }
        // Before the switch, so that everything that reacts to it already knows why.
        session.hold(holder = holder, userId = userId, activeUserId = activeUserId)
        sharedPreferences.edit { putString(HOME_USER_ID_KEY, session.homeUserId) }
        if (userId != activeUserId) authRepository.switchAccount(userId = userId)
        return true
    }

    @Synchronized
    override fun release(holder: Any) {
        val heldUserId = session.heldUserId
        if (!session.release(holder = holder)) return
        val nextUserId = session.heldUserId ?: session.homeUserId
        // When something else changed the active account, such as a logout, leave it alone.
        if (nextUserId != null &&
            nextUserId != heldUserId &&
            authRepository.activeUserId == heldUserId
        ) {
            authRepository.switchAccount(userId = nextUserId)
        }
        if (session.heldUserId == null) {
            session.clear()
            sharedPreferences.edit { remove(HOME_USER_ID_KEY) }
        }
    }

    @Synchronized
    override fun holdOwnAccount(holder: Any) {
        session.homeUserId?.let { hold(holder = holder, userId = it) }
    }

    @Synchronized
    override fun leaveOtherAccount() {
        session.clear()
        sharedPreferences.edit { remove(HOME_USER_ID_KEY) }
    }

    override fun prepareForCredentialOf(userId: String) {
        val activeUserId = authRepository.activeUserId ?: return
        if (userId == activeUserId) return
        val areBothUnlocked = authRepository
            .userStateFlow
            .value
            ?.accounts
            .orEmpty()
            .count { it.isVaultUnlocked && (it.userId == userId || it.userId == activeUserId) } == 2
        if (!areBothUnlocked) authRepository.switchAccount(userId = userId)
    }

    @Synchronized
    override fun restoreHomeAccount() {
        // A screen is using another account right now.
        if (session.homeUserId != null) return
        val homeUserId = sharedPreferences.getString(HOME_USER_ID_KEY, null) ?: return
        sharedPreferences.edit { remove(HOME_USER_ID_KEY) }
        if (homeUserId != authRepository.activeUserId) {
            authRepository.switchAccount(userId = homeUserId)
        }
    }

    @Synchronized
    override fun returnToLockedHomeAccount() {
        val homeUserId = session.homeUserId ?: return
        val userState = authRepository.userStateFlow.value ?: return
        // The navigation shows the lock screen of the user's own account only in this case.
        if (userState.activeUserId == homeUserId ||
            session.visibleUserState(userState = userState)?.activeUserId != homeUserId ||
            userState.accounts.any { it.userId == homeUserId && it.isVaultUnlocked }
        ) {
            return
        }
        leaveOtherAccount()
        authRepository.switchAccount(userId = homeUserId)
    }

    override suspend fun <T> withOwnerOf(cipherId: String, block: suspend () -> T): T =
        withAccount(account = findOtherOwnerOrNull(cipherId = cipherId), block = block)

    override suspend fun <T> withOwnerOfSend(sendId: String, block: suspend () -> T): T =
        withAccount(account = combinedVault.otherOwnerOf(itemId = sendId), block = block)

    private suspend fun <T> withAccount(
        account: MultiwardenAccount?,
        block: suspend () -> T,
    ): T {
        if (account == null) return block()
        val holder = Any()
        val isHeld = hold(holder = holder, userId = account.userId)
        return try {
            if (isHeld) awaitServerOf(userId = account.userId)
            block()
        } finally {
            release(holder = holder)
        }
    }

    /** Waits, for a moment at most, until requests go to that account's own server. */
    private suspend fun awaitServerOf(userId: String) {
        try {
            environmentRepository.awaitServerOf(authRepository = authRepository, userId = userId)
        } catch (e: TimeoutCancellationException) {
            Timber.w(e, "The server of the item's account is still not in use")
        }
    }

    override fun newItemAccounts(isAutofillSave: Boolean): MultiwardenNewItemAccounts? {
        if (!isAutofillSave && !combinedVault.isCombinedModeOnFlow.value) return null
        val activeUserId = authRepository.activeUserId ?: return null
        val accounts = authRepository
            .userStateFlow
            .value
            ?.accounts
            .orEmpty()
            .filter { it.isLoggedIn && it.isVaultUnlocked }
            .sortedByDescending { it.userId == activeUserId }
        if (accounts.size < 2) return null
        return MultiwardenNewItemAccounts(
            accounts = accounts.map { account ->
                MultiwardenNewItemAccounts.Account(
                    userId = account.userId,
                    label = account.multiwardenLabelAmong(accounts = accounts),
                )
            },
            selectedUserId = activeUserId,
        )
    }

    override fun holdSaveAccountOf(holder: Any, saveItem: AutofillSaveItem?) {
        saveAccounts.accountFor(saveItem = saveItem)?.let { hold(holder = holder, userId = it) }
    }

    override fun rememberSaveAccountOf(saveItem: AutofillSaveItem?) {
        saveAccounts.remember(
            saveItem = saveItem,
            userId = authRepository.activeUserId ?: return,
            knownUserIds = authRepository
                .userStateFlow
                .value
                ?.accounts
                .orEmpty()
                .map { it.userId }
                .toSet(),
        )
    }

    /** The unlocked account that owns the item, or `null` when the active account has it. */
    private suspend fun findOtherOwnerOrNull(cipherId: String): MultiwardenAccount? {
        val activeUserId = authRepository.activeUserId ?: return null
        if (vaultDiskSource.getCipher(userId = activeUserId, cipherId = cipherId) != null) {
            return null
        }
        return multiAccountVault.findOtherOwner(cipherId = cipherId)
    }
}
