package com.x8bit.bitwarden.multiwarden

import com.bitwarden.data.datasource.disk.base.FakeSharedPreferences
import org.junit.jupiter.api.Assertions.assertEquals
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
    fun `remembering the save account should be on until it is turned off`() {
        val settings = MultiwardenSettingsImpl(sharedPreferences = sharedPreferences)
        assertTrue(settings.rememberSaveAccountFlow.value)

        settings.setRememberSaveAccount(isRemembered = false)

        assertFalse(
            MultiwardenSettingsImpl(sharedPreferences = sharedPreferences)
                .rememberSaveAccountFlow
                .value,
        )
    }

    @Test
    fun `the list options should be remembered`() {
        val settings = MultiwardenSettingsImpl(sharedPreferences = sharedPreferences)
        assertEquals(
            MultiwardenListOptions(
                itemSort = MultiwardenItemSort.NAME,
                areShortcutsShown = true,
            ),
            settings.listOptionsFlow.value,
        )
        val listOptions = MultiwardenListOptions(
            itemSort = MultiwardenItemSort.CREATED,
            areShortcutsShown = false,
        )

        settings.setListOptions(listOptions = listOptions)

        assertEquals(
            listOptions,
            MultiwardenSettingsImpl(sharedPreferences = sharedPreferences).listOptionsFlow.value,
        )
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
