package com.x8bit.bitwarden.multiwarden.ui.settings

import android.os.Parcelable
import androidx.lifecycle.viewModelScope
import com.bitwarden.ui.platform.base.BaseViewModel
import com.x8bit.bitwarden.BuildConfig
import com.x8bit.bitwarden.multiwarden.MultiwardenSettings
import dagger.hilt.android.lifecycle.HiltViewModel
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
@HiltViewModel
class MultiwardenSettingsViewModel @Inject constructor(
    private val multiwardenSettings: MultiwardenSettings,
) : BaseViewModel<MultiwardenSettingsState, MultiwardenSettingsEvent, MultiwardenSettingsAction>(
    initialState = MultiwardenSettingsState(
        isRememberSaveAccountEnabled = multiwardenSettings.rememberSaveAccountFlow.value,
        areFolderShortcutsEnabled = multiwardenSettings.listOptionsFlow.value.areShortcutsShown,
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
            .listOptionsFlow
            .map {
                MultiwardenSettingsAction.Internal.FolderShortcutsReceive(
                    isEnabled = it.areShortcutsShown,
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

            is MultiwardenSettingsAction.FolderShortcutsToggle -> {
                multiwardenSettings.setListOptions(
                    listOptions = multiwardenSettings
                        .listOptionsFlow
                        .value
                        .copy(areShortcutsShown = action.isEnabled),
                )
            }

            MultiwardenSettingsAction.TidyClick -> {
                sendEvent(MultiwardenSettingsEvent.NavigateToTidy)
            }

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

            is MultiwardenSettingsAction.Internal.HidePremiumNoticesReceive -> {
                mutableStateFlow.update { it.copy(isHidePremiumNoticesEnabled = action.isEnabled) }
            }

            is MultiwardenSettingsAction.Internal.RememberSaveAccountReceive -> {
                mutableStateFlow.update { it.copy(isRememberSaveAccountEnabled = action.isEnabled) }
            }

            is MultiwardenSettingsAction.Internal.FolderShortcutsReceive -> {
                mutableStateFlow.update { it.copy(areFolderShortcutsEnabled = action.isEnabled) }
            }
        }
    }

    private fun openUrl(url: String) {
        sendEvent(MultiwardenSettingsEvent.NavigateToUrl(url = url))
    }
}

/**
 * Multiwarden: state of Settings → Multiwarden.
 *
 * @property isRememberSaveAccountEnabled Whether "Remember which account to save to" is on.
 * @property areFolderShortcutsEnabled Whether folder shortcuts and sorting are shown.
 * @property isHidePremiumNoticesEnabled Whether "Hide Premium notices" is on.
 * @property version The Multiwarden version, such as 2026.11.1.3.
 * @property bitwardenVersion The Bitwarden version it is based on, such as 2026.11.1.
 * @property upstreamCommit The Bitwarden commit it is based on.
 */
@Parcelize
data class MultiwardenSettingsState(
    val isRememberSaveAccountEnabled: Boolean,
    val areFolderShortcutsEnabled: Boolean,
    val isHidePremiumNoticesEnabled: Boolean,
    val version: String,
    val bitwardenVersion: String,
    val upstreamCommit: String,
) : Parcelable {
    /**
     * The upstream commit, shortened like GitHub does.
     */
    val shortUpstreamCommit: String get() = upstreamCommit.take(n = 7)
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
     * Open Tidy up vault.
     */
    data object NavigateToTidy : MultiwardenSettingsEvent()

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
     * "Show folder shortcuts and sorting above the list" was switched on or off.
     */
    data class FolderShortcutsToggle(val isEnabled: Boolean) : MultiwardenSettingsAction()

    /**
     * "Tidy up vault" was clicked.
     */
    data object TidyClick : MultiwardenSettingsAction()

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
         * The "Hide Premium notices" setting changed.
         */
        data class HidePremiumNoticesReceive(val isEnabled: Boolean) : Internal()

        /**
         * The "Remember which account to save to" setting changed.
         */
        data class RememberSaveAccountReceive(val isEnabled: Boolean) : Internal()

        /**
         * The "Show folder shortcuts and sorting above the list" setting changed.
         */
        data class FolderShortcutsReceive(val isEnabled: Boolean) : Internal()
    }
}
