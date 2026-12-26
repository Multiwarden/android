package com.x8bit.bitwarden.multiwarden

import com.bitwarden.fido.Fido2CredentialAutofillView
import com.bitwarden.sdk.Fido2CredentialStore
import com.bitwarden.vault.CipherListView
import com.bitwarden.vault.CipherView
import com.bitwarden.vault.EncryptionContext
import com.x8bit.bitwarden.data.autofill.util.isActiveWithFido2Credentials
import com.x8bit.bitwarden.data.credentials.model.Fido2CredentialAssertionRequest
import com.x8bit.bitwarden.data.credentials.model.ProviderGetPasswordCredentialRequest
import com.x8bit.bitwarden.data.vault.datasource.sdk.model.filterMatchingCredentials
import com.x8bit.bitwarden.data.vault.manager.model.GetCipherResult

/**
 * Separates a credential's own text from its account label.
 */
private const val LABEL_SEPARATOR: String = " · "

/**
 * Multiwarden: finds the passkeys of an unlocked account that is not the active one. Only for
 * finding: signing in happens while the account is the active one, with Bitwarden's own store, so
 * that the passkey's counter is saved in the right account.
 */
class MultiwardenFido2CredentialStore(
    private val userId: String,
    private val cipherListViews: List<CipherListView>,
    private val multiAccountVault: MultiAccountVault,
) : Fido2CredentialStore {
    override suspend fun allCredentials(): List<CipherListView> =
        cipherListViews.filter { it.isActiveWithFido2Credentials }

    override suspend fun findCredentials(
        ids: List<ByteArray>?,
        ripId: String,
        userHandle: ByteArray?,
    ): List<CipherView> = allCredentials()
        .filterMatchingCredentials(credentialIds = ids, relyingPartyId = ripId)
        .mapNotNull { cipherListView ->
            cipherListView.id
                ?.let { multiAccountVault.getCipher(userId = userId, cipherId = it) }
                ?.let { it as? GetCipherResult.Success }
                ?.cipherView
        }

    override suspend fun saveCredential(cred: EncryptionContext): Unit =
        throw UnsupportedOperationException("Passkeys are saved in the active account.")
}

/**
 * Adds the account's [label] to the user names that Android shows for passkeys.
 */
fun List<Fido2CredentialAutofillView>.withPasskeyAccountLabel(
    label: String?,
): List<Fido2CredentialAutofillView> {
    if (label == null) return this
    return map { passkey ->
        passkey.copy(
            userNameForUi = listOfNotNull(passkey.userNameForUi, label)
                .joinToString(separator = LABEL_SEPARATOR),
        )
    }
}

/**
 * Adds the account's [label] to the names that Android shows for passwords.
 */
fun List<CipherListView>.withPasswordAccountLabel(label: String?): List<CipherListView> {
    if (label == null) return this
    return map { it.copy(name = "${it.name}$LABEL_SEPARATOR$label") }
}

/**
 * Makes the account that owns the requested passkey or password active until
 * [releaseOwnerOfCredential].
 */
fun MultiwardenActiveAccount.holdOwnerOfCredential(
    passkeyRequest: Fido2CredentialAssertionRequest?,
    passwordRequest: ProviderGetPasswordCredentialRequest?,
) {
    passkeyRequest?.let { hold(holder = it, userId = it.userId) }
    passwordRequest?.let { hold(holder = it, userId = it.userId) }
}

/**
 * Ends [holdOwnerOfCredential].
 */
fun MultiwardenActiveAccount.releaseOwnerOfCredential(
    passkeyRequest: Fido2CredentialAssertionRequest?,
    passwordRequest: ProviderGetPasswordCredentialRequest?,
) {
    passkeyRequest?.let { release(holder = it) }
    passwordRequest?.let { release(holder = it) }
}
