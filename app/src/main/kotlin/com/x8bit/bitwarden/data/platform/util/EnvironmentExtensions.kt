package com.x8bit.bitwarden.data.platform.util

import com.bitwarden.data.datasource.disk.model.EnvironmentUrlDataJson
import com.bitwarden.data.repository.model.Environment
import com.bitwarden.ui.platform.manager.intent.model.AuthTabData
import com.x8bit.bitwarden.multiwarden.MULTIWARDEN_CALLBACK_SCHEME
import com.x8bit.bitwarden.multiwarden.multiwardenAuthTabData

/**
 * Creates the appropriate Duo [AuthTabData] for the given [EnvironmentUrlDataJson].
 */
val Environment.duoAuthTabData: AuthTabData get() = authTabData(kind = "duo")

/**
 * Creates the appropriate WebAuthn [AuthTabData] for the given [EnvironmentUrlDataJson].
 */
val Environment.webAuthnAuthTabData: AuthTabData get() = authTabData(kind = "webauthn")

/**
 * Creates the appropriate SSO [AuthTabData] for the given [EnvironmentUrlDataJson].
 */
val Environment.ssoAuthTabData: AuthTabData get() = authTabData(kind = "sso")

// Multiwarden: the bitwarden:// callback for every server, because Bitwarden's cloud app links
// only open Bitwarden's own app (see MultiwardenAuthCallbacks.kt).
private fun Environment.authTabData(
    kind: String,
): AuthTabData = multiwardenAuthTabData(kind = kind)

/**
 * Returns the scheme used for app-links within the app.
 */
val Environment.appLinksScheme: String
    // Multiwarden: the bitwarden:// callback for every server (see MultiwardenAuthCallbacks.kt).
    get() = MULTIWARDEN_CALLBACK_SCHEME
