package com.x8bit.bitwarden.multiwarden

/**
 * Multiwarden's own package name. Debug and beta builds add a suffix to it.
 */
private const val MULTIWARDEN_PACKAGE_PREFIX: String = "com.multiwarden.android"

/**
 * The android app URI scheme, as used by the autofill parser.
 */
private const val ANDROID_APP_SCHEME: String = "androidapp://"

/**
 * Multiwarden: returns true when [packageName] is Multiwarden itself (any build), so autofill
 * never offers to fill Multiwarden's own screens, such as its login and unlock fields.
 */
fun isMultiwardenPackage(packageName: String?): Boolean =
    packageName != null &&
        (packageName == MULTIWARDEN_PACKAGE_PREFIX ||
            packageName.startsWith(prefix = "$MULTIWARDEN_PACKAGE_PREFIX."))

/**
 * Multiwarden: returns true when [uri] is the android app URI of Multiwarden itself.
 */
fun isMultiwardenAppUri(uri: String?): Boolean =
    uri != null &&
        uri.startsWith(prefix = ANDROID_APP_SCHEME) &&
        isMultiwardenPackage(packageName = uri.removePrefix(ANDROID_APP_SCHEME))
