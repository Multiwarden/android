package com.x8bit.bitwarden.multiwarden

import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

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
     * What the vault screens add to Bitwarden's lists.
     */
    val listOptionsFlow: StateFlow<MultiwardenListOptions>

    /**
     * Changes [listOptionsFlow].
     */
    fun setListOptions(listOptions: MultiwardenListOptions)

    /**
     * Whether autofill suggests the account last used for a website or app first. On by default.
     */
    val preferLastUsedAccountFlow: StateFlow<Boolean>

    /**
     * Turns suggesting the last used account first on or off.
     */
    fun setPreferLastUsedAccount(isPreferred: Boolean)

    /**
     * What the user chose for each account, by its user ID. Accounts with the defaults are not in
     * it.
     */
    val accountOptionsFlow: StateFlow<Map<String, MultiwardenAccountOptions>>

    /**
     * Changes what is chosen for the account with the given [userId].
     */
    fun setAccountOptions(userId: String, options: MultiwardenAccountOptions)
}

/**
 * The default [MultiwardenSettings], stored in the unencrypted shared preferences.
 */
@Suppress("TooManyFunctions")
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
        // Before the lists hear of it, as they read it while they are rebuilt.
        MultiwardenArchive.arePremiumNoticesHidden = isHidden
        mutableHidePremiumNoticesFlow.value = isHidden
        mutableListOptionsFlow.update { it.copy(arePremiumNoticesHidden = isHidden) }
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
            arePremiumNoticesHidden = mutableHidePremiumNoticesFlow.value,
        ),
    )

    override val listOptionsFlow: StateFlow<MultiwardenListOptions> =
        mutableListOptionsFlow.asStateFlow()

    override fun setListOptions(listOptions: MultiwardenListOptions) {
        sharedPreferences.edit { putString(KEY_ITEM_SORT, listOptions.itemSort.name) }
        mutableListOptionsFlow.value = listOptions
    }

    init {
        MultiwardenArchive.arePremiumNoticesHidden = mutableHidePremiumNoticesFlow.value
    }

    private val mutablePreferLastUsedAccountFlow = MutableStateFlow(
        sharedPreferences.getBoolean(KEY_PREFER_LAST_USED_ACCOUNT, true),
    )

    override val preferLastUsedAccountFlow: StateFlow<Boolean> =
        mutablePreferLastUsedAccountFlow.asStateFlow()

    override fun setPreferLastUsedAccount(isPreferred: Boolean) {
        sharedPreferences.edit { putBoolean(KEY_PREFER_LAST_USED_ACCOUNT, isPreferred) }
        mutablePreferLastUsedAccountFlow.value = isPreferred
    }

    private val mutableAccountOptionsFlow = MutableStateFlow(readAccountOptions())

    override val accountOptionsFlow: StateFlow<Map<String, MultiwardenAccountOptions>> =
        mutableAccountOptionsFlow.asStateFlow()

    @Synchronized
    override fun setAccountOptions(userId: String, options: MultiwardenAccountOptions) {
        val normalized = options.normalized()
        val others = mutableAccountOptionsFlow.value - userId
        val accountOptions = if (normalized == MultiwardenAccountOptions()) {
            others
        } else {
            others + (userId to normalized)
        }
        sharedPreferences.edit {
            putString(KEY_ACCOUNT_OPTIONS, json.encodeToString(accountOptions))
        }
        mutableAccountOptionsFlow.value = accountOptions
    }

    private fun readAccountOptions(): Map<String, MultiwardenAccountOptions> =
        try {
            sharedPreferences
                .getString(KEY_ACCOUNT_OPTIONS, null)
                ?.let { json.decodeFromString<Map<String, MultiwardenAccountOptions>>(it) }
                .orEmpty()
        } catch (_: SerializationException) {
            emptyMap()
        }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
        const val KEY_HIDE_PREMIUM_NOTICES = "multiwarden_hide_premium_notices"
        const val KEY_REMEMBER_SAVE_ACCOUNT = "multiwarden_remember_save_account"
        const val KEY_ITEM_SORT = "multiwarden_item_sort"
        const val KEY_PREFER_LAST_USED_ACCOUNT = "multiwarden_prefer_last_used_account"
        const val KEY_ACCOUNT_OPTIONS = "multiwarden_account_options"
    }
}
