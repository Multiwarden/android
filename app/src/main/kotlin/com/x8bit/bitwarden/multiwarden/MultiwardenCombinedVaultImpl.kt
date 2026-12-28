package com.x8bit.bitwarden.multiwarden

import android.content.SharedPreferences
import androidx.core.content.edit
import com.bitwarden.collections.CollectionView
import com.bitwarden.core.data.manager.dispatcher.DispatcherManager
import com.bitwarden.core.data.repository.model.DataState
import com.bitwarden.core.data.repository.util.map
import com.bitwarden.data.repository.util.baseIconUrl
import com.bitwarden.data.repository.util.baseWebSendUrl
import com.bitwarden.network.model.SyncResponseJson
import com.bitwarden.policies.PolicyType
import com.bitwarden.send.SendView
import com.bitwarden.vault.CipherListView
import com.bitwarden.vault.CipherListViewType
import com.bitwarden.vault.CipherRepromptType
import com.bitwarden.vault.FolderView
import com.x8bit.bitwarden.data.auth.repository.AuthRepository
import com.x8bit.bitwarden.data.auth.repository.model.UserState
import com.x8bit.bitwarden.data.autofill.util.login
import com.x8bit.bitwarden.data.platform.manager.PolicyManager
import com.x8bit.bitwarden.data.platform.util.isActive
import com.x8bit.bitwarden.data.vault.datasource.disk.VaultDiskSource
import com.x8bit.bitwarden.data.vault.datasource.sdk.VaultSdkSource
import com.x8bit.bitwarden.data.vault.manager.TotpCodeManager
import com.x8bit.bitwarden.data.vault.manager.model.GetCipherResult
import com.x8bit.bitwarden.data.vault.manager.model.VerificationCodeItem
import com.x8bit.bitwarden.data.vault.repository.VaultRepository
import com.x8bit.bitwarden.data.vault.repository.model.SendData
import com.x8bit.bitwarden.data.vault.repository.model.VaultData
import com.x8bit.bitwarden.data.vault.repository.util.toEncryptedSdkCipher
import com.x8bit.bitwarden.data.vault.repository.util.toEncryptedSdkCollectionList
import com.x8bit.bitwarden.data.vault.repository.util.toEncryptedSdkFolderList
import com.x8bit.bitwarden.data.vault.repository.util.toEncryptedSdkSendList
import com.x8bit.bitwarden.ui.vault.feature.vault.util.applyRestrictItemTypesPolicy
import com.x8bit.bitwarden.ui.vault.feature.vault.util.toFilteredList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import java.time.Instant

/**
 * Where the combined vault setting is stored.
 */
private const val COMBINED_MODE_KEY: String = "multiwarden:combinedMode"

/**
 * Separates a folder's or item's own text from its account label.
 */
private const val LABEL_SEPARATOR: String = " · "

/**
 * How long the combined vault data keeps being computed after its last subscriber leaves.
 */
private const val STOP_TIMEOUT_MS: Long = 5_000L

/**
 * Multiwarden: the default [MultiwardenCombinedVault]. Other accounts' items and folders are read
 * from their encrypted vault on disk and decrypted with that account's own SDK client, the same
 * way [MultiAccountVaultImpl] does for autofill, so they update whenever that account syncs.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Suppress("LongParameterList", "TooManyFunctions")
class MultiwardenCombinedVaultImpl(
    private val authRepository: AuthRepository,
    private val vaultRepository: VaultRepository,
    private val vaultDiskSource: VaultDiskSource,
    private val vaultSdkSource: VaultSdkSource,
    private val sharedPreferences: SharedPreferences,
    dispatcherManager: DispatcherManager,
    private val session: MultiwardenAccountSession,
    private val settings: MultiwardenSettings,
    lastUsed: MultiwardenLastUsed,
    private val totpCodeManager: TotpCodeManager,
    private val policyManager: PolicyManager,
) : MultiwardenCombinedVault {
    private val scope = CoroutineScope(dispatcherManager.unconfined)

    private val mutableCombinedModeOnFlow =
        MutableStateFlow(sharedPreferences.getBoolean(COMBINED_MODE_KEY, false))
            .also { session.isCombinedModeOn = it.value }

    /** The active account and the other unlocked accounts. */
    private val accountsFlow: StateFlow<Accounts> = authRepository
        .userStateFlow
        .map { it.toAccounts() }
        .distinctUntilChanged()
        .stateIn(
            scope = scope,
            started = SharingStarted.Eagerly,
            initialValue = authRepository.userStateFlow.value.toAccounts(),
        )

    /** Which other account each item, folder, collection and Send belongs to, by its ID. */
    @Volatile
    private var otherOwners: Map<String, MultiwardenAccount> = emptyMap()

    /** Which account each item in the combined vault belongs to, the active one included. */
    @Volatile
    private var cipherOwners: Map<String, MultiwardenAccount> = emptyMap()

    /** The user ID of the account each Send belongs to, by its access ID. */
    @Volatile
    private var sendOwners: Map<String, String> = emptyMap()

    /** The last combined data, to keep showing while another account's item is opened. */
    private var lastCombinedData: DataState<VaultData>? = null

    override val isCombinedModeOnFlow: StateFlow<Boolean> = mutableCombinedModeOnFlow.asStateFlow()

    override val isCombinedModeAvailableFlow: StateFlow<Boolean> = accountsFlow
        .map { it.others.isNotEmpty() }
        .stateIn(
            scope = scope,
            started = SharingStarted.Eagerly,
            initialValue = accountsFlow.value.others.isNotEmpty(),
        )

    /** The other unlocked accounts' vaults while the combined vault is on, otherwise none. */
    private val otherVaultsFlow: Flow<List<OtherVault>> =
        combine(mutableCombinedModeOnFlow, accountsFlow) { isOn, accounts ->
            if (isOn) accounts.others else emptyList()
        }
            .distinctUntilChanged()
            .flatMapLatest { others ->
                if (others.isEmpty()) {
                    flowOf(emptyList())
                } else {
                    combine(others.map { otherVaultFlow(account = it) }) { it.toList() }
                }
            }

    override val listOptionsFlow: StateFlow<MultiwardenListOptions> = settings.listOptionsFlow

    private val itemSorterFlow: Flow<ItemSorter> =
        combine(settings.listOptionsFlow, lastUsed.usedAtFlow) { listOptions, usedAt ->
            ItemSorter(
                itemSort = listOptions.itemSort,
                // Using an item only changes the list in this order.
                usedAt = usedAt
                    .takeIf { listOptions.itemSort == MultiwardenItemSort.LAST_USED }
                    .orEmpty(),
            )
        }
            .distinctUntilChanged()

    override val vaultDataStateFlow: StateFlow<DataState<VaultData>> =
        combine(
            vaultRepository.vaultDataStateFlow,
            otherVaultsFlow.onStart { emit(emptyList()) },
            accountsFlow,
        ) { dataState, otherVaults, accounts ->
            combineVaults(dataState = dataState, otherVaults = otherVaults, accounts = accounts)
        }
            .combine(itemSorterFlow) { dataState, itemSorter ->
                dataState.map { it.withSortedItems(itemSorter = itemSorter) }
            }
            .stateIn(
                scope = scope,
                started = SharingStarted.WhileSubscribed(stopTimeoutMillis = STOP_TIMEOUT_MS),
                initialValue = vaultRepository.vaultDataStateFlow.value,
            )

    override val sendDataFlow: Flow<DataState<SendData>> = mutableCombinedModeOnFlow
        .flatMapLatest { isOn ->
            if (isOn) {
                vaultDataStateFlow.map { dataState ->
                    dataState.map { SendData(sendViewList = it.sendViewList) }
                }
            } else {
                vaultRepository.sendDataStateFlow
            }
        }
        .distinctUntilChanged()

    override fun setCombinedModeOn(isOn: Boolean) {
        sharedPreferences.edit { putBoolean(COMBINED_MODE_KEY, isOn) }
        mutableCombinedModeOnFlow.value = isOn
        session.isCombinedModeOn = isOn
    }

    override fun setItemSort(itemSort: MultiwardenItemSort) {
        settings.setListOptions(
            listOptions = settings.listOptionsFlow.value.copy(itemSort = itemSort),
        )
    }

    override fun otherOwnerOf(itemId: String): MultiwardenAccount? {
        val owner = otherOwners[itemId] ?: return null
        return owner.takeIf { it.userId != accountsFlow.value.active?.userId }
    }

    override fun isOwnerPremium(itemId: String, isActivePremium: Boolean): Boolean =
        if (mutableCombinedModeOnFlow.value) {
            ownerOfCipher(cipherId = itemId)?.isPremium ?: isActivePremium
        } else {
            isActivePremium
        }

    override fun isAnyAccountPremium(): Boolean =
        mutableCombinedModeOnFlow.value &&
            accountsFlow.value.let { accounts ->
                (accounts.others + listOfNotNull(accounts.active)).any { it.isPremium }
            }

    override fun hasMasterPassword(isActive: Boolean): Boolean =
        if (cipherOwners.isEmpty()) {
            isActive
        } else {
            accountsFlow.value.let { accounts ->
                (accounts.others + listOfNotNull(accounts.active)).any { it.hasMasterPassword }
            }
        }

    override fun restrictionsLeft(organizationIds: List<String>): List<String> =
        if (cipherOwners.isEmpty()) organizationIds else emptyList()

    override fun findFolder(name: String): MultiwardenFolder? {
        if (lastCombinedData == null) return null
        val folderId = vaultDataStateFlow
            .value
            .data
            ?.folderViewList
            ?.firstOrNull { it.name == name }
            ?.id
            ?: return null
        val account = otherOwnerOf(itemId = folderId) ?: accountsFlow.value.active ?: return null
        return MultiwardenFolder(
            account = account,
            name = name.removePrefix("${account.label}$LABEL_SEPARATOR"),
        )
    }

    override fun getAuthCodesFlow(): Flow<DataState<List<VerificationCodeItem>>> =
        mutableCombinedModeOnFlow.flatMapLatest { isOn ->
            if (isOn) {
                vaultDataStateFlow.flatMapLatest { combinedAuthCodesFlow(dataState = it) }
            } else {
                vaultRepository.getAuthCodesFlow()
            }
        }

    override suspend fun getValidTotpCipherIds(
        isActivePremium: Boolean,
        time: Instant,
    ): Set<String> {
        if (!mutableCombinedModeOnFlow.value) {
            return vaultRepository.getValidTotpCipherIds(isPremium = isActivePremium, time = time)
        }
        return vaultDataStateFlow
            .value
            .data
            .ciphersWithTotpAccess()
            .filter { (owner, cipher) ->
                vaultSdkSource
                    .generateTotpForCipherListView(
                        userId = owner.userId,
                        cipherListView = cipher,
                        time = time,
                    )
                    .isSuccess
            }
            .mapNotNull { (_, cipher) -> cipher.id }
            .toSet()
    }

    private fun combinedAuthCodesFlow(
        dataState: DataState<VaultData>,
    ): Flow<DataState<List<VerificationCodeItem>>> {
        val isIncomplete = accountsFlow.value.others.isNotEmpty() && cipherOwners.isEmpty()
        if (dataState is DataState.Loading || isIncomplete) return flowOf(DataState.Loading)
        val isLabelled = accountsFlow.value.others.isNotEmpty()
        val codeFlows = dataState
            .data
            .ciphersWithTotpAccess()
            .groupBy(keySelector = { it.first }, valueTransform = { it.second })
            .mapValues { (_, ciphers) ->
                ciphers.toFilteredList(vaultFilterType = vaultRepository.vaultFilterType)
            }
            .filterValues { it.isNotEmpty() }
            .map { (owner, ciphers) ->
                totpCodeManager
                    .getTotpCodesForCipherListViewsStateFlow(
                        userId = owner.userId,
                        cipherListViews = ciphers,
                    )
                    .map { codes ->
                        codes.map { items ->
                            items.map { it.withAccountLabel(owner.label.takeIf { isLabelled }) }
                        }
                    }
            }
        if (codeFlows.isEmpty()) {
            return flowOf(dataState.map { emptyList<VerificationCodeItem>() })
        }
        return combine(codeFlows) { codes ->
            if (codes.any { it is DataState.Loading }) {
                DataState.Loading
            } else {
                dataState.map { codes.flatMap { it.data.orEmpty() } }
            }
        }
    }

    /** The items with a verification code that their own account may see, with that account. */
    private fun VaultData?.ciphersWithTotpAccess(): List<Pair<MultiwardenAccount, CipherListView>> =
        this
            ?.decryptCipherListResult
            ?.successes
            .orEmpty()
            .filter {
                it.type is CipherListViewType.Login &&
                    !it.login?.totp.isNullOrBlank() &&
                    it.isActive
            }
            .mapNotNull { cipher ->
                ownerOfCipher(cipherId = cipher.id)
                    ?.takeIf { it.isPremium || cipher.organizationUseTotp }
                    // The screen leaves out codes that are not marked as allowed.
                    ?.let { it to cipher.withTotpAccessOf(owner = it) }
            }

    /** The account the item belongs to: the active one while no other account is combined. */
    private fun ownerOfCipher(cipherId: String?): MultiwardenAccount? =
        cipherId?.let { cipherOwners[it] } ?: accountsFlow.value.active

    override fun sendUrlOnOwnServer(sendUrl: String): String {
        val (accessId, userId) = sendOwners
            .entries
            .firstOrNull { (accessId, _) -> "$accessId/" in sendUrl }
            ?: return sendUrl
        val environment = authRepository
            .userStateFlow
            .value
            ?.accounts
            ?.firstOrNull { it.userId == userId }
            ?.environment
            ?: return sendUrl
        return environment.baseWebSendUrl + sendUrl.substring(sendUrl.indexOf("$accessId/"))
    }

    override suspend fun getOtherAccountCipher(cipherId: String): GetCipherResult? {
        val owner = otherOwnerOf(itemId = cipherId) ?: return null
        val cipher = vaultDiskSource.getCipher(userId = owner.userId, cipherId = cipherId)
            ?: return GetCipherResult.CipherNotFound
        return vaultSdkSource
            .decryptCipher(userId = owner.userId, cipher = cipher.toEncryptedSdkCipher())
            .fold(
                onSuccess = { GetCipherResult.Success(cipherView = it) },
                onFailure = { GetCipherResult.Failure(error = it) },
            )
    }

    private fun combineVaults(
        dataState: DataState<VaultData>,
        otherVaults: List<OtherVault>,
        accounts: Accounts,
    ): DataState<VaultData> {
        if (otherVaults.isEmpty()) {
            otherOwners = emptyMap()
            cipherOwners = emptyMap()
            sendOwners = emptyMap()
            lastCombinedData = null
            MultiwardenIconServers.set(urls = emptyMap())
            MultiwardenArchive.isOwnerPremium = emptyMap()
            return dataState
        }
        val isReloading = dataState is DataState.Loading ||
            otherVaults.map { it.account.userId } != accounts.others.map { it.userId }
        if (isReloading && accounts.isHomeUnlocked()) {
            // Another account's item is being opened or closed. The combined vault stays the same,
            // so don't show it as loading.
            lastCombinedData?.let { return it }
        }
        otherOwners = otherVaults.ownersOfOthersThan(activeData = dataState.data)
        cipherOwners = buildMap {
            otherVaults.forEach { putCipherOwner(ciphers = it.ciphers, owner = it.account) }
            accounts.active?.let {
                putCipherOwner(
                    ciphers = dataState.data?.decryptCipherListResult?.successes.orEmpty(),
                    owner = it,
                )
            }
        }
        setIconServers()
        MultiwardenArchive.isOwnerPremium = cipherOwners.mapValues { it.value.isPremium }
        sendOwners = buildMap {
            otherVaults.forEach { putSendOwner(sends = it.sends, userId = it.account.userId) }
            accounts.active?.let {
                putSendOwner(
                    sends = dataState.data?.sendViewList.orEmpty(),
                    userId = it.userId,
                )
            }
        }
        return dataState
            .map { vaultData ->
                vaultData
                    .withoutRestrictedItems(userId = accounts.active?.userId)
                    .withOtherVaults(
                        active = accounts.active,
                        others = otherVaults.map { vault ->
                            vault.copy(
                                ciphers = vault.ciphers.withoutRestrictedItems(
                                    userId = vault.account.userId,
                                ),
                            )
                        },
                    )
            }
            .also { lastCombinedData = it }
    }

    /** Each item's icon comes from its own account's server. */
    private fun setIconServers() {
        val urls = authRepository
            .userStateFlow
            .value
            ?.accounts
            .orEmpty()
            .associate { it.userId to it.environment.baseIconUrl }
        MultiwardenIconServers.set(
            urls = cipherOwners
                .mapNotNull { (itemId, owner) -> urls[owner.userId]?.let { itemId to it } }
                .toMap(),
        )
    }

    private fun VaultData.withoutRestrictedItems(userId: String?): VaultData = copy(
        decryptCipherListResult = decryptCipherListResult.copy(
            successes = decryptCipherListResult.successes.withoutRestrictedItems(userId = userId),
        ),
    )

    /** Leaves out the cards that the policies of the account with the given [userId] forbid. */
    private fun List<CipherListView>.withoutRestrictedItems(
        userId: String?,
    ): List<CipherListView> {
        userId ?: return this
        return applyRestrictItemTypesPolicy(
            restrictItemTypesPolicyOrgIds = policyManager
                .getUserPolicies(userId = userId, type = PolicyType.RESTRICTED_ITEM_TYPES)
                .map { it.organizationId },
        )
    }

    /** Whether another account's item is open and the user's own account is still unlocked. */
    private fun Accounts.isHomeUnlocked(): Boolean {
        val homeUserId = session.homeUserId ?: return false
        return active?.userId == homeUserId || others.any { it.userId == homeUserId }
    }

    private fun otherVaultFlow(account: MultiwardenAccount): Flow<OtherVault> =
        combine(
            vaultDiskSource.getCiphersFlow(userId = account.userId),
            vaultDiskSource.getFoldersFlow(userId = account.userId),
            vaultDiskSource.getCollectionsFlow(userId = account.userId),
            vaultDiskSource.getSendsFlow(userId = account.userId),
        ) { ciphers, folders, collections, sends ->
            EncryptedVault(
                ciphers = ciphers,
                folders = folders,
                collections = collections,
                sends = sends,
            )
        }
            .mapLatest { (ciphers, folders, collections, sends) ->
                OtherVault(
                    account = account,
                    ciphers = vaultSdkSource
                        .decryptCipherListWithFailures(
                            userId = account.userId,
                            cipherList = ciphers.map { it.toEncryptedSdkCipher() },
                        )
                        .getOrNull()
                        ?.successes
                        .orEmpty(),
                    folders = vaultSdkSource
                        .decryptFolderList(
                            userId = account.userId,
                            folderList = folders.toEncryptedSdkFolderList(),
                        )
                        .getOrNull()
                        .orEmpty(),
                    collections = vaultSdkSource
                        .decryptCollectionList(
                            userId = account.userId,
                            collectionList = collections.toEncryptedSdkCollectionList(),
                        )
                        .getOrNull()
                        .orEmpty(),
                    sends = vaultSdkSource
                        .decryptSendList(
                            userId = account.userId,
                            sendList = sends.toEncryptedSdkSendList(),
                        )
                        .getOrNull()
                        .orEmpty(),
                )
            }
}

private data class ItemSorter(
    val itemSort: MultiwardenItemSort,
    val usedAt: Map<String, Long>,
)

private fun VaultData.withSortedItems(itemSorter: ItemSorter): VaultData = copy(
    decryptCipherListResult = decryptCipherListResult.copy(
        successes = decryptCipherListResult
            .successes
            .sortedInOrder(itemSort = itemSorter.itemSort, usedAt = itemSorter.usedAt),
    ),
)

/**
 * Adds the [others]' items, folders, collections and Sends to this vault data, labelling
 * everything but the collections with its account. An item or collection that several accounts can
 * see (through an organization) is kept once, as the active account's if it is one of them.
 */
internal fun VaultData.withOtherVaults(
    active: MultiwardenAccount?,
    others: List<OtherVault>,
): VaultData {
    val activeLabel = active?.label
    val activeIds = decryptCipherListResult.successes.mapNotNull { it.id }.toSet()
    val otherCiphers = others.flatMap { vault ->
        vault.ciphers
            .filter { it.id == null || it.id !in activeIds }
            .map {
                it
                    .withTotpAccessOf(owner = vault.account)
                    .withRepromptOf(owner = vault.account)
                    .withAccountLabel(label = vault.account.label)
            }
    }
    return copy(
        decryptCipherListResult = decryptCipherListResult.copy(
            successes = decryptCipherListResult.successes.map {
                it
                    .withTotpAccessOf(owner = active)
                    .withRepromptOf(owner = active)
                    .withAccountLabel(label = activeLabel)
            } + otherCiphers,
        ),
        folderViewList = folderViewList.map { it.withAccountLabel(label = activeLabel) } +
            others.flatMap { vault ->
                vault.folders.map { it.withAccountLabel(label = vault.account.label) }
            },
        collectionViewList = (collectionViewList + others.flatMap { it.collections })
            .distinctBy { it.id ?: it },
        sendViewList = sendViewList.map { it.withAccountLabel(label = activeLabel) } +
            others.flatMap { vault ->
                vault.sends.map { it.withAccountLabel(label = vault.account.label) }
            },
    )
}

/**
 * Which of these vaults each item, folder, collection and Send belongs to, by its ID, except those
 * that are also in the [activeData].
 */
private fun List<OtherVault>.ownersOfOthersThan(
    activeData: VaultData?,
): Map<String, MultiwardenAccount> {
    val activeIds = activeData
        ?.let { data ->
            data.decryptCipherListResult.successes.mapNotNull { it.id } +
                data.collectionViewList.mapNotNull { it.id }
        }
        .orEmpty()
        .toSet()
    return flatMap { vault ->
        val ids = vault.ciphers.mapNotNull { it.id } +
            vault.folders.mapNotNull { it.id } +
            vault.collections.mapNotNull { it.id } +
            vault.sends.mapNotNull { it.id }
        ids.filter { it !in activeIds }.map { it to vault.account }
    }
        .toMap()
}

/**
 * How the combined vault names an account: its own name or else the part of its email address
 * before the "@", as in Multiwarden's browser extension and desktop app.
 */
internal val MultiwardenAccount.label: String
    get() = name ?: email.substringBefore("@")

/**
 * An account without a master password can't be asked for one, so its items open without, as they
 * do in Bitwarden.
 */
private fun CipherListView.withRepromptOf(owner: MultiwardenAccount?): CipherListView =
    if (owner?.hasMasterPassword == false) {
        copy(reprompt = CipherRepromptType.NONE)
    } else {
        this
    }

private fun CipherListView.withAccountLabel(label: String?): CipherListView {
    if (label.isNullOrBlank()) return this
    return copy(
        subtitle = listOf(subtitle, label)
            .filter { it.isNotBlank() }
            .joinToString(separator = LABEL_SEPARATOR),
    )
}

private fun FolderView.withAccountLabel(label: String?): FolderView {
    if (label.isNullOrBlank() || id == null) return this
    return copy(name = "$label$LABEL_SEPARATOR$name")
}

private fun SendView.withAccountLabel(label: String?): SendView {
    if (label.isNullOrBlank()) return this
    return copy(name = "$name$LABEL_SEPARATOR$label")
}

private fun MutableMap<String, MultiwardenAccount>.putCipherOwner(
    ciphers: List<CipherListView>,
    owner: MultiwardenAccount,
) {
    ciphers.forEach { cipher -> cipher.id?.let { put(it, owner) } }
}

private fun MutableMap<String, String>.putSendOwner(sends: List<SendView>, userId: String) {
    sends.forEach { send -> send.accessId?.let { put(it, userId) } }
}

/**
 * An account's vault as it is stored on disk.
 */
private data class EncryptedVault(
    val ciphers: List<SyncResponseJson.Cipher>,
    val folders: List<SyncResponseJson.Folder>,
    val collections: List<SyncResponseJson.Collection>,
    val sends: List<SyncResponseJson.Send>,
)

/**
 * The vault of an unlocked account other than the active one.
 */
internal data class OtherVault(
    val account: MultiwardenAccount,
    val ciphers: List<CipherListView>,
    val folders: List<FolderView>,
    val collections: List<CollectionView>,
    val sends: List<SendView>,
)

/**
 * The active account and the other unlocked accounts.
 */
private data class Accounts(
    val active: MultiwardenAccount?,
    val others: List<MultiwardenAccount>,
)

private fun UserState?.toAccounts(): Accounts {
    if (this == null) return Accounts(active = null, others = emptyList())
    val accountsByMultiwarden = accounts.map {
        it to MultiwardenAccount(
            userId = it.userId,
            email = it.email,
            isPremium = it.isPremium,
            name = it.multiwardenName,
            hasMasterPassword = it.hasMasterPassword,
        )
    }
    return Accounts(
        active = accountsByMultiwarden.firstOrNull { it.first.userId == activeUserId }?.second,
        others = accountsByMultiwarden
            .filter { (account, _) ->
                account.userId != activeUserId && account.isLoggedIn && account.isVaultUnlocked
            }
            .map { it.second },
    )
}
