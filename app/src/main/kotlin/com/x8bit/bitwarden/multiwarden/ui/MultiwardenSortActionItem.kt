package com.x8bit.bitwarden.multiwarden.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.bitwarden.ui.platform.components.button.BitwardenStandardIconButton
import com.bitwarden.ui.platform.components.dialog.BitwardenSelectionDialog
import com.bitwarden.ui.platform.components.dialog.row.BitwardenSelectionRow
import com.bitwarden.ui.platform.resource.BitwardenDrawable
import com.bitwarden.ui.util.asText
import com.x8bit.bitwarden.R
import com.x8bit.bitwarden.multiwarden.MultiwardenItemSort

/**
 * Multiwarden: the button that opens the menu with the orders the items can be listed in.
 *
 * @param itemSort The current order.
 * @param onItemSortSelect Called when another order is chosen.
 */
@Composable
fun MultiwardenSortActionItem(
    itemSort: MultiwardenItemSort,
    onItemSortSelect: (MultiwardenItemSort) -> Unit,
    modifier: Modifier = Modifier,
) {
    var isDialogVisible by rememberSaveable { mutableStateOf(value = false) }
    BitwardenStandardIconButton(
        vectorIconRes = BitwardenDrawable.ic_filter,
        contentDescription = stringResource(id = R.string.multiwarden_sort_items),
        onClick = { isDialogVisible = true },
        modifier = modifier.testTag(tag = "MultiwardenSortButton"),
    )
    if (!isDialogVisible) return
    BitwardenSelectionDialog(
        title = stringResource(id = R.string.multiwarden_sort_items),
        onDismissRequest = { isDialogVisible = false },
    ) {
        MultiwardenItemSort.entries.forEach { option ->
            BitwardenSelectionRow(
                text = option.labelRes.asText(),
                isSelected = option == itemSort,
                onClick = {
                    isDialogVisible = false
                    onItemSortSelect(option)
                },
            )
        }
    }
}
