package com.x8bit.bitwarden.multiwarden

import android.os.Parcelable
import com.x8bit.bitwarden.data.autofill.model.AutofillSaveItem
import kotlinx.parcelize.Parcelize

/**
 * Multiwarden: opens, changes and creates items in the account they belong to.
 *
 * Bitwarden's screens and repositories work in the active account. Instead of teaching all of
 * them about accounts, Multiwarden makes the item's account the active one for as long as a
 * screen for it is open, without a visible switch, and returns to the user's own choice when the
 * screen closes.
 */
@Suppress("TooManyFunctions")
interface MultiwardenActiveAccount {
    /**
     * Makes the account that owns any of the given items active until [holder] is
     * [released][release]. Does nothing when they are the active account's.
     *
     * @param itemIds The IDs of items, folders, collections or Sends in the combined vault.
     */
    fun holdOwnerOf(holder: Any, vararg itemIds: String?)

    /**
     * Makes the account with the given [userId] active until [holder] is [released][release].
     * Returns whether it is, which it is not when it is locked by now.
     */
    fun hold(holder: Any, userId: String): Boolean

    /**
     * Makes the user's own account active until [holder] is [released][release], also while a
     * screen of another account is still open somewhere. For a new item that another app asks for.
     */
    fun holdOwnAccount(holder: Any)

    /**
     * Forgets which account to return to, because the user picks an account themselves. Screens
     * that are still open no longer change the active account when they close.
     */
    fun leaveOtherAccount()

    /**
     * Ends what [holder] started with [hold] or [holdOwnerOf].
     */
    fun release(holder: Any)

    /**
     * Runs [block] while the account that owns the item with the given [cipherId] is active.
     */
    suspend fun <T> withOwnerOf(cipherId: String, block: suspend () -> T): T

    /**
     * Runs [block] while the account that owns the Send with the given [sendId] in the combined
     * vault is active.
     */
    suspend fun <T> withOwnerOfSend(sendId: String, block: suspend () -> T): T

    /**
     * Prepares for using a passkey or password of the account with the given [userId]. The screen
     * that uses it [holds][hold] that account. That needs both accounts to be unlocked, so
     * otherwise this switches to the account, as Bitwarden does when it creates one.
     */
    fun prepareForCredentialOf(userId: String)

    /**
     * Returns to the user's own account when the app was closed while another account's item was
     * open. To be called when the app starts.
     */
    fun restoreHomeAccount()

    /**
     * Returns to the user's own account when that got locked while another account's item was
     * open. To be called by the lock screen, which would otherwise unlock the other account.
     */
    fun returnToLockedHomeAccount()

    /**
     * The accounts a new item or Send can go into, or `null` when there is nothing to choose.
     *
     * @param isAutofillSave Whether the item is a login that autofill offered to save, for which
     * the choice is also offered outside the combined vault.
     */
    fun newItemAccounts(isAutofillSave: Boolean): MultiwardenNewItemAccounts?

    /**
     * Makes the account that was last used for the website or app of [saveItem] active until
     * [holder] is [released][release], so that the new login starts in that account.
     */
    fun holdSaveAccountOf(holder: Any, saveItem: AutofillSaveItem?)

    /**
     * Remembers that [saveItem] was saved in the active account.
     */
    fun rememberSaveAccountOf(saveItem: AutofillSaveItem?)

    /**
     * A [MultiwardenActiveAccount] for a single account. Used as the default in Bitwarden's
     * classes, so their own tests keep testing Bitwarden's behaviour.
     */
    @Suppress("TooManyFunctions")
    object SingleAccount : MultiwardenActiveAccount {
        override fun holdOwnerOf(holder: Any, vararg itemIds: String?) = Unit
        override fun hold(holder: Any, userId: String): Boolean = false
        override fun holdOwnAccount(holder: Any) = Unit
        override fun leaveOtherAccount() = Unit
        override fun release(holder: Any) = Unit
        override suspend fun <T> withOwnerOf(cipherId: String, block: suspend () -> T): T = block()
        override suspend fun <T> withOwnerOfSend(sendId: String, block: suspend () -> T): T =
            block()

        override fun prepareForCredentialOf(userId: String) = Unit
        override fun restoreHomeAccount() = Unit
        override fun returnToLockedHomeAccount() = Unit
        override fun newItemAccounts(isAutofillSave: Boolean): MultiwardenNewItemAccounts? = null
        override fun holdSaveAccountOf(holder: Any, saveItem: AutofillSaveItem?) = Unit
        override fun rememberSaveAccountOf(saveItem: AutofillSaveItem?) = Unit
    }
}

/**
 * Multiwarden: the accounts a new item can go into.
 *
 * @property accounts The unlocked accounts, in the account switcher's order.
 * @property selectedUserId The account the item goes into.
 */
@Parcelize
data class MultiwardenNewItemAccounts(
    val accounts: List<Account>,
    val selectedUserId: String,
) : Parcelable {
    /**
     * An account in the list.
     *
     * @property userId The account's user ID.
     * @property label How the list names the account; different for every account.
     */
    @Parcelize
    data class Account(
        val userId: String,
        val label: String,
    ) : Parcelable
}
