package com.x8bit.bitwarden.multiwarden.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.bitwarden.ui.platform.components.dropdown.BitwardenMultiSelectButton
import com.bitwarden.ui.platform.components.model.CardStyle
import com.x8bit.bitwarden.R
import com.x8bit.bitwarden.multiwarden.MultiwardenNewItemAccounts
import kotlinx.collections.immutable.toImmutableList

/**
 * Multiwarden: "Save to account", the account a new item goes into.
 *
 * @param accounts The accounts to choose from and the current choice.
 * @param onAccountSelect Called with the user ID of the chosen account.
 * @param modifier The [Modifier] for the button.
 */
@Composable
fun MultiwardenAccountPicker(
    accounts: MultiwardenNewItemAccounts,
    onAccountSelect: (userId: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    BitwardenMultiSelectButton(
        label = stringResource(id = R.string.multiwarden_save_to_account),
        options = accounts.accounts.map { it.label }.toImmutableList(),
        selectedOption = accounts.accounts
            .firstOrNull { it.userId == accounts.selectedUserId }
            ?.label,
        onOptionSelected = { label ->
            accounts.accounts
                .firstOrNull { it.label == label }
                ?.let { onAccountSelect(it.userId) }
        },
        cardStyle = CardStyle.Full,
        modifier = modifier,
    )
}
