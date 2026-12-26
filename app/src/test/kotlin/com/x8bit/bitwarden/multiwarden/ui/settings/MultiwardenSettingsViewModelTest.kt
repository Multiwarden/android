package com.x8bit.bitwarden.multiwarden.ui.settings

import app.cash.turbine.test
import com.bitwarden.ui.platform.base.BaseViewModelTest
import com.x8bit.bitwarden.BuildConfig
import com.x8bit.bitwarden.multiwarden.MultiwardenListOptions
import com.x8bit.bitwarden.multiwarden.MultiwardenSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MultiwardenSettingsViewModelTest : BaseViewModelTest() {
    private val mutableHidePremiumNoticesFlow = MutableStateFlow(false)
    private val mutableRememberSaveAccountFlow = MutableStateFlow(true)
    private val mutableListOptionsFlow =
        MutableStateFlow(MultiwardenListOptions(areShortcutsShown = true))
    private val settings = object : MultiwardenSettings {
        override val hidePremiumNoticesFlow: StateFlow<Boolean> = mutableHidePremiumNoticesFlow
        override fun setHidePremiumNotices(isHidden: Boolean) {
            mutableHidePremiumNoticesFlow.value = isHidden
        }

        override val rememberSaveAccountFlow: StateFlow<Boolean> = mutableRememberSaveAccountFlow
        override fun setRememberSaveAccount(isRemembered: Boolean) {
            mutableRememberSaveAccountFlow.value = isRemembered
        }

        override val listOptionsFlow: StateFlow<MultiwardenListOptions> = mutableListOptionsFlow
        override fun setListOptions(listOptions: MultiwardenListOptions) {
            mutableListOptionsFlow.value = listOptions
        }
    }

    private fun createViewModel() = MultiwardenSettingsViewModel(multiwardenSettings = settings)

    @Test
    fun `initial state should show the versions and the setting`() {
        val state = createViewModel().stateFlow.value
        assertFalse(state.isHidePremiumNoticesEnabled)
        assertTrue(state.isRememberSaveAccountEnabled)
        assertEquals(BuildConfig.VERSION_NAME, state.version)
        assertEquals(BuildConfig.MULTIWARDEN_BITWARDEN_VERSION, state.bitwardenVersion)
        assertEquals(BuildConfig.MULTIWARDEN_UPSTREAM_COMMIT.take(7), state.shortUpstreamCommit)
    }

    @Test
    fun `HidePremiumNoticesToggle should update the setting and the state`() {
        val viewModel = createViewModel()

        viewModel.trySendAction(MultiwardenSettingsAction.HidePremiumNoticesToggle(true))

        assertTrue(mutableHidePremiumNoticesFlow.value)
        assertTrue(viewModel.stateFlow.value.isHidePremiumNoticesEnabled)
    }

    @Test
    fun `RememberSaveAccountToggle should update the setting and the state`() {
        val viewModel = createViewModel()

        viewModel.trySendAction(MultiwardenSettingsAction.RememberSaveAccountToggle(false))

        assertFalse(mutableRememberSaveAccountFlow.value)
        assertFalse(viewModel.stateFlow.value.isRememberSaveAccountEnabled)
    }

    @Test
    fun `FolderShortcutsToggle should update the setting and the state`() {
        val viewModel = createViewModel()
        assertTrue(viewModel.stateFlow.value.areFolderShortcutsEnabled)

        viewModel.trySendAction(MultiwardenSettingsAction.FolderShortcutsToggle(false))

        assertFalse(mutableListOptionsFlow.value.areShortcutsShown)
        assertFalse(viewModel.stateFlow.value.areFolderShortcutsEnabled)
    }

    @Test
    fun `link clicks should open the Multiwarden repository`() = runTest {
        val viewModel = createViewModel()
        viewModel.eventFlow.test {
            viewModel.trySendAction(MultiwardenSettingsAction.SourceClick)
            assertEquals(
                MultiwardenSettingsEvent.NavigateToUrl(MULTIWARDEN_ANDROID_REPOSITORY_URL),
                awaitItem(),
            )
            viewModel.trySendAction(MultiwardenSettingsAction.ReleaseNotesClick)
            assertEquals(
                MultiwardenSettingsEvent.NavigateToUrl(
                    "$MULTIWARDEN_ANDROID_REPOSITORY_URL/releases",
                ),
                awaitItem(),
            )
            viewModel.trySendAction(MultiwardenSettingsAction.ReportIssueClick)
            assertEquals(
                MultiwardenSettingsEvent.NavigateToUrl(
                    "$MULTIWARDEN_ANDROID_REPOSITORY_URL/issues/new/choose",
                ),
                awaitItem(),
            )
        }
    }

    @Test
    fun `TidyClick should open Tidy up vault`() = runTest {
        val viewModel = createViewModel()
        viewModel.eventFlow.test {
            viewModel.trySendAction(MultiwardenSettingsAction.TidyClick)
            assertEquals(MultiwardenSettingsEvent.NavigateToTidy, awaitItem())
        }
    }

    @Test
    fun `BackClick should navigate back`() = runTest {
        val viewModel = createViewModel()
        viewModel.eventFlow.test {
            viewModel.trySendAction(MultiwardenSettingsAction.BackClick)
            assertEquals(MultiwardenSettingsEvent.NavigateBack, awaitItem())
        }
    }
}
