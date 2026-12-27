package com.x8bit.bitwarden.multiwarden

import com.bitwarden.core.EncryptionSettingsException
import com.bitwarden.core.InitUserCryptoMethod
import com.bitwarden.core.WrappedAccountCryptographicState
import com.bitwarden.core.data.manager.dispatcher.FakeDispatcherManager
import com.bitwarden.core.data.util.asFailure
import com.bitwarden.core.data.util.asSuccess
import com.bitwarden.crypto.Kdf
import com.bitwarden.data.manager.appstate.FakeAppStateManager
import com.x8bit.bitwarden.data.auth.datasource.disk.util.FakeAuthDiskSource
import com.x8bit.bitwarden.data.platform.repository.model.VaultTimeout
import com.x8bit.bitwarden.data.vault.datasource.sdk.VaultSdkSource
import com.x8bit.bitwarden.data.vault.datasource.sdk.model.InitializeCryptoResult
import com.x8bit.bitwarden.data.vault.manager.VaultLockManagerImpl
import com.x8bit.bitwarden.data.vault.repository.model.VaultUnlockResult
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.verify
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Clock

class MultiwardenUnlockTest {
    private val vaultSdkSource: VaultSdkSource = mockk {
        every { clearCrypto(userId = any()) } just runs
    }
    private val vaultLockManager = VaultLockManagerImpl(
        clock = Clock.systemUTC(),
        realtimeManager = mockk(),
        authDiskSource = FakeAuthDiskSource(),
        authSdkSource = mockk(),
        vaultSdkSource = vaultSdkSource,
        settingsRepository = mockk {
            every {
                getVaultTimeoutStateFlow(userId = any())
            } returns MutableStateFlow(VaultTimeout.ThirtyMinutes)
        },
        appStateManager = FakeAppStateManager(),
        userLogoutManager = mockk { every { logoutEventFlow } returns MutableSharedFlow() },
        trustedDeviceManager = mockk {
            coEvery { trustThisDeviceIfNecessary(userId = any()) } returns false.asSuccess()
        },
        kdfManager = mockk(),
        pinProtectedUserKeyManager = mockk(relaxed = true),
        passwordPolicyManager = mockk(),
        keyRotationManager = mockk(relaxed = true),
        dispatcherManager = FakeDispatcherManager(),
        context = mockk(relaxed = true),
    )
    private val keysAlreadyLoaded: EncryptionSettingsException.CryptoInitialization =
        mockk(relaxed = true)

    @Test
    fun `unlockVault should start over when the account's keys are still loaded`() = runTest {
        coEvery {
            vaultSdkSource.initializeCrypto(userId = USER_ID, request = any())
        } returnsMany listOf(
            keysAlreadyLoaded.asFailure(),
            InitializeCryptoResult.Success.asSuccess(),
        )

        assertEquals(VaultUnlockResult.Success, unlock())
        assertTrue(vaultLockManager.isVaultUnlocked(userId = USER_ID))
        verify(exactly = 1) { vaultSdkSource.clearCrypto(userId = USER_ID) }
    }

    @Test
    fun `unlockVault should try again only once`() = runTest {
        coEvery {
            vaultSdkSource.initializeCrypto(userId = USER_ID, request = any())
        } returns keysAlreadyLoaded.asFailure()

        assertEquals(VaultUnlockResult.GenericError(error = keysAlreadyLoaded), unlock())
        assertFalse(vaultLockManager.isVaultUnlocked(userId = USER_ID))
        coVerify(exactly = 2) {
            vaultSdkSource.initializeCrypto(userId = USER_ID, request = any())
        }
    }

    @Test
    fun `unlockVault should not try again with a wrong password`() = runTest {
        coEvery {
            vaultSdkSource.initializeCrypto(userId = USER_ID, request = any())
        } returns InitializeCryptoResult
            .AuthenticationError(error = IllegalStateException("Wrong password"))
            .asSuccess()

        assertTrue(unlock() is VaultUnlockResult.AuthenticationError)
        verify(exactly = 0) { vaultSdkSource.clearCrypto(userId = any()) }
    }

    private suspend fun unlock(): VaultUnlockResult = vaultLockManager.unlockVault(
        accountCryptographicState = WrappedAccountCryptographicState.V1(privateKey = "privateKey"),
        userId = USER_ID,
        email = "user@example.com",
        kdf = Kdf.Pbkdf2(iterations = 600_000u),
        initUserCryptoMethod = InitUserCryptoMethod.DecryptedKey(decryptedUserKey = "userKey"),
        organizationKeys = null,
    )
}

private const val USER_ID = "user"
