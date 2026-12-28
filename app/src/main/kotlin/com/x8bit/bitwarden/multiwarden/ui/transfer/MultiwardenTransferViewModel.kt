package com.x8bit.bitwarden.multiwarden.ui.transfer

import androidx.lifecycle.viewModelScope
import com.bitwarden.ui.platform.base.BaseViewModel
import com.bitwarden.ui.util.Text
import com.bitwarden.ui.util.asText
import com.x8bit.bitwarden.R
import com.x8bit.bitwarden.data.auth.repository.AuthRepository
import com.x8bit.bitwarden.data.auth.repository.model.UserState
import com.x8bit.bitwarden.data.vault.manager.model.GetCipherResult
import com.x8bit.bitwarden.data.vault.repository.VaultRepository
import com.x8bit.bitwarden.multiwarden.MultiwardenTransfer
import com.x8bit.bitwarden.multiwarden.multiwardenLabelAmong
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Multiwarden: view model for "Copy or move to account" in an item's menu. The item's own screen
 * makes sure that the account it belongs to is the active one.
 */
@HiltViewModel
class MultiwardenTransferViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val vaultRepository: VaultRepository,
    private val transfer: MultiwardenTransfer,
) : BaseViewModel<MultiwardenTransferState, MultiwardenTransferEvent, MultiwardenTransferAction>(
    initialState = MultiwardenTransferState(
        isOffered = authRepository.userStateFlow.value.hasOtherUnlockedAccount(),
        dialog = null,
    ),
) {
    init {
        authRepository
            .userStateFlow
            .map {
                MultiwardenTransferAction.Internal.IsOfferedReceive(
                    isOffered = it.hasOtherUnlockedAccount(),
                )
            }
            .onEach(::sendAction)
            .launchIn(viewModelScope)
    }

    override fun handleAction(action: MultiwardenTransferAction) {
        when (action) {
            is MultiwardenTransferAction.OpenClick -> handleOpenClick(action)
            is MultiwardenTransferAction.TargetSelect -> handleTargetSelect(action)
            MultiwardenTransferAction.CopyClick -> startTransfer(isMove = false)
            MultiwardenTransferAction.MoveClick -> startTransfer(isMove = true)
            MultiwardenTransferAction.DialogDismiss -> handleDialogDismiss()
            is MultiwardenTransferAction.Internal.IsOfferedReceive -> {
                mutableStateFlow.update { it.copy(isOffered = action.isOffered) }
            }

            is MultiwardenTransferAction.Internal.CipherReceive -> handleCipherReceive(action)
            is MultiwardenTransferAction.Internal.ResultReceive -> handleResultReceive(action)
        }
    }

    private fun handleOpenClick(action: MultiwardenTransferAction.OpenClick) {
        val userId = authRepository.userStateFlow.value?.activeUserId ?: return
        viewModelScope.launch {
            sendAction(
                MultiwardenTransferAction.Internal.CipherReceive(
                    userId = userId,
                    result = vaultRepository.getCipher(cipherId = action.itemId),
                ),
            )
        }
    }

    private fun handleCipherReceive(action: MultiwardenTransferAction.Internal.CipherReceive) {
        val cipher = (action.result as? GetCipherResult.Success)?.cipherView
        val cipherId = cipher?.id
        if (cipher == null || cipherId == null) {
            showMessage(message = R.string.multiwarden_transfer_failed.asText())
            return
        }
        val targets = transfer.targetsFor(cipher = cipher)
        if (targets.isEmpty()) {
            showMessage(message = R.string.multiwarden_transfer_not_allowed.asText())
            return
        }
        mutableStateFlow.update {
            it.copy(
                dialog = MultiwardenTransferState.Dialog.Choose(
                    cipherId = cipherId,
                    name = cipher.name,
                    sourceUserId = action.userId,
                    sourceLabel = labelOf(userId = action.userId),
                    targets = targets,
                    // With one other account there is nothing to choose.
                    selectedTarget = targets.singleOrNull(),
                    canMove = cipher.organizationId == null,
                ),
            )
        }
    }

    private fun labelOf(userId: String): String? {
        val accounts = authRepository.userStateFlow.value?.accounts.orEmpty()
        return accounts
            .find { it.userId == userId }
            ?.multiwardenLabelAmong(accounts = accounts)
    }

    private fun handleTargetSelect(action: MultiwardenTransferAction.TargetSelect) {
        val dialog = state.dialog as? MultiwardenTransferState.Dialog.Choose ?: return
        mutableStateFlow.update {
            it.copy(dialog = dialog.copy(selectedTarget = action.target))
        }
    }

    private fun startTransfer(isMove: Boolean) {
        val dialog = state.dialog as? MultiwardenTransferState.Dialog.Choose ?: return
        val target = dialog.selectedTarget ?: return
        mutableStateFlow.update { it.copy(dialog = MultiwardenTransferState.Dialog.Busy) }
        viewModelScope.launch {
            val result = transfer.transfer(
                cipherId = dialog.cipherId,
                sourceUserId = dialog.sourceUserId,
                targetUserId = target.userId,
                isMove = isMove && dialog.canMove,
            )
            sendAction(
                MultiwardenTransferAction.Internal.ResultReceive(
                    result = result,
                    label = target.label,
                ),
            )
        }
    }

    private fun handleResultReceive(action: MultiwardenTransferAction.Internal.ResultReceive) {
        val label = action.label
        showMessage(
            message = when (action.result) {
                MultiwardenTransfer.Result.COPIED -> {
                    R.string.multiwarden_transfer_copied.asText(label)
                }

                MultiwardenTransfer.Result.MOVED -> {
                    R.string.multiwarden_transfer_moved.asText(label)
                }

                MultiwardenTransfer.Result.ORIGINAL_KEPT -> {
                    R.string.multiwarden_transfer_original_kept.asText(label)
                }

                MultiwardenTransfer.Result.FAILED -> R.string.multiwarden_transfer_failed.asText()
                MultiwardenTransfer.Result.FAILED_WITH_LEFTOVER -> {
                    R.string.multiwarden_transfer_leftover.asText(label)
                }
            },
            isItemGone = action.result == MultiwardenTransfer.Result.MOVED,
        )
    }

    private fun handleDialogDismiss() {
        val dialog = state.dialog
        if (dialog is MultiwardenTransferState.Dialog.Busy) return
        mutableStateFlow.update { it.copy(dialog = null) }
        if (dialog is MultiwardenTransferState.Dialog.Message && dialog.isItemGone) {
            sendEvent(MultiwardenTransferEvent.NavigateBack)
        }
    }

    private fun showMessage(message: Text, isItemGone: Boolean = false) {
        mutableStateFlow.update {
            it.copy(
                dialog = MultiwardenTransferState.Dialog.Message(
                    message = message,
                    isItemGone = isItemGone,
                ),
            )
        }
    }
}

private fun UserState?.hasOtherUnlockedAccount(): Boolean =
    this
        ?.accounts
        .orEmpty()
        .any { it.userId != this?.activeUserId && it.isLoggedIn && it.isVaultUnlocked }

/**
 * Multiwarden: state of "Copy or move to account".
 *
 * @property isOffered Whether the menu has the entry, which it has while another account is
 * unlocked.
 * @property dialog The dialog that is shown, if any.
 */
data class MultiwardenTransferState(
    val isOffered: Boolean,
    val dialog: Dialog?,
) {
    /**
     * The dialogs, in the order in which they follow each other.
     */
    sealed class Dialog {
        /**
         * Asks which account the item goes to.
         */
        data class Choose(
            val cipherId: String,
            val name: String,
            val sourceUserId: String,
            val sourceLabel: String?,
            val targets: List<MultiwardenTransfer.Target>,
            val selectedTarget: MultiwardenTransfer.Target?,
            val canMove: Boolean,
        ) : Dialog()

        /**
         * The item is being copied or moved.
         */
        data object Busy : Dialog()

        /**
         * Tells how it ended.
         *
         * @property isItemGone Whether the item left the account, so that its screen closes too.
         */
        data class Message(
            val message: Text,
            val isItemGone: Boolean,
        ) : Dialog()
    }
}

/**
 * Multiwarden: events of "Copy or move to account".
 */
sealed class MultiwardenTransferEvent {
    /**
     * Leave the screen of the item that was moved.
     */
    data object NavigateBack : MultiwardenTransferEvent()
}

/**
 * Multiwarden: actions of "Copy or move to account".
 */
sealed class MultiwardenTransferAction {
    /**
     * The menu entry was clicked for the item with the given [itemId].
     */
    data class OpenClick(val itemId: String) : MultiwardenTransferAction()

    /**
     * An account was chosen.
     */
    data class TargetSelect(
        val target: MultiwardenTransfer.Target,
    ) : MultiwardenTransferAction()

    /**
     * "Copy" was clicked.
     */
    data object CopyClick : MultiwardenTransferAction()

    /**
     * "Move" was clicked.
     */
    data object MoveClick : MultiwardenTransferAction()

    /**
     * The dialog was closed.
     */
    data object DialogDismiss : MultiwardenTransferAction()

    /**
     * Actions sent by the view model itself.
     */
    sealed class Internal : MultiwardenTransferAction() {
        /**
         * Another account was unlocked or locked.
         */
        data class IsOfferedReceive(val isOffered: Boolean) : Internal()

        /**
         * The item was read from the account with the given [userId].
         */
        data class CipherReceive(
            val userId: String,
            val result: GetCipherResult,
        ) : Internal()

        /**
         * The transfer to the account called [label] ended.
         */
        data class ResultReceive(
            val result: MultiwardenTransfer.Result,
            val label: String,
        ) : Internal()
    }
}
