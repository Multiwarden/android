package com.x8bit.bitwarden.multiwarden.ui.settings

import app.cash.turbine.test
import com.bitwarden.ui.platform.base.BaseViewModelTest
import com.x8bit.bitwarden.BuildConfig
import com.x8bit.bitwarden.data.auth.repository.AuthRepository
import com.x8bit.bitwarden.data.auth.repository.model.UserState
import com.x8bit.bitwarden.multiwarden.MultiwardenAccountOptions
import com.x8bit.bitwarden.multiwarden.MultiwardenListOptions
import com.x8bit.bitwarden.multiwarden.MultiwardenSettings
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MultiwardenSettingsViewModelTest : BaseViewModelTest() {
    private val mutableHidePremiumNoticesFlow = MutableStateFlow(false)
    private val mutableRememberSaveAccountFlow = MutableStateFlow(true)
    private val mutablePreferLastUsedFlow = MutableStateFlow(true)
    private val mutableAccountOptionsFlow =
        MutableStateFlow<Map<String, MultiwardenAccountOptions>>(emptyMap())
    private val mutableListOptionsFlow =
        MutableStateFlow(MultiwardenListOptions())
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

        override val preferLastUsedAccountFlow: StateFlow<Boolean> = mutablePreferLastUsedFlow
        override fun setPreferLastUsedAccount(isPreferred: Boolean) {
            mutablePreferLastUsedFlow.value = isPreferred
        }

        override val accountOptionsFlow: StateFlow<Map<String, MultiwardenAccountOptions>> =
            mutableAccountOptionsFlow

        override fun setAccountOptions(userId: String, options: MultiwardenAccountOptions) {
            mutableAccountOptionsFlow.value += userId to options
        }
    }
    private val authRepository: AuthRepository = mockk {
        every { userStateFlow } returns MutableStateFlow(
            UserState(
                activeUserId = "1",
                accounts = listOf(
                    UserState.EMPTY_ACCOUNT.copy(userId = "1", email = "me@example.com"),
                ),
            ),
        )
    }

    private fun createViewModel() = MultiwardenSettingsViewModel(
        multiwardenSettings = settings,
        authRepository = authRepository,
    )

    @Test
    fun `saving an account's settings should change them and close the dialog`() {
        val viewModel = createViewModel()
        val account = viewModel.stateFlow.value.accounts.single()
        assertEquals(
            MultiwardenSettingsState.Account(
                userId = "1",
                email = "me@example.com",
                name = "",
                isSuggested = true,
            ),
            account,
        )

        viewModel.trySendAction(MultiwardenSettingsAction.AccountClick(account = account))
        viewModel.trySendAction(MultiwardenSettingsAction.AccountNameChange(name = "Work"))
        viewModel.trySendAction(MultiwardenSettingsAction.AccountSuggestedToggle(false))
        assertEquals(account, viewModel.stateFlow.value.accounts.single())
        viewModel.trySendAction(MultiwardenSettingsAction.AccountSaveClick)

        assertNull(viewModel.stateFlow.value.accountDialog)
        assertEquals(
            account.copy(name = "Work", isSuggested = false),
            viewModel.stateFlow.value.accounts.single(),
        )
    }

    @Test
    fun `closing an account's settings should change nothing`() {
        val viewModel = createViewModel()
        val account = viewModel.stateFlow.value.accounts.single()

        viewModel.trySendAction(MultiwardenSettingsAction.AccountClick(account = account))
        viewModel.trySendAction(MultiwardenSettingsAction.AccountNameChange(name = "Work"))
        viewModel.trySendAction(MultiwardenSettingsAction.AccountDialogDismiss)

        assertNull(viewModel.stateFlow.value.accountDialog)
        assertTrue(mutableAccountOptionsFlow.value.isEmpty())
    }

    @Test
    fun `PreferLastUsedAccountToggle should update the setting and the state`() {
        val viewModel = createViewModel()

        viewModel.trySendAction(MultiwardenSettingsAction.PreferLastUsedAccountToggle(false))

        assertFalse(mutablePreferLastUsedFlow.value)
        assertFalse(viewModel.stateFlow.value.isPreferLastUsedAccountEnabled)
    }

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
    fun `BackClick should navigate back`() = runTest {
        val viewModel = createViewModel()
        viewModel.eventFlow.test {
            viewModel.trySendAction(MultiwardenSettingsAction.BackClick)
            assertEquals(MultiwardenSettingsEvent.NavigateBack, awaitItem())
        }
    }
}
