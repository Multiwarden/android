package com.x8bit.bitwarden.multiwarden.ui.health

import androidx.lifecycle.viewModelScope
import com.bitwarden.core.data.util.toFormattedDateStyle
import com.bitwarden.ui.platform.base.BaseViewModel
import com.bitwarden.ui.platform.components.account.model.AccountSummary
import com.bitwarden.ui.platform.components.snackbar.model.BitwardenSnackbarData
import com.bitwarden.ui.platform.resource.BitwardenString
import com.bitwarden.ui.util.Text
import com.bitwarden.ui.util.asText
import com.x8bit.bitwarden.R
import com.x8bit.bitwarden.data.auth.repository.AuthRepository
import com.x8bit.bitwarden.multiwarden.DuplicateGroup
import com.x8bit.bitwarden.multiwarden.HealthReport
import com.x8bit.bitwarden.multiwarden.ManualReason
import com.x8bit.bitwarden.multiwarden.MergePlan
import com.x8bit.bitwarden.multiwarden.MultiwardenActiveAccount
import com.x8bit.bitwarden.multiwarden.MultiwardenHealthChecker
import com.x8bit.bitwarden.multiwarden.MultiwardenTidyVault
import com.x8bit.bitwarden.multiwarden.OwnedCipher
import com.x8bit.bitwarden.multiwarden.PasswordRisk
import com.x8bit.bitwarden.multiwarden.findDuplicateGroups
import com.x8bit.bitwarden.multiwarden.toManualReason
import com.x8bit.bitwarden.multiwarden.toMergePlanOrNull
import com.x8bit.bitwarden.ui.vault.feature.vault.util.toAccountSummaries
import com.x8bit.bitwarden.ui.vault.model.VaultItemCipherType
import com.x8bit.bitwarden.ui.vault.util.toVaultItemCipherType
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.format.FormatStyle
import java.time.temporal.TemporalAccessor
import javax.inject.Inject

/**
 * Multiwarden: view model for Settings → Health.
 */
@Suppress("TooManyFunctions")
@HiltViewModel
class MultiwardenHealthViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val tidyVault: MultiwardenTidyVault,
    private val healthChecker: MultiwardenHealthChecker,
    private val activeAccount: MultiwardenActiveAccount,
    private val clock: Clock,
) : BaseViewModel<MultiwardenHealthState, MultiwardenHealthEvent, MultiwardenHealthAction>(
    initialState = MultiwardenHealthState(),
) {
    /** The merge of each group on the screen that can be merged, by the group's key. */
    private var plans: Map<String, MergePlan> = emptyMap()
    private var ciphers: List<OwnedCipher> = emptyList()
    private var checkJob: Job? = null

    init {
        tidyVault
            .ciphersFlow
            .map { MultiwardenHealthAction.Internal.CiphersReceive(ciphers = it) }
            .onEach(::sendAction)
            .launchIn(viewModelScope)
    }

    override fun onCleared() {
        activeAccount.release(holder = this)
        super.onCleared()
    }

    override fun handleAction(action: MultiwardenHealthAction) {
        when (action) {
            MultiwardenHealthAction.BackClick -> handleBackClick()
            // Back from an item: return to the user's own account.
            MultiwardenHealthAction.Resume -> activeAccount.release(holder = this)
            is MultiwardenHealthAction.SectionClick -> {
                mutableStateFlow.update { it.copy(section = action.section) }
            }

            MultiwardenHealthAction.RetryClick -> checkPasswords()
            is MultiwardenHealthAction.ItemClick -> handleItemClick(action)
            is MultiwardenHealthAction.GroupClick -> handleGroupClick(action)
            is MultiwardenHealthAction.MergeClick -> showMergeConfirmation(listOf(action.key))
            MultiwardenHealthAction.MergeAllClick -> showMergeConfirmation(plans.keys.toList())
            MultiwardenHealthAction.MergeConfirm -> handleMergeConfirm()
            MultiwardenHealthAction.DialogDismiss -> {
                mutableStateFlow.update { it.copy(dialog = null) }
            }

            is MultiwardenHealthAction.Internal -> handleInternalAction(action)
        }
    }

    private fun handleInternalAction(action: MultiwardenHealthAction.Internal) {
        when (action) {
            is MultiwardenHealthAction.Internal.CiphersReceive -> handleCiphersReceive(action)
            is MultiwardenHealthAction.Internal.ReportReceive -> handleReportReceive(action)
            is MultiwardenHealthAction.Internal.MergeResultReceive -> {
                handleMergeResultReceive(action)
            }
        }
    }

    private fun handleBackClick() {
        if (state.section == null) {
            sendEvent(MultiwardenHealthEvent.NavigateBack)
        } else {
            mutableStateFlow.update { it.copy(section = null) }
        }
    }

    private fun handleItemClick(action: MultiwardenHealthAction.ItemClick) {
        // The item's screen works in the account that is held here.
        activeAccount.hold(holder = this, userId = action.item.userId)
        sendEvent(
            MultiwardenHealthEvent.NavigateToItem(
                itemId = action.item.id,
                cipherType = action.item.cipherType,
            ),
        )
    }

    private fun handleGroupClick(action: MultiwardenHealthAction.GroupClick) {
        mutableStateFlow.update {
            it.copy(
                openKeys = if (action.key in it.openKeys) {
                    it.openKeys - action.key
                } else {
                    it.openKeys + action.key
                },
            )
        }
    }

    private fun showMergeConfirmation(keys: List<String>) {
        val mergedPlans = keys.mapNotNull { plans[it] }
        if (mergedPlans.isEmpty()) return
        val count = mergedPlans.sumOf { it.remove.size }
        mutableStateFlow.update {
            it.copy(
                dialog = MultiwardenHealthState.Dialog.ConfirmMerge(
                    keys = keys,
                    message = mergedPlans
                        .singleOrNull()
                        ?.let { plan ->
                            R.string.multiwarden_merge_confirm
                                .asText(plan.keep.cipher.name, count.toString())
                        }
                        ?: R.string.multiwarden_merge_all_confirm.asText(count.toString()),
                ),
            )
        }
    }

    private fun handleMergeConfirm() {
        val dialog = state.dialog as? MultiwardenHealthState.Dialog.ConfirmMerge ?: return
        val mergedPlans = dialog.keys.mapNotNull { plans[it] }
        mutableStateFlow.update { it.copy(dialog = MultiwardenHealthState.Dialog.Merging) }
        viewModelScope.launch {
            val removedCount = tidyVault.merge(plans = mergedPlans)
            sendAction(
                MultiwardenHealthAction.Internal.MergeResultReceive(
                    removedCount = removedCount,
                    isComplete = removedCount == mergedPlans.sumOf { it.remove.size },
                ),
            )
        }
    }

    private fun handleMergeResultReceive(
        action: MultiwardenHealthAction.Internal.MergeResultReceive,
    ) {
        mutableStateFlow.update { it.copy(dialog = null) }
        sendEvent(
            MultiwardenHealthEvent.ShowSnackbar(
                data = BitwardenSnackbarData(
                    message = if (action.isComplete) {
                        R.string.multiwarden_merged.asText(action.removedCount.toString())
                    } else {
                        BitwardenString.generic_error_message.asText()
                    },
                ),
            ),
        )
    }

    private fun handleCiphersReceive(action: MultiwardenHealthAction.Internal.CiphersReceive) {
        ciphers = action.ciphers
        val groups = ciphers.findDuplicateGroups()
        plans = buildMap {
            groups.forEach { group -> group.toMergePlanOrNull()?.let { put(group.key, it) } }
        }
        val (ready, manual) = groups
            .map { it.toState(plan = plans[it.key]) }
            .partition { it.reasonRes == null }
        mutableStateFlow.update {
            it.copy(
                isLoading = false,
                accounts = authRepository
                    .userStateFlow
                    .value
                    ?.toAccountSummaries()
                    .orEmpty()
                    .filter { account -> account.isVaultUnlocked },
                ready = ready,
                manual = manual,
            )
        }
        checkPasswords()
    }

    private fun checkPasswords() {
        checkJob?.cancel()
        // The last report stays on the screen while a change is checked.
        if (state.passwords !is MultiwardenHealthState.Passwords.Ready) {
            mutableStateFlow.update {
                it.copy(passwords = MultiwardenHealthState.Passwords.Checking)
            }
        }
        checkJob = viewModelScope.launch {
            val report = healthChecker.check(ciphers = ciphers)
            sendAction(MultiwardenHealthAction.Internal.ReportReceive(report = report))
        }
    }

    private fun handleReportReceive(action: MultiwardenHealthAction.Internal.ReportReceive) {
        mutableStateFlow.update { state ->
            state.copy(
                passwords = action
                    .report
                    ?.let { report ->
                        MultiwardenHealthState.Passwords.Ready(
                            totalCount = report.totalCount,
                            atRiskCount = report.atRiskCount,
                            atRisk = report.atRisk.mapValues { (_, logins) ->
                                logins.mapNotNull { login ->
                                    login.toStateOrNull(
                                        details = login.cipher.login?.username.orEmpty().asText(),
                                    )
                                }
                            },
                        )
                    }
                    ?: MultiwardenHealthState.Passwords.Failed,
            )
        }
    }

    private val DuplicateGroup.key: String get() = "$site|${username.lowercase()}"

    private fun DuplicateGroup.toState(plan: MergePlan?): MultiwardenHealthState.Group {
        val reason = if (plan == null) toManualReason() else null
        return MultiwardenHealthState.Group(
            key = key,
            site = site,
            username = username,
            reasonRes = reason?.labelRes,
            userIds = plan?.let { listOf(it.keep.userId) }
                ?: items.map { it.userId }.distinct(),
            items = items.mapNotNull { item ->
                item.toStateOrNull(
                    details = if (reason == ManualReason.PASSWORD) {
                        R.string.multiwarden_password_changed.asText(
                            (item.cipher.login?.passwordRevisionDate ?: item.cipher.creationDate)
                                .toLabel(),
                        )
                    } else {
                        R.string.multiwarden_changed.asText(item.cipher.revisionDate.toLabel())
                    },
                    outcome = when {
                        plan == null -> null
                        item == plan.keep -> MultiwardenHealthState.Outcome.KEEP
                        item in plan.remove -> MultiwardenHealthState.Outcome.TRASH
                        else -> null
                    },
                )
            },
        )
    }

    private fun TemporalAccessor.toLabel(): String =
        toFormattedDateStyle(dateStyle = FormatStyle.MEDIUM, clock = clock)

    private fun OwnedCipher.toStateOrNull(
        details: Text,
        outcome: MultiwardenHealthState.Outcome? = null,
    ): MultiwardenHealthState.Item? = MultiwardenHealthState.Item(
        id = cipher.id ?: return null,
        userId = userId,
        name = cipher.name,
        cipherType = cipher.type.toVaultItemCipherType(),
        details = details,
        outcome = outcome,
    )
}

private val ManualReason.labelRes: Int
    get() = when (this) {
        ManualReason.PASSWORD -> R.string.multiwarden_reason_password
        ManualReason.ACCOUNTS -> R.string.multiwarden_reason_accounts
        ManualReason.ORGANIZATION -> R.string.multiwarden_reason_organization
        ManualReason.DETAILS -> R.string.multiwarden_reason_details
    }

/**
 * Multiwarden: state of Settings → Health.
 *
 * @property section The list that is open, or `null` for the overview.
 * @property accounts The unlocked accounts. Items are labelled only when there are several.
 * @property ready Duplicates that can be merged, each in the one account it is merged in.
 * @property manual Duplicates that are left to the user.
 * @property openKeys The groups whose copies are shown.
 */
data class MultiwardenHealthState(
    val isLoading: Boolean = true,
    val section: Section? = null,
    val accounts: List<AccountSummary> = emptyList(),
    val passwords: Passwords = Passwords.Checking,
    val ready: List<Group> = emptyList(),
    val manual: List<Group> = emptyList(),
    val openKeys: Set<String> = emptySet(),
    val dialog: Dialog? = null,
) {
    /**
     * How many logins exist more than once.
     */
    val duplicateCount: Int get() = ready.size + manual.size

    /**
     * The accounts with the given [userIds], or none when only one account is unlocked.
     */
    fun badges(userIds: List<String>): List<AccountSummary> =
        if (accounts.size > 1) accounts.filter { it.userId in userIds } else emptyList()

    /**
     * The lists that the overview opens.
     */
    sealed class Section {
        /**
         * The logins with a password at [risk].
         */
        data class Risk(val risk: PasswordRisk) : Section()

        /**
         * Duplicate logins.
         */
        data object Duplicates : Section()
    }

    /**
     * The password check.
     */
    sealed class Passwords {
        /**
         * The passwords are being checked for the first time.
         */
        data object Checking : Passwords()

        /**
         * The passwords could not be checked.
         */
        data object Failed : Passwords()

        /**
         * The passwords were checked.
         */
        data class Ready(
            val totalCount: Int,
            val atRiskCount: Int,
            val atRisk: Map<PasswordRisk, List<Item>>,
        ) : Passwords()
    }

    /**
     * Logins for the same website and username, most recently changed first.
     *
     * @property reasonRes Why the group can't be merged, or `null` when it can.
     * @property userIds The accounts that the group is listed under.
     */
    data class Group(
        val key: String,
        val site: String,
        val username: String,
        val reasonRes: Int?,
        val userIds: List<String>,
        val items: List<Item>,
    )

    /**
     * What a merge does with an item.
     */
    enum class Outcome {
        KEEP,
        TRASH,
    }

    /**
     * An item in a list.
     */
    data class Item(
        val id: String,
        val userId: String,
        val name: String,
        val cipherType: VaultItemCipherType,
        val details: Text,
        val outcome: Outcome?,
    )

    /**
     * The dialog over the screen.
     */
    sealed class Dialog {
        /**
         * Asks whether to merge the groups with the given [keys].
         */
        data class ConfirmMerge(val keys: List<String>, val message: Text) : Dialog()

        /**
         * The merge is running.
         */
        data object Merging : Dialog()
    }
}

/**
 * Multiwarden: events of Settings → Health.
 */
sealed class MultiwardenHealthEvent {
    /**
     * Go back to the settings.
     */
    data object NavigateBack : MultiwardenHealthEvent()

    /**
     * Open an item.
     */
    data class NavigateToItem(
        val itemId: String,
        val cipherType: VaultItemCipherType,
    ) : MultiwardenHealthEvent()

    /**
     * Show how the merge went.
     */
    data class ShowSnackbar(val data: BitwardenSnackbarData) : MultiwardenHealthEvent()
}

/**
 * Multiwarden: actions of Settings → Health.
 */
sealed class MultiwardenHealthAction {
    /**
     * The back button was clicked.
     */
    data object BackClick : MultiwardenHealthAction()

    /**
     * The screen is in front (again).
     */
    data object Resume : MultiwardenHealthAction()

    /**
     * A row of the overview was clicked.
     */
    data class SectionClick(
        val section: MultiwardenHealthState.Section,
    ) : MultiwardenHealthAction()

    /**
     * "Try again" was clicked.
     */
    data object RetryClick : MultiwardenHealthAction()

    /**
     * An item was clicked.
     */
    data class ItemClick(val item: MultiwardenHealthState.Item) : MultiwardenHealthAction()

    /**
     * The group with the given [key] was clicked, which shows or hides its copies.
     */
    data class GroupClick(val key: String) : MultiwardenHealthAction()

    /**
     * "Merge" was clicked for the group with the given [key].
     */
    data class MergeClick(val key: String) : MultiwardenHealthAction()

    /**
     * "Merge all" was clicked.
     */
    data object MergeAllClick : MultiwardenHealthAction()

    /**
     * The merge was confirmed.
     */
    data object MergeConfirm : MultiwardenHealthAction()

    /**
     * The dialog was dismissed.
     */
    data object DialogDismiss : MultiwardenHealthAction()

    /**
     * Actions sent by the view model itself.
     */
    sealed class Internal : MultiwardenHealthAction() {
        /**
         * The items changed.
         */
        data class CiphersReceive(val ciphers: List<OwnedCipher>) : Internal()

        /**
         * The passwords were checked, or not when [report] is `null`.
         */
        data class ReportReceive(val report: HealthReport?) : Internal()

        /**
         * The merge ended.
         */
        data class MergeResultReceive(
            val removedCount: Int,
            val isComplete: Boolean,
        ) : Internal()
    }
}
