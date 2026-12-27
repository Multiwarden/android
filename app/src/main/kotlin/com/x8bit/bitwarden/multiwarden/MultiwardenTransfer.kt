package com.x8bit.bitwarden.multiwarden

import androidx.core.net.toUri
import com.bitwarden.core.data.manager.dispatcher.DispatcherManager
import com.bitwarden.data.manager.file.FileManager
import com.bitwarden.network.model.GetCipherResponse
import com.bitwarden.network.service.CiphersService
import com.bitwarden.policies.PolicyType
import com.bitwarden.vault.CipherType
import com.bitwarden.vault.CipherView
import com.x8bit.bitwarden.data.auth.repository.AuthRepository
import com.x8bit.bitwarden.data.platform.manager.PolicyManager
import com.x8bit.bitwarden.data.platform.repository.EnvironmentRepository
import com.x8bit.bitwarden.data.vault.datasource.sdk.VaultSdkSource
import com.x8bit.bitwarden.data.vault.repository.VaultRepository
import com.x8bit.bitwarden.data.vault.repository.model.CreateAttachmentResult
import com.x8bit.bitwarden.data.vault.repository.model.CreateCipherResult
import com.x8bit.bitwarden.data.vault.repository.model.DeleteCipherResult
import com.x8bit.bitwarden.data.vault.repository.model.DownloadAttachmentResult
import com.x8bit.bitwarden.data.vault.repository.util.toEncryptedSdkCipher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import timber.log.Timber
import java.io.File

/**
 * How long to wait until requests go to the server of the account that was made active.
 */
private const val SERVER_TIMEOUT_MS: Long = 5_000L
private const val SERVER_CHECK_INTERVAL_MS: Long = 20L

/**
 * Multiwarden: copies an item to another unlocked account, or moves it there. The item is
 * decrypted on this device and encrypted again with the other account's key, so it works across
 * servers too. The original is only ever put in the trash, and only after the copy on the server
 * was read back and found complete.
 */
@Suppress("LongParameterList", "TooManyFunctions")
class MultiwardenTransfer(
    private val authRepository: AuthRepository,
    private val vaultRepository: VaultRepository,
    private val ciphersService: CiphersService,
    private val vaultSdkSource: VaultSdkSource,
    private val fileManager: FileManager,
    private val policyManager: PolicyManager,
    private val environmentRepository: EnvironmentRepository,
    private val activeAccount: MultiwardenActiveAccount,
    dispatcherManager: DispatcherManager,
) {
    // Leaving the screen must not stop a transfer halfway.
    private val scope = CoroutineScope(SupervisorJob() + dispatcherManager.io)

    /**
     * The accounts that may hold a personal copy of the active account's [cipher], going by their
     * own organizations. None when the item itself may not be copied.
     */
    fun targetsFor(cipher: CipherView): List<Target> {
        val userState = authRepository.userStateFlow.value ?: return emptyList()
        if (!cipher.isCopyAllowed()) return emptyList()
        val accounts = userState.accounts.filter { it.isLoggedIn && it.isVaultUnlocked }
        return accounts
            .filter { it.userId != userState.activeUserId }
            .filter { isPersonalItemAllowed(userId = it.userId, type = cipher.type) }
            .map {
                Target(
                    userId = it.userId,
                    label = it.multiwardenLabelAmong(accounts = accounts),
                )
            }
    }

    /**
     * Copies the item with the given [cipherId] from one account to another and, when [isMove],
     * then puts the original in the trash.
     */
    suspend fun transfer(
        cipherId: String,
        sourceUserId: String,
        targetUserId: String,
        isMove: Boolean,
    ): Result = scope
        .async {
            val temporaryFiles = mutableListOf<File>()
            val result = attemptOrNull(message = "Could not read the item") {
                val source = inAccount(userId = sourceUserId) {
                    readSource(
                        userId = sourceUserId,
                        cipherId = cipherId,
                        isMove = isMove,
                        temporaryFiles = temporaryFiles,
                    )
                }
                val copyResult = inAccount(userId = targetUserId) {
                    copyTo(
                        userId = targetUserId,
                        source = source,
                        temporaryFiles = temporaryFiles,
                    )
                }
                if (copyResult == Result.COPIED && isMove) {
                    removeOriginal(userId = sourceUserId, original = source.cipher)
                } else {
                    copyResult
                }
            }
            fileManager.delete(*temporaryFiles.toTypedArray())
            result ?: Result.FAILED
        }
        .await()

    /** The item as its server has it now, and all its files, before anything is written. */
    private suspend fun readSource(
        userId: String,
        cipherId: String,
        isMove: Boolean,
        temporaryFiles: MutableList<File>,
    ): Source {
        val cipher = fetch(userId = userId, cipherId = cipherId)
        check(!isMove || cipher.organizationId == null) { "Items of an organization stay there" }
        check(cipher.viewPassword) { "The passwords of the item are hidden" }
        val files = readFiles(userId = userId, cipher = cipher, temporaryFiles = temporaryFiles)
        return Source(cipher = cipher, files = files)
    }

    /** Stores the copy and checks it. When that fails, the copy is removed again. */
    private suspend fun copyTo(
        userId: String,
        source: Source,
        temporaryFiles: MutableList<File>,
    ): Result {
        var copyId: String? = null
        val copied = attemptOrNull(message = "Could not copy the item to the other account") {
            val created = vaultRepository.createCipher(cipherView = source.cipher.toPersonalCopy())
            val id = when (created) {
                is CreateCipherResult.Success -> created.cipherId
                is CreateCipherResult.Error -> throw created.error.orFailure("Not created")
            }
            copyId = id
            addFiles(cipher = fetch(userId = userId, cipherId = id), files = source.files)
            val copy = fetch(userId = userId, cipherId = id)
            check(copy.hasSameContentAs(source.cipher)) { "The copy differs from the original" }
            val files = readFiles(userId = userId, cipher = copy, temporaryFiles = temporaryFiles)
            check(files.haveSameContentAs(source.files)) { "The files of the copy differ" }
        }
        return when {
            copied != null -> Result.COPIED
            copyId?.let { isRemoved(copyId = it) } != false -> Result.FAILED
            else -> Result.FAILED_WITH_LEFTOVER
        }
    }

    private suspend fun isRemoved(copyId: String): Boolean =
        attemptOrNull(message = "Could not remove the incomplete copy") {
            vaultRepository.hardDeleteCipher(cipherId = copyId)
        } is DeleteCipherResult.Success

    /** Puts the original in the trash, unless it was changed elsewhere in the meantime. */
    private suspend fun removeOriginal(userId: String, original: CipherView): Result {
        val isRemoved = attemptOrNull(message = "Could not move the original to the trash") {
            inAccount(userId = userId) {
                val cipherId = requireNotNull(original.id)
                val cipher = fetch(userId = userId, cipherId = cipherId)
                cipher.deletedDate == null &&
                    cipher.hasSameContentAs(original) &&
                    cipher.attachmentIds == original.attachmentIds &&
                    vaultRepository.softDeleteCipher(
                        cipherId = cipherId,
                        cipherView = cipher,
                    ) is DeleteCipherResult.Success
            }
        }
        return if (isRemoved == true) Result.MOVED else Result.ORIGINAL_KEPT
    }

    /** The item as the server has it, which can be newer than what this device last synced. */
    private suspend fun fetch(userId: String, cipherId: String): CipherView {
        val cipher = when (val response = ciphersService.getCipher(cipherId).getOrThrow()) {
            is GetCipherResponse.Success -> response.cipher
            is GetCipherResponse.NotFound -> throw response.throwable
        }
        val cipherView = vaultSdkSource
            .decryptCipher(userId = userId, cipher = cipher.toEncryptedSdkCipher())
            .getOrThrow()
        check(!cipherView.partial && cipherView.attachmentDecryptionFailures.isNullOrEmpty()) {
            "The item can't be read completely"
        }
        return cipherView
    }

    private suspend fun readFiles(
        userId: String,
        cipher: CipherView,
        temporaryFiles: MutableList<File>,
    ): List<TransferFile> {
        val cipherId = requireNotNull(cipher.id)
        return cipher.attachments.orEmpty().map { attachment ->
            val result = vaultRepository.downloadAttachment(
                // Bitwarden can give the item a key when it reads a file, which changes the item
                // on the server. So the next file needs the item as it is then.
                cipherView = fetch(userId = userId, cipherId = cipherId),
                attachmentId = requireNotNull(attachment.id),
            )
            when (result) {
                is DownloadAttachmentResult.Success -> {
                    temporaryFiles += result.file
                    TransferFile(name = requireNotNull(attachment.fileName), file = result.file)
                }

                is DownloadAttachmentResult.Failure -> throw result.error
            }
        }
    }

    private suspend fun addFiles(cipher: CipherView, files: List<TransferFile>) {
        val cipherId = requireNotNull(cipher.id)
        files.fold(initial = cipher) { current, (name, file) ->
            val result = vaultRepository.createAttachment(
                cipherId = cipherId,
                cipherView = current,
                fileSizeBytes = file.length().toString(),
                fileName = name,
                fileUri = file.toUri(),
            )
            when (result) {
                is CreateAttachmentResult.Success -> result.cipherView
                is CreateAttachmentResult.Error -> throw result.error
            }
        }
    }

    /** Runs [block] while the account with the given [userId] is active, on its own server. */
    private suspend fun <T> inAccount(userId: String, block: suspend () -> T): T {
        val holder = Any()
        check(activeAccount.hold(holder = holder, userId = userId)) { "The account is locked" }
        return try {
            awaitServerOf(userId = userId)
            block()
        } finally {
            activeAccount.release(holder = holder)
        }
    }

    /** Bitwarden changes the server a moment after the active account. */
    private suspend fun awaitServerOf(userId: String) {
        val environment = authRepository
            .userStateFlow
            .value
            ?.accounts
            ?.firstOrNull { it.userId == userId }
            ?.environment
        withTimeout(timeMillis = SERVER_TIMEOUT_MS) {
            while (environmentRepository.environment != environment) {
                delay(timeMillis = SERVER_CHECK_INTERVAL_MS)
            }
        }
    }

    /** As in Bitwarden's web vault, an organization's item can be copied by those who manage it. */
    private fun CipherView.isCopyAllowed(): Boolean =
        organizationId == null ||
            viewPassword &&
            vaultRepository
                .collectionsStateFlow
                .value
                .data
                .orEmpty()
                .any { it.id in collectionIds && it.manage }

    private fun isPersonalItemAllowed(userId: String, type: CipherType): Boolean =
        policyManager
            .getUserPolicies(userId = userId, type = PolicyType.ORGANIZATION_DATA_OWNERSHIP)
            .none { it.enabled } &&
            (
                type != CipherType.CARD ||
                    policyManager
                        .getUserPolicies(userId = userId, type = PolicyType.RESTRICTED_ITEM_TYPES)
                        .none { it.enabled }
                )

    /**
     * An account an item can go to.
     *
     * @property userId The account's user ID.
     * @property label How the list names the account.
     */
    data class Target(
        val userId: String,
        val label: String,
    )

    /**
     * How a transfer ended.
     */
    enum class Result {
        COPIED,
        MOVED,

        /** The copy is complete, but the original is still in its account. */
        ORIGINAL_KEPT,

        /** Nothing changed: the original is untouched and there is no copy. */
        FAILED,

        /** The original is untouched, but an incomplete copy could not be removed. */
        FAILED_WITH_LEFTOVER,
    }

    private data class Source(
        val cipher: CipherView,
        val files: List<TransferFile>,
    )
}

/** A decrypted attachment, kept on this device until the transfer is done. */
internal data class TransferFile(
    val name: String,
    val file: File,
)

/** Whether these are the same files, in any order. */
internal fun List<TransferFile>.haveSameContentAs(others: List<TransferFile>): Boolean {
    val remaining = others.toMutableList()
    return size == others.size && all { (name, file) ->
        val index = remaining.indexOfFirst { it.name == name && it.file.hasSameBytesAs(file) }
        if (index >= 0) remaining.removeAt(index)
        index >= 0
    }
}

private fun File.hasSameBytesAs(other: File): Boolean {
    if (length() != other.length()) return false
    return inputStream().buffered().use { bytes ->
        other.inputStream().buffered().use { otherBytes ->
            generateSequence { bytes.read() to otherBytes.read() }
                .takeWhile { (byte, otherByte) -> byte >= 0 || otherByte >= 0 }
                .all { (byte, otherByte) -> byte == otherByte }
        }
    }
}

private val CipherView.attachmentIds: Set<String?>
    get() = attachments.orEmpty().map { it.id }.toSet()

private fun Throwable?.orFailure(message: String): Throwable =
    this ?: IllegalStateException(message)

/** The result of [block], or `null` when it fails. Everything Bitwarden's code throws counts. */
@Suppress("TooGenericExceptionCaught")
private inline fun <T : Any> attemptOrNull(message: String, block: () -> T): T? =
    try {
        block()
    } catch (e: Exception) {
        Timber.e(e, message)
        null
    }
