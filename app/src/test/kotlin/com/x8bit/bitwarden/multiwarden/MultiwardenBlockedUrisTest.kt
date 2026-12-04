package com.x8bit.bitwarden.multiwarden

import com.x8bit.bitwarden.ui.platform.feature.settings.autofill.blockautofill.util.isValidPattern
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MultiwardenBlockedUrisTest {
    @Test
    fun `exact entries should still block`() {
        assertTrue(isBlockedAutofillUri("blockListedUri.com", listOf("blockListedUri.com")))
        assertTrue(isBlockedAutofillUri("https://example.com/a", listOf("https://example.com/a")))
    }

    @Test
    fun `nothing should be blocked without a uri or entries`() {
        assertFalse(isBlockedAutofillUri(null, listOf("https://example.com")))
        assertFalse(isBlockedAutofillUri("https://example.com", emptyList()))
    }

    @Test
    fun `a website entry should block its subdomains on either scheme`() {
        val entries = listOf("https://example.com")
        assertTrue(isBlockedAutofillUri("https://example.com", entries))
        assertTrue(isBlockedAutofillUri("http://example.com", entries))
        assertTrue(isBlockedAutofillUri("https://login.example.com", entries))
        assertTrue(isBlockedAutofillUri("https://EXAMPLE.com:8443", entries))
        assertFalse(isBlockedAutofillUri("https://badexample.com", entries))
        assertFalse(isBlockedAutofillUri("https://example.com.evil.net", entries))
        assertFalse(isBlockedAutofillUri("androidapp://example.com", entries))
    }

    @Test
    fun `an entry with a path should only block that exact uri`() {
        val entries = listOf("https://example.com/login")
        assertFalse(isBlockedAutofillUri("https://example.com", entries))
        assertFalse(isBlockedAutofillUri("https://example.com/other", entries))
    }

    @Test
    fun `wildcards should match hosts and package names`() {
        val entries = listOf(
            "https://*.internal.example.com",
            "https://192.168.*",
            "https://dev-*.example.org",
            "androidapp://com.example.*",
        )
        assertTrue(isBlockedAutofillUri("https://a.b.internal.example.com", entries))
        assertFalse(isBlockedAutofillUri("https://internal.example.com", entries))
        assertTrue(isBlockedAutofillUri("http://192.168.1.10", entries))
        assertTrue(isBlockedAutofillUri("https://dev-42.example.org", entries))
        assertFalse(isBlockedAutofillUri("https://prod.example.org", entries))
        assertTrue(isBlockedAutofillUri("androidapp://com.example.app", entries))
        assertFalse(isBlockedAutofillUri("androidapp://com.other.app", entries))
    }

    @Test
    fun `app entries should not block other apps that share a prefix`() {
        val entries = listOf("androidapp://com.example")
        assertTrue(isBlockedAutofillUri("androidapp://com.example", entries))
        assertFalse(isBlockedAutofillUri("androidapp://com.example.app", entries))
    }

    @Test
    fun `wildcard entries should pass the Block autofill dialog's validation`() {
        assertTrue("https://*.internal.example.com".isValidPattern())
        assertTrue("https://192.168.*".isValidPattern())
        assertTrue("androidapp://com.example.*".isValidPattern())
        assertFalse("https://*..com".isValidPattern())
    }
}
