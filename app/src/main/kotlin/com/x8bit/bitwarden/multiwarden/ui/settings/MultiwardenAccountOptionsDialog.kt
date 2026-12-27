package com.x8bit.bitwarden.multiwarden.ui.settings

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bitwarden.ui.platform.components.button.BitwardenFilledButton
import com.bitwarden.ui.platform.components.button.BitwardenTextButton
import com.bitwarden.ui.platform.components.field.BitwardenTextField
import com.bitwarden.ui.platform.components.model.CardStyle
import com.bitwarden.ui.platform.components.toggle.BitwardenSwitch
import com.bitwarden.ui.platform.resource.BitwardenString
import com.x8bit.bitwarden.R
import com.x8bit.bitwarden.multiwarden.ui.MultiwardenDialog

/**
 * Multiwarden: the settings of one account: its own name and whether autofill suggests its items.
 */
@Composable
fun MultiwardenAccountOptionsDialog(
    account: MultiwardenSettingsState.Account,
    onAction: (MultiwardenSettingsAction) -> Unit,
) {
    MultiwardenDialog(
        title = account.email,
        onDismissRequest = { onAction(MultiwardenSettingsAction.AccountDialogDismiss) },
        buttons = {
            BitwardenTextButton(
                label = stringResource(id = BitwardenString.cancel),
                onClick = { onAction(MultiwardenSettingsAction.AccountDialogDismiss) },
            )
            BitwardenFilledButton(
                label = stringResource(id = BitwardenString.save),
                onClick = { onAction(MultiwardenSettingsAction.AccountSaveClick) },
                modifier = Modifier.testTag(tag = "MultiwardenAccountSaveButton"),
            )
        },
    ) {
        BitwardenTextField(
            label = stringResource(id = R.string.multiwarden_account_name),
            value = account.name,
            onValueChange = { onAction(MultiwardenSettingsAction.AccountNameChange(name = it)) },
            supportingText = stringResource(id = R.string.multiwarden_account_name_hint),
            cardStyle = CardStyle.Full,
            textFieldTestTag = "MultiwardenAccountNameEntry",
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        )
        Spacer(modifier = Modifier.height(height = 8.dp))
        BitwardenSwitch(
            label = stringResource(id = R.string.multiwarden_account_autofill),
            supportingText = stringResource(id = R.string.multiwarden_account_autofill_hint),
            isChecked = account.isSuggested,
            onCheckedChange = {
                onAction(MultiwardenSettingsAction.AccountSuggestedToggle(isEnabled = it))
            },
            cardStyle = CardStyle.Full,
            modifier = Modifier
                .testTag(tag = "MultiwardenAccountAutofillSwitch")
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        )
    }
}
