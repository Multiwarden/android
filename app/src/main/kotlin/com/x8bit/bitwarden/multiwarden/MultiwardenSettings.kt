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

    /**
     * Whether a new login starts in the account last used for its website. On by default.
     */
    val rememberSaveAccountFlow: StateFlow<Boolean>

    /**
     * Turns remembering the save account on or off.
     */
    fun setRememberSaveAccount(isRemembered: Boolean)

    /**
     * What the vault screens add to Bitwarden's lists. The shortcuts are shown by default.
     */
    val listOptionsFlow: StateFlow<MultiwardenListOptions>

    /**
     * Changes [listOptionsFlow].
     */
    fun setListOptions(listOptions: MultiwardenListOptions)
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

    private val mutableRememberSaveAccountFlow = MutableStateFlow(
        sharedPreferences.getBoolean(KEY_REMEMBER_SAVE_ACCOUNT, true),
    )

    override val rememberSaveAccountFlow: StateFlow<Boolean> =
        mutableRememberSaveAccountFlow.asStateFlow()

    override fun setRememberSaveAccount(isRemembered: Boolean) {
        sharedPreferences.edit { putBoolean(KEY_REMEMBER_SAVE_ACCOUNT, isRemembered) }
        mutableRememberSaveAccountFlow.value = isRemembered
    }

    private val mutableListOptionsFlow = MutableStateFlow(
        MultiwardenListOptions(
            itemSort = sharedPreferences
                .getString(KEY_ITEM_SORT, null)
                .let { name -> MultiwardenItemSort.entries.firstOrNull { it.name == name } }
                ?: MultiwardenItemSort.NAME,
            areShortcutsShown = sharedPreferences.getBoolean(KEY_FOLDER_SHORTCUTS, true),
        ),
    )

    override val listOptionsFlow: StateFlow<MultiwardenListOptions> =
        mutableListOptionsFlow.asStateFlow()

    override fun setListOptions(listOptions: MultiwardenListOptions) {
        sharedPreferences.edit {
            putString(KEY_ITEM_SORT, listOptions.itemSort.name)
            putBoolean(KEY_FOLDER_SHORTCUTS, listOptions.areShortcutsShown)
        }
        mutableListOptionsFlow.value = listOptions
    }

    private companion object {
        const val KEY_HIDE_PREMIUM_NOTICES = "multiwarden_hide_premium_notices"
        const val KEY_REMEMBER_SAVE_ACCOUNT = "multiwarden_remember_save_account"
        const val KEY_ITEM_SORT = "multiwarden_item_sort"
        const val KEY_FOLDER_SHORTCUTS = "multiwarden_folder_shortcuts"
    }
}
