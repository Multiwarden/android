package com.x8bit.bitwarden.multiwarden

import com.bitwarden.core.data.repository.model.DataState
import com.x8bit.bitwarden.data.vault.manager.model.GetCipherResult
import com.x8bit.bitwarden.data.vault.manager.model.VerificationCodeItem
import com.x8bit.bitwarden.data.vault.repository.VaultRepository
import com.x8bit.bitwarden.data.vault.repository.model.SendData
import com.x8bit.bitwarden.data.vault.repository.model.VaultData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Instant

/**
 * Multiwarden: the combined vault. When it is on and more than one account is unlocked, the vault
 * screens show the items and folders of every unlocked account together. Each folder is named
 * "account · folder" and each item's subtitle ends with its account, so it is clear whose they
 * are.
 *
 * Bitwarden's screens keep reading the vault through [vaultDataStateFlow] instead of
 * [VaultRepository.vaultDataStateFlow]; outside the combined vault the two are the same.
 */
@Suppress("TooManyFunctions")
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
     * Whether the account that owns the item with the given [itemId] has Premium: what decides
     * about actions on that item. [isActivePremium] is the answer outside the combined vault.
     */
    fun isOwnerPremium(itemId: String, isActivePremium: Boolean): Boolean

    /**
     * Whether the combined vault is on and any of its accounts has Premium: what decides about
     * what the accounts share, such as opening the archive.
     */
    fun isAnyAccountPremium(): Boolean

    /**
     * Whether an item in the combined vault can ask for a master password: whether any of its
     * accounts has one. The items of an account without one are not marked as protected in
     * [vaultDataStateFlow]. [isActive] is the answer outside the combined vault.
     */
    fun hasMasterPassword(isActive: Boolean): Boolean

    /**
     * The organizations whose policy against cards still has to be applied to
     * [vaultDataStateFlow]: the active account's [organizationIds] outside the combined vault,
     * and none in it, where every account's own policies are applied already.
     */
    fun restrictionsLeft(organizationIds: List<String>): List<String>

    /**
     * The account and real name of the folder that is called [name] in the combined vault, or
     * `null` outside it.
     */
    fun findFolder(name: String): MultiwardenFolder?

    /**
     * The verification codes of the active account, or, in the combined vault, of every unlocked
     * account, without the items whose own account has no access to codes.
     */
    fun getAuthCodesFlow(): Flow<DataState<List<VerificationCodeItem>>>

    /**
     * The IDs of the items [getAuthCodesFlow] has a code for. [isActivePremium] is whether the
     * active account has Premium.
     */
    suspend fun getValidTotpCipherIds(isActivePremium: Boolean, time: Instant): Set<String>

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
                override fun isOwnerPremium(itemId: String, isActivePremium: Boolean): Boolean =
                    isActivePremium

                override fun isAnyAccountPremium(): Boolean = false
                override fun hasMasterPassword(isActive: Boolean): Boolean = isActive
                override fun restrictionsLeft(organizationIds: List<String>): List<String> =
                    organizationIds

                override fun findFolder(name: String): MultiwardenFolder? = null
                override fun getAuthCodesFlow(): Flow<DataState<List<VerificationCodeItem>>> =
                    vaultRepository.getAuthCodesFlow()

                override suspend fun getValidTotpCipherIds(
                    isActivePremium: Boolean,
                    time: Instant,
                ): Set<String> =
                    vaultRepository.getValidTotpCipherIds(isPremium = isActivePremium, time = time)

                override fun sendUrlOnOwnServer(sendUrl: String): String = sendUrl
                override suspend fun getOtherAccountCipher(cipherId: String): GetCipherResult? =
                    null
            }
    }
}

/**
 * Multiwarden: a folder in the combined vault.
 *
 * @property account The account it belongs to.
 * @property name Its name, without the account that the combined vault puts in front of it.
 */
data class MultiwardenFolder(
    val account: MultiwardenAccount,
    val name: String,
)
