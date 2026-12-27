package com.x8bit.bitwarden.multiwarden

import com.bitwarden.vault.CipherType
import com.bitwarden.vault.CipherView
import com.bitwarden.vault.LoginUriView
import com.x8bit.bitwarden.data.platform.util.getHostOrNull

/**
 * Multiwarden: a decrypted item and the account it belongs to.
 */
data class OwnedCipher(
    val userId: String,
    val cipher: CipherView,
)

/**
 * Multiwarden: logins for the same website and username, most recently changed first.
 */
data class DuplicateGroup(
    val site: String,
    val username: String,
    val items: List<OwnedCipher>,
)

/**
 * Multiwarden: how to merge a [DuplicateGroup].
 *
 * @property keep The copy that stays: the most recently changed one in its account.
 * @property uris The websites of the kept copy after the merge.
 * @property remove The copies that move to the trash, all in the kept copy's account.
 */
data class MergePlan(
    val keep: OwnedCipher,
    val uris: List<LoginUriView>,
    val remove: List<OwnedCipher>,
)

/**
 * The logins that exist more than once, across accounts, by website and username.
 */
fun List<OwnedCipher>.findDuplicateGroups(): List<DuplicateGroup> =
    filter { it.isActiveLogin }
        .groupBy { it.cipher.siteAndUsernameOrNull() }
        .mapNotNull { (key, items) ->
            if (key == null || items.size < 2) return@mapNotNull null
            DuplicateGroup(
                site = key.first,
                username = items.first().cipher.login?.username?.trim().orEmpty(),
                items = items.sortedByDescending { it.cipher.revisionDate },
            )
        }
        .sortedWith(compareBy<DuplicateGroup>({ it.site }, { it.username.lowercase() }))

/**
 * How to merge this group, or `null` when there is nothing to merge. Only copies in one account are
 * merged; those in an organization are left alone.
 *
 * A copy never moves to the trash when that would lose something: a different password, a passkey,
 * an authenticator key, notes, custom fields or attachments. The date an item was changed says
 * nothing about which password is the current one, since editing a note moves it too.
 */
fun DuplicateGroup.toMergePlanOrNull(): MergePlan? =
    items
        .filter { it.isMergeable }
        .groupBy { it.userId }
        .values
        .firstNotNullOfOrNull { copies ->
            // The items are sorted, so the first one is the most recently changed.
            val keep = copies.first()
            copies
                .drop(n = 1)
                .filter { it.cipher.hasNothingToLoseTo(other = keep.cipher) }
                .takeIf { it.isNotEmpty() }
                ?.let { keep.mergePlan(remove = it) }
        }

/**
 * Multiwarden: why a [DuplicateGroup] can't be merged and is left to the user.
 */
enum class ManualReason {
    PASSWORD,
    ACCOUNTS,
    ORGANIZATION,
    DETAILS,
}

/**
 * Why this group, which has no [MergePlan], is left to the user.
 */
fun DuplicateGroup.toManualReason(): ManualReason = when {
    items
        .mapNotNull { item -> item.cipher.login?.password?.takeIf { it.isNotEmpty() } }
        .distinct()
        .size > 1 -> ManualReason.PASSWORD

    items.distinctBy { it.userId }.size > 1 -> ManualReason.ACCOUNTS
    items.any { !it.isMergeable } -> ManualReason.ORGANIZATION
    else -> ManualReason.DETAILS
}

/**
 * The website and username of a login, or `null` when it lacks one of them.
 */
fun CipherView.siteAndUsernameOrNull(): Pair<String, String>? {
    val site = login?.uris?.firstOrNull()?.uri?.toSiteOrNull()
    val username = login?.username?.trim()?.lowercase().orEmpty()
    return if (site == null || username.isEmpty()) null else site to username
}

private fun OwnedCipher.mergePlan(remove: List<OwnedCipher>): MergePlan {
    val keep = this
    val ownUris = keep.cipher.login?.uris.orEmpty()
    val addedUris = remove
        .flatMap { it.cipher.login?.uris.orEmpty() }
        .filter { !it.uri.isNullOrBlank() }
        // The added websites use the default match detection.
        .map { LoginUriView(uri = it.uri?.trim(), match = null, uriChecksum = null) }
    return MergePlan(
        keep = keep,
        uris = ownUris + addedUris
            .distinctBy { it.uri?.lowercase() }
            .filter { added ->
                ownUris.none { it.uri?.trim().equals(added.uri, ignoreCase = true) }
            },
        remove = remove,
    )
}

private val OwnedCipher.isActiveLogin: Boolean
    get() = cipher.type == CipherType.LOGIN &&
        cipher.deletedDate == null &&
        cipher.archivedDate == null

private val OwnedCipher.isMergeable: Boolean
    get() = cipher.organizationId == null && cipher.edit

/**
 * The website's host without "www.". A port other than the scheme's own is part of it: on a home
 * server or router, every port is another service.
 */
private fun String.toSiteOrNull(): String? =
    trim().getHostOrNull()?.lowercase()?.removePrefix("www.")?.plus(portSuffix())

private fun String.portSuffix(): String {
    val match = PORT_REGEX.find(input = trim()) ?: return ""
    val (scheme, port) = match.destructured
    val usualPort = if (scheme.equals("https", ignoreCase = true)) "443" else "80"
    return if (port == usualPort) "" else ":$port"
}

private val PORT_REGEX: Regex =
    """^(?:([a-z][a-z0-9+.\-]*)://)?(?:[^/?#@]*@)?(?:\[[^\]]*\]|[^/?#:]*):(\d+)"""
        .toRegex(option = RegexOption.IGNORE_CASE)

private fun CipherView.hasNothingToLoseTo(other: CipherView): Boolean {
    val hasOtherPassword = !login?.password.isNullOrEmpty() &&
        login?.password != other.login?.password
    return !hasOtherPassword &&
        login?.fido2Credentials.isNullOrEmpty() &&
        login?.totp.isBlankOrEqualTo(other.login?.totp) &&
        notes.isBlankOrEqualTo(other.notes) &&
        attachments.isNullOrEmpty() &&
        other.fields.orEmpty().containsAll(fields.orEmpty())
}

private fun String?.isBlankOrEqualTo(other: String?): Boolean =
    isNullOrBlank() || trim() == other?.trim()

