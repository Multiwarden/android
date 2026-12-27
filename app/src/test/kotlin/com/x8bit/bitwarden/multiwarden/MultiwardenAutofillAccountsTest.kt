package com.x8bit.bitwarden.multiwarden

import com.bitwarden.data.datasource.disk.base.FakeSharedPreferences
import com.x8bit.bitwarden.data.auth.repository.AuthRepository
import com.x8bit.bitwarden.data.auth.repository.model.UserState
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class MultiwardenAutofillAccountsTest {
    private val sharedPreferences = FakeSharedPreferences()
    private val settings = MultiwardenSettingsImpl(sharedPreferences = sharedPreferences)
    private val authRepository: AuthRepository = mockk {
        every { activeUserId } returns "1"
        every { userStateFlow } returns MutableStateFlow(
            UserState(
                activeUserId = "1",
                accounts = USER_IDS.map { UserState.EMPTY_ACCOUNT.copy(userId = it) },
            ),
        )
    }
    private val autofillAccounts = MultiwardenAutofillAccounts(
        authRepository = authRepository,
        settings = settings,
        saveAccounts = MultiwardenSaveAccounts(
            settings = settings,
            resourceCacheManager = mockk(),
            sharedPreferences = sharedPreferences,
            json = Json,
        ),
    )

    @Test
    fun `accounts should keep their order until one was used`() {
        assertEquals(USER_IDS, autofillAccounts.inOrder(userIds = USER_IDS, uri = APP))
    }

    @Test
    fun `the account last used in an app should come first there`() {
        autofillAccounts.rememberFill(uri = APP, userId = "3")

        assertEquals(listOf("3", "1", "2"), autofillAccounts.inOrder(USER_IDS, uri = APP))
        assertEquals(USER_IDS, autofillAccounts.inOrder(USER_IDS, uri = OTHER_APP))
        assertEquals(USER_IDS, autofillAccounts.inOrder(USER_IDS, uri = null))

        // Without another owner, the item was the active account's.
        autofillAccounts.rememberFill(uri = APP, userId = null)
        assertEquals(USER_IDS, autofillAccounts.inOrder(USER_IDS, uri = APP))
    }

    @Test
    fun `the last used account should not come first when that is off`() {
        autofillAccounts.rememberFill(uri = APP, userId = "3")

        settings.setPreferLastUsedAccount(isPreferred = false)

        assertEquals(USER_IDS, autofillAccounts.inOrder(USER_IDS, uri = APP))
    }

    @Test
    fun `an account that is left out should not be suggested, also when it was used last`() {
        autofillAccounts.rememberFill(uri = APP, userId = "3")

        settings.setAccountOptions("3", MultiwardenAccountOptions(isSuggested = false))

        assertEquals(listOf("1", "2"), autofillAccounts.inOrder(USER_IDS, uri = APP))
    }
}

private val USER_IDS = listOf("1", "2", "3")
private const val APP = "androidapp://com.example.one"
private const val OTHER_APP = "androidapp://com.example.two"
