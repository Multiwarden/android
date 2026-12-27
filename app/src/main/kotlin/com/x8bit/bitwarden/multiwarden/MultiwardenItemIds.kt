package com.x8bit.bitwarden.multiwarden

import com.x8bit.bitwarden.ui.platform.feature.search.MasterPasswordRepromptData as SearchRepromptData
import com.x8bit.bitwarden.ui.vault.feature.itemlisting.MasterPasswordRepromptData as ListRepromptData
import com.x8bit.bitwarden.ui.vault.feature.itemlisting.model.ListingItemOverflowAction.VaultAction

/**
 * Multiwarden: the item the action is about, or `null` for an action that never asks for a
 * master password.
 */
val VaultAction.multiwardenItemId: String?
    get() = when (this) {
        is VaultAction.ArchiveClick -> cipherId
        is VaultAction.CopyAccountNumberClick -> cipherId
        is VaultAction.CopyLicenseNumberClick -> cipherId
        is VaultAction.CopyNoteClick -> cipherId
        is VaultAction.CopyNumberClick -> cipherId
        is VaultAction.CopyPassportNumberClick -> cipherId
        is VaultAction.CopyPasswordClick -> cipherId
        is VaultAction.CopyRoutingNumberClick -> cipherId
        is VaultAction.CopySecurityCodeClick -> cipherId
        is VaultAction.CopyTotpClick -> cipherId
        is VaultAction.EditClick -> cipherId
        is VaultAction.UnarchiveClick -> cipherId
        is VaultAction.ViewClick -> cipherId
        is VaultAction.CopyUsernameClick,
        is VaultAction.LaunchClick,
            -> null
    }

/**
 * Multiwarden: the item the master password is asked for in a list.
 */
val ListRepromptData.multiwardenItemId: String?
    get() = when (this) {
        is ListRepromptData.Autofill -> cipherId
        is ListRepromptData.OverflowItem -> action.multiwardenItemId
        is ListRepromptData.ViewItem -> id
    }

/**
 * Multiwarden: the item the master password is asked for in the search.
 */
val SearchRepromptData.multiwardenItemId: String?
    get() = when (this) {
        is SearchRepromptData.Autofill -> cipherId
        is SearchRepromptData.AutofillAndSave -> cipherId
        is SearchRepromptData.OverflowItem -> action.multiwardenItemId
        is SearchRepromptData.ViewItem -> cipherId
    }

/**
 * Multiwarden: the account, other than the active one, whose master password protects the item
 * with the given [itemId], or `null` for the active account.
 */
fun MultiwardenCombinedVault.repromptUserId(itemId: String?): String? =
    itemId?.let { otherOwnerOf(itemId = it) }?.userId
