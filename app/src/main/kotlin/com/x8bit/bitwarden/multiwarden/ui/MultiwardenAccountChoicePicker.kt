package com.x8bit.bitwarden.multiwarden.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bitwarden.ui.platform.components.dropdown.BitwardenMultiSelectButton
import com.bitwarden.ui.platform.components.model.CardStyle
import com.bitwarden.ui.platform.resource.BitwardenString
import com.bitwarden.ui.platform.theme.BitwardenTheme
import com.x8bit.bitwarden.multiwarden.MultiwardenAccountChoice
import com.x8bit.bitwarden.multiwarden.MultiwardenNewItemAccounts
import kotlinx.collections.immutable.toImmutableList

/**
 * Multiwarden: the account that "Delete account" or "Export vault" is about.
 *
 * @param accounts The accounts to choose from and the current choice.
 * @param onAccountSelect Called with the user ID of the chosen account.
 * @param modifier The [Modifier] for the button.
 */
@Composable
fun MultiwardenAccountChoicePicker(
    accounts: MultiwardenAccountChoice,
    onAccountSelect: (userId: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    BitwardenMultiSelectButton(
        label = stringResource(id = BitwardenString.select_account),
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
        modifier = modifier.testTag(tag = "MultiwardenAccountPicker"),
    )
}

/**
 * Multiwarden: the account that is about to be deleted.
 *
 * @param account The account.
 */
@Composable
fun MultiwardenDeleteAccountName(account: MultiwardenNewItemAccounts.Account) {
    Text(
        text = account.label,
        style = BitwardenTheme.typography.titleMedium,
        color = BitwardenTheme.colorScheme.text.primary,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
    )
}
