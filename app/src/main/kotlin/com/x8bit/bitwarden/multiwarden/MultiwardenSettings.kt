package com.x8bit.bitwarden.multiwarden

import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Multiwarden: settings that only exist in Multiwarden (Settings → Multiwarden). They are the
 * same for every account on the device, like the browser extension's and the desktop app's.
 */
interface MultiwardenSettings {
    /**
     * Whether Premium upgrade cards, banners and the Plan row are hidden. Off by default.
     */
    val hidePremiumNoticesFlow: StateFlow<Boolean>

    /**
     * Turns hiding Premium notices on or off.
     */
    fun setHidePremiumNotices(isHidden: Boolean)
}

/**
 * The default [MultiwardenSettings], stored in the unencrypted shared preferences.
 */
class MultiwardenSettingsImpl(
    private val sharedPreferences: SharedPreferences,
) : MultiwardenSettings {
    private val mutableHidePremiumNoticesFlow = MutableStateFlow(
        sharedPreferences.getBoolean(KEY_HIDE_PREMIUM_NOTICES, false),
    )

    override val hidePremiumNoticesFlow: StateFlow<Boolean> =
        mutableHidePremiumNoticesFlow.asStateFlow()

    override fun setHidePremiumNotices(isHidden: Boolean) {
        sharedPreferences.edit { putBoolean(KEY_HIDE_PREMIUM_NOTICES, isHidden) }
        mutableHidePremiumNoticesFlow.value = isHidden
    }

    private companion object {
        const val KEY_HIDE_PREMIUM_NOTICES = "multiwarden_hide_premium_notices"
    }
}
