package com.x8bit.bitwarden.multiwarden

import androidx.lifecycle.SavedStateHandle
import com.bitwarden.policies.PolicyType
import com.bitwarden.ui.platform.base.BaseViewModelTest
import com.x8bit.bitwarden.data.auth.repository.AuthRepository
import com.x8bit.bitwarden.data.auth.repository.model.UserState
import com.x8bit.bitwarden.data.platform.manager.PolicyManager
import com.x8bit.bitwarden.ui.platform.feature.settings.exportvault.ExportVaultAction
import com.x8bit.bitwarden.ui.platform.feature.settings.exportvault.ExportVaultViewModel
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Clock

/**
 * Tests choosing the account in Bitwarden's "Export vault" screen.
 */
class MultiwardenExportVaultTest : BaseViewModelTest() {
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
    }

    /** Only the active account may not export. */
    private val policyManager: PolicyManager = mockk {
        every {
            getActivePolicies(type = PolicyType.DISABLE_PERSONAL_VAULT_EXPORT)
        } returns listOf(mockk())
        every {
            getUserPolicies(
                userId = HOME_USER_ID,
                type = PolicyType.DISABLE_PERSONAL_VAULT_EXPORT,
            )
        } returns listOf(mockk())
        every {
            getUserPolicies(
                userId = OTHER_USER_ID,
                type = PolicyType.DISABLE_PERSONAL_VAULT_EXPORT,
            )
        } returns emptyList()
    }
    private val activeAccount: MultiwardenActiveAccount = mockk(relaxed = true) {
        every { newItemAccounts(isAutofillSave = false) } returns ACCOUNTS
        every { hold(holder = any(), userId = any()) } returns true
    }

    @Test
    fun `no account should be exported until the user chooses one`() {
        val state = createViewModel().stateFlow.value

        assertEquals(MultiwardenAccountChoice(ACCOUNTS.accounts), state.multiwardenAccounts)
        assertFalse(state.multiwardenIsAccountChosen)
        assertFalse(state.policyPreventsExport)
        verify(exactly = 0) { activeAccount.hold(holder = any(), userId = any()) }
    }

    @Test
    fun `choosing an account should continue in it, with its own policy and password`() {
        val viewModel = createViewModel()

        viewModel.trySendAction(ExportVaultAction.MultiwardenAccountSelect(OTHER_USER_ID))

        val state = viewModel.stateFlow.value
        assertEquals(OTHER_USER_ID, state.multiwardenAccounts?.selectedUserId)
        assertTrue(state.multiwardenIsAccountChosen)
        assertTrue(state.showSendCodeButton)
        assertFalse(state.policyPreventsExport)
        verify { activeAccount.hold(holder = any(), userId = OTHER_USER_ID) }

        viewModel.trySendAction(ExportVaultAction.MultiwardenAccountSelect(HOME_USER_ID))

        assertTrue(viewModel.stateFlow.value.policyPreventsExport)
        assertFalse(viewModel.stateFlow.value.showSendCodeButton)
    }

    @Test
    fun `an account that is locked by now should not be chosen`() {
        every { activeAccount.hold(holder = any(), userId = any()) } returns false
        val viewModel = createViewModel()

        viewModel.trySendAction(ExportVaultAction.MultiwardenAccountSelect(OTHER_USER_ID))

        assertFalse(viewModel.stateFlow.value.multiwardenIsAccountChosen)
    }

    @Test
    fun `nothing should be asked outside the combined vault`() {
        every { activeAccount.newItemAccounts(isAutofillSave = false) } returns null

        val state = createViewModel().stateFlow.value

        assertNull(state.multiwardenAccounts)
        assertTrue(state.multiwardenIsAccountChosen)
        assertTrue(state.policyPreventsExport)
    }

    private fun createViewModel() = ExportVaultViewModel(
        authRepository = authRepository,
        policyManager = policyManager,
        savedStateHandle = SavedStateHandle(),
        vaultRepository = mockk(),
        fileManager = mockk(),
        clock = Clock.systemUTC(),
        organizationEventManager = mockk(),
        multiwardenActiveAccount = activeAccount,
    )
}

private const val HOME_USER_ID = "home"
private const val OTHER_USER_ID = "other"
private val ACCOUNTS = MultiwardenNewItemAccounts(
    accounts = listOf(HOME_USER_ID, OTHER_USER_ID).map {
        MultiwardenNewItemAccounts.Account(userId = it, label = "$it@example.com")
    },
    selectedUserId = HOME_USER_ID,
)
