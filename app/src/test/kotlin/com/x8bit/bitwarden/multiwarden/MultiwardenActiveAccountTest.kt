package com.x8bit.bitwarden.multiwarden

import com.bitwarden.data.datasource.disk.base.FakeSharedPreferences
import com.bitwarden.data.repository.model.Environment
import com.bitwarden.network.model.createMockCipher
import com.x8bit.bitwarden.data.auth.repository.AuthRepository
import com.x8bit.bitwarden.data.auth.repository.model.SwitchAccountResult
import com.x8bit.bitwarden.data.auth.repository.model.UserState
import com.x8bit.bitwarden.data.autofill.model.AutofillSaveItem
import com.x8bit.bitwarden.data.platform.repository.EnvironmentRepository
import com.x8bit.bitwarden.data.vault.datasource.disk.VaultDiskSource
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MultiwardenActiveAccountTest {
    private val mutableUserStateFlow = MutableStateFlow<UserState?>(
        UserState(
            activeUserId = HOME_USER_ID,
            accounts = listOf(
                account(userId = HOME_USER_ID),
                account(userId = OTHER_USER_ID),
                account(userId = LOCKED_USER_ID, isVaultUnlocked = false),
            ),
        ),
    )
    private val session = MultiwardenAccountSession()

    /** The account the navigation saw at each switch. */
    private val visibleUserIds = mutableListOf<String?>()
    private val authRepository: AuthRepository = mockk {
        every { userStateFlow } returns mutableUserStateFlow
        every { activeUserId } answers { mutableUserStateFlow.value?.activeUserId }
        every { switchAccount(userId = any()) } answers {
            val userState = mutableUserStateFlow.value?.copy(activeUserId = firstArg())
            mutableUserStateFlow.value = userState
            visibleUserIds += session.visibleUserState(userState = userState)?.activeUserId
            SwitchAccountResult.AccountSwitched
        }
    }
    private val mutableIsCombinedFlow = MutableStateFlow(true)
    private val combinedVault: MultiwardenCombinedVault = mockk {
        every { isCombinedModeOnFlow } returns mutableIsCombinedFlow
        every { otherOwnerOf(itemId = any()) } returns null
        every { otherOwnerOf(itemId = OTHER_ITEM_ID) } returns MultiwardenAccount(
            userId = OTHER_USER_ID,
            email = "$OTHER_USER_ID@example.com",
            isPremium = false,
        )
    }
    private val vaultDiskSource: VaultDiskSource = mockk {
        coEvery { getCipher(userId = any(), cipherId = any()) } returns null
        coEvery {
            getCipher(userId = OTHER_USER_ID, cipherId = OTHER_ITEM_ID)
        } returns createMockCipher(number = 1)
    }
    private val sharedPreferences = FakeSharedPreferences()
    private val environmentRepository: EnvironmentRepository = mockk {
        every { environment } returns Environment.Prod.Us
    }

    private val activeAccount = createActiveAccount(session = session)

    private fun createActiveAccount(session: MultiwardenAccountSession): MultiwardenActiveAccount =
        MultiwardenActiveAccountImpl(
            authRepository = authRepository,
            multiAccountVault = MultiAccountVaultImpl(
                authRepository = authRepository,
                vaultDiskSource = vaultDiskSource,
                vaultSdkSource = mockk(),
            ),
            combinedVault = combinedVault,
            session = session,
            vaultDiskSource = vaultDiskSource,
            sharedPreferences = sharedPreferences,
            saveAccounts = MultiwardenSaveAccounts(
                settings = MultiwardenSettingsImpl(sharedPreferences = sharedPreferences),
                resourceCacheManager = mockk(),
                sharedPreferences = sharedPreferences,
                json = Json,
            ),
            environmentRepository = environmentRepository,
        )

    @Test
    fun `holdOwnerOf should work in the item's account until it is released`() {
        activeAccount.holdOwnerOf(ITEM_SCREEN, OTHER_ITEM_ID)
        assertEquals(OTHER_USER_ID, authRepository.activeUserId)

        activeAccount.release(ITEM_SCREEN)
        assertEquals(HOME_USER_ID, authRepository.activeUserId)
        assertNull(session.homeUserId)
    }

    @Test
    fun `the navigation should keep seeing the user's own account`() {
        activeAccount.holdOwnerOf(ITEM_SCREEN, OTHER_ITEM_ID)
        activeAccount.release(ITEM_SCREEN)

        assertEquals(listOf<String?>(HOME_USER_ID, HOME_USER_ID), visibleUserIds)
    }

    @Test
    fun `the navigation should see the other account once it is locked`() {
        activeAccount.holdOwnerOf(ITEM_SCREEN, OTHER_ITEM_ID)
        val lockedState = UserState(
            activeUserId = OTHER_USER_ID,
            accounts = listOf(
                account(userId = HOME_USER_ID),
                account(userId = OTHER_USER_ID, isVaultUnlocked = false),
            ),
        )

        assertEquals(lockedState, session.visibleUserState(userState = lockedState))
    }

    @Test
    fun `holdOwnerOf the active account's item should not switch accounts`() {
        activeAccount.holdOwnerOf(ITEM_SCREEN, "ownItem", null)
        activeAccount.release(ITEM_SCREEN)

        verify(exactly = 0) { authRepository.switchAccount(userId = any()) }
    }

    @Test
    fun `a screen on top of another account's screen should stay in that account`() {
        activeAccount.holdOwnerOf(ITEM_SCREEN, OTHER_ITEM_ID)
        activeAccount.holdOwnerOf(EDIT_SCREEN, null)

        activeAccount.release(EDIT_SCREEN)
        assertEquals(OTHER_USER_ID, authRepository.activeUserId)

        activeAccount.release(ITEM_SCREEN)
        assertEquals(HOME_USER_ID, authRepository.activeUserId)
    }

    @Test
    fun `release should leave an account that was switched to elsewhere`() {
        activeAccount.holdOwnerOf(ITEM_SCREEN, OTHER_ITEM_ID)
        authRepository.switchAccount(userId = LOCKED_USER_ID)

        activeAccount.release(ITEM_SCREEN)

        assertEquals(LOCKED_USER_ID, authRepository.activeUserId)
        assertNull(session.homeUserId)
    }

    @Test
    fun `hold should refuse a locked account`() {
        assertFalse(activeAccount.hold(holder = EDIT_SCREEN, userId = LOCKED_USER_ID))
        assertEquals(HOME_USER_ID, authRepository.activeUserId)
    }

    @Test
    fun `withOwnerOf should run in the item's account and return`() = runTest {
        val userIdDuring = activeAccount.withOwnerOf(cipherId = OTHER_ITEM_ID) {
            authRepository.activeUserId
        }

        assertEquals(OTHER_USER_ID, userIdDuring)
        assertEquals(HOME_USER_ID, authRepository.activeUserId)
    }

    @Test
    fun `withOwnerOf should wait until the server of the item's account is in use`() = runTest {
        every {
            environmentRepository.environment
        } returnsMany listOf(Environment.Prod.Eu, Environment.Prod.Us)

        activeAccount.withOwnerOf(cipherId = OTHER_ITEM_ID) {
            verify(exactly = 2) { environmentRepository.environment }
        }
    }

    @Test
    fun `withOwnerOf should go on when the server never changes`() = runTest {
        every { environmentRepository.environment } returns Environment.Prod.Eu

        assertEquals("done", activeAccount.withOwnerOf(cipherId = OTHER_ITEM_ID) { "done" })
        assertEquals(HOME_USER_ID, authRepository.activeUserId)
    }

    @Test
    fun `holdOwnAccount should use the user's own account on top of another account's screen`() {
        activeAccount.holdOwnerOf(ITEM_SCREEN, OTHER_ITEM_ID)

        activeAccount.holdOwnAccount(EDIT_SCREEN)
        activeAccount.holdOwnerOf(EDIT_SCREEN, null)
        assertEquals(HOME_USER_ID, authRepository.activeUserId)

        activeAccount.release(EDIT_SCREEN)
        assertEquals(OTHER_USER_ID, authRepository.activeUserId)

        activeAccount.release(ITEM_SCREEN)
        assertEquals(HOME_USER_ID, authRepository.activeUserId)
    }

    @Test
    fun `leaveOtherAccount should keep the account that the user picks next`() {
        activeAccount.holdOwnerOf(ITEM_SCREEN, OTHER_ITEM_ID)

        activeAccount.leaveOtherAccount()
        activeAccount.holdOwnerOf(EDIT_SCREEN, null)
        activeAccount.release(EDIT_SCREEN)
        activeAccount.release(ITEM_SCREEN)
        activeAccount.restoreHomeAccount()

        assertEquals(OTHER_USER_ID, authRepository.activeUserId)
        assertNull(session.homeUserId)
    }

    @Test
    fun `returnToLockedHomeAccount should switch back once the user's own account is locked`() {
        activeAccount.holdOwnerOf(ITEM_SCREEN, OTHER_ITEM_ID)
        mutableUserStateFlow.value = UserState(
            activeUserId = OTHER_USER_ID,
            accounts = listOf(
                account(userId = HOME_USER_ID, isVaultUnlocked = false),
                account(userId = OTHER_USER_ID),
            ),
        )

        activeAccount.returnToLockedHomeAccount()
        activeAccount.release(ITEM_SCREEN)

        assertEquals(HOME_USER_ID, authRepository.activeUserId)
        assertNull(session.homeUserId)
    }

    @Test
    fun `returnToLockedHomeAccount should do nothing while the own account is unlocked`() {
        activeAccount.holdOwnerOf(ITEM_SCREEN, OTHER_ITEM_ID)

        activeAccount.returnToLockedHomeAccount()

        assertEquals(OTHER_USER_ID, authRepository.activeUserId)
        assertEquals(HOME_USER_ID, session.homeUserId)
    }

    @Test
    fun `withOwnerOfSend should run in the Send's account and return`() = runTest {
        val userIdDuring = activeAccount.withOwnerOfSend(sendId = OTHER_ITEM_ID) {
            authRepository.activeUserId
        }

        assertEquals(OTHER_USER_ID, userIdDuring)
        assertEquals(HOME_USER_ID, authRepository.activeUserId)
    }

    @Test
    fun `prepareForCredentialOf should leave the switch to the screen while both are unlocked`() {
        activeAccount.prepareForCredentialOf(userId = OTHER_USER_ID)

        assertEquals(HOME_USER_ID, authRepository.activeUserId)
    }

    @Test
    fun `prepareForCredentialOf should switch to an account when one of the two is locked`() {
        activeAccount.prepareForCredentialOf(userId = LOCKED_USER_ID)

        assertEquals(LOCKED_USER_ID, authRepository.activeUserId)
    }

    @Test
    fun `restoreHomeAccount should return after the app was closed with an item open`() {
        activeAccount.holdOwnerOf(ITEM_SCREEN, OTHER_ITEM_ID)

        // A second window must not end what the first one is doing.
        activeAccount.restoreHomeAccount()
        assertEquals(OTHER_USER_ID, authRepository.activeUserId)

        createActiveAccount(session = MultiwardenAccountSession()).restoreHomeAccount()
        assertEquals(HOME_USER_ID, authRepository.activeUserId)
    }

    @Test
    fun `a login for a remembered app should start in the account it was saved in`() {
        activeAccount.hold(holder = EDIT_SCREEN, userId = OTHER_USER_ID)
        activeAccount.rememberSaveAccountOf(saveItem = SAVE_ITEM)
        activeAccount.release(holder = EDIT_SCREEN)

        activeAccount.holdSaveAccountOf(holder = ITEM_SCREEN, saveItem = SAVE_ITEM)

        assertEquals(
            OTHER_USER_ID,
            activeAccount.newItemAccounts(isAutofillSave = true)?.selectedUserId,
        )
        activeAccount.release(holder = ITEM_SCREEN)
        assertEquals(HOME_USER_ID, authRepository.activeUserId)
    }

    @Test
    fun `newItemAccounts should list the unlocked accounts, active one first`() {
        activeAccount.hold(holder = EDIT_SCREEN, userId = OTHER_USER_ID)

        assertEquals(
            MultiwardenNewItemAccounts(
                accounts = listOf(
                    MultiwardenNewItemAccounts.Account(
                        userId = OTHER_USER_ID,
                        label = "$OTHER_USER_ID@example.com",
                    ),
                    MultiwardenNewItemAccounts.Account(
                        userId = HOME_USER_ID,
                        label = "$HOME_USER_ID@example.com",
                    ),
                ),
                selectedUserId = OTHER_USER_ID,
            ),
            activeAccount.newItemAccounts(isAutofillSave = false),
        )
    }

    @Test
    fun `newItemAccounts should name the server of accounts with the same address`() {
        mutableUserStateFlow.value = UserState(
            activeUserId = HOME_USER_ID,
            accounts = listOf(HOME_USER_ID, OTHER_USER_ID).map {
                account(userId = it).copy(email = "same@example.com")
            },
        )

        assertEquals(
            listOf("same@example.com (bitwarden.com)", "same@example.com (bitwarden.com)"),
            activeAccount.newItemAccounts(isAutofillSave = false)?.accounts?.map { it.label },
        )
    }

    @Test
    fun `newItemAccounts should be offered outside the combined vault only for autofill`() {
        mutableIsCombinedFlow.value = false

        assertNull(activeAccount.newItemAccounts(isAutofillSave = false))
        assertEquals(2, activeAccount.newItemAccounts(isAutofillSave = true)?.accounts?.size)
    }

    @Test
    fun `isStillInUse should only be true when leaving the user's own account for an item`() {
        activeAccount.holdOwnerOf(ITEM_SCREEN, OTHER_ITEM_ID)

        assertTrue(
            session.isStillInUse(previousUserId = HOME_USER_ID, currentUserId = OTHER_USER_ID),
        )
        assertFalse(
            session.isStillInUse(previousUserId = OTHER_USER_ID, currentUserId = HOME_USER_ID),
        )
        assertEquals(
            setOf(OTHER_USER_ID, HOME_USER_ID),
            session.userIdsInUse(activeUserId = OTHER_USER_ID),
        )
    }
}

private const val HOME_USER_ID = "home"
private const val OTHER_USER_ID = "other"
private const val LOCKED_USER_ID = "locked"
private const val OTHER_ITEM_ID = "otherItem"
private val SAVE_ITEM = AutofillSaveItem.Login(
    username = "user",
    password = "password",
    uri = "androidapp://com.example.app",
)
private const val ITEM_SCREEN = "itemScreen"
private const val EDIT_SCREEN = "editScreen"

private fun account(
    userId: String,
    isVaultUnlocked: Boolean = true,
): UserState.Account = UserState.EMPTY_ACCOUNT.copy(
    userId = userId,
    email = "$userId@example.com",
    isLoggedIn = true,
    isVaultUnlocked = isVaultUnlocked,
)
