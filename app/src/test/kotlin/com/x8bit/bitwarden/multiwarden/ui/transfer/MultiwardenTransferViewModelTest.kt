package com.x8bit.bitwarden.multiwarden.ui.transfer

import app.cash.turbine.test
import com.bitwarden.ui.platform.base.BaseViewModelTest
import com.bitwarden.ui.util.asText
import com.x8bit.bitwarden.R
import com.x8bit.bitwarden.data.auth.repository.AuthRepository
import com.x8bit.bitwarden.data.auth.repository.model.UserState
import com.x8bit.bitwarden.data.vault.datasource.sdk.model.createMockCipherView
import com.x8bit.bitwarden.data.vault.manager.model.GetCipherResult
import com.x8bit.bitwarden.data.vault.repository.VaultRepository
import com.x8bit.bitwarden.multiwarden.MultiwardenTransfer
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MultiwardenTransferViewModelTest : BaseViewModelTest() {
    private val mutableUserStateFlow = MutableStateFlow<UserState?>(userState(isUnlocked = true))
    private val authRepository: AuthRepository = mockk {
        every { userStateFlow } returns mutableUserStateFlow
    }
    private val vaultRepository: VaultRepository = mockk {
        coEvery { getCipher(cipherId = ITEM_ID) } returns GetCipherResult.Success(
            cipherView = createMockCipherView(number = 1, organizationId = null),
        )
    }
    private val transfer: MultiwardenTransfer = mockk {
        every { targetsFor(cipher = any()) } returns listOf(WORK)
        coEvery { transfer(any(), any(), any(), any()) } returns MultiwardenTransfer.Result.MOVED
    }

    private fun createViewModel() = MultiwardenTransferViewModel(
        authRepository = authRepository,
        vaultRepository = vaultRepository,
        transfer = transfer,
    )

    @Test
    fun `it should only be offered while another account is unlocked`() {
        val viewModel = createViewModel()
        assertTrue(viewModel.stateFlow.value.isOffered)

        mutableUserStateFlow.value = userState(isUnlocked = false)

        assertFalse(viewModel.stateFlow.value.isOffered)
    }

    @Test
    fun `moving should close the item's screen once the result was read`() = runTest {
        val viewModel = createViewModel()
        viewModel.trySendAction(MultiwardenTransferAction.OpenClick(itemId = ITEM_ID))
        viewModel.trySendAction(MultiwardenTransferAction.MoveClick)

        coVerify { transfer.transfer(ITEM_ID, HOME_USER_ID, WORK.userId, true) }
        assertEquals(
            MultiwardenTransferState.Dialog.Message(
                message = R.string.multiwarden_transfer_moved.asText("Work"),
                isItemGone = true,
            ),
            viewModel.stateFlow.value.dialog,
        )
        viewModel.eventFlow.test {
            viewModel.trySendAction(MultiwardenTransferAction.DialogDismiss)
            assertEquals(MultiwardenTransferEvent.NavigateBack, awaitItem())
        }
        assertNull(viewModel.stateFlow.value.dialog)
    }

    @Test
    fun `an organization's item should only be copied`() {
        coEvery { vaultRepository.getCipher(cipherId = ITEM_ID) } returns GetCipherResult.Success(
            cipherView = createMockCipherView(number = 1, organizationId = "organization"),
        )
        val viewModel = createViewModel()
        viewModel.trySendAction(MultiwardenTransferAction.OpenClick(itemId = ITEM_ID))
        viewModel.trySendAction(MultiwardenTransferAction.MoveClick)

        coVerify { transfer.transfer(ITEM_ID, HOME_USER_ID, WORK.userId, false) }
    }

    @Test
    fun `with several accounts one should be chosen first`() {
        val other = MultiwardenTransfer.Target(userId = "3", label = "Other")
        every { transfer.targetsFor(cipher = any()) } returns listOf(WORK, other)
        val viewModel = createViewModel()
        viewModel.trySendAction(MultiwardenTransferAction.OpenClick(itemId = ITEM_ID))
        viewModel.trySendAction(MultiwardenTransferAction.CopyClick)
        coVerify(exactly = 0) { transfer.transfer(any(), any(), any(), any()) }

        viewModel.trySendAction(MultiwardenTransferAction.TargetSelect(target = other))
        viewModel.trySendAction(MultiwardenTransferAction.CopyClick)

        coVerify { transfer.transfer(ITEM_ID, HOME_USER_ID, other.userId, false) }
    }

    @Test
    fun `the dialog should say which account the item is in`() {
        mutableUserStateFlow.value = UserState(
            activeUserId = HOME_USER_ID,
            accounts = listOf(
                UserState.EMPTY_ACCOUNT.copy(userId = HOME_USER_ID, email = "anna@example.com"),
            ),
        )
        val viewModel = createViewModel()

        viewModel.trySendAction(MultiwardenTransferAction.OpenClick(itemId = ITEM_ID))

        assertEquals(
            "anna@example.com",
            (viewModel.stateFlow.value.dialog as MultiwardenTransferState.Dialog.Choose).sourceLabel,
        )
    }

    @Test
    fun `an item that may not go to any account should say so`() {
        every { transfer.targetsFor(cipher = any()) } returns emptyList()
        val viewModel = createViewModel()

        viewModel.trySendAction(MultiwardenTransferAction.OpenClick(itemId = ITEM_ID))

        assertEquals(
            MultiwardenTransferState.Dialog.Message(
                message = R.string.multiwarden_transfer_not_allowed.asText(),
                isItemGone = false,
            ),
            viewModel.stateFlow.value.dialog,
        )
    }
}

private const val ITEM_ID = "mockId-1"
private const val HOME_USER_ID = "1"
private val WORK = MultiwardenTransfer.Target(userId = "2", label = "Work")

private fun userState(isUnlocked: Boolean) = UserState(
    activeUserId = HOME_USER_ID,
    accounts = listOf(HOME_USER_ID to true, WORK.userId to isUnlocked)
        .map { (userId, isVaultUnlocked) ->
            UserState.EMPTY_ACCOUNT.copy(
                userId = userId,
                isLoggedIn = true,
                isVaultUnlocked = isVaultUnlocked,
            )
        },
)
