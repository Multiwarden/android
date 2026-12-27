package com.x8bit.bitwarden.multiwarden

import com.bitwarden.core.data.manager.dispatcher.FakeDispatcherManager
import com.x8bit.bitwarden.data.auth.datasource.sdk.model.PasswordStrength
import com.x8bit.bitwarden.data.auth.repository.AuthRepository
import com.x8bit.bitwarden.data.auth.repository.model.BreachCountResult
import com.x8bit.bitwarden.data.auth.repository.model.PasswordStrengthResult
import com.x8bit.bitwarden.data.vault.datasource.sdk.model.createMockCipherView
import com.x8bit.bitwarden.data.vault.datasource.sdk.model.createMockLoginView
import com.x8bit.bitwarden.data.vault.datasource.sdk.model.createMockUriView
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.Instant

class MultiwardenHealthReportTest {
    private val authRepository: AuthRepository = mockk {
        every { getPasswordStrength(email = any(), password = any()) } returns
            PasswordStrengthResult.Success(passwordStrength = PasswordStrength.LEVEL_4)
        every { getPasswordStrength(email = any(), password = "weak") } returns
            PasswordStrengthResult.Success(passwordStrength = PasswordStrength.LEVEL_2)
        coEvery { getPasswordBreachCount(password = any()) } returns
            BreachCountResult.Success(breachCount = 0)
        coEvery { getPasswordBreachCount(password = "leaked") } returns
            BreachCountResult.Success(breachCount = 5)
    }
    private val checker = MultiwardenHealthChecker(
        authRepository = authRepository,
        dispatcherManager = FakeDispatcherManager(),
    )

    @Test
    fun `each login should be listed once, under its most serious risk`() = runTest {
        val report = checker.check(
            ciphers = listOf(
                login(id = "a", site = "one.com", password = "leaked"),
                login(id = "b", site = "two.com", password = "leaked"),
                login(id = "c", site = "three.com", password = "weak"),
                login(id = "d", site = "four.com", password = "shared"),
                login(id = "e", site = "five.com", password = "shared", userId = "other"),
                login(id = "f", site = "six.com", password = "fine"),
            ),
        )

        assertEquals(6, report?.totalCount)
        assertEquals(5, report?.atRiskCount)
        assertEquals(
            mapOf(
                PasswordRisk.EXPOSED to listOf("a", "b"),
                PasswordRisk.WEAK to listOf("c"),
                PasswordRisk.REUSED to listOf("d", "e"),
            ),
            report?.atRisk?.mapValues { (_, logins) -> logins.map { it.cipher.id } },
        )
    }

    @Test
    fun `copies of one login should not count as a reused password`() = runTest {
        val report = checker.check(
            ciphers = listOf(
                login(id = "a", site = "one.com", password = "same"),
                login(id = "b", site = "one.com", password = "same"),
                login(id = "c", site = "one.com", password = "same", userId = "other"),
            ),
        )

        assertEquals(0, report?.atRiskCount)
    }

    @Test
    fun `there should be no report when a password could not be checked`() = runTest {
        coEvery { authRepository.getPasswordBreachCount(password = "offline") } returns
            BreachCountResult.Error(error = Throwable("Fail"))
        val fine = login(id = "a", site = "one.com", password = "fine")
        val offline = login(id = "b", site = "two.com", password = "offline")

        assertNull(checker.check(ciphers = listOf(fine, offline)))

        coEvery { authRepository.getPasswordBreachCount(password = "offline") } returns
            BreachCountResult.Success(breachCount = 0)
        assertEquals(2, checker.check(ciphers = listOf(fine, offline))?.totalCount)
        // What was already known is not looked up again.
        coVerify(exactly = 1) { authRepository.getPasswordBreachCount(password = "fine") }
    }

    @Test
    fun `a changed login should be checked again`() = runTest {
        checker.check(ciphers = listOf(login(id = "a", site = "one.com", password = "old")))
        checker.check(
            ciphers = listOf(
                login(id = "a", site = "one.com", password = "new", revised = NOW.plusSeconds(1)),
            ),
        )

        coVerify(exactly = 1) { authRepository.getPasswordBreachCount(password = "old") }
        coVerify(exactly = 1) { authRepository.getPasswordBreachCount(password = "new") }
    }

    @Test
    fun `only personal logins with a password outside the trash should be checked`() {
        val login = login(id = "a", site = "one.com", password = "fine")
        assertEquals(
            listOf(login),
            listOf(
                login,
                login.copy(cipher = login.cipher.copy(organizationId = "organizationId")),
                login.copy(cipher = login.cipher.copy(deletedDate = NOW)),
                login(id = "b", site = "one.com", password = ""),
            )
                .healthLogins(),
        )
    }
}

private val NOW: Instant = Instant.parse("2026-12-01T00:00:00Z")

private fun login(
    id: String,
    site: String,
    password: String,
    userId: String = "user",
    revised: Instant = NOW,
) = OwnedCipher(
    userId = userId,
    cipher = createMockCipherView(
        number = 1,
        organizationId = null,
        login = createMockLoginView(
            number = 1,
            uris = listOf(createMockUriView(number = 1, uri = "https://$site")),
            username = "me",
        )
            .copy(password = password),
    )
        .copy(id = id, name = id, deletedDate = null, revisionDate = revised),
)
