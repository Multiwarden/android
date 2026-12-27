package com.x8bit.bitwarden.multiwarden

import androidx.lifecycle.SavedStateHandle
import com.bitwarden.ui.platform.base.BaseViewModelTest
import com.x8bit.bitwarden.data.vault.repository.VaultRepository
import com.x8bit.bitwarden.data.vault.repository.model.CreateFolderResult
import com.x8bit.bitwarden.ui.platform.feature.settings.folders.addedit.FolderAddEditAction
import com.x8bit.bitwarden.ui.platform.feature.settings.folders.addedit.FolderAddEditViewModel
import com.x8bit.bitwarden.ui.platform.feature.settings.folders.model.FolderAddEditType
import com.x8bit.bitwarden.ui.platform.feature.vaultunlocked.VaultUnlockedGraph
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.Clock

/**
 * Tests choosing the account of a new folder in Bitwarden's add folder screen.
 */
class MultiwardenNewFolderTest : BaseViewModelTest() {
    private val vaultRepository: VaultRepository = mockk {
        coEvery { createFolder(folderView = any()) } returns
            CreateFolderResult.Error(error = Throwable())
    }
    private val activeAccount: MultiwardenActiveAccount = mockk(relaxed = true) {
        every { newItemAccounts(isAutofillSave = false) } returns ACCOUNTS
        every { hold(holder = any(), userId = any()) } returns true
    }
    private val combinedVault: MultiwardenCombinedVault = mockk {
        every { findFolder(name = "other · Work") } returns MultiwardenFolder(
            account = MultiwardenAccount(
                userId = OTHER_USER_ID,
                email = "other@example.com",
                isPremium = false,
            ),
            name = "Work",
        )
    }

    @Test
    fun `the user should be able to choose the account of a new folder`() {
        val viewModel = createViewModel()
        assertEquals(ACCOUNTS, viewModel.stateFlow.value.multiwardenAccounts)

        viewModel.trySendAction(FolderAddEditAction.MultiwardenAccountSelect(OTHER_USER_ID))

        assertEquals(
            OTHER_USER_ID,
            viewModel.stateFlow.value.multiwardenAccounts?.selectedUserId,
        )
        verify { activeAccount.hold(holder = any(), userId = OTHER_USER_ID) }
    }

    @Test
    fun `a folder inside another account's folder should go into that account`() {
        val viewModel = createViewModel(parentFolderName = "other · Work")

        val state = viewModel.stateFlow.value
        assertEquals("Work", state.parentFolderName)
        assertEquals(
            listOf(OTHER_USER_ID),
            state.multiwardenAccounts?.accounts?.map { it.userId },
        )
        verify { activeAccount.hold(holder = any(), userId = OTHER_USER_ID) }

        viewModel.trySendAction(FolderAddEditAction.NameTextChange("Clients"))
        viewModel.trySendAction(FolderAddEditAction.SaveClick)

        coVerify { vaultRepository.createFolder(match { it.name == "Work/Clients" }) }
    }

    @Test
    fun `nothing should be asked outside the combined vault`() {
        every { activeAccount.newItemAccounts(isAutofillSave = false) } returns null

        assertNull(createViewModel().stateFlow.value.multiwardenAccounts)
    }

    private fun createViewModel(parentFolderName: String? = null) = FolderAddEditViewModel(
        route = VaultUnlockedGraph.FolderAddEditRoute(
            folderAddEditType = FolderAddEditType.AddItem,
            parentFolderName = parentFolderName,
        ),
        savedStateHandle = SavedStateHandle(),
        clock = Clock.systemUTC(),
        vaultRepository = vaultRepository,
        relayManager = mockk(),
        multiwardenActiveAccount = activeAccount,
        multiwardenCombinedVault = combinedVault,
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
