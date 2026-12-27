package com.x8bit.bitwarden.multiwarden.ui.health

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bitwarden.ui.platform.base.util.EventsEffect
import com.bitwarden.ui.platform.base.util.LifecycleEventEffect
import com.bitwarden.ui.platform.components.appbar.BitwardenTopAppBar
import com.bitwarden.ui.platform.components.content.BitwardenLoadingContent
import com.bitwarden.ui.platform.components.dialog.BitwardenLoadingDialog
import com.bitwarden.ui.platform.components.dialog.BitwardenTwoButtonDialog
import com.bitwarden.ui.platform.components.scaffold.BitwardenScaffold
import com.bitwarden.ui.platform.components.snackbar.BitwardenSnackbarHost
import com.bitwarden.ui.platform.components.snackbar.model.rememberBitwardenSnackbarHostState
import com.bitwarden.ui.platform.components.util.rememberVectorPainter
import com.bitwarden.ui.platform.resource.BitwardenDrawable
import com.bitwarden.ui.platform.resource.BitwardenString
import com.x8bit.bitwarden.R
import com.x8bit.bitwarden.multiwarden.PasswordRisk
import com.x8bit.bitwarden.ui.vault.model.VaultItemCipherType

/**
 * Multiwarden: Settings → Health. Passwords that need fixing and duplicate logins, for every
 * unlocked account together. The overview opens one list at a time.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MultiwardenHealthScreen(
    onNavigateBack: () -> Unit,
    onNavigateToItem: (itemId: String, cipherType: VaultItemCipherType) -> Unit,
    viewModel: MultiwardenHealthViewModel = hiltViewModel(),
) {
    val state by viewModel.stateFlow.collectAsStateWithLifecycle()
    val snackbarHostState = rememberBitwardenSnackbarHostState()
    EventsEffect(viewModel = viewModel) { event ->
        when (event) {
            MultiwardenHealthEvent.NavigateBack -> onNavigateBack()
            is MultiwardenHealthEvent.NavigateToItem -> {
                onNavigateToItem(event.itemId, event.cipherType)
            }

            is MultiwardenHealthEvent.ShowSnackbar -> snackbarHostState.showSnackbar(event.data)
        }
    }
    LifecycleEventEffect { _, event ->
        if (event == Lifecycle.Event.ON_RESUME) {
            viewModel.trySendAction(MultiwardenHealthAction.Resume)
        }
    }
    BackHandler(enabled = state.section != null) {
        viewModel.trySendAction(MultiwardenHealthAction.BackClick)
    }
    MultiwardenHealthDialogs(dialog = state.dialog, onAction = viewModel::trySendAction)

    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())
    BitwardenScaffold(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            BitwardenTopAppBar(
                title = stringResource(id = state.section.titleRes),
                scrollBehavior = scrollBehavior,
                navigationIcon = rememberVectorPainter(id = BitwardenDrawable.ic_back),
                navigationIconContentDescription = stringResource(id = BitwardenString.back),
                onNavigationIconClick = {
                    viewModel.trySendAction(MultiwardenHealthAction.BackClick)
                },
            )
        },
        snackbarHost = { BitwardenSnackbarHost(bitwardenHostState = snackbarHostState) },
    ) {
        if (state.isLoading) {
            BitwardenLoadingContent(modifier = Modifier.fillMaxSize())
        } else {
            MultiwardenHealthContent(
                state = state,
                onAction = viewModel::trySendAction,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun MultiwardenHealthDialogs(
    dialog: MultiwardenHealthState.Dialog?,
    onAction: (MultiwardenHealthAction) -> Unit,
) {
    when (dialog) {
        is MultiwardenHealthState.Dialog.ConfirmMerge -> BitwardenTwoButtonDialog(
            title = stringResource(id = R.string.multiwarden_merge_title),
            message = dialog.message(),
            confirmButtonText = stringResource(id = R.string.multiwarden_merge),
            dismissButtonText = stringResource(id = BitwardenString.cancel),
            onConfirmClick = { onAction(MultiwardenHealthAction.MergeConfirm) },
            onDismissClick = { onAction(MultiwardenHealthAction.DialogDismiss) },
            onDismissRequest = { onAction(MultiwardenHealthAction.DialogDismiss) },
        )

        MultiwardenHealthState.Dialog.Merging -> {
            BitwardenLoadingDialog(text = stringResource(id = BitwardenString.saving))
        }

        null -> Unit
    }
}

@Composable
private fun MultiwardenHealthContent(
    state: MultiwardenHealthState,
    onAction: (MultiwardenHealthAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Every list starts at its top.
    key(state.section) {
        LazyColumn(modifier = modifier) {
            when (val section = state.section) {
                null -> overviewItems(state = state, onAction = onAction)
                is MultiwardenHealthState.Section.Risk -> {
                    riskItems(state = state, risk = section.risk, onAction = onAction)
                }

                MultiwardenHealthState.Section.Duplicates -> {
                    duplicateItems(state = state, onAction = onAction)
                }
            }

            item(key = "bottom_padding") {
                Spacer(modifier = Modifier.fillMaxWidth().height(height = 16.dp))
                Spacer(modifier = Modifier.navigationBarsPadding())
            }
        }
    }
}

@get:StringRes
private val MultiwardenHealthState.Section?.titleRes: Int
    get() = when (this) {
        null -> R.string.multiwarden_health
        is MultiwardenHealthState.Section.Risk -> risk.titleRes
        MultiwardenHealthState.Section.Duplicates -> R.string.multiwarden_duplicates
    }

/**
 * The name of a list of passwords.
 */
@get:StringRes
internal val PasswordRisk.titleRes: Int
    get() = when (this) {
        PasswordRisk.EXPOSED -> R.string.multiwarden_exposed_passwords
        PasswordRisk.WEAK -> R.string.multiwarden_weak_passwords
        PasswordRisk.REUSED -> R.string.multiwarden_reused_passwords
    }
