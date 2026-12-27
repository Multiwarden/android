package com.x8bit.bitwarden.multiwarden

import com.bitwarden.network.model.GetCipherResponse
import com.bitwarden.network.model.SyncResponseJson
import com.bitwarden.network.service.CiphersService
import com.bitwarden.vault.CipherView
import com.x8bit.bitwarden.data.auth.repository.AuthRepository
import com.x8bit.bitwarden.data.platform.repository.EnvironmentRepository
import com.x8bit.bitwarden.data.vault.datasource.sdk.VaultSdkSource
import com.x8bit.bitwarden.data.vault.repository.util.toEncryptedSdkCipher
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import timber.log.Timber

/**
 * How long to wait until requests go to the server of the account that was made active.
 */
private const val SERVER_TIMEOUT_MS: Long = 5_000L
private const val SERVER_CHECK_INTERVAL_MS: Long = 20L

/**
 * Multiwarden: an item as the server has it, which can be newer than what this device last synced.
 *
 * @property stored The encrypted item, as this device stores it.
 * @property view The decrypted item.
 */
internal data class MultiwardenServerCipher(
    val stored: SyncResponseJson.Cipher,
    val view: CipherView,
)

/**
 * Multiwarden: reads an item of the active account, which has the given [userId], from the server.
 * Throws when it can't be read completely.
 */
internal suspend fun CiphersService.fetchCipher(
    vaultSdkSource: VaultSdkSource,
    userId: String,
    cipherId: String,
): MultiwardenServerCipher {
    val cipher = when (val response = getCipher(cipherId).getOrThrow()) {
        is GetCipherResponse.Success -> response.cipher
        is GetCipherResponse.NotFound -> throw response.throwable
    }
    val cipherView = vaultSdkSource
        .decryptCipher(userId = userId, cipher = cipher.toEncryptedSdkCipher())
        .getOrThrow()
    check(!cipherView.partial && cipherView.attachmentDecryptionFailures.isNullOrEmpty()) {
        "The item can't be read completely"
    }
    return MultiwardenServerCipher(stored = cipher, view = cipherView)
}

/**
 * Multiwarden: waits until requests go to the server of the account with the given [userId].
 * Bitwarden changes the server a moment after the active account.
 */
internal suspend fun EnvironmentRepository.awaitServerOf(
    authRepository: AuthRepository,
    userId: String,
) {
    val accountEnvironment = authRepository
        .userStateFlow
        .value
        ?.accounts
        ?.firstOrNull { it.userId == userId }
        ?.environment
    withTimeout(timeMillis = SERVER_TIMEOUT_MS) {
        while (environment != accountEnvironment) {
            delay(timeMillis = SERVER_CHECK_INTERVAL_MS)
        }
    }
}

/** The IDs of the item's attachments. */
internal val CipherView.attachmentIds: Set<String?>
    get() = attachments.orEmpty().map { it.id }.toSet()

/** The result of [block], or `null` when it fails. Everything Bitwarden's code throws counts. */
@Suppress("TooGenericExceptionCaught")
internal inline fun <T : Any> attemptOrNull(message: String, block: () -> T): T? =
    try {
        block()
    } catch (e: Exception) {
        Timber.e(e, message)
        null
    }
