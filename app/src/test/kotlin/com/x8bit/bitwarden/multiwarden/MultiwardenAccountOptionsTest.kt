package com.x8bit.bitwarden.multiwarden

import com.x8bit.bitwarden.data.auth.repository.model.UserState
import com.x8bit.bitwarden.ui.vault.feature.vault.util.initials
import com.x8bit.bitwarden.ui.vault.feature.vault.util.toAccountSummary
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class MultiwardenAccountOptionsTest {
    @Test
    fun `normalized should trim the name and drop an empty one`() {
        assertEquals("Work", MultiwardenAccountOptions(name = "  Work ").normalized().name)
        assertNull(MultiwardenAccountOptions(name = "   ").normalized().name)
        assertEquals(
            MULTIWARDEN_MAX_ACCOUNT_NAME_LENGTH,
            MultiwardenAccountOptions(name = "a".repeat(n = 60)).normalized().name?.length,
        )
    }

    @Test
    fun `withMultiwardenNames should name the accounts and their avatars`() {
        val userState = UserState(activeUserId = "1", accounts = listOf(ACCOUNT, OTHER))
            .withMultiwardenNames(
                accountOptions = mapOf("1" to MultiwardenAccountOptions(name = "Work")),
            )

        val (work, other) = userState.accounts
        assertEquals("Work", work.multiwardenLabel)
        assertEquals("WO", work.initials)
        assertEquals("Work", work.toAccountSummary(isActive = true).multiwardenLabel)
        assertEquals("other@example.com", other.multiwardenLabel)
        assertEquals("OT", other.initials)
    }

    @Test
    fun `multiwardenLabelAmong should tell accounts with the same name apart`() {
        val work = ACCOUNT.copy(multiwardenName = "Work")
        val otherWork = OTHER.copy(multiwardenName = "Work")

        assertEquals("Work", work.multiwardenLabelAmong(accounts = listOf(work, OTHER)))
        assertEquals(
            "Work (me@example.com)",
            work.multiwardenLabelAmong(accounts = listOf(work, otherWork)),
        )
        assertEquals(
            "me@example.com (${ACCOUNT.environment.label})",
            ACCOUNT.multiwardenLabelAmong(accounts = listOf(ACCOUNT, ACCOUNT.copy(userId = "3"))),
        )
    }
}

private val ACCOUNT = UserState.EMPTY_ACCOUNT.copy(userId = "1", email = "me@example.com")
private val OTHER = UserState.EMPTY_ACCOUNT.copy(userId = "2", email = "other@example.com")
