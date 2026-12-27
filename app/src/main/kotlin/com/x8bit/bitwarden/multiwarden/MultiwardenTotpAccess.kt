package com.x8bit.bitwarden.multiwarden

import com.bitwarden.vault.CipherListView
import com.bitwarden.vault.CopyableCipherFields
import com.x8bit.bitwarden.data.vault.manager.model.VerificationCodeItem

private const val LABEL_SEPARATOR: String = " · "

/**
 * Bitwarden's lists offer the verification code when the active account has Premium or the item's
 * organization allows it. This settles it for the item's own account instead: marked as allowed
 * when the [owner] has Premium, and otherwise not copyable.
 */
internal fun CipherListView.withTotpAccessOf(owner: MultiwardenAccount?): CipherListView = when {
    owner == null || organizationUseTotp -> this
    owner.isPremium -> copy(organizationUseTotp = true)
    else -> copy(copyableFields = copyableFields - CopyableCipherFields.LOGIN_TOTP)
}

/**
 * Adds the account's [label] to the username of a verification code in the combined vault.
 */
internal fun VerificationCodeItem.withAccountLabel(label: String?): VerificationCodeItem {
    if (label.isNullOrBlank()) return this
    return copy(
        username = listOfNotNull(username?.takeIf { it.isNotBlank() }, label)
            .joinToString(separator = LABEL_SEPARATOR),
    )
}
