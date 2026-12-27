package com.x8bit.bitwarden.multiwarden

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.bitwarden.ui.platform.base.BaseViewModelTest
import com.x8bit.bitwarden.data.auth.repository.AuthRepository
import com.x8bit.bitwarden.data.auth.repository.model.RequestOtpResult
import com.x8bit.bitwarden.data.auth.repository.model.UserState
import com.x8bit.bitwarden.ui.platform.feature.settings.accountsecurity.deleteaccount.DeleteAccountAction
import com.x8bit.bitwarden.ui.platform.feature.settings.accountsecurity.deleteaccount.DeleteAccountState
import com.x8bit.bitwarden.ui.platform.feature.settings.accountsecurity.deleteaccount.DeleteAccountViewModel
import com.x8bit.bitwarden.ui.platform.feature.settings.accountsecurity.deleteaccountconfirmation.DeleteAccountConfirmationEvent
import com.x8bit.bitwarden.ui.platform.feature.settings.accountsecurity.deleteaccountconfirmation.DeleteAccountConfirmationViewModel
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Tests choosing the account in Bitwarden's "Delete account" screens.
 */
class MultiwardenDeleteAccountTest : BaseViewModelTest() {
    private val authRepository: AuthRepository = mockk {
        every { userStateFlow } returns MutableStateFlow<UserState?>(
            UserState(
                activeUserId = HOME_USER_ID,
                accounts = listOf(HOME_USER_ID to true, OTHER_USER_ID to false)
                    .map { (userId, hasMasterPassword) ->
                        UserState.EMPTY_ACCOUNT.copy(
                            userId = userId,
                            isLoggedIn = true,
                            isVaultUnlocked = true,
                            hasMasterPassword = hasMasterPassword,
                        )
                    },
            ),
        )
        coEvery { requestOneTimePasscode() } returns RequestOtpResult.Success
    }
    private val activeAccount: MultiwardenActiveAccount = mockk(relaxed = true) {
        every { newItemAccounts(isAutofillSave = false) } returns ACCOUNTS
        every { hold(holder = any(), userId = any()) } returns true
    }

    @Test
    fun `no account should be chosen until the user does`() {
        val state = createViewModel().stateFlow.value

        assertEquals(MultiwardenDeleteAccounts(ACCOUNTS.accounts), state.multiwardenAccounts)
        assertFalse(state.multiwardenIsAccountChosen)
        verify(exactly = 0) { activeAccount.hold(holder = any(), userId = any()) }
    }

    @Test
    fun `choosing an account should continue in that account`() {
        val viewModel = createViewModel()

        viewModel.trySendAction(DeleteAccountAction.MultiwardenAccountSelect(OTHER_USER_ID))

        val state = viewModel.stateFlow.value
        assertEquals(OTHER_USER_ID, state.multiwardenAccounts?.selectedUserId)
        assertTrue(state.multiwardenIsAccountChosen)
        assertFalse(state.isUnlockWithPasswordEnabled)
        verify { activeAccount.hold(holder = any(), userId = OTHER_USER_ID) }
    }

    @Test
    fun `a restored choice should be forgotten when its account is locked`() {
        every { activeAccount.hold(holder = any(), userId = any()) } returns false

        val viewModel = createViewModel(
            state = DeleteAccountState(
                dialog = null,
                isUnlockWithPasswordEnabled = true,
                isUserManagedByOrganization = false,
                multiwardenAccounts = MultiwardenDeleteAccounts(
                    accounts = ACCOUNTS.accounts,
                    selectedUserId = OTHER_USER_ID,
                ),
            ),
        )

        assertNull(viewModel.stateFlow.value.multiwardenAccounts?.selectedUserId)
        assertFalse(viewModel.stateFlow.value.multiwardenIsAccountChosen)
    }

    @Test
    fun `nothing should be asked outside the combined vault`() {
        every { activeAccount.newItemAccounts(isAutofillSave = false) } returns null

        val state = createViewModel().stateFlow.value

        assertNull(state.multiwardenAccounts)
        assertTrue(state.multiwardenIsAccountChosen)
        assertTrue(state.isUnlockWithPasswordEnabled)
    }

    @Test
    fun `the confirmation should name its account and stay in it`() {
        val viewModel = createConfirmationViewModel()

        assertEquals(ACCOUNTS.accounts.last(), viewModel.stateFlow.value.multiwardenAccount)
        verify { activeAccount.hold(holder = any(), userId = OTHER_USER_ID) }
        coVerify(exactly = 1) { authRepository.requestOneTimePasscode() }
    }

    @Test
    fun `the confirmation should close when its account is locked`() = runTest {
        every { activeAccount.hold(holder = any(), userId = any()) } returns false

        createConfirmationViewModel().eventFlow.test {
            assertEquals(DeleteAccountConfirmationEvent.NavigateBack, awaitItem())
        }

        coVerify(exactly = 0) { authRepository.requestOneTimePasscode() }
    }

    private fun createViewModel(state: DeleteAccountState? = null) = DeleteAccountViewModel(
        authRepository = authRepository,
        savedStateHandle = SavedStateHandle().apply { set("state", state) },
        multiwardenActiveAccount = activeAccount,
    )

    private fun createConfirmationViewModel() = DeleteAccountConfirmationViewModel(
        authRepository = authRepository,
        savedStateHandle = SavedStateHandle(),
        multiwardenActiveAccount = activeAccount,
    )
}

private const val HOME_USER_ID = "home"
private const val OTHER_USER_ID = "other"
private val ACCOUNTS = MultiwardenNewItemAccounts(
    accounts = listOf(HOME_USER_ID, OTHER_USER_ID).map {
        MultiwardenNewItemAccounts.Account(userId = it, label = "$it@example.com")
    },
    selectedUserId = OTHER_USER_ID,
)
