package com.x8bit.bitwarden.data.platform.datasource.network.util

import android.os.Build
import com.x8bit.bitwarden.BuildConfig

/**
 * The value used for the 'user-agent' headers.
 */
@Suppress("MaxLineLength")
val HEADER_VALUE_USER_AGENT: String =
    // Multiwarden: the Bitwarden version, not Multiwarden's (see MULTIWARDEN_BITWARDEN_VERSION).
    "Bitwarden_Mobile/${BuildConfig.MULTIWARDEN_BITWARDEN_VERSION} (${BuildConfig.BUILD_TYPE}/${BuildConfig.FLAVOR}) (Android ${Build.VERSION.RELEASE}; SDK ${Build.VERSION.SDK_INT}; Model ${Build.MODEL})"

/**
 * The value used for the 'bitwarden-client-name' headers.
 */
const val HEADER_VALUE_CLIENT_NAME: String = "mobile"

// Multiwarden: send the Bitwarden version, as the official app does. Bitwarden's cloud filters
// prelogin requests on the client headers and can answer an unexpected client with default KDF
// settings instead of the account's. The password hash is then wrong, and the login fails with
// "Username or password is incorrect". Multiwarden's four-part version (2026.11.1.5) is not one
// Bitwarden ships. Self-hosted servers ignore the difference.
/**
 * The value used for the 'bitwarden-client-version' headers.
 */
const val HEADER_VALUE_CLIENT_VERSION: String = BuildConfig.MULTIWARDEN_BITWARDEN_VERSION
