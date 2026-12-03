package com.x8bit.bitwarden.multiwarden

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MultiwardenAutofillBlockListTest {

    @Test
    fun `isMultiwardenPackage matches every Multiwarden build`() {
        assertTrue(isMultiwardenPackage(packageName = "com.multiwarden.android"))
        assertTrue(isMultiwardenPackage(packageName = "com.multiwarden.android.beta"))
        assertTrue(isMultiwardenPackage(packageName = "com.multiwarden.android.dev"))
    }

    @Test
    fun `isMultiwardenPackage does not match other apps`() {
        assertFalse(isMultiwardenPackage(packageName = null))
        assertFalse(isMultiwardenPackage(packageName = "com.multiwarden.androidx"))
        assertFalse(isMultiwardenPackage(packageName = "com.android.chrome"))
    }

    @Test
    fun `isMultiwardenAppUri matches only Multiwarden app URIs`() {
        assertTrue(isMultiwardenAppUri(uri = "androidapp://com.multiwarden.android"))
        assertTrue(isMultiwardenAppUri(uri = "androidapp://com.multiwarden.android.beta"))
        assertFalse(isMultiwardenAppUri(uri = "https://com.multiwarden.android"))
        assertFalse(isMultiwardenAppUri(uri = "androidapp://com.android.chrome"))
        assertFalse(isMultiwardenAppUri(uri = null))
    }
}
