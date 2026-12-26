package com.x8bit.bitwarden.multiwarden

import com.bitwarden.vault.CipherType
import com.bitwarden.vault.CipherView
import com.bitwarden.vault.LoginUriView
import com.x8bit.bitwarden.data.platform.util.getHostOrNull
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * The names a custom field with an expiry date can have, as in the browser extension.
 */
private val EXPIRY_FIELD_NAMES: Set<String> =
    setOf("expires", "expiry", "expiration", "expiry date", "verloopt")

private val YEAR_FIRST_DATE = Regex("""^(\d{4})-(\d{1,2})-(\d{1,2})$""")
private val DAY_FIRST_DATE = Regex("""^(\d{1,2})[-/.](\d{1,2})[-/.](\d{4})$""")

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
 * @property keep The copy that stays: the most recently changed one.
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
        .groupBy { item ->
            val site = item.cipher.login?.uris?.firstOrNull()?.uri?.toSiteOrNull()
            val username = item.cipher.login?.username?.trim()?.lowercase().orEmpty()
            if (site == null || username.isEmpty()) null else site to username
        }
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
 * How to merge this group, or `null` when there is nothing to merge. Copies in another account or
 * in an organization are left alone, and so are copies with a passkey or authenticator key that
 * the kept copy doesn't have: that would be lost.
 */
fun DuplicateGroup.toMergePlanOrNull(): MergePlan? {
    // The items are sorted, so the first one is the most recently changed.
    val candidates = items.filter { it.cipher.organizationId == null && it.cipher.edit }
    val keep = candidates.firstOrNull() ?: return null
    val remove = candidates.drop(n = 1).filter {
        it.userId == keep.userId && it.cipher.hasNothingToLoseTo(other = keep.cipher)
    }
    if (remove.isEmpty()) return null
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

/**
 * The logins whose password last changed before [cutoff], oldest first.
 */
fun List<OwnedCipher>.findOldPasswords(cutoff: Instant): List<OwnedCipher> =
    filter { it.isActiveLogin && !it.cipher.login?.password.isNullOrEmpty() }
        .filter { it.cipher.passwordChangedAt.isBefore(cutoff) }
        .sortedBy { it.cipher.passwordChangedAt }

/**
 * The items whose expiry date is on or before [limit], soonest first.
 */
fun List<OwnedCipher>.findExpiring(limit: LocalDate): List<Pair<OwnedCipher, LocalDate>> =
    filter { it.cipher.deletedDate == null }
        .mapNotNull { item -> item.cipher.expiryDateOrNull()?.let { item to it } }
        .filter { (_, expires) -> !expires.isAfter(limit) }
        .sortedBy { (_, expires) -> expires }

/**
 * When the password last changed, or else when the item was created.
 */
val CipherView.passwordChangedAt: Instant
    get() = login?.passwordRevisionDate ?: creationDate

/**
 * The first day after which a password unchanged for [months] months counts as old.
 */
fun Instant.minusMonths(months: Long, zone: ZoneId): Instant =
    atZone(zone).minusMonths(months).toInstant()

/**
 * The date in the item's "Expires" field: 2027-01-31 or 31-01-2027.
 */
internal fun CipherView.expiryDateOrNull(): LocalDate? {
    val value = fields
        ?.firstOrNull { it.name?.trim()?.lowercase() in EXPIRY_FIELD_NAMES }
        ?.value
        ?.trim()
        ?: return null
    val (year, month, day) = YEAR_FIRST_DATE.find(value)?.destructured?.toList()
        ?: DAY_FIRST_DATE.find(value)?.destructured?.toList()?.reversed()
        ?: return null
    return try {
        LocalDate.of(year.toInt(), month.toInt(), day.toInt())
    } catch (_: DateTimeException) {
        null
    }
}

private val OwnedCipher.isActiveLogin: Boolean
    get() = cipher.type == CipherType.LOGIN &&
        cipher.deletedDate == null &&
        cipher.archivedDate == null

private fun String.toSiteOrNull(): String? =
    trim().getHostOrNull()?.lowercase()?.removePrefix("www.")

private fun CipherView.hasNothingToLoseTo(other: CipherView): Boolean {
    val hasPasskey = !login?.fido2Credentials.isNullOrEmpty()
    val hasNewTotp = !login?.totp.isNullOrBlank() && login?.totp != other.login?.totp
    return !hasPasskey && !hasNewTotp
}
