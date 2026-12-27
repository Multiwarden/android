package com.x8bit.bitwarden.multiwarden

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

/**
 * Multiwarden: the accounts that "Delete account" and "Export vault" can be about in the combined
 * vault, which doesn't show which account is the active one.
 *
 * @property accounts The unlocked accounts.
 * @property selectedUserId The chosen account, or `null` until the user has chosen one.
 */
@Parcelize
data class MultiwardenAccountChoice(
    val accounts: List<MultiwardenNewItemAccounts.Account>,
    val selectedUserId: String? = null,
) : Parcelable
