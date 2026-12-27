package com.x8bit.bitwarden.multiwarden

import com.bitwarden.vault.CipherRepromptType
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
 * @property remove The copies that move to the trash, all in the kept copy's account.
 */
data class MergePlan(
    val keep: OwnedCipher,
    val remove: List<OwnedCipher>,
) {
    /**
     * The kept copy after the merge: with the websites of the others and how those are matched, and
     * with their folder, favorite and master password prompt if it doesn't have them. The kept
     * copy's own settings win.
     */
    val merged: CipherView
        get() {
            val removed = remove.map { it.cipher }
            return keep.cipher.copy(
                login = keep.cipher.login?.copy(
                    uris = keep.cipher.login?.uris.mergedWith(
                        others = removed.flatMap { it.login?.uris.orEmpty() },
                    ),
                ),
                folderId = keep.cipher.folderId ?: removed.firstNotNullOfOrNull { it.folderId },
                favorite = keep.cipher.favorite || removed.any { it.favorite },
                reprompt = removed
                    .firstOrNull { it.reprompt == CipherRepromptType.PASSWORD }
                    ?.reprompt
                    ?: keep.cipher.reprompt,
            )
        }
}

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
 * an authenticator key, notes, custom fields, attachments or an earlier password. What the kept
 * copy can take over doesn't stand in the way, see [MergePlan.merged]. The date an item was changed
 * says nothing about which password is the current one, since editing a note moves it too.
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
                ?.let { MergePlan(keep = keep, remove = it) }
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

private fun List<LoginUriView>?.mergedWith(others: List<LoginUriView>): List<LoginUriView> =
    others
        .filter { !it.uri.isNullOrBlank() }
        .fold(initial = orEmpty()) { uris, other ->
            val address = other.uri?.trim()
            val index = uris.indexOfFirst { it.uri?.trim().equals(address, ignoreCase = true) }
            when {
                index < 0 -> uris + other.copy(uri = address, uriChecksum = null)
                uris[index].match != null -> uris
                else -> uris.mapIndexed { i, uri ->
                    if (i == index) uri.copy(match = other.match) else uri
                }
            }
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
    val otherPasswords = other.passwordHistory.orEmpty().map { it.password } +
        listOfNotNull(other.login?.password)
    return !hasOtherPassword &&
        login?.fido2Credentials.isNullOrEmpty() &&
        login?.totp.isBlankOrEqualTo(other.login?.totp) &&
        notes.isBlankOrEqualTo(other.notes) &&
        attachments.isNullOrEmpty() &&
        other.fields.orEmpty().containsAll(fields.orEmpty()) &&
        passwordHistory.orEmpty().all { it.password in otherPasswords }
}

private fun String?.isBlankOrEqualTo(other: String?): Boolean =
    isNullOrBlank() || trim() == other?.trim()
