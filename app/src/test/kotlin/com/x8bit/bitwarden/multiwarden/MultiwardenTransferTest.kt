package com.x8bit.bitwarden.multiwarden

import android.net.Uri
import com.bitwarden.collections.CollectionView
import com.bitwarden.core.data.manager.dispatcher.FakeDispatcherManager
import com.bitwarden.core.data.repository.model.DataState
import com.bitwarden.core.data.util.asSuccess
import com.bitwarden.data.repository.model.Environment
import com.bitwarden.network.model.GetCipherResponse
import com.bitwarden.network.model.createMockCipher
import com.bitwarden.network.service.CiphersService
import com.bitwarden.policies.Policy
import com.bitwarden.policies.PolicyType
import com.bitwarden.vault.Cipher
import com.bitwarden.vault.CipherType
import com.bitwarden.vault.CipherView
import com.x8bit.bitwarden.data.auth.repository.AuthRepository
import com.x8bit.bitwarden.data.auth.repository.model.UserState
import com.x8bit.bitwarden.data.platform.manager.PolicyManager
import com.x8bit.bitwarden.data.vault.datasource.sdk.VaultSdkSource
import com.x8bit.bitwarden.data.vault.datasource.sdk.model.createMockAttachmentView
import com.x8bit.bitwarden.data.vault.datasource.sdk.model.createMockCipherView
import com.x8bit.bitwarden.data.vault.datasource.sdk.model.createMockCollectionView
import com.x8bit.bitwarden.data.vault.datasource.sdk.model.createMockSdkFido2CredentialList
import com.x8bit.bitwarden.data.vault.repository.VaultRepository
import com.x8bit.bitwarden.data.vault.repository.model.CreateAttachmentResult
import com.x8bit.bitwarden.data.vault.repository.model.CreateCipherResult
import com.x8bit.bitwarden.data.vault.repository.model.DeleteCipherResult
import com.x8bit.bitwarden.data.vault.repository.model.DownloadAttachmentResult
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.time.Instant

class MultiwardenTransferTest {
    @TempDir
    lateinit var directory: File

    /** What the servers have: the items of each account, by their ID. */
    private val items = mutableMapOf(
        SOURCE to mutableMapOf(ORIGINAL_ID to ORIGINAL),
        TARGET to mutableMapOf<String, CipherView>(),
    )
    private var activeUserId = SOURCE

    /** Changes what the target's server stores. */
    private var onStore: (CipherView) -> CipherView = { it }
    private var uploadedBytes = FILE_CONTENT

    private val mutableUserStateFlow = MutableStateFlow<UserState?>(
        UserState(
            activeUserId = SOURCE,
            accounts = listOf(SOURCE to true, TARGET to true, "locked" to false)
                .map { (userId, isUnlocked) ->
                    UserState.EMPTY_ACCOUNT.copy(
                        userId = userId,
                        email = "$userId@example.com",
                        isLoggedIn = true,
                        isVaultUnlocked = isUnlocked,
                    )
                },
        ),
    )
    private val authRepository: AuthRepository = mockk {
        every { userStateFlow } returns mutableUserStateFlow
    }
    private val mutableCollectionsFlow =
        MutableStateFlow<DataState<List<CollectionView>>>(DataState.Loaded(emptyList()))
    private val vaultRepository: VaultRepository = mockk {
        every { collectionsStateFlow } returns mutableCollectionsFlow
        coEvery { createCipher(any()) } answers {
            val copy = firstArg<CipherView>().copy(id = COPY_ID)
            items.getValue(activeUserId)[COPY_ID] = onStore(copy)
            CreateCipherResult.Success(cipherId = COPY_ID)
        }
        coEvery { createAttachment(any(), any(), any(), any(), any()) } answers {
            val updated = secondArg<CipherView>().copy(
                attachments = listOf(
                    createMockAttachmentView(number = 1).copy(id = "copied", fileName = arg(3)),
                ),
            )
            items.getValue(activeUserId)[COPY_ID] = updated
            CreateAttachmentResult.Success(cipherView = updated)
        }
        coEvery { downloadAttachment(any(), any()) } answers {
            DownloadAttachmentResult.Success(
                file = File.createTempFile("attachment", null, directory).apply {
                    writeText(if (activeUserId == SOURCE) FILE_CONTENT else uploadedBytes)
                },
            )
        }
        coEvery { softDeleteCipher(any(), any()) } returns DeleteCipherResult.Success
        coEvery { hardDeleteCipher(any()) } answers {
            items.getValue(activeUserId).remove(firstArg())
            DeleteCipherResult.Success
        }
    }
    private val ciphersService: CiphersService = mockk {
        coEvery { getCipher(any()) } answers {
            GetCipherResponse
                .Success(cipher = createMockCipher(number = 1).copy(id = firstArg()))
                .asSuccess()
        }
    }
    private val vaultSdkSource: VaultSdkSource = mockk {
        coEvery { decryptCipher(userId = any(), cipher = any()) } answers {
            val id = secondArg<Cipher>().id
            items.getValue(firstArg()).getValue(requireNotNull(id)).asSuccess()
        }
    }
    private val policyManager: PolicyManager = mockk {
        every { getUserPolicies(userId = any(), type = any()) } returns emptyList()
    }
    private val holders = mutableListOf<Any>()
    private val activeAccount: MultiwardenActiveAccount = mockk {
        every { hold(holder = any(), userId = any()) } answers {
            holders += firstArg<Any>()
            activeUserId = secondArg()
            true
        }
        every { release(holder = any()) } answers {
            holders -= firstArg<Any>()
            activeUserId = SOURCE
        }
    }
    private val transfer = MultiwardenTransfer(
        authRepository = authRepository,
        vaultRepository = vaultRepository,
        ciphersService = ciphersService,
        vaultSdkSource = vaultSdkSource,
        fileManager = mockk {
            coEvery { delete(*anyVararg()) } answers {
                firstArg<Array<File>>().forEach { it.delete() }
            }
        },
        policyManager = policyManager,
        environmentRepository = mockk { every { environment } returns Environment.Prod.Us },
        activeAccount = activeAccount,
        dispatcherManager = FakeDispatcherManager(),
    )

    @BeforeEach
    fun setup() {
        mockkStatic(Uri::class)
        every { Uri.fromFile(any()) } returns mockk()
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic(Uri::class)
        // Whatever happens, the user's own account comes back and no decrypted file stays behind.
        assertTrue(holders.isEmpty())
        assertEquals(emptyList<String>(), directory.list().orEmpty().toList())
    }

    @Test
    fun `a copy should have everything but its place in the vault`() = runTest {
        assertEquals(MultiwardenTransfer.Result.COPIED, transfer(isMove = false))

        val copy = items.getValue(TARGET).getValue(COPY_ID)
        assertTrue(copy.hasSameContentAs(ORIGINAL))
        assertEquals(ORIGINAL.login?.fido2Credentials, copy.login?.fido2Credentials)
        assertEquals(ORIGINAL.passwordHistory, copy.passwordHistory)
        assertEquals(listOf("mockFileName-1"), copy.attachments?.map { it.fileName })
        assertNull(copy.folderId)
        assertNull(copy.key)
        coVerify(exactly = 0) { vaultRepository.softDeleteCipher(any(), any()) }
    }

    @Test
    fun `a move should put the original in the trash`() = runTest {
        assertEquals(MultiwardenTransfer.Result.MOVED, transfer(isMove = true))

        coVerify(exactly = 1) { vaultRepository.softDeleteCipher(ORIGINAL_ID, ORIGINAL) }
        coVerify(exactly = 0) { vaultRepository.hardDeleteCipher(any()) }
    }

    @Test
    fun `a copy that misses something should be removed and leave the original`() = runTest {
        onStore = { it.copy(passwordHistory = null) }

        assertEquals(MultiwardenTransfer.Result.FAILED, transfer(isMove = true))

        assertTrue(items.getValue(TARGET).isEmpty())
        coVerify(exactly = 0) { vaultRepository.softDeleteCipher(any(), any()) }
    }

    @Test
    fun `a file that arrived differently should undo the copy`() = runTest {
        uploadedBytes = "something else"

        assertEquals(MultiwardenTransfer.Result.FAILED, transfer(isMove = true))

        assertTrue(items.getValue(TARGET).isEmpty())
        coVerify(exactly = 0) { vaultRepository.softDeleteCipher(any(), any()) }
    }

    @Test
    fun `an incomplete copy that can't be removed should be reported`() = runTest {
        coEvery {
            vaultRepository.createAttachment(any(), any(), any(), any(), any())
        } returns CreateAttachmentResult.Error(error = IllegalStateException())
        coEvery {
            vaultRepository.hardDeleteCipher(any())
        } returns DeleteCipherResult.Error(error = IllegalStateException())

        assertEquals(
            MultiwardenTransfer.Result.FAILED_WITH_LEFTOVER,
            transfer(isMove = true),
        )
        coVerify(exactly = 0) { vaultRepository.softDeleteCipher(any(), any()) }
    }

    @Test
    fun `an original that changed in the meantime should stay`() = runTest {
        onStore = { copy ->
            items.getValue(SOURCE)[ORIGINAL_ID] = ORIGINAL.copy(name = "Changed")
            copy
        }

        assertEquals(MultiwardenTransfer.Result.ORIGINAL_KEPT, transfer(isMove = true))

        coVerify(exactly = 0) { vaultRepository.softDeleteCipher(any(), any()) }
    }

    @Test
    fun `an organization's item should never be moved`() = runTest {
        items.getValue(SOURCE)[ORIGINAL_ID] = ORIGINAL.copy(organizationId = "organization")

        assertEquals(MultiwardenTransfer.Result.FAILED, transfer(isMove = true))

        coVerify(exactly = 0) { vaultRepository.createCipher(any()) }
    }

    @Test
    fun `a locked account should change nothing`() = runTest {
        every { activeAccount.hold(holder = any(), userId = TARGET) } returns false

        assertEquals(MultiwardenTransfer.Result.FAILED, transfer(isMove = true))

        coVerify(exactly = 0) { vaultRepository.createCipher(any()) }
    }

    @Test
    fun `targetsFor should offer the other unlocked accounts`() {
        assertEquals(
            listOf(MultiwardenTransfer.Target(userId = TARGET, label = "$TARGET@example.com")),
            transfer.targetsFor(cipher = ORIGINAL),
        )
    }

    @Test
    fun `targetsFor should leave out accounts whose organization forbids the item`() {
        val policy: Policy = mockk { every { enabled } returns true }
        every {
            policyManager.getUserPolicies(
                userId = TARGET,
                type = PolicyType.RESTRICTED_ITEM_TYPES,
            )
        } returns listOf(policy)
        assertEquals(1, transfer.targetsFor(cipher = ORIGINAL).size)
        assertEquals(
            emptyList<MultiwardenTransfer.Target>(),
            transfer.targetsFor(
                cipher = createMockCipherView(
                    number = 1,
                    organizationId = null,
                    cipherType = CipherType.CARD,
                ),
            ),
        )

        every {
            policyManager.getUserPolicies(
                userId = TARGET,
                type = PolicyType.ORGANIZATION_DATA_OWNERSHIP,
            )
        } returns listOf(policy)
        assertEquals(
            emptyList<MultiwardenTransfer.Target>(),
            transfer.targetsFor(cipher = ORIGINAL),
        )
    }

    @Test
    fun `targetsFor an organization's item should need the right to manage it`() {
        val cipher = ORIGINAL.copy(organizationId = "organization", collectionIds = listOf("c"))
        val collection = createMockCollectionView(number = 1).copy(id = "c", manage = false)
        mutableCollectionsFlow.value = DataState.Loaded(listOf(collection))
        assertTrue(transfer.targetsFor(cipher = cipher).isEmpty())

        mutableCollectionsFlow.value = DataState.Loaded(listOf(collection.copy(manage = true)))
        assertEquals(1, transfer.targetsFor(cipher = cipher).size)
        assertTrue(transfer.targetsFor(cipher = cipher.copy(viewPassword = false)).isEmpty())
    }

    @Test
    fun `hasSameContentAs should only look at the content`() {
        assertTrue(
            ORIGINAL.hasSameContentAs(
                ORIGINAL.copy(
                    id = "other",
                    folderId = null,
                    key = null,
                    revisionDate = Instant.EPOCH,
                    login = ORIGINAL.login?.copy(
                        uris = ORIGINAL.login?.uris?.map { it.copy(uriChecksum = null) },
                    ),
                ),
            ),
        )
        assertFalse(ORIGINAL.hasSameContentAs(ORIGINAL.copy(notes = "Other")))
        assertFalse(
            ORIGINAL.hasSameContentAs(
                ORIGINAL.copy(login = ORIGINAL.login?.copy(fido2Credentials = null)),
            ),
        )
    }

    private suspend fun transfer(isMove: Boolean): MultiwardenTransfer.Result = transfer.transfer(
        cipherId = ORIGINAL_ID,
        sourceUserId = SOURCE,
        targetUserId = TARGET,
        isMove = isMove,
    )
}

private const val SOURCE = "source"
private const val TARGET = "target"
private const val ORIGINAL_ID = "mockId-1"
private const val COPY_ID = "copyId"
private const val FILE_CONTENT = "content of the file"
private val ORIGINAL: CipherView = createMockCipherView(
    number = 1,
    organizationId = null,
    fido2Credentials = createMockSdkFido2CredentialList(number = 1),
)
