package com.x8bit.bitwarden.multiwarden.ui.health

import app.cash.turbine.test
import com.bitwarden.ui.platform.base.BaseViewModelTest
import com.bitwarden.ui.platform.components.snackbar.model.BitwardenSnackbarData
import com.bitwarden.ui.util.asText
import com.x8bit.bitwarden.R
import com.x8bit.bitwarden.data.auth.repository.AuthRepository
import com.x8bit.bitwarden.data.auth.repository.model.UserState
import com.x8bit.bitwarden.data.vault.datasource.sdk.model.createMockCipherView
import com.x8bit.bitwarden.data.vault.datasource.sdk.model.createMockLoginView
import com.x8bit.bitwarden.multiwarden.HealthReport
import com.x8bit.bitwarden.multiwarden.MultiwardenActiveAccount
import com.x8bit.bitwarden.multiwarden.MultiwardenHealthChecker
import com.x8bit.bitwarden.multiwarden.MultiwardenTidyVault
import com.x8bit.bitwarden.multiwarden.OwnedCipher
import com.x8bit.bitwarden.multiwarden.PasswordRisk
import com.x8bit.bitwarden.ui.vault.model.VaultItemCipherType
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
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class MultiwardenHealthViewModelTest : BaseViewModelTest() {
    private val mutableCiphersFlow = MutableStateFlow(listOf(copy(id = "a"), copy(id = "b")))
    private val tidyVault: MultiwardenTidyVault = mockk {
        every { ciphersFlow } returns mutableCiphersFlow
        coEvery { merge(plans = any()) } returns 1
    }
    private val authRepository: AuthRepository = mockk {
        every { userStateFlow } returns MutableStateFlow<UserState?>(
            UserState(
                activeUserId = "user",
                accounts = listOf("user", "other").map { userId ->
                    UserState.EMPTY_ACCOUNT.copy(
                        userId = userId,
                        isLoggedIn = true,
                        isVaultUnlocked = true,
                    )
                },
            ),
        )
    }
    private val healthChecker: MultiwardenHealthChecker = mockk {
        coEvery { check(ciphers = any()) } answers {
            HealthReport(
                totalCount = 2,
                atRisk = mapOf(PasswordRisk.WEAK to firstArg<List<OwnedCipher>>().take(n = 1)),
            )
        }
    }
    private val activeAccount: MultiwardenActiveAccount = mockk(relaxed = true)

    private fun createViewModel() = MultiwardenHealthViewModel(
        authRepository = authRepository,
        tidyVault = tidyVault,
        healthChecker = healthChecker,
        activeAccount = activeAccount,
        clock = Clock.fixed(Instant.parse("2026-12-26T12:00:00Z"), ZoneOffset.UTC),
    )

    @Test
    fun `the duplicates should be listed when the items are read`() {
        val state = createViewModel().stateFlow.value

        assertFalse(state.isLoading)
        val group = state.ready.single()
        assertEquals(listOf("a", "b"), group.items.map { it.id })
        assertEquals(
            listOf(MultiwardenHealthState.Outcome.KEEP, MultiwardenHealthState.Outcome.TRASH),
            group.items.map { it.outcome },
        )
        assertEquals(emptyList<MultiwardenHealthState.Group>(), state.manual)
        assertEquals(listOf("user"), state.badges(userIds = group.userIds).map { it.userId })
    }

    @Test
    fun `copies in different accounts should be left to the user, with both accounts`() {
        mutableCiphersFlow.value = listOf(copy(id = "a"), copy(id = "b", userId = "other"))

        val state = createViewModel().stateFlow.value

        assertEquals(0, state.ready.size)
        assertEquals(R.string.multiwarden_reason_accounts, state.manual.single().reasonRes)
        assertEquals(
            listOf("user", "other"),
            state.badges(userIds = state.manual.single().userIds).map { it.userId },
        )
    }

    @Test
    fun `the passwords at risk should be listed when they are checked`() {
        val passwords = createViewModel().stateFlow.value.passwords

        assertTrue(passwords is MultiwardenHealthState.Passwords.Ready)
        passwords as MultiwardenHealthState.Passwords.Ready
        assertEquals(1, passwords.atRiskCount)
        assertEquals(listOf("a"), passwords.atRisk[PasswordRisk.WEAK]?.map { it.id })
    }

    @Test
    fun `a failed check should say so and can be tried again`() {
        coEvery { healthChecker.check(ciphers = any()) } returns null
        val viewModel = createViewModel()
        assertEquals(
            MultiwardenHealthState.Passwords.Failed,
            viewModel.stateFlow.value.passwords,
        )

        coEvery { healthChecker.check(ciphers = any()) } returns
            HealthReport(totalCount = 2, atRisk = emptyMap())
        viewModel.trySendAction(MultiwardenHealthAction.RetryClick)
        assertEquals(
            MultiwardenHealthState.Passwords.Ready(
                totalCount = 2,
                atRiskCount = 0,
                atRisk = emptyMap(),
            ),
            viewModel.stateFlow.value.passwords,
        )
    }

    @Test
    fun `back should close the list first and then the screen`() = runTest {
        val viewModel = createViewModel()
        viewModel.trySendAction(
            MultiwardenHealthAction.SectionClick(
                section = MultiwardenHealthState.Section.Duplicates,
            ),
        )
        viewModel.eventFlow.test {
            viewModel.trySendAction(MultiwardenHealthAction.BackClick)
            assertNull(viewModel.stateFlow.value.section)
            expectNoEvents()

            viewModel.trySendAction(MultiwardenHealthAction.BackClick)
            assertEquals(MultiwardenHealthEvent.NavigateBack, awaitItem())
        }
    }

    @Test
    fun `nothing should be merged before it is confirmed`() = runTest {
        val viewModel = createViewModel()

        viewModel.trySendAction(MultiwardenHealthAction.MergeAllClick)
        assertTrue(
            viewModel.stateFlow.value.dialog is MultiwardenHealthState.Dialog.ConfirmMerge,
        )
        coVerify(exactly = 0) { tidyVault.merge(plans = any()) }

        viewModel.eventFlow.test {
            viewModel.trySendAction(MultiwardenHealthAction.MergeConfirm)
            assertEquals(
                MultiwardenHealthEvent.ShowSnackbar(
                    data = BitwardenSnackbarData(
                        message = R.string.multiwarden_merged.asText("1"),
                    ),
                ),
                awaitItem(),
            )
        }
        coVerify(exactly = 1) { tidyVault.merge(plans = any()) }
        assertNull(viewModel.stateFlow.value.dialog)
    }

    @Test
    fun `an item should open in its own account until the screen is back`() = runTest {
        val viewModel = createViewModel()
        val item = viewModel.stateFlow.value.ready.single().items.first()

        viewModel.eventFlow.test {
            viewModel.trySendAction(MultiwardenHealthAction.ItemClick(item = item))
            assertEquals(
                MultiwardenHealthEvent.NavigateToItem(
                    itemId = "a",
                    cipherType = VaultItemCipherType.LOGIN,
                ),
                awaitItem(),
            )
        }
        verify { activeAccount.hold(holder = viewModel, userId = "user") }

        viewModel.trySendAction(MultiwardenHealthAction.Resume)
        verify { activeAccount.release(holder = viewModel) }
    }
}

private fun copy(id: String, userId: String = "user") = OwnedCipher(
    userId = userId,
    cipher = createMockCipherView(
        number = 1,
        organizationId = null,
        login = createMockLoginView(number = 1, fido2Credentials = null),
    )
        .copy(id = id, deletedDate = null, attachments = null),
)
