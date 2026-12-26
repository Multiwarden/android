package com.x8bit.bitwarden.multiwarden.ui.tidy

import app.cash.turbine.test
import com.bitwarden.ui.platform.base.BaseViewModelTest
import com.bitwarden.ui.platform.components.snackbar.model.BitwardenSnackbarData
import com.bitwarden.ui.util.asText
import com.x8bit.bitwarden.R
import com.x8bit.bitwarden.data.vault.datasource.sdk.model.createMockCipherView
import com.x8bit.bitwarden.multiwarden.MultiAccountVault
import com.x8bit.bitwarden.multiwarden.MultiwardenActiveAccount
import com.x8bit.bitwarden.multiwarden.MultiwardenTidyVault
import com.x8bit.bitwarden.multiwarden.OwnedCipher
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

class MultiwardenTidyViewModelTest : BaseViewModelTest() {
    private val mutableCiphersFlow = MutableStateFlow(listOf(copy(id = "a"), copy(id = "b")))
    private val tidyVault: MultiwardenTidyVault = mockk {
        every { ciphersFlow } returns mutableCiphersFlow
        coEvery { merge(plans = any()) } returns 1
    }
    private val multiAccountVault: MultiAccountVault = mockk {
        every { otherUnlockedAccounts() } returns emptyList()
        every { accountLabelOrNull(userId = any()) } returns null
    }
    private val activeAccount: MultiwardenActiveAccount = mockk(relaxed = true)

    private fun createViewModel() = MultiwardenTidyViewModel(
        tidyVault = tidyVault,
        multiAccountVault = multiAccountVault,
        activeAccount = activeAccount,
        clock = Clock.fixed(Instant.parse("2026-12-26T12:00:00Z"), ZoneOffset.UTC),
    )

    @Test
    fun `the lists should be filled when the items are read`() {
        val state = createViewModel().stateFlow.value

        assertFalse(state.isLoading)
        assertEquals(listOf(listOf("a", "b")), state.duplicates.map { it.items.map { it.id } })
        assertTrue(state.duplicates.single().isMergeable)
        // The mock passwords are from 2023.
        assertEquals(listOf("a", "b"), state.oldPasswords.map { it.id })
        assertTrue(state.expiring.isEmpty())
    }

    @Test
    fun `nothing should be merged before it is confirmed`() = runTest {
        val viewModel = createViewModel()

        viewModel.trySendAction(MultiwardenTidyAction.MergeAllClick)
        assertTrue(
            viewModel.stateFlow.value.dialog is MultiwardenTidyState.Dialog.ConfirmMerge,
        )
        coVerify(exactly = 0) { tidyVault.merge(plans = any()) }

        viewModel.eventFlow.test {
            viewModel.trySendAction(MultiwardenTidyAction.MergeConfirm)
            assertEquals(
                MultiwardenTidyEvent.ShowSnackbar(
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
        val item = viewModel.stateFlow.value.oldPasswords.first()

        viewModel.eventFlow.test {
            viewModel.trySendAction(MultiwardenTidyAction.ItemClick(item = item))
            assertEquals(
                MultiwardenTidyEvent.NavigateToItem(
                    itemId = "a",
                    cipherType = VaultItemCipherType.LOGIN,
                ),
                awaitItem(),
            )
        }
        verify { activeAccount.hold(holder = viewModel, userId = "user") }

        viewModel.trySendAction(MultiwardenTidyAction.Resume)
        verify { activeAccount.release(holder = viewModel) }
    }
}

private fun copy(id: String) = OwnedCipher(
    userId = "user",
    cipher = createMockCipherView(number = 1, organizationId = null).copy(id = id),
)
