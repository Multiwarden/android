package com.x8bit.bitwarden.multiwarden

import app.cash.turbine.test
import com.bitwarden.core.data.manager.dispatcher.FakeDispatcherManager
import com.bitwarden.network.model.createMockCipher
import com.bitwarden.vault.CipherView
import com.x8bit.bitwarden.data.auth.repository.AuthRepository
import com.x8bit.bitwarden.data.auth.repository.model.UserState
import com.x8bit.bitwarden.data.vault.datasource.disk.VaultDiskSource
import com.x8bit.bitwarden.data.vault.datasource.sdk.VaultSdkSource
import com.x8bit.bitwarden.data.vault.datasource.sdk.model.createMockCipherView
import com.x8bit.bitwarden.data.vault.datasource.sdk.model.createMockUriView
import com.x8bit.bitwarden.data.vault.repository.VaultRepository
import com.x8bit.bitwarden.data.vault.repository.model.DeleteCipherResult
import com.x8bit.bitwarden.data.vault.repository.model.UpdateCipherResult
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MultiwardenTidyVaultTest {
    private val authRepository: AuthRepository = mockk {
        every { userStateFlow } returns MutableStateFlow<UserState?>(
            UserState(
                activeUserId = "active",
                accounts = listOf("active" to true, "other" to true, "locked" to false)
                    .map { (userId, isUnlocked) ->
                        UserState.EMPTY_ACCOUNT.copy(
                            userId = userId,
                            isLoggedIn = true,
                            isVaultUnlocked = isUnlocked,
                        )
                    },
            ),
        )
    }
    private val vaultRepository: VaultRepository = mockk {
        coEvery { updateCipher(any(), any()) } returns UpdateCipherResult.Success
        coEvery { softDeleteCipher(any(), any()) } returns DeleteCipherResult.Success
    }
    private val vaultDiskSource: VaultDiskSource = mockk {
        every { getCiphersFlow(userId = any()) } returns
            flowOf(listOf(createMockCipher(number = 1).copy(deletedDate = null)))
    }
    private val vaultSdkSource: VaultSdkSource = mockk {
        coEvery {
            decryptCipher(userId = any(), cipher = any())
        } returns Result.success(KEEP)
    }
    private val activeAccount: MultiwardenActiveAccount = mockk(relaxed = true) {
        every { hold(holder = any(), userId = any()) } returns true
    }
    // The flow runs on the io dispatcher, which has to share the test's scheduler.
    private val testDispatcher = UnconfinedTestDispatcher()
    private val tidyVault = MultiwardenTidyVault(
        authRepository = authRepository,
        vaultRepository = vaultRepository,
        vaultDiskSource = vaultDiskSource,
        vaultSdkSource = vaultSdkSource,
        activeAccount = activeAccount,
        dispatcherManager = FakeDispatcherManager(io = testDispatcher),
    )

    @Test
    fun `ciphersFlow should have the items of every unlocked account`() = runTest(testDispatcher) {
        tidyVault.ciphersFlow.test {
            assertEquals(
                listOf(
                    OwnedCipher(userId = "active", cipher = KEEP),
                    OwnedCipher(userId = "other", cipher = KEEP),
                ),
                awaitItem(),
            )
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `merge should save the websites before it removes the copies, in their account`() =
        runTest {
            assertEquals(1, tidyVault.merge(plans = listOf(PLAN)))

            coVerifyOrder {
                activeAccount.hold(holder = any(), userId = "other")
                vaultRepository.updateCipher(
                    cipherId = "mockId-1",
                    cipherView = KEEP.copy(login = KEEP.login?.copy(uris = PLAN.uris)),
                )
                vaultRepository.softDeleteCipher(cipherId = "mockId-2", cipherView = REMOVE)
                activeAccount.release(holder = any())
            }
        }

    @Test
    fun `merge should not remove anything when saving the websites fails`() = runTest {
        coEvery {
            vaultRepository.updateCipher(any(), any())
        } returns UpdateCipherResult.Error(error = null, errorMessage = null)

        assertEquals(0, tidyVault.merge(plans = listOf(PLAN)))

        coVerify(exactly = 0) { vaultRepository.softDeleteCipher(any(), any()) }
        coVerify { activeAccount.release(holder = any()) }
    }
}

private val KEEP: CipherView = createMockCipherView(number = 1)
private val REMOVE: CipherView = createMockCipherView(number = 2)
private val PLAN = MergePlan(
    keep = OwnedCipher(userId = "other", cipher = KEEP),
    uris = listOf(createMockUriView(number = 1), createMockUriView(number = 2)),
    remove = listOf(OwnedCipher(userId = "other", cipher = REMOVE)),
)
