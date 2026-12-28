package com.x8bit.bitwarden.multiwarden

import com.bitwarden.data.datasource.disk.base.FakeSharedPreferences
import com.bitwarden.data.repository.model.Environment
import com.bitwarden.data.repository.util.baseIconUrl
import com.x8bit.bitwarden.data.vault.datasource.sdk.model.createMockCipherListView
import com.x8bit.bitwarden.data.vault.datasource.sdk.model.createMockDecryptCipherListResult
import com.x8bit.bitwarden.data.vault.repository.model.VaultData
import com.x8bit.bitwarden.ui.vault.feature.itemlisting.model.ListingItemOverflowAction.VaultAction
import com.x8bit.bitwarden.ui.vault.feature.util.toOverflowActions
import com.x8bit.bitwarden.ui.vault.feature.vault.VaultState
import com.x8bit.bitwarden.ui.vault.feature.vault.model.VaultFilterType
import com.x8bit.bitwarden.ui.vault.feature.vault.util.toViewState
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MultiwardenArchiveTest {
    private val settings = MultiwardenSettingsImpl(sharedPreferences = FakeSharedPreferences())

    @AfterEach
    fun tearDown() {
        MultiwardenArchive.arePremiumNoticesHidden = false
        MultiwardenArchive.isOwnerPremium = emptyMap()
    }

    @Test
    fun `archiving should be offered without Premium until the notices are hidden`() {
        assertTrue(MultiwardenArchive.isOffered(isPremium = false))

        settings.setHidePremiumNotices(isHidden = true)

        assertFalse(MultiwardenArchive.isOffered(isPremium = false))
        assertTrue(MultiwardenArchive.isOffered(isPremium = true))
    }

    @Test
    fun `hidden notices should be remembered`() {
        val sharedPreferences = FakeSharedPreferences()
        MultiwardenSettingsImpl(sharedPreferences = sharedPreferences)
            .setHidePremiumNotices(isHidden = true)
        MultiwardenArchive.arePremiumNoticesHidden = false

        val restarted = MultiwardenSettingsImpl(sharedPreferences = sharedPreferences)

        assertFalse(MultiwardenArchive.isOffered(isPremium = false))
        assertTrue(restarted.listOptionsFlow.value.arePremiumNoticesHidden)
    }

    @Test
    fun `the menu of an item should follow its own account`() {
        MultiwardenArchive.isOwnerPremium = mapOf("mockId-1" to false, "mockId-2" to true)
        assertTrue(hasArchiveAction(number = 1, isPremiumUser = true))

        settings.setHidePremiumNotices(isHidden = true)

        listOf(true, false).forEach { isActivePremium ->
            assertFalse(hasArchiveAction(number = 1, isPremiumUser = isActivePremium))
            assertTrue(hasArchiveAction(number = 2, isPremiumUser = isActivePremium))
            // Not in the combined vault.
            assertEquals(
                isActivePremium,
                hasArchiveAction(number = 3, isPremiumUser = isActivePremium),
            )
        }
    }

    @Test
    fun `an archived item should still be possible to unarchive`() {
        settings.setHidePremiumNotices(isHidden = true)

        assertTrue(
            createMockCipherListView(number = 1, isArchived = true)
                .toOverflowActions(hasMasterPassword = true, isPremiumUser = false)
                .any { it is VaultAction.UnarchiveClick },
        )
    }

    @Test
    fun `the vault should leave out an archive that only leads to an upgrade`() {
        assertTrue(isArchiveShown(isPremium = false, isArchived = false))

        settings.setHidePremiumNotices(isHidden = true)

        assertFalse(isArchiveShown(isPremium = false, isArchived = false))
        // Items archived while the account had Premium.
        assertTrue(isArchiveShown(isPremium = false, isArchived = true))
        assertTrue(isArchiveShown(isPremium = true, isArchived = false))
    }

    private fun hasArchiveAction(number: Int, isPremiumUser: Boolean): Boolean =
        createMockCipherListView(number = number)
            .toOverflowActions(hasMasterPassword = true, isPremiumUser = isPremiumUser)
            .any { it is VaultAction.ArchiveClick }

    private fun isArchiveShown(isPremium: Boolean, isArchived: Boolean): Boolean {
        val viewState = VaultData(
            decryptCipherListResult = createMockDecryptCipherListResult(
                number = 1,
                successes = listOf(
                    createMockCipherListView(number = 1),
                    createMockCipherListView(number = 2, isArchived = isArchived),
                ),
            ),
            collectionViewList = emptyList(),
            folderViewList = emptyList(),
            sendViewList = emptyList(),
        )
            .toViewState(
                isPremium = isPremium,
                vaultFilterType = VaultFilterType.AllVaults,
                isIconLoadingDisabled = false,
                baseIconUrl = Environment.Prod.Us.baseIconUrl,
                hasMasterPassword = true,
                restrictItemTypesPolicyOrgIds = emptyList(),
                validTotpIds = emptySet(),
                isNewItemTypesEnabled = false,
            )
        return (viewState as VaultState.ViewState.Content).isMultiwardenArchiveShown
    }
}
