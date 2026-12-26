package com.x8bit.bitwarden.multiwarden

import androidx.lifecycle.SavedStateHandle
import com.bitwarden.core.data.manager.model.FlagKey
import com.bitwarden.core.data.repository.model.DataState
import com.bitwarden.ui.platform.base.BaseViewModelTest
import com.bitwarden.ui.platform.resource.BitwardenString
import com.bitwarden.vault.FolderView
import com.x8bit.bitwarden.data.auth.repository.AuthRepository
import com.x8bit.bitwarden.data.auth.repository.model.UserState
import com.x8bit.bitwarden.data.platform.repository.model.UriMatchType
import com.x8bit.bitwarden.data.tools.generator.repository.util.FakeGeneratorRepository
import com.x8bit.bitwarden.data.vault.datasource.sdk.model.createMockDecryptCipherListResult
import com.x8bit.bitwarden.data.vault.datasource.sdk.model.createMockFolderView
import com.x8bit.bitwarden.data.vault.repository.VaultRepository
import com.x8bit.bitwarden.data.vault.repository.model.VaultData
import com.x8bit.bitwarden.ui.platform.feature.vaultunlocked.VaultUnlockedGraph
import com.x8bit.bitwarden.ui.vault.feature.addedit.VaultAddEditAction
import com.x8bit.bitwarden.ui.vault.feature.addedit.VaultAddEditState
import com.x8bit.bitwarden.ui.vault.feature.addedit.VaultAddEditViewModel
import com.x8bit.bitwarden.ui.vault.model.VaultAddEditType
import com.x8bit.bitwarden.ui.vault.model.VaultItemCipherType
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.Clock

/**
 * Tests choosing the account of a new item in Bitwarden's add screen.
 */
class MultiwardenNewItemAccountTest : BaseViewModelTest() {
    private val mutableUserStateFlow = MutableStateFlow<UserState?>(userState(HOME_USER_ID))
    private val authRepository: AuthRepository = mockk {
        every { userStateFlow } returns mutableUserStateFlow
    }
    private val mutableVaultDataStateFlow =
        MutableStateFlow<DataState<VaultData>>(vaultData(folderNumber = 1))
    private val vaultRepository: VaultRepository = mockk {
        every { vaultDataStateFlow } returns mutableVaultDataStateFlow
        every { totpCodeFlow } returns emptyFlow()
        every { foldersStateFlow } returns
            MutableStateFlow<DataState<List<FolderView>>>(DataState.Loading)
    }
    private val activeAccount: MultiwardenActiveAccount = mockk(relaxed = true) {
        every { newItemAccounts(isAutofillSave = false) } returns ACCOUNTS
        every { hold(holder = any(), userId = OTHER_USER_ID) } answers {
            mutableUserStateFlow.value = userState(OTHER_USER_ID)
            mutableVaultDataStateFlow.value = vaultData(folderNumber = 2)
            true
        }
    }

    @Test
    fun `choosing an account should load its folders and forget the chosen folder`() {
        val viewModel = createViewModel()
        assertEquals(ACCOUNTS, viewModel.stateFlow.value.multiwardenAccounts)
        viewModel.trySendAction(VaultAddEditAction.Common.NameTextChange(name = "New"))
        viewModel.trySendAction(VaultAddEditAction.Common.FolderChange(folderId = "mockId-1"))
        assertEquals("mockId-1", viewModel.common.selectedFolderId)

        viewModel.trySendAction(
            VaultAddEditAction.Common.MultiwardenAccountSelect(userId = OTHER_USER_ID),
        )

        assertEquals(
            OTHER_USER_ID,
            viewModel.stateFlow.value.multiwardenAccounts?.selectedUserId,
        )
        assertEquals("New", viewModel.common.name)
        assertNull(viewModel.common.selectedFolderId)
        assertEquals(
            listOf(null, "mockId-2"),
            viewModel.common.availableFolders.map { it.id },
        )
    }

    @Test
    fun `an account that can't be used should not be chosen`() {
        every { activeAccount.hold(holder = any(), userId = OTHER_USER_ID) } returns false
        val viewModel = createViewModel()

        viewModel.trySendAction(
            VaultAddEditAction.Common.MultiwardenAccountSelect(userId = OTHER_USER_ID),
        )

        assertEquals(ACCOUNTS, viewModel.stateFlow.value.multiwardenAccounts)
    }

    @Test
    fun `a new item should start in the account of the folder it is added from`() {
        val savedStateHandle = SavedStateHandle()

        createViewModel(savedStateHandle = savedStateHandle)

        verify { activeAccount.holdOwnerOf(savedStateHandle, null, "folderId", null) }
    }

    private val VaultAddEditViewModel.common: VaultAddEditState.ViewState.Content.Common
        get() = (stateFlow.value.viewState as VaultAddEditState.ViewState.Content).common

    private fun createViewModel(
        savedStateHandle: SavedStateHandle = SavedStateHandle(),
    ): VaultAddEditViewModel = VaultAddEditViewModel(
        route = VaultUnlockedGraph.VaultAddEditRoute(
            vaultAddEditType = VaultAddEditType.AddItem(),
            vaultItemCipherType = VaultItemCipherType.LOGIN,
            selectedFolderId = "folderId",
        ),
        savedStateHandle = savedStateHandle,
        featureFlagManager = mockk {
            every { getFeatureFlag(any<FlagKey<Boolean>>()) } returns false
            every { getFeatureFlagFlow(any<FlagKey<Boolean>>()) } returns emptyFlow()
        },
        generatorRepository = FakeGeneratorRepository(),
        cardScanManager = mockk { every { cardScanResultFlow } returns emptyFlow() },
        buildInfoManager = mockk { every { isFdroid } returns true },
        snackbarRelayManager = mockk {
            every { getSnackbarDataFlow(relay = any(), relays = anyVararg()) } returns emptyFlow()
        },
        toastManager = mockk(),
        authRepository = authRepository,
        clipboardManager = mockk(),
        policyManager = mockk { every { getActivePolicies(type = any()) } returns emptyList() },
        vaultRepository = vaultRepository,
        bitwardenCredentialManager = mockk(),
        settingsRepository = mockk {
            every { initialAutofillDialogShown } returns true
            every { defaultUriMatchType } returns UriMatchType.DOMAIN
        },
        specialCircumstanceManager = mockk { every { specialCircumstance } returns null },
        resourceManager = mockk {
            every { getString(BitwardenString.folder_none) } returns "No Folder"
        },
        clock = Clock.systemUTC(),
        organizationEventManager = mockk(),
        networkConnectionManager = mockk(),
        firstTimeActionManager = mockk {
            every { shouldShowAddLoginCoachMarkFlow } returns emptyFlow()
        },
        environmentRepository = mockk(),
        premiumStateManager = mockk(),
        multiwardenActiveAccount = activeAccount,
    )
}

private const val HOME_USER_ID = "home"
private const val OTHER_USER_ID = "other"
private val ACCOUNTS = MultiwardenNewItemAccounts(
    accounts = listOf(HOME_USER_ID, OTHER_USER_ID).map {
        MultiwardenNewItemAccounts.Account(userId = it, label = it)
    },
    selectedUserId = HOME_USER_ID,
)

private fun userState(activeUserId: String): UserState = UserState(
    activeUserId = activeUserId,
    accounts = listOf(HOME_USER_ID, OTHER_USER_ID).map {
        UserState.EMPTY_ACCOUNT.copy(userId = it, isLoggedIn = true, isVaultUnlocked = true)
    },
)

private fun vaultData(folderNumber: Int): DataState<VaultData> = DataState.Loaded(
    VaultData(
        decryptCipherListResult = createMockDecryptCipherListResult(number = 1),
        collectionViewList = emptyList(),
        folderViewList = listOf(createMockFolderView(number = folderNumber)),
        sendViewList = emptyList(),
    ),
)
