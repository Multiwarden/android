package com.x8bit.bitwarden.multiwarden

import com.bitwarden.core.data.manager.dispatcher.DispatcherManager
import com.x8bit.bitwarden.data.auth.repository.AuthRepository
import com.x8bit.bitwarden.data.vault.datasource.disk.VaultDiskSource
import com.x8bit.bitwarden.data.vault.datasource.sdk.VaultSdkSource
import com.x8bit.bitwarden.data.vault.repository.VaultRepository
import com.x8bit.bitwarden.data.vault.repository.model.DeleteCipherResult
import com.x8bit.bitwarden.data.vault.repository.model.UpdateCipherResult
import com.x8bit.bitwarden.data.vault.repository.util.toEncryptedSdkCipher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest

/**
 * Multiwarden: reads the items that Settings → Health looks at, and merges duplicates.
 * Everything is decrypted and compared on this device.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Suppress("LongParameterList")
class MultiwardenTidyVault(
    private val authRepository: AuthRepository,
    private val vaultRepository: VaultRepository,
    private val vaultDiskSource: VaultDiskSource,
    private val vaultSdkSource: VaultSdkSource,
    private val activeAccount: MultiwardenActiveAccount,
    dispatcherManager: DispatcherManager,
) {
    /**
     * Every item of every unlocked account, except those in the trash.
     */
    val ciphersFlow: Flow<List<OwnedCipher>> = authRepository
        .userStateFlow
        .map { userState ->
            userState
                ?.accounts
                .orEmpty()
                .filter { it.isLoggedIn && it.isVaultUnlocked }
                .map { it.userId }
        }
        .distinctUntilChanged()
        .flatMapLatest { userIds ->
            if (userIds.isEmpty()) {
                flowOf(emptyList())
            } else {
                combine(userIds.map { accountCiphersFlow(userId = it) }) { it.toList().flatten() }
            }
        }
        .flowOn(dispatcherManager.io)

    /**
     * Carries out the [plans] and returns how many copies moved to the trash. Stops at the first
     * one that fails, so fewer than planned means that something went wrong.
     */
    suspend fun merge(plans: List<MergePlan>): Int {
        var removedCount = 0
        // One account at a time, so that the active account changes as little as possible.
        plans.groupBy { it.keep.userId }.forEach { (userId, accountPlans) ->
            val accountCount = mergeInAccount(userId = userId, plans = accountPlans)
            removedCount += accountCount
            if (accountCount < accountPlans.sumOf { it.remove.size }) return removedCount
        }
        return removedCount
    }

    private suspend fun mergeInAccount(userId: String, plans: List<MergePlan>): Int {
        val holder = Any()
        if (!activeAccount.hold(holder = holder, userId = userId)) return 0
        var removedCount = 0
        try {
            plans.forEach { plan ->
                val planCount = merge(plan = plan)
                removedCount += planCount
                if (planCount < plan.remove.size) return removedCount
            }
        } finally {
            activeAccount.release(holder = holder)
        }
        return removedCount
    }

    private suspend fun merge(plan: MergePlan): Int {
        if (!addUris(plan = plan)) return 0
        plan.remove.forEachIndexed { index, item ->
            if (!moveToTrash(item = item)) return index
        }
        return plan.remove.size
    }

    /** Before any copy is removed, so that no website is lost when it fails. */
    private suspend fun addUris(plan: MergePlan): Boolean {
        val cipher = plan.keep.cipher
        if (plan.uris == cipher.login?.uris) return true
        val result = vaultRepository.updateCipher(
            cipherId = cipher.id ?: return false,
            cipherView = cipher.copy(login = cipher.login?.copy(uris = plan.uris)),
        )
        return result is UpdateCipherResult.Success
    }

    private suspend fun moveToTrash(item: OwnedCipher): Boolean {
        val result = vaultRepository.softDeleteCipher(
            cipherId = item.cipher.id ?: return false,
            cipherView = item.cipher,
        )
        return result is DeleteCipherResult.Success
    }

    private fun accountCiphersFlow(userId: String): Flow<List<OwnedCipher>> = vaultDiskSource
        .getCiphersFlow(userId = userId)
        .mapLatest { ciphers ->
            ciphers
                .filter { it.deletedDate == null }
                .mapNotNull { cipher ->
                    vaultSdkSource
                        .decryptCipher(userId = userId, cipher = cipher.toEncryptedSdkCipher())
                        .getOrNull()
                        ?.let { OwnedCipher(userId = userId, cipher = it) }
                }
        }
}
