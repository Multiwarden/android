package com.x8bit.bitwarden.multiwarden.ui.tidy

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bitwarden.ui.platform.base.util.EventsEffect
import com.bitwarden.ui.platform.base.util.LifecycleEventEffect
import com.bitwarden.ui.platform.base.util.standardHorizontalMargin
import com.bitwarden.ui.platform.base.util.toListItemCardStyle
import com.bitwarden.ui.platform.components.appbar.BitwardenTopAppBar
import com.bitwarden.ui.platform.components.button.BitwardenOutlinedButton
import com.bitwarden.ui.platform.components.button.BitwardenTextButton
import com.bitwarden.ui.platform.components.content.BitwardenLoadingContent
import com.bitwarden.ui.platform.components.dialog.BitwardenLoadingDialog
import com.bitwarden.ui.platform.components.dialog.BitwardenTwoButtonDialog
import com.bitwarden.ui.platform.components.header.BitwardenListHeaderText
import com.bitwarden.ui.platform.components.model.CardStyle
import com.bitwarden.ui.platform.components.row.BitwardenPushRow
import com.bitwarden.ui.platform.components.scaffold.BitwardenScaffold
import com.bitwarden.ui.platform.components.snackbar.BitwardenSnackbarHost
import com.bitwarden.ui.platform.components.snackbar.model.rememberBitwardenSnackbarHostState
import com.bitwarden.ui.platform.components.util.rememberVectorPainter
import com.bitwarden.ui.platform.resource.BitwardenDrawable
import com.bitwarden.ui.platform.resource.BitwardenString
import com.bitwarden.ui.platform.theme.BitwardenTheme
import com.x8bit.bitwarden.R
import com.x8bit.bitwarden.ui.vault.model.VaultItemCipherType

/**
 * How many entries a list shows before "Show all".
 */
private const val PREVIEW_COUNT: Int = 5

/**
 * Multiwarden: Settings → Multiwarden → Tidy up vault. Duplicate logins across every unlocked
 * account, items that expire and old passwords.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MultiwardenTidyScreen(
    onNavigateBack: () -> Unit,
    onNavigateToItem: (itemId: String, cipherType: VaultItemCipherType) -> Unit,
    viewModel: MultiwardenTidyViewModel = hiltViewModel(),
) {
    val state by viewModel.stateFlow.collectAsStateWithLifecycle()
    val snackbarHostState = rememberBitwardenSnackbarHostState()
    EventsEffect(viewModel = viewModel) { event ->
        when (event) {
            MultiwardenTidyEvent.NavigateBack -> onNavigateBack()
            is MultiwardenTidyEvent.NavigateToItem -> {
                onNavigateToItem(event.itemId, event.cipherType)
            }

            is MultiwardenTidyEvent.ShowSnackbar -> snackbarHostState.showSnackbar(event.data)
        }
    }
    LifecycleEventEffect { _, event ->
        if (event == Lifecycle.Event.ON_RESUME) {
            viewModel.trySendAction(MultiwardenTidyAction.Resume)
        }
    }
    MultiwardenTidyDialogs(dialog = state.dialog, onAction = viewModel::trySendAction)

    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())
    BitwardenScaffold(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            BitwardenTopAppBar(
                title = stringResource(id = R.string.multiwarden_tidy_title),
                scrollBehavior = scrollBehavior,
                navigationIcon = rememberVectorPainter(id = BitwardenDrawable.ic_back),
                navigationIconContentDescription = stringResource(id = BitwardenString.back),
                onNavigationIconClick = {
                    viewModel.trySendAction(MultiwardenTidyAction.BackClick)
                },
            )
        },
        snackbarHost = { BitwardenSnackbarHost(bitwardenHostState = snackbarHostState) },
    ) {
        if (state.isLoading) {
            BitwardenLoadingContent(modifier = Modifier.fillMaxSize())
        } else {
            MultiwardenTidyContent(
                state = state,
                onAction = viewModel::trySendAction,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun MultiwardenTidyDialogs(
    dialog: MultiwardenTidyState.Dialog?,
    onAction: (MultiwardenTidyAction) -> Unit,
) {
    when (dialog) {
        is MultiwardenTidyState.Dialog.ConfirmMerge -> BitwardenTwoButtonDialog(
            title = stringResource(id = R.string.multiwarden_merge_title),
            message = dialog.message(),
            confirmButtonText = stringResource(id = R.string.multiwarden_merge),
            dismissButtonText = stringResource(id = BitwardenString.cancel),
            onConfirmClick = { onAction(MultiwardenTidyAction.MergeConfirm) },
            onDismissClick = { onAction(MultiwardenTidyAction.DialogDismiss) },
            onDismissRequest = { onAction(MultiwardenTidyAction.DialogDismiss) },
        )

        MultiwardenTidyState.Dialog.Merging -> {
            BitwardenLoadingDialog(text = stringResource(id = BitwardenString.saving))
        }

        null -> Unit
    }
}

@Composable
private fun MultiwardenTidyContent(
    state: MultiwardenTidyState,
    onAction: (MultiwardenTidyAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    var areAllDuplicatesShown by rememberSaveable { mutableStateOf(value = false) }
    var areAllExpiringShown by rememberSaveable { mutableStateOf(value = false) }
    var areAllOldPasswordsShown by rememberSaveable { mutableStateOf(value = false) }
    LazyColumn(modifier = modifier) {
        item(key = "intro") {
            Hint(
                textRes = if (state.hasSeveralAccounts) {
                    R.string.multiwarden_tidy_intro_accounts
                } else {
                    R.string.multiwarden_tidy_intro
                },
            )
        }

        duplicatesSection(
            state = state,
            onAction = onAction,
            areAllShown = areAllDuplicatesShown,
            onShowAllClick = { areAllDuplicatesShown = true },
        )

        itemsSection(
            titleRes = R.string.multiwarden_expiring,
            hintRes = R.string.multiwarden_expiring_hint.takeIf { state.expiring.isEmpty() },
            items = state.expiring,
            onAction = onAction,
            areAllShown = areAllExpiringShown,
            onShowAllClick = { areAllExpiringShown = true },
        )

        itemsSection(
            titleRes = R.string.multiwarden_old_passwords,
            hintRes = if (state.oldPasswords.isEmpty()) {
                R.string.multiwarden_no_old_passwords
            } else {
                R.string.multiwarden_old_passwords_hint
            },
            items = state.oldPasswords,
            onAction = onAction,
            areAllShown = areAllOldPasswordsShown,
            onShowAllClick = { areAllOldPasswordsShown = true },
        )

        item(key = "bottom_padding") {
            Spacer(modifier = Modifier.height(height = 16.dp))
            Spacer(modifier = Modifier.navigationBarsPadding())
        }
    }
}

private fun LazyListScope.duplicatesSection(
    state: MultiwardenTidyState,
    onAction: (MultiwardenTidyAction) -> Unit,
    areAllShown: Boolean,
    onShowAllClick: () -> Unit,
) {
    item(key = "duplicates") {
        SectionHeader(
            labelRes = R.string.multiwarden_duplicates,
            count = state.duplicates.size,
        )
        Hint(
            textRes = if (state.duplicates.isEmpty()) {
                R.string.multiwarden_no_duplicates
            } else {
                R.string.multiwarden_duplicates_hint
            },
        )
        if (state.mergeableCount > 1) {
            BitwardenOutlinedButton(
                label = stringResource(
                    id = R.string.multiwarden_merge_all,
                    state.mergeableCount.toString(),
                ),
                onClick = { onAction(MultiwardenTidyAction.MergeAllClick) },
                modifier = Modifier
                    .testTag(tag = "MultiwardenMergeAllButton")
                    .fillMaxWidth()
                    .standardHorizontalMargin()
                    .padding(bottom = 8.dp),
            )
        }
    }
    items(
        items = if (areAllShown) state.duplicates else state.duplicates.take(n = PREVIEW_COUNT),
        key = { "duplicate_${it.key}" },
    ) { group ->
        DuplicateGroupContent(group = group, onAction = onAction)
    }
    showAllButton(
        key = "duplicates",
        count = state.duplicates.size,
        areAllShown = areAllShown,
        onClick = onShowAllClick,
    )
}

@Suppress("LongParameterList")
private fun LazyListScope.itemsSection(
    @StringRes titleRes: Int,
    @StringRes hintRes: Int?,
    items: List<MultiwardenTidyState.Item>,
    onAction: (MultiwardenTidyAction) -> Unit,
    areAllShown: Boolean,
    onShowAllClick: () -> Unit,
) {
    item(key = titleRes) {
        SectionHeader(labelRes = titleRes, count = items.size)
        hintRes?.let { Hint(textRes = it) }
    }
    val shownItems = if (areAllShown) items else items.take(n = PREVIEW_COUNT)
    itemsIndexed(
        items = shownItems,
        key = { _, item -> "${titleRes}_${item.userId}_${item.id}" },
    ) { index, item ->
        ItemRow(
            item = item,
            cardStyle = shownItems.toListItemCardStyle(index = index),
            onAction = onAction,
        )
    }
    showAllButton(
        key = titleRes.toString(),
        count = items.size,
        areAllShown = areAllShown,
        onClick = onShowAllClick,
    )
}

private fun LazyListScope.showAllButton(
    key: String,
    count: Int,
    areAllShown: Boolean,
    onClick: () -> Unit,
) {
    if (areAllShown || count <= PREVIEW_COUNT) return
    item(key = "show_all_$key") {
        BitwardenTextButton(
            label = stringResource(id = R.string.multiwarden_show_all, count.toString()),
            onClick = onClick,
            modifier = Modifier
                .fillMaxWidth()
                .standardHorizontalMargin(),
        )
    }
}

@Composable
private fun DuplicateGroupContent(
    group: MultiwardenTidyState.Group,
    onAction: (MultiwardenTidyAction) -> Unit,
) {
    BitwardenListHeaderText(
        label = "${group.site} · ${group.username}",
        modifier = Modifier
            .fillMaxWidth()
            .standardHorizontalMargin()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    )
    group.items.forEachIndexed { index, item ->
        ItemRow(
            item = item,
            cardStyle = group.items.toListItemCardStyle(index = index),
            onAction = onAction,
        )
    }
    if (group.isMergeable) {
        BitwardenOutlinedButton(
            label = stringResource(id = R.string.multiwarden_merge),
            onClick = { onAction(MultiwardenTidyAction.MergeClick(key = group.key)) },
            modifier = Modifier
                .testTag(tag = "MultiwardenMergeButton")
                .fillMaxWidth()
                .standardHorizontalMargin()
                .padding(top = 8.dp),
        )
    }
    Spacer(modifier = Modifier.height(height = 8.dp))
}

@Composable
private fun ItemRow(
    item: MultiwardenTidyState.Item,
    cardStyle: CardStyle,
    onAction: (MultiwardenTidyAction) -> Unit,
) {
    BitwardenPushRow(
        text = item.name,
        description = item.details(),
        onClick = { onAction(MultiwardenTidyAction.ItemClick(item = item)) },
        cardStyle = cardStyle,
        modifier = Modifier
            .testTag(tag = "MultiwardenTidyItem")
            .fillMaxWidth()
            .standardHorizontalMargin(),
    )
}

@Composable
private fun SectionHeader(@StringRes labelRes: Int, count: Int) {
    Spacer(modifier = Modifier.height(height = 16.dp))
    BitwardenListHeaderText(
        label = stringResource(id = labelRes),
        supportingLabel = count.toString(),
        modifier = Modifier
            .fillMaxWidth()
            .standardHorizontalMargin()
            .padding(horizontal = 16.dp),
    )
    Spacer(modifier = Modifier.height(height = 8.dp))
}

@Composable
private fun Hint(@StringRes textRes: Int) {
    Text(
        text = stringResource(id = textRes),
        style = BitwardenTheme.typography.bodyMedium,
        color = BitwardenTheme.colorScheme.text.secondary,
        modifier = Modifier
            .fillMaxWidth()
            .standardHorizontalMargin()
            .padding(horizontal = 16.dp)
            .padding(top = 12.dp, bottom = 8.dp),
    )
}
