package com.x8bit.bitwarden.multiwarden.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bitwarden.ui.platform.base.util.EventsEffect
import com.bitwarden.ui.platform.base.util.standardHorizontalMargin
import com.bitwarden.ui.platform.components.appbar.BitwardenTopAppBar
import com.bitwarden.ui.platform.components.header.BitwardenListHeaderText
import com.bitwarden.ui.platform.components.model.CardStyle
import com.bitwarden.ui.platform.components.row.BitwardenPushRow
import com.bitwarden.ui.platform.components.row.BitwardenTextRow
import com.bitwarden.ui.platform.components.scaffold.BitwardenScaffold
import com.bitwarden.ui.platform.components.toggle.BitwardenSwitch
import com.bitwarden.ui.platform.components.util.rememberVectorPainter
import com.bitwarden.ui.platform.composition.LocalIntentManager
import com.bitwarden.ui.platform.manager.IntentManager
import com.bitwarden.ui.platform.resource.BitwardenDrawable
import com.bitwarden.ui.platform.resource.BitwardenString
import com.bitwarden.ui.platform.theme.BitwardenTheme
import com.x8bit.bitwarden.R

/**
 * Multiwarden: Settings → Multiwarden, with the options only Multiwarden has and what version is
 * running.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MultiwardenSettingsScreen(
    onNavigateBack: () -> Unit,
    onNavigateToTidy: () -> Unit,
    viewModel: MultiwardenSettingsViewModel = hiltViewModel(),
    intentManager: IntentManager = LocalIntentManager.current,
) {
    val state by viewModel.stateFlow.collectAsStateWithLifecycle()
    EventsEffect(viewModel = viewModel) { event ->
        when (event) {
            MultiwardenSettingsEvent.NavigateBack -> onNavigateBack()
            MultiwardenSettingsEvent.NavigateToTidy -> onNavigateToTidy()
            is MultiwardenSettingsEvent.NavigateToUrl -> intentManager.launchUri(event.url.toUri())
        }
    }

    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())
    BitwardenScaffold(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            BitwardenTopAppBar(
                title = stringResource(id = R.string.multiwarden_settings_title),
                scrollBehavior = scrollBehavior,
                navigationIcon = rememberVectorPainter(id = BitwardenDrawable.ic_back),
                navigationIconContentDescription = stringResource(id = BitwardenString.back),
                onNavigationIconClick = {
                    viewModel.trySendAction(MultiwardenSettingsAction.BackClick)
                },
            )
        },
    ) {
        MultiwardenSettingsContent(
            state = state,
            onAction = viewModel::trySendAction,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Suppress("LongMethod")
@Composable
private fun MultiwardenSettingsContent(
    state: MultiwardenSettingsState,
    onAction: (MultiwardenSettingsAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.verticalScroll(rememberScrollState())) {
        Spacer(modifier = Modifier.height(height = 12.dp))
        SectionHeader(label = stringResource(id = R.string.multiwarden_settings_accounts))
        BitwardenSwitch(
            label = stringResource(id = R.string.multiwarden_remember_save_account),
            supportingText = stringResource(id = R.string.multiwarden_remember_save_account_hint),
            isChecked = state.isRememberSaveAccountEnabled,
            onCheckedChange = {
                onAction(MultiwardenSettingsAction.RememberSaveAccountToggle(isEnabled = it))
            },
            cardStyle = CardStyle.Full,
            modifier = Modifier
                .testTag(tag = "MultiwardenRememberSaveAccountSwitch")
                .fillMaxWidth()
                .standardHorizontalMargin(),
        )

        Spacer(modifier = Modifier.height(height = 16.dp))
        SectionHeader(label = stringResource(id = R.string.multiwarden_settings_interface))
        BitwardenSwitch(
            label = stringResource(id = R.string.multiwarden_folder_shortcuts),
            supportingText = stringResource(id = R.string.multiwarden_folder_shortcuts_hint),
            isChecked = state.areFolderShortcutsEnabled,
            onCheckedChange = {
                onAction(MultiwardenSettingsAction.FolderShortcutsToggle(isEnabled = it))
            },
            cardStyle = CardStyle.Top(),
            modifier = Modifier
                .testTag(tag = "MultiwardenFolderShortcutsSwitch")
                .fillMaxWidth()
                .standardHorizontalMargin(),
        )
        BitwardenSwitch(
            label = stringResource(id = R.string.multiwarden_hide_premium_notices),
            supportingText = stringResource(id = R.string.multiwarden_hide_premium_notices_hint),
            isChecked = state.isHidePremiumNoticesEnabled,
            onCheckedChange = {
                onAction(MultiwardenSettingsAction.HidePremiumNoticesToggle(isEnabled = it))
            },
            cardStyle = CardStyle.Bottom,
            modifier = Modifier
                .testTag(tag = "MultiwardenHidePremiumNoticesSwitch")
                .fillMaxWidth()
                .standardHorizontalMargin(),
        )

        Spacer(modifier = Modifier.height(height = 16.dp))
        SectionHeader(label = stringResource(id = BitwardenString.vault))
        BitwardenPushRow(
            text = stringResource(id = R.string.multiwarden_tidy_title),
            description = stringResource(id = R.string.multiwarden_tidy_hint),
            onClick = { onAction(MultiwardenSettingsAction.TidyClick) },
            cardStyle = CardStyle.Full,
            modifier = Modifier
                .testTag(tag = "MultiwardenTidyRow")
                .fillMaxWidth()
                .standardHorizontalMargin(),
        )

        Spacer(modifier = Modifier.height(height = 16.dp))
        SectionHeader(label = stringResource(id = R.string.multiwarden_settings_about))
        Text(
            text = stringResource(id = R.string.multiwarden_about_android),
            style = BitwardenTheme.typography.bodyMedium,
            color = BitwardenTheme.colorScheme.text.secondary,
            modifier = Modifier
                .fillMaxWidth()
                .standardHorizontalMargin()
                .padding(horizontal = 16.dp),
        )
        Spacer(modifier = Modifier.height(height = 8.dp))
        ValueRow(
            label = stringResource(id = R.string.multiwarden_settings_version),
            value = state.version,
            cardStyle = CardStyle.Top(),
            onClick = { onAction(MultiwardenSettingsAction.ReleaseNotesClick) },
            testTag = "MultiwardenVersionRow",
        )
        ValueRow(
            label = stringResource(id = R.string.multiwarden_settings_based_on),
            value = "${state.bitwardenVersion} · ${state.shortUpstreamCommit}",
            cardStyle = CardStyle.Middle(),
            onClick = { onAction(MultiwardenSettingsAction.UpstreamCommitClick) },
            testTag = "MultiwardenBasedOnRow",
        )
        LinkRow(
            text = stringResource(id = R.string.multiwarden_settings_view_on_github),
            cardStyle = CardStyle.Middle(),
            onClick = { onAction(MultiwardenSettingsAction.SourceClick) },
            testTag = "MultiwardenSourceRow",
        )
        LinkRow(
            text = stringResource(id = R.string.multiwarden_settings_release_notes),
            cardStyle = CardStyle.Middle(),
            onClick = { onAction(MultiwardenSettingsAction.ReleaseNotesClick) },
            testTag = "MultiwardenReleaseNotesRow",
        )
        LinkRow(
            text = stringResource(id = R.string.multiwarden_settings_report_issue),
            cardStyle = CardStyle.Bottom,
            onClick = { onAction(MultiwardenSettingsAction.ReportIssueClick) },
            testTag = "MultiwardenReportIssueRow",
        )
        Spacer(modifier = Modifier.height(height = 16.dp))
        Spacer(modifier = Modifier.navigationBarsPadding())
    }
}

@Composable
private fun SectionHeader(label: String) {
    BitwardenListHeaderText(
        label = label,
        modifier = Modifier
            .fillMaxWidth()
            .standardHorizontalMargin()
            .padding(horizontal = 16.dp),
    )
    Spacer(modifier = Modifier.height(height = 8.dp))
}

@Composable
private fun ValueRow(
    label: String,
    value: String,
    cardStyle: CardStyle,
    onClick: () -> Unit,
    testTag: String,
) {
    BitwardenTextRow(
        text = label,
        onClick = onClick,
        cardStyle = cardStyle,
        modifier = Modifier
            .testTag(tag = testTag)
            .fillMaxWidth()
            .standardHorizontalMargin(),
    ) {
        Text(
            text = value,
            style = BitwardenTheme.typography.labelSmall,
            color = BitwardenTheme.colorScheme.text.secondary,
        )
    }
}

@Composable
private fun LinkRow(
    text: String,
    cardStyle: CardStyle,
    onClick: () -> Unit,
    testTag: String,
) {
    BitwardenTextRow(
        text = text,
        onClick = onClick,
        cardStyle = cardStyle,
        isExternalLink = true,
        modifier = Modifier
            .testTag(tag = testTag)
            .fillMaxWidth()
            .standardHorizontalMargin(),
    )
}

@Preview
@Composable
private fun MultiwardenSettingsContent_preview() {
    BitwardenTheme {
        MultiwardenSettingsContent(
            state = MultiwardenSettingsState(
                isRememberSaveAccountEnabled = true,
                areFolderShortcutsEnabled = true,
                isHidePremiumNoticesEnabled = true,
                version = "2026.11.1.3",
                bitwardenVersion = "2026.11.1",
                upstreamCommit = "9468d84039b8d49c42157436cbbe8073e07365cc",
            ),
            onAction = {},
        )
    }
}
