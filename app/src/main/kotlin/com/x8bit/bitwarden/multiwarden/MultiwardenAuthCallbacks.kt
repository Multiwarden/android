package com.x8bit.bitwarden.multiwarden

import com.bitwarden.ui.platform.manager.intent.model.AuthTabData

/**
 * The scheme that Bitwarden's servers use to send the result of a Duo, WebAuthn or SSO sign-in
 * back to Multiwarden, for every server.
 *
 * For Bitwarden's cloud (bitwarden.com, bitwarden.eu, bitwarden-gov.com), upstream uses https app
 * links such as `https://bitwarden.com/duo-callback`. Android only hands those links to an app
 * that the domain's Digital Asset Links list, and Bitwarden's list their own application ID, not
 * `com.multiwarden.android`. The sign-in tab then fails verification and the login ends in
 * "An error has occurred". Bitwarden's servers still accept the `bitwarden://` callbacks that
 * upstream uses for self-hosted servers, so Multiwarden uses those everywhere.
 */
const val MULTIWARDEN_CALLBACK_SCHEME: String = "bitwarden"

/**
 * The [AuthTabData] for a sign-in of the given [kind] ("duo", "webauthn" or "sso"):
 * `bitwarden://<kind>-callback`, whatever the server.
 */
fun multiwardenAuthTabData(kind: String): AuthTabData =
    AuthTabData.CustomScheme(callbackUrl = "$MULTIWARDEN_CALLBACK_SCHEME://$kind-callback")
