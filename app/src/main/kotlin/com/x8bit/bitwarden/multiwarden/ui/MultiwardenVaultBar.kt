package com.x8bit.bitwarden.multiwarden.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bitwarden.ui.platform.components.button.BitwardenStandardIconButton
import com.bitwarden.ui.platform.components.dialog.BitwardenSelectionDialog
import com.bitwarden.ui.platform.components.dialog.row.BitwardenSelectionRow
import com.bitwarden.ui.platform.components.util.rememberVectorPainter
import com.bitwarden.ui.platform.resource.BitwardenDrawable
import com.bitwarden.ui.platform.theme.BitwardenTheme
import com.bitwarden.ui.util.asText
import com.x8bit.bitwarden.R
import com.x8bit.bitwarden.multiwarden.MultiwardenItemSort
import com.x8bit.bitwarden.ui.vault.feature.vault.VaultState
import kotlinx.collections.immutable.ImmutableList

/**
 * Multiwarden: one-tap folders and the item order, at the top of the vault screen.
 *
 * @param folders The folders to show as chips.
 * @param itemSort The current order of the items.
 * @param onFolderClick Called when a folder's chip is clicked.
 * @param onItemSortSelect Called when another order is chosen.
 */
@Composable
fun MultiwardenVaultBar(
    folders: ImmutableList<VaultState.ViewState.FolderItem>,
    itemSort: MultiwardenItemSort,
    onFolderClick: (VaultState.ViewState.FolderItem) -> Unit,
    onItemSortSelect: (MultiwardenItemSort) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier,
    ) {
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(space = 8.dp),
            modifier = Modifier
                .weight(weight = 1f)
                .testTag(tag = "MultiwardenFolderShortcuts"),
        ) {
            items(items = folders, key = { it.id.orEmpty() }) { folder ->
                FolderChip(
                    label = folder.name(),
                    onClick = { onFolderClick(folder) },
                )
            }
        }
        MultiwardenSortActionItem(
            itemSort = itemSort,
            onItemSortSelect = onItemSortSelect,
        )
    }
}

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

@Composable
private fun FolderChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(space = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(shape = CircleShape)
            .border(
                width = 1.dp,
                color = BitwardenTheme.colorScheme.stroke.border,
                shape = CircleShape,
            )
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 40.dp)
            .padding(horizontal = 12.dp),
    ) {
        Icon(
            painter = rememberVectorPainter(id = BitwardenDrawable.ic_folder),
            contentDescription = null,
            tint = BitwardenTheme.colorScheme.icon.primary,
            modifier = Modifier.size(size = 16.dp),
        )
        Text(
            text = label,
            style = BitwardenTheme.typography.labelMedium,
            color = BitwardenTheme.colorScheme.text.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 200.dp),
        )
    }
}
