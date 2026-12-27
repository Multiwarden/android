package com.x8bit.bitwarden.multiwarden.ui.settings

import android.os.Parcelable
import androidx.lifecycle.viewModelScope
import com.bitwarden.ui.platform.base.BaseViewModel
import com.x8bit.bitwarden.BuildConfig
import com.x8bit.bitwarden.data.auth.repository.AuthRepository
import com.x8bit.bitwarden.multiwarden.MULTIWARDEN_MAX_ACCOUNT_NAME_LENGTH
import com.x8bit.bitwarden.multiwarden.MultiwardenAccountOptions
import com.x8bit.bitwarden.multiwarden.MultiwardenSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.parcelize.Parcelize
import javax.inject.Inject

/**
 * Multiwarden: where the Multiwarden source, releases and issues live.
 */
const val MULTIWARDEN_ANDROID_REPOSITORY_URL: String = "https://github.com/multiwarden/android"

/**
 * Multiwarden: view model for Settings → Multiwarden.
 */
@Suppress("TooManyFunctions")
@HiltViewModel
class MultiwardenSettingsViewModel @Inject constructor(
    private val multiwardenSettings: MultiwardenSettings,
    authRepository: AuthRepository,
) : BaseViewModel<MultiwardenSettingsState, MultiwardenSettingsEvent, MultiwardenSettingsAction>(
    initialState = MultiwardenSettingsState(
        accounts = emptyList(),
        accountDialog = null,
        isRememberSaveAccountEnabled = multiwardenSettings.rememberSaveAccountFlow.value,
        isPreferLastUsedAccountEnabled = multiwardenSettings.preferLastUsedAccountFlow.value,
        isHidePremiumNoticesEnabled = multiwardenSettings.hidePremiumNoticesFlow.value,
        version = BuildConfig.VERSION_NAME,
        bitwardenVersion = BuildConfig.MULTIWARDEN_BITWARDEN_VERSION,
        upstreamCommit = BuildConfig.MULTIWARDEN_UPSTREAM_COMMIT,
    ),
) {
    init {
        multiwardenSettings
            .hidePremiumNoticesFlow
            .map { MultiwardenSettingsAction.Internal.HidePremiumNoticesReceive(isEnabled = it) }
            .onEach(::sendAction)
            .launchIn(viewModelScope)
        multiwardenSettings
            .rememberSaveAccountFlow
            .map { MultiwardenSettingsAction.Internal.RememberSaveAccountReceive(isEnabled = it) }
            .onEach(::sendAction)
            .launchIn(viewModelScope)
        multiwardenSettings
            .preferLastUsedAccountFlow
            .map { MultiwardenSettingsAction.Internal.PreferLastUsedAccountReceive(isEnabled = it) }
            .onEach(::sendAction)
            .launchIn(viewModelScope)
        combine(
            authRepository.userStateFlow,
            multiwardenSettings.accountOptionsFlow,
        ) { userState, accountOptions ->
            MultiwardenSettingsAction.Internal.AccountsReceive(
                accounts = userState?.accounts.orEmpty().map { account ->
                    val options = accountOptions[account.userId] ?: MultiwardenAccountOptions()
                    MultiwardenSettingsState.Account(
                        userId = account.userId,
                        email = account.email,
                        name = options.name.orEmpty(),
                        isSuggested = options.isSuggested,
                    )
                },
            )
        }
            .onEach(::sendAction)
            .launchIn(viewModelScope)
    }

    override fun handleAction(action: MultiwardenSettingsAction) {
        when (action) {
            MultiwardenSettingsAction.BackClick -> {
                sendEvent(MultiwardenSettingsEvent.NavigateBack)
            }

            is MultiwardenSettingsAction.HidePremiumNoticesToggle -> {
                multiwardenSettings.setHidePremiumNotices(isHidden = action.isEnabled)
            }

            is MultiwardenSettingsAction.RememberSaveAccountToggle -> {
                multiwardenSettings.setRememberSaveAccount(isRemembered = action.isEnabled)
            }

            is MultiwardenSettingsAction.PreferLastUsedAccountToggle -> {
                multiwardenSettings.setPreferLastUsedAccount(isPreferred = action.isEnabled)
            }

            is MultiwardenSettingsAction.AccountAction -> handleAccountAction(action)

            MultiwardenSettingsAction.SourceClick -> {
                openUrl(MULTIWARDEN_ANDROID_REPOSITORY_URL)
            }

            MultiwardenSettingsAction.ReleaseNotesClick -> {
                openUrl("$MULTIWARDEN_ANDROID_REPOSITORY_URL/releases")
            }

            MultiwardenSettingsAction.ReportIssueClick -> {
                openUrl("$MULTIWARDEN_ANDROID_REPOSITORY_URL/issues/new/choose")
            }

            MultiwardenSettingsAction.UpstreamCommitClick -> {
                openUrl("https://github.com/bitwarden/android/commit/${state.upstreamCommit}")
            }

            is MultiwardenSettingsAction.Internal -> handleInternalAction(action)
        }
    }

    private fun handleAccountAction(action: MultiwardenSettingsAction.AccountAction) {
        when (action) {
            is MultiwardenSettingsAction.AccountClick -> {
                mutableStateFlow.update { it.copy(accountDialog = action.account) }
            }

            is MultiwardenSettingsAction.AccountNameChange -> updateAccountDialog {
                it.copy(name = action.name.take(n = MULTIWARDEN_MAX_ACCOUNT_NAME_LENGTH))
            }

            is MultiwardenSettingsAction.AccountSuggestedToggle -> updateAccountDialog {
                it.copy(isSuggested = action.isEnabled)
            }

            MultiwardenSettingsAction.AccountSaveClick -> {
                state.accountDialog?.let { account ->
                    multiwardenSettings.setAccountOptions(
                        userId = account.userId,
                        options = MultiwardenAccountOptions(
                            name = account.name,
                            isSuggested = account.isSuggested,
                        ),
                    )
                }
                mutableStateFlow.update { it.copy(accountDialog = null) }
            }

            MultiwardenSettingsAction.AccountDialogDismiss -> {
                mutableStateFlow.update { it.copy(accountDialog = null) }
            }
        }
    }

    private fun handleInternalAction(action: MultiwardenSettingsAction.Internal) {
        when (action) {
            is MultiwardenSettingsAction.Internal.AccountsReceive -> {
                mutableStateFlow.update { it.copy(accounts = action.accounts) }
            }

            is MultiwardenSettingsAction.Internal.PreferLastUsedAccountReceive -> {
                mutableStateFlow.update {
                    it.copy(isPreferLastUsedAccountEnabled = action.isEnabled)
                }
            }

            is MultiwardenSettingsAction.Internal.HidePremiumNoticesReceive -> {
                mutableStateFlow.update { it.copy(isHidePremiumNoticesEnabled = action.isEnabled) }
            }

            is MultiwardenSettingsAction.Internal.RememberSaveAccountReceive -> {
                mutableStateFlow.update { it.copy(isRememberSaveAccountEnabled = action.isEnabled) }
            }
        }
    }

    private fun updateAccountDialog(
        change: (MultiwardenSettingsState.Account) -> MultiwardenSettingsState.Account,
    ) {
        mutableStateFlow.update { it.copy(accountDialog = it.accountDialog?.let(change)) }
    }

    private fun openUrl(url: String) {
        sendEvent(MultiwardenSettingsEvent.NavigateToUrl(url = url))
    }
}

/**
 * Multiwarden: state of Settings → Multiwarden.
 *
 * @property accounts The accounts on this device.
 * @property accountDialog The account whose settings are open, as they are being changed.
 * @property isPreferLastUsedAccountEnabled Whether "Suggest the last used account first" is on.
 * @property isRememberSaveAccountEnabled Whether "Remember which account to save to" is on.
 * @property isHidePremiumNoticesEnabled Whether "Hide Premium notices" is on.
 * @property version The Multiwarden version, such as 2026.11.1.3.
 * @property bitwardenVersion The Bitwarden version it is based on, such as 2026.11.1.
 * @property upstreamCommit The Bitwarden commit it is based on.
 */
@Parcelize
data class MultiwardenSettingsState(
    val accounts: List<Account>,
    val accountDialog: Account?,
    val isPreferLastUsedAccountEnabled: Boolean,
    val isRememberSaveAccountEnabled: Boolean,
    val isHidePremiumNoticesEnabled: Boolean,
    val version: String,
    val bitwardenVersion: String,
    val upstreamCommit: String,
) : Parcelable {
    /**
     * The upstream commit, shortened like GitHub does.
     */
    val shortUpstreamCommit: String get() = upstreamCommit.take(n = 7)

    /**
     * An account and its settings.
     *
     * @property userId The account's user ID.
     * @property email The account's email address.
     * @property name The user's own name for it, or empty.
     * @property isSuggested Whether autofill suggests its items.
     */
    @Parcelize
    data class Account(
        val userId: String,
        val email: String,
        val name: String,
        val isSuggested: Boolean,
    ) : Parcelable
}

/**
 * Multiwarden: events of Settings → Multiwarden.
 */
sealed class MultiwardenSettingsEvent {
    /**
     * Go back to Settings.
     */
    data object NavigateBack : MultiwardenSettingsEvent()

    /**
     * Open [url] in the browser.
     */
    data class NavigateToUrl(val url: String) : MultiwardenSettingsEvent()
}

/**
 * Multiwarden: actions of Settings → Multiwarden.
 */
sealed class MultiwardenSettingsAction {
    /**
     * The back button was clicked.
     */
    data object BackClick : MultiwardenSettingsAction()

    /**
     * "Hide Premium notices" was switched on or off.
     */
    data class HidePremiumNoticesToggle(val isEnabled: Boolean) : MultiwardenSettingsAction()

    /**
     * "Remember which account to save to" was switched on or off.
     */
    data class RememberSaveAccountToggle(val isEnabled: Boolean) : MultiwardenSettingsAction()

    /**
     * "Suggest the last used account first" was switched on or off.
     */
    data class PreferLastUsedAccountToggle(val isEnabled: Boolean) : MultiwardenSettingsAction()

    /**
     * Actions about the settings of one account.
     */
    sealed class AccountAction : MultiwardenSettingsAction()

    /**
     * An account was clicked, which opens its settings.
     */
    data class AccountClick(val account: MultiwardenSettingsState.Account) : AccountAction()

    /**
     * The name of the open account was edited.
     */
    data class AccountNameChange(val name: String) : AccountAction()

    /**
     * Suggesting the open account's items was switched on or off.
     */
    data class AccountSuggestedToggle(val isEnabled: Boolean) : AccountAction()

    /**
     * "Save" was clicked in the open account's settings.
     */
    data object AccountSaveClick : AccountAction()

    /**
     * The open account's settings were closed without saving.
     */
    data object AccountDialogDismiss : AccountAction()

    /**
     * "View on GitHub" was clicked.
     */
    data object SourceClick : MultiwardenSettingsAction()

    /**
     * "Release notes" was clicked.
     */
    data object ReleaseNotesClick : MultiwardenSettingsAction()

    /**
     * "Report an issue" was clicked.
     */
    data object ReportIssueClick : MultiwardenSettingsAction()

    /**
     * The Bitwarden commit was clicked.
     */
    data object UpstreamCommitClick : MultiwardenSettingsAction()

    /**
     * Actions sent by the view model itself.
     */
    sealed class Internal : MultiwardenSettingsAction() {
        /**
         * The accounts or their settings changed.
         */
        data class AccountsReceive(
            val accounts: List<MultiwardenSettingsState.Account>,
        ) : Internal()

        /**
         * The "Suggest the last used account first" setting changed.
         */
        data class PreferLastUsedAccountReceive(val isEnabled: Boolean) : Internal()

        /**
         * The "Hide Premium notices" setting changed.
         */
        data class HidePremiumNoticesReceive(val isEnabled: Boolean) : Internal()

        /**
         * The "Remember which account to save to" setting changed.
         */
        data class RememberSaveAccountReceive(val isEnabled: Boolean) : Internal()
    }
}
