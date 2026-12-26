package com.x8bit.bitwarden.multiwarden

import com.bitwarden.core.data.repository.model.DataState
import com.x8bit.bitwarden.data.vault.manager.model.GetCipherResult
import com.x8bit.bitwarden.data.vault.repository.VaultRepository
import com.x8bit.bitwarden.data.vault.repository.model.SendData
import com.x8bit.bitwarden.data.vault.repository.model.VaultData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Multiwarden: the combined vault. When it is on and more than one account is unlocked, the vault
 * screens show the items and folders of every unlocked account together. Each folder is named
 * "account · folder" and each item's subtitle ends with its account, so it is clear whose they
 * are.
 *
 * Bitwarden's screens keep reading the vault through [vaultDataStateFlow] instead of
 * [VaultRepository.vaultDataStateFlow]; outside the combined vault the two are the same.
 */
interface MultiwardenCombinedVault {
    /**
     * Whether the combined vault is switched on (it stays on until a single account is picked).
     */
    val isCombinedModeOnFlow: StateFlow<Boolean>

    /**
     * Whether the combined vault can be offered: more than one account is unlocked.
     */
    val isCombinedModeAvailableFlow: StateFlow<Boolean>

    /**
     * The active account's vault data, plus, in the combined vault, every other unlocked
     * account's items, folders, collections and Sends. Everything but the collections is labelled
     * with its account. The items are in the order of [listOptionsFlow].
     */
    val vaultDataStateFlow: StateFlow<DataState<VaultData>>

    /**
     * The active account's Sends, plus, in the combined vault, every other unlocked account's.
     */
    val sendDataFlow: Flow<DataState<SendData>>

    /**
     * The order of the items, and whether the vault screens show Multiwarden's shortcuts.
     */
    val listOptionsFlow: StateFlow<MultiwardenListOptions>

    /**
     * Changes the order of the items.
     */
    fun setItemSort(itemSort: MultiwardenItemSort)

    /**
     * Switches the combined vault on or off.
     */
    fun setCombinedModeOn(isOn: Boolean)

    /**
     * The account, other than the active one, that the item, folder, collection or Send with the
     * given [itemId] in [vaultDataStateFlow] belongs to, or `null` when it is the active
     * account's (or unknown).
     */
    fun otherOwnerOf(itemId: String): MultiwardenAccount?

    /**
     * The link to share for a Send in the combined vault: the given [sendUrl], which Bitwarden
     * makes for the active account's server, on the server of the account the Send belongs to.
     */
    fun sendUrlOnOwnServer(sendUrl: String): String

    /**
     * Decrypts the item with the given [cipherId] from the other account that owns it in
     * [vaultDataStateFlow] (see [otherOwnerOf]), or returns `null` when no other account does.
     * Used to autofill another account's item picked from the combined vault.
     */
    suspend fun getOtherAccountCipher(cipherId: String): GetCipherResult?

    /**
     * Ready-made [MultiwardenCombinedVault]s.
     */
    companion object {
        /**
         * A [MultiwardenCombinedVault] that is always off and passes [vaultRepository]'s data
         * through unchanged. Used as the default in Bitwarden's classes, so their own tests keep
         * testing Bitwarden's behaviour.
         */
        fun passThrough(vaultRepository: VaultRepository): MultiwardenCombinedVault =
            object : MultiwardenCombinedVault {
                override val isCombinedModeOnFlow: StateFlow<Boolean> =
                    MutableStateFlow(false).asStateFlow()
                override val isCombinedModeAvailableFlow: StateFlow<Boolean> =
                    MutableStateFlow(false).asStateFlow()
                override val vaultDataStateFlow: StateFlow<DataState<VaultData>>
                    get() = vaultRepository.vaultDataStateFlow

                override val sendDataFlow: Flow<DataState<SendData>>
                    get() = vaultRepository.sendDataStateFlow

                override val listOptionsFlow: StateFlow<MultiwardenListOptions> =
                    MutableStateFlow(MultiwardenListOptions()).asStateFlow()

                override fun setItemSort(itemSort: MultiwardenItemSort) = Unit
                override fun setCombinedModeOn(isOn: Boolean) = Unit
                override fun otherOwnerOf(itemId: String): MultiwardenAccount? = null
                override fun sendUrlOnOwnServer(sendUrl: String): String = sendUrl
                override suspend fun getOtherAccountCipher(cipherId: String): GetCipherResult? =
                    null
            }
    }
}
