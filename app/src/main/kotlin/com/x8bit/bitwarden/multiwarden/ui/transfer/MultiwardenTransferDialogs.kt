package com.x8bit.bitwarden.multiwarden.ui.transfer

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bitwarden.ui.platform.base.util.EventsEffect
import com.bitwarden.ui.platform.components.appbar.model.OverflowMenuItemData
import com.bitwarden.ui.platform.components.button.BitwardenFilledButton
import com.bitwarden.ui.platform.components.button.BitwardenTextButton
import com.bitwarden.ui.platform.components.dialog.BitwardenBasicDialog
import com.bitwarden.ui.platform.components.dialog.BitwardenLoadingDialog
import com.bitwarden.ui.platform.components.dialog.row.BitwardenSelectionRow
import com.bitwarden.ui.platform.resource.BitwardenString
import com.bitwarden.ui.platform.theme.BitwardenTheme
import com.bitwarden.ui.util.asText
import com.x8bit.bitwarden.R
import com.x8bit.bitwarden.multiwarden.ui.MultiwardenDialog

/**
 * Multiwarden: "Copy or move to account" for an item's menu, or `null` when no other account is
 * unlocked.
 */
@Composable
fun multiwardenTransferMenuItemOrNull(
    viewModel: MultiwardenTransferViewModel?,
    itemId: String,
): OverflowMenuItemData? {
    if (viewModel == null) return null
    val state by viewModel.stateFlow.collectAsStateWithLifecycle()
    return OverflowMenuItemData(
        text = stringResource(id = R.string.multiwarden_transfer),
        onClick = {
            viewModel.trySendAction(MultiwardenTransferAction.OpenClick(itemId = itemId))
        },
    )
        .takeIf { state.isOffered }
}

/**
 * Multiwarden: the dialogs of "Copy or move to account".
 *
 * @param viewModel The view model, or `null` to show nothing.
 * @param onNavigateBack Called when the item is no longer in its account.
 */
@Composable
fun MultiwardenTransferDialogs(
    viewModel: MultiwardenTransferViewModel?,
    onNavigateBack: () -> Unit,
) {
    if (viewModel == null) return
    val state by viewModel.stateFlow.collectAsStateWithLifecycle()
    EventsEffect(viewModel = viewModel) { event ->
        when (event) {
            MultiwardenTransferEvent.NavigateBack -> onNavigateBack()
        }
    }
    when (val dialog = state.dialog) {
        is MultiwardenTransferState.Dialog.Choose -> ChooseDialog(
            dialog = dialog,
            onAction = viewModel::trySendAction,
        )

        MultiwardenTransferState.Dialog.Busy -> BitwardenLoadingDialog(
            text = stringResource(id = R.string.multiwarden_transfer_busy),
        )

        is MultiwardenTransferState.Dialog.Message -> BitwardenBasicDialog(
            title = null,
            message = dialog.message(),
            onDismissRequest = {
                viewModel.trySendAction(MultiwardenTransferAction.DialogDismiss)
            },
        )

        null -> Unit
    }
}

@Composable
private fun ChooseDialog(
    dialog: MultiwardenTransferState.Dialog.Choose,
    onAction: (MultiwardenTransferAction) -> Unit,
) {
    MultiwardenDialog(
        title = stringResource(id = R.string.multiwarden_transfer),
        onDismissRequest = { onAction(MultiwardenTransferAction.DialogDismiss) },
        buttons = {
            BitwardenTextButton(
                label = stringResource(id = BitwardenString.cancel),
                onClick = { onAction(MultiwardenTransferAction.DialogDismiss) },
            )
            BitwardenTextButton(
                label = stringResource(id = BitwardenString.copy),
                onClick = { onAction(MultiwardenTransferAction.CopyClick) },
                isEnabled = dialog.selectedTarget != null,
                modifier = Modifier.testTag(tag = "MultiwardenTransferCopyButton"),
            )
            if (dialog.canMove) {
                BitwardenFilledButton(
                    label = stringResource(id = BitwardenString.move),
                    onClick = { onAction(MultiwardenTransferAction.MoveClick) },
                    isEnabled = dialog.selectedTarget != null,
                    modifier = Modifier.testTag(tag = "MultiwardenTransferMoveButton"),
                )
            }
        },
    ) {
        ItemName(name = dialog.name, accountLabel = dialog.sourceLabel)
        Text(
            text = stringResource(
                id = if (dialog.canMove) {
                    R.string.multiwarden_transfer_description
                } else {
                    R.string.multiwarden_transfer_copy_only
                },
            ),
            style = BitwardenTheme.typography.bodyMedium,
            color = BitwardenTheme.colorScheme.text.secondary,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 8.dp),
        )
        dialog.targets.forEach { target ->
            BitwardenSelectionRow(
                text = target.label.asText(),
                onClick = { onAction(MultiwardenTransferAction.TargetSelect(target = target)) },
                isSelected = target == dialog.selectedTarget,
            )
        }
    }
}

/**
 * The item's name, with the account it is in now below it.
 */
@Composable
private fun ItemName(
    name: String,
    accountLabel: String?,
) {
    Text(
        text = name,
        style = BitwardenTheme.typography.titleMedium,
        color = BitwardenTheme.colorScheme.text.primary,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
    )
    accountLabel?.let { label ->
        Text(
            text = label,
            style = BitwardenTheme.typography.bodyMedium,
            color = BitwardenTheme.colorScheme.text.secondary,
            modifier = Modifier
                .testTag(tag = "MultiwardenTransferSource")
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
        )
    }
}
