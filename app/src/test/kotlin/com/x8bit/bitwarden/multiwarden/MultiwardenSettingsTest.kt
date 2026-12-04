package com.x8bit.bitwarden.multiwarden

import com.bitwarden.data.datasource.disk.base.FakeSharedPreferences
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MultiwardenSettingsTest {
    private val sharedPreferences = FakeSharedPreferences()

    @Test
    fun `hide premium notices should be off by default`() {
        val settings = MultiwardenSettingsImpl(sharedPreferences = sharedPreferences)
        assertFalse(settings.hidePremiumNoticesFlow.value)
    }

    @Test
    fun `hide premium notices should be remembered`() {
        MultiwardenSettingsImpl(sharedPreferences = sharedPreferences)
            .setHidePremiumNotices(isHidden = true)

        val settings = MultiwardenSettingsImpl(sharedPreferences = sharedPreferences)
        assertTrue(settings.hidePremiumNoticesFlow.value)

        settings.setHidePremiumNotices(isHidden = false)
        assertFalse(settings.hidePremiumNoticesFlow.value)
    }
}
