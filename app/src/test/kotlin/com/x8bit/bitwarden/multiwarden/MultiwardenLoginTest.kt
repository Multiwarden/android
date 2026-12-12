package com.x8bit.bitwarden.multiwarden

import com.bitwarden.data.repository.model.Environment
import com.x8bit.bitwarden.data.platform.repository.util.FakeEnvironmentRepository
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class MultiwardenLoginTest {

    @Test
    fun `email drops the spaces a keyboard adds`() {
        assertEquals("user@example.com", MultiwardenLogin.email(" user@example.com "))
    }

    @Test
    fun `useShownServer puts back the server the login screen shows`() {
        val environmentRepository = FakeEnvironmentRepository()
        environmentRepository.environment = Environment.Prod.Eu

        MultiwardenLogin.useShownServer(environmentRepository, Environment.Prod.Us)

        assertEquals(Environment.Prod.Us, environmentRepository.environment)
    }

    @Test
    fun `errorWithServer names the identity server`() {
        assertEquals(
            "Username or password is incorrect. Try again. (identity.bitwarden.com)",
            MultiwardenLogin.errorWithServer(
                message = "Username or password is incorrect. Try again.",
                server = Environment.Prod.Us,
            ),
        )
    }
}
