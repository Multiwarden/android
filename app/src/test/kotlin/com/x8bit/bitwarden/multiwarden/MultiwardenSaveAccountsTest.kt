package com.x8bit.bitwarden.multiwarden

import com.bitwarden.data.datasource.disk.base.FakeSharedPreferences
import com.x8bit.bitwarden.data.autofill.model.AutofillSaveItem
import com.x8bit.bitwarden.data.platform.manager.ResourceCacheManager
import io.mockk.every
import io.mockk.mockk
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class MultiwardenSaveAccountsTest {
    private val sharedPreferences = FakeSharedPreferences()
    private val settings = MultiwardenSettingsImpl(sharedPreferences = sharedPreferences)
    private val resourceCacheManager: ResourceCacheManager = mockk {
        every { domainExceptionSuffixes } returns emptyList()
        every { domainNormalSuffixes } returns listOf("com")
        every { domainWildCardSuffixes } returns emptyList()
    }
    private val saveAccounts = MultiwardenSaveAccounts(
        settings = settings,
        resourceCacheManager = resourceCacheManager,
        sharedPreferences = sharedPreferences,
        json = Json,
    )

    @Test
    fun `the account should be remembered for the whole website`() {
        remember(uri = "www.example.com/login", userId = "user1")

        assertEquals("user1", saveAccounts.accountFor(login(uri = "shop.example.com")))
        assertNull(saveAccounts.accountFor(login(uri = "elsewhere.com")))
    }

    @Test
    fun `the last used account should win`() {
        remember(uri = "example.com", userId = "user1")
        remember(uri = "example.com", userId = "user2")

        assertEquals("user2", saveAccounts.accountFor(login(uri = "example.com")))
    }

    @Test
    fun `apps should be told apart`() {
        remember(uri = "androidapp://com.example.one", userId = "user1")

        assertEquals("user1", saveAccounts.accountFor(login("androidapp://com.example.one")))
        assertNull(saveAccounts.accountFor(login("androidapp://com.example.two")))
    }

    @Test
    fun `websites should not be stored readably`() {
        remember(uri = "example.com", userId = "user1")

        assertFalse(
            sharedPreferences
                .getString("multiwarden_last_account_by_site", null)
                .orEmpty()
                .contains("example"),
        )
    }

    @Test
    fun `accounts that were removed from the device should be forgotten`() {
        remember(uri = "example.com", userId = "user1")
        saveAccounts.remember(
            saveItem = login(uri = "elsewhere.com"),
            userId = "user2",
            knownUserIds = setOf("user2"),
        )

        assertNull(saveAccounts.accountFor(login(uri = "example.com")))
    }

    @Test
    fun `nothing should be used for saving while that setting is off`() {
        remember(uri = "example.com", userId = "user1")
        settings.setRememberSaveAccount(isRemembered = false)

        assertNull(saveAccounts.accountFor(login(uri = "example.com")))

        // Autofill still uses it, until that is off too.
        assertEquals("user1", saveAccounts.lastAccountFor(uri = "https://www.example.com"))
        settings.setPreferLastUsedAccount(isPreferred = false)
        remember(uri = "elsewhere.com", userId = "user1")

        settings.setRememberSaveAccount(isRemembered = true)
        assertEquals("user1", saveAccounts.accountFor(login(uri = "example.com")))
        assertNull(saveAccounts.accountFor(login(uri = "elsewhere.com")))
    }

    private fun remember(uri: String, userId: String) {
        saveAccounts.remember(
            saveItem = login(uri = uri),
            userId = userId,
            knownUserIds = setOf("user1", "user2"),
        )
    }

    private fun login(uri: String) = AutofillSaveItem.Login(
        username = "user",
        password = "password",
        uri = uri,
    )
}
