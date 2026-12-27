package com.x8bit.bitwarden.multiwarden

import androidx.credentials.provider.BeginGetPasswordOption
import androidx.credentials.provider.PasswordCredentialEntry
import com.bitwarden.core.data.manager.dispatcher.FakeDispatcherManager
import com.bitwarden.core.data.repository.model.DataState
import com.bitwarden.vault.CipherListView
import com.bitwarden.vault.CipherListViewType
import com.bitwarden.vault.CopyableCipherFields
import com.x8bit.bitwarden.data.credentials.builder.CredentialEntryBuilder
import com.x8bit.bitwarden.data.credentials.manager.BitwardenCredentialManagerImpl
import com.x8bit.bitwarden.data.credentials.model.GetCredentialsRequest
import com.x8bit.bitwarden.data.platform.manager.ciphermatching.CipherMatchingManager
import com.x8bit.bitwarden.data.vault.datasource.sdk.model.createMockCipherListView
import com.x8bit.bitwarden.data.vault.datasource.sdk.model.createMockCipherView
import com.x8bit.bitwarden.data.vault.datasource.sdk.model.createMockDecryptCipherListResult
import com.x8bit.bitwarden.data.vault.datasource.sdk.model.createMockFido2CredentialListView
import com.x8bit.bitwarden.data.vault.datasource.sdk.model.createMockLoginListView
import com.x8bit.bitwarden.data.vault.manager.model.GetCipherResult
import com.x8bit.bitwarden.data.vault.repository.VaultRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class MultiwardenCredentialsTest {
    private val multiAccountVault: MultiAccountVault = mockk {
        every { otherUnlockedAccounts() } returns listOf(
            MultiwardenAccount(userId = OTHER_USER_ID, email = OTHER_USER_ID, isPremium = false),
        )
        every { accountLabelOrNull(userId = any()) } answers { firstArg() }
        coEvery { getCipherListViews(userId = OTHER_USER_ID) } returns listOf(login(number = 2))
        coEvery {
            getCipher(userId = OTHER_USER_ID, cipherId = "mockId-2")
        } returns GetCipherResult.Success(cipherView = createMockCipherView(number = 2))
    }

    @Test
    fun `password entries should come from every unlocked account, labelled`() = runTest {
        val vaultRepository: VaultRepository = mockk {
            every { decryptCipherListResultStateFlow } returns MutableStateFlow(
                DataState.Loaded(
                    createMockDecryptCipherListResult(
                        number = 1,
                        successes = listOf(login(number = 1)),
                    ),
                ),
            )
        }
        val cipherMatchingManager: CipherMatchingManager = mockk {
            coEvery {
                filterCiphersForMatches(cipherListViews = any(), matchUri = any())
            } answers { firstArg() }
        }
        // What was built: the user ID, the names and whether the user counts as verified.
        val built = mutableListOf<Triple<String, List<String>, Boolean>>()
        val credentialEntryBuilder: CredentialEntryBuilder = mockk {
            every {
                buildPasswordCredentialEntries(
                    userId = any(),
                    cipherListViews = any(),
                    beginGetPasswordCredentialOptions = any(),
                    isUserVerified = any(),
                )
            } answers {
                built += Triple(
                    firstArg(),
                    secondArg<List<CipherListView>>().map { it.name },
                    lastArg(),
                )
                listOf(mockk<PasswordCredentialEntry>())
            }
        }
        val request: GetCredentialsRequest = mockk {
            every { userId } returns ACTIVE_USER_ID
            every { callingAppInfo } returns mockk { every { packageName } returns "app" }
            every { beginGetPublicKeyCredentialOptions } returns emptyList()
            every { beginGetPasswordOptions } returns listOf(mockk<BeginGetPasswordOption>())
        }
        val credentialManager = BitwardenCredentialManagerImpl(
            vaultSdkSource = mockk(),
            fido2CredentialStore = mockk(),
            credentialEntryBuilder = credentialEntryBuilder,
            json = mockk(),
            vaultRepository = vaultRepository,
            cipherMatchingManager = cipherMatchingManager,
            passkeyAttestationOptionsSanitizer = mockk(),
            dispatcherManager = FakeDispatcherManager(),
            multiAccountVault = multiAccountVault,
        )
        credentialManager.isUserVerified = true

        val entries = credentialManager.getCredentialEntries(getCredentialsRequest = request)

        assertEquals(2, entries.getOrNull()?.size)
        assertEquals(
            listOf(
                Triple(ACTIVE_USER_ID, listOf("mockName-1 · $ACTIVE_USER_ID"), true),
                Triple(OTHER_USER_ID, listOf("mockName-2 · $OTHER_USER_ID"), false),
            ),
            built,
        )
    }

    @Test
    fun `an account that is left out should not offer its passwords`() = runTest {
        val vaultRepository: VaultRepository = mockk {
            every { decryptCipherListResultStateFlow } returns MutableStateFlow(
                DataState.Loaded(
                    createMockDecryptCipherListResult(number = 1, successes = emptyList()),
                ),
            )
        }
        val request: GetCredentialsRequest = mockk {
            every { callingAppInfo } returns mockk { every { packageName } returns "app" }
            every { beginGetPublicKeyCredentialOptions } returns emptyList()
            every { beginGetPasswordOptions } returns listOf(mockk<BeginGetPasswordOption>())
        }
        val credentialManager = BitwardenCredentialManagerImpl(
            vaultSdkSource = mockk(),
            fido2CredentialStore = mockk(),
            credentialEntryBuilder = mockk(),
            json = mockk(),
            vaultRepository = vaultRepository,
            cipherMatchingManager = mockk(),
            passkeyAttestationOptionsSanitizer = mockk(),
            dispatcherManager = FakeDispatcherManager(),
            multiAccountVault = multiAccountVault,
            multiwardenAutofillAccounts = mockk {
                every { isSuggested(userId = OTHER_USER_ID) } returns false
            },
        )

        val entries = credentialManager.getCredentialEntries(getCredentialsRequest = request)

        assertEquals(0, entries.getOrNull()?.size)
    }

    @Test
    fun `the passkey store should find the account's passkeys for a website`() = runTest {
        val store = MultiwardenFido2CredentialStore(
            userId = OTHER_USER_ID,
            cipherListViews = listOf(login(number = 2), login(number = 3)),
            multiAccountVault = multiAccountVault,
        )

        assertEquals(
            listOf(createMockCipherView(number = 2)),
            store.findCredentials(ids = null, ripId = "mockRpId-2", userHandle = null),
        )
        assertEquals(
            emptyList<Any>(),
            store.findCredentials(ids = null, ripId = "elsewhere", userHandle = null),
        )
    }

    @Test
    fun `labels should be left out while one account is unlocked`() {
        val logins = listOf(login(number = 1))

        assertEquals(logins, logins.withPasswordAccountLabel(label = null))
    }
}

private const val ACTIVE_USER_ID = "active"
private const val OTHER_USER_ID = "other"

private fun login(number: Int): CipherListView = createMockCipherListView(
    number = number,
    type = CipherListViewType.Login(
        createMockLoginListView(
            number = number,
            fido2Credentials = listOf(createMockFido2CredentialListView(number = number)),
            hasFido2 = true,
        ),
    ),
    copyableFields = listOf(CopyableCipherFields.LOGIN_PASSWORD),
)
