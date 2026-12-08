package com.x8bit.bitwarden.multiwarden

import com.bitwarden.data.repository.model.Environment
import com.bitwarden.ui.platform.manager.intent.model.AuthTabData
import com.x8bit.bitwarden.data.platform.util.appLinksScheme
import com.x8bit.bitwarden.data.platform.util.duoAuthTabData
import com.x8bit.bitwarden.data.platform.util.ssoAuthTabData
import com.x8bit.bitwarden.data.platform.util.webAuthnAuthTabData
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class MultiwardenAuthCallbacksTest {

    @Test
    fun `cloud servers use the bitwarden scheme callbacks`() {
        listOf(Environment.Prod.Us, Environment.Prod.Eu, Environment.Prod.FedRamp).forEach {
            assertEquals(
                AuthTabData.CustomScheme(callbackUrl = "bitwarden://duo-callback"),
                it.duoAuthTabData,
            )
            assertEquals(
                AuthTabData.CustomScheme(callbackUrl = "bitwarden://webauthn-callback"),
                it.webAuthnAuthTabData,
            )
            assertEquals(
                AuthTabData.CustomScheme(callbackUrl = "bitwarden://sso-callback"),
                it.ssoAuthTabData,
            )
            assertEquals("bitwarden", it.appLinksScheme)
        }
    }
}
