package com.x8bit.bitwarden.multiwarden.ui.tidy

import androidx.lifecycle.viewModelScope
import com.bitwarden.core.data.util.toFormattedDateStyle
import com.bitwarden.ui.platform.base.BaseViewModel
import com.bitwarden.ui.platform.components.snackbar.model.BitwardenSnackbarData
import com.bitwarden.ui.platform.resource.BitwardenString
import com.bitwarden.ui.util.Text
import com.bitwarden.ui.util.asText
import com.bitwarden.ui.util.concat
import com.x8bit.bitwarden.R
import com.x8bit.bitwarden.multiwarden.DuplicateGroup
import com.x8bit.bitwarden.multiwarden.MergePlan
import com.x8bit.bitwarden.multiwarden.MultiAccountVault
import com.x8bit.bitwarden.multiwarden.MultiwardenActiveAccount
import com.x8bit.bitwarden.multiwarden.MultiwardenTidyVault
import com.x8bit.bitwarden.multiwarden.OwnedCipher
import com.x8bit.bitwarden.multiwarden.findDuplicateGroups
import com.x8bit.bitwarden.multiwarden.findExpiring
import com.x8bit.bitwarden.multiwarden.findOldPasswords
import com.x8bit.bitwarden.multiwarden.minusMonths
import com.x8bit.bitwarden.multiwarden.passwordChangedAt
import com.x8bit.bitwarden.multiwarden.toMergePlanOrNull
import com.x8bit.bitwarden.ui.vault.model.VaultItemCipherType
import com.x8bit.bitwarden.ui.vault.util.toVaultItemCipherType
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.time.format.FormatStyle
import java.time.temporal.TemporalAccessor
import javax.inject.Inject

private const val OLD_PASSWORD_MONTHS: Long = 12
private const val EXPIRING_DAYS: Long = 30

/**
 * Multiwarden: view model for Settings → Multiwarden → Tidy up vault.
 */
@HiltViewModel
class MultiwardenTidyViewModel @Inject constructor(
    private val tidyVault: MultiwardenTidyVault,
    private val multiAccountVault: MultiAccountVault,
    private val activeAccount: MultiwardenActiveAccount,
    private val clock: Clock,
) : BaseViewModel<MultiwardenTidyState, MultiwardenTidyEvent, MultiwardenTidyAction>(
    initialState = MultiwardenTidyState(),
) {
    /** The merge of each group on the screen that can be merged, by the group's key. */
    private var plans: Map<String, MergePlan> = emptyMap()

    init {
        tidyVault
            .ciphersFlow
            .map { MultiwardenTidyAction.Internal.CiphersReceive(ciphers = it) }
            .onEach(::sendAction)
            .launchIn(viewModelScope)
    }

    override fun onCleared() {
        activeAccount.release(holder = this)
        super.onCleared()
    }

    override fun handleAction(action: MultiwardenTidyAction) {
        when (action) {
            MultiwardenTidyAction.BackClick -> sendEvent(MultiwardenTidyEvent.NavigateBack)
            // Back from an item: return to the user's own account.
            MultiwardenTidyAction.Resume -> activeAccount.release(holder = this)
            is MultiwardenTidyAction.ItemClick -> handleItemClick(action)
            is MultiwardenTidyAction.MergeClick -> showMergeConfirmation(keys = listOf(action.key))
            MultiwardenTidyAction.MergeAllClick -> {
                showMergeConfirmation(keys = plans.keys.toList())
            }

            MultiwardenTidyAction.MergeConfirm -> handleMergeConfirm()
            MultiwardenTidyAction.DialogDismiss -> {
                mutableStateFlow.update { it.copy(dialog = null) }
            }

            is MultiwardenTidyAction.Internal.CiphersReceive -> handleCiphersReceive(action)
            is MultiwardenTidyAction.Internal.MergeResultReceive -> {
                handleMergeResultReceive(action)
            }
        }
    }

    private fun handleItemClick(action: MultiwardenTidyAction.ItemClick) {
        // The item's screen works in the account that is held here.
        activeAccount.hold(holder = this, userId = action.item.userId)
        sendEvent(
            MultiwardenTidyEvent.NavigateToItem(
                itemId = action.item.id,
                cipherType = action.item.cipherType,
            ),
        )
    }

    private fun showMergeConfirmation(keys: List<String>) {
        val mergedPlans = keys.mapNotNull { plans[it] }
        if (mergedPlans.isEmpty()) return
        val count = mergedPlans.sumOf { it.remove.size }
        mutableStateFlow.update {
            it.copy(
                dialog = MultiwardenTidyState.Dialog.ConfirmMerge(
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
        val dialog = state.dialog as? MultiwardenTidyState.Dialog.ConfirmMerge ?: return
        val mergedPlans = dialog.keys.mapNotNull { plans[it] }
        mutableStateFlow.update { it.copy(dialog = MultiwardenTidyState.Dialog.Merging) }
        viewModelScope.launch {
            val removedCount = tidyVault.merge(plans = mergedPlans)
            sendAction(
                MultiwardenTidyAction.Internal.MergeResultReceive(
                    removedCount = removedCount,
                    isComplete = removedCount == mergedPlans.sumOf { it.remove.size },
                ),
            )
        }
    }

    private fun handleMergeResultReceive(
        action: MultiwardenTidyAction.Internal.MergeResultReceive,
    ) {
        mutableStateFlow.update { it.copy(dialog = null) }
        sendEvent(
            MultiwardenTidyEvent.ShowSnackbar(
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

    private fun handleCiphersReceive(action: MultiwardenTidyAction.Internal.CiphersReceive) {
        val groups = action.ciphers.findDuplicateGroups()
        plans = buildMap {
            groups.forEach { group -> group.toMergePlanOrNull()?.let { put(group.key, it) } }
        }
        mutableStateFlow.update { state ->
            state.copy(
                isLoading = false,
                hasSeveralAccounts = multiAccountVault.otherUnlockedAccounts().isNotEmpty(),
                duplicates = groups.map { it.toState() },
                mergeableCount = plans.size,
                expiring = action
                    .ciphers
                    .findExpiring(limit = LocalDate.now(clock).plusDays(EXPIRING_DAYS))
                    .mapNotNull { (item, expires) ->
                        item.toStateOrNull(
                            labelRes = R.string.multiwarden_expires_on,
                            date = expires,
                        )
                    },
                oldPasswords = action
                    .ciphers
                    .findOldPasswords(
                        cutoff = clock
                            .instant()
                            .minusMonths(months = OLD_PASSWORD_MONTHS, zone = clock.zone),
                    )
                    .mapNotNull {
                        it.toStateOrNull(
                            labelRes = R.string.multiwarden_password_since,
                            date = it.cipher.passwordChangedAt,
                        )
                    },
            )
        }
    }

    private val DuplicateGroup.key: String get() = "$site|${username.lowercase()}"

    private fun DuplicateGroup.toState() = MultiwardenTidyState.Group(
        key = key,
        site = site,
        username = username,
        isMergeable = key in plans,
        items = items.mapNotNull {
            it.toStateOrNull(
                labelRes = R.string.multiwarden_changed,
                date = it.cipher.revisionDate,
            )
        },
    )

    private fun OwnedCipher.toStateOrNull(
        labelRes: Int,
        date: TemporalAccessor,
    ): MultiwardenTidyState.Item? {
        val dateLabel = labelRes.asText(
            date.toFormattedDateStyle(dateStyle = FormatStyle.MEDIUM, clock = clock),
        )
        return MultiwardenTidyState.Item(
            id = cipher.id ?: return null,
            userId = userId,
            name = cipher.name,
            cipherType = cipher.type.toVaultItemCipherType(),
            details = multiAccountVault
                .accountLabelOrNull(userId = userId)
                ?.let { "$it · ".asText().concat(dateLabel) }
                ?: dateLabel,
        )
    }
}

/**
 * Multiwarden: state of Tidy up vault.
 *
 * @property mergeableCount How many of the [duplicates] can be merged.
 */
data class MultiwardenTidyState(
    val isLoading: Boolean = true,
    val hasSeveralAccounts: Boolean = false,
    val duplicates: List<Group> = emptyList(),
    val mergeableCount: Int = 0,
    val expiring: List<Item> = emptyList(),
    val oldPasswords: List<Item> = emptyList(),
    val dialog: Dialog? = null,
) {
    /**
     * Logins for the same website and username, most recently changed first.
     */
    data class Group(
        val key: String,
        val site: String,
        val username: String,
        val isMergeable: Boolean,
        val items: List<Item>,
    )

    /**
     * An item in one of the lists.
     */
    data class Item(
        val id: String,
        val userId: String,
        val name: String,
        val cipherType: VaultItemCipherType,
        val details: Text,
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
 * Multiwarden: events of Tidy up vault.
 */
sealed class MultiwardenTidyEvent {
    /**
     * Go back to Settings → Multiwarden.
     */
    data object NavigateBack : MultiwardenTidyEvent()

    /**
     * Open an item.
     */
    data class NavigateToItem(
        val itemId: String,
        val cipherType: VaultItemCipherType,
    ) : MultiwardenTidyEvent()

    /**
     * Show how the merge went.
     */
    data class ShowSnackbar(val data: BitwardenSnackbarData) : MultiwardenTidyEvent()
}

/**
 * Multiwarden: actions of Tidy up vault.
 */
sealed class MultiwardenTidyAction {
    /**
     * The back button was clicked.
     */
    data object BackClick : MultiwardenTidyAction()

    /**
     * The screen is in front (again).
     */
    data object Resume : MultiwardenTidyAction()

    /**
     * An item was clicked.
     */
    data class ItemClick(val item: MultiwardenTidyState.Item) : MultiwardenTidyAction()

    /**
     * "Merge" was clicked for the group with the given [key].
     */
    data class MergeClick(val key: String) : MultiwardenTidyAction()

    /**
     * "Merge all" was clicked.
     */
    data object MergeAllClick : MultiwardenTidyAction()

    /**
     * The merge was confirmed.
     */
    data object MergeConfirm : MultiwardenTidyAction()

    /**
     * The dialog was dismissed.
     */
    data object DialogDismiss : MultiwardenTidyAction()

    /**
     * Actions sent by the view model itself.
     */
    sealed class Internal : MultiwardenTidyAction() {
        /**
         * The items changed.
         */
        data class CiphersReceive(val ciphers: List<OwnedCipher>) : Internal()

        /**
         * The merge ended.
         */
        data class MergeResultReceive(
            val removedCount: Int,
            val isComplete: Boolean,
        ) : Internal()
    }
}
