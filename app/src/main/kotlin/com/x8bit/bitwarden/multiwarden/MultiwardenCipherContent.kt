package com.x8bit.bitwarden.multiwarden

import com.bitwarden.vault.CipherView
import com.bitwarden.vault.LoginView
import java.time.Instant
import java.time.temporal.ChronoUnit

/**
 * Multiwarden: this item as a new personal item of another account: the same content, without its
 * place in the vault, its attachments and the key that belongs to its own account.
 */
internal fun CipherView.toPersonalCopy(): CipherView = copy(
    id = null,
    organizationId = null,
    folderId = null,
    collectionIds = emptyList(),
    key = null,
    organizationUseTotp = false,
    edit = true,
    viewPassword = true,
    permissions = null,
    localData = null,
    attachments = null,
    attachmentDecryptionFailures = null,
    deletedDate = null,
    archivedDate = null,
)

/**
 * Multiwarden: whether two decrypted items hold the same data: every field, passkey, custom field
 * and earlier password. Attachments are compared separately.
 */
internal fun CipherView.hasSameContentAs(other: CipherView): Boolean =
    this.toContent() == other.toContent()

private fun CipherView.toContent(): CipherView = this
    .toPersonalCopy()
    .copy(
        creationDate = Instant.EPOCH,
        revisionDate = Instant.EPOCH,
        // Servers differ in how they return what is empty.
        notes = notes.orEmpty(),
        fields = fields.orEmpty(),
        passwordHistory = passwordHistory
            .orEmpty()
            .map { it.copy(lastUsedDate = it.lastUsedDate.toSeconds()) },
        login = login?.toContent(),
    )

private fun LoginView.toContent(): LoginView = copy(
    username = username.orEmpty(),
    password = password.orEmpty(),
    totp = totp.orEmpty(),
    passwordRevisionDate = passwordRevisionDate?.toSeconds(),
    // Added when an item is encrypted, so an older original may not have it.
    uris = uris.orEmpty().map { it.copy(uriChecksum = null) },
    fido2Credentials = fido2Credentials
        .orEmpty()
        .map { it.copy(creationDate = it.creationDate.toSeconds()) },
)

/** Servers and clients keep different fractions of a second. */
private fun Instant.toSeconds(): Instant = truncatedTo(ChronoUnit.SECONDS)
