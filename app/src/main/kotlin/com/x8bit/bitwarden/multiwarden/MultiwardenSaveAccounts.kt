package com.x8bit.bitwarden.multiwarden

import android.content.SharedPreferences
import androidx.core.content.edit
import com.x8bit.bitwarden.data.autofill.model.AutofillSaveItem
import com.x8bit.bitwarden.data.platform.manager.ResourceCacheManager
import com.x8bit.bitwarden.data.platform.util.getDomainOrNull
import com.x8bit.bitwarden.data.platform.util.isAndroidApp
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.MessageDigest

private const val ACCOUNTS_KEY: String = "multiwarden_last_account_by_site"
private const val MAX_SITES: Int = 1000

/**
 * Multiwarden: remembers which account a new login for a website or app was last saved in, so
 * that the next one starts there. Off when "Remember which account to save to" is off.
 *
 * Websites and apps are stored as SHA-256 hashes, so there is no readable list of the ones you use.
 */
class MultiwardenSaveAccounts(
    private val settings: MultiwardenSettings,
    private val resourceCacheManager: ResourceCacheManager,
    private val sharedPreferences: SharedPreferences,
    private val json: Json,
) {
    /**
     * The user ID of the account last used for the website or app of [saveItem], or `null`.
     */
    fun accountFor(saveItem: AutofillSaveItem?): String? {
        if (!settings.rememberSaveAccountFlow.value) return null
        return saveItem?.siteKeyOrNull()?.let { readAccounts()[it] }
    }

    /**
     * Remembers that [saveItem] was saved in the account with the given [userId].
     *
     * @param knownUserIds The accounts on this device. What is remembered for others is dropped.
     */
    fun remember(saveItem: AutofillSaveItem?, userId: String, knownUserIds: Set<String>) {
        if (!settings.rememberSaveAccountFlow.value) return
        val siteKey = saveItem?.siteKeyOrNull() ?: return
        // The most recently used ones are at the end.
        val accounts = readAccounts()
            .filter { it.key != siteKey && it.value in knownUserIds }
            .plus(siteKey to userId)
            .entries
            .toList()
            .takeLast(n = MAX_SITES)
            .associate { it.key to it.value }
        sharedPreferences.edit { putString(ACCOUNTS_KEY, json.encodeToString(accounts)) }
    }

    private fun readAccounts(): Map<String, String> =
        try {
            sharedPreferences
                .getString(ACCOUNTS_KEY, null)
                ?.let { json.decodeFromString<Map<String, String>>(it) }
                .orEmpty()
        } catch (_: SerializationException) {
            emptyMap()
        }

    private fun AutofillSaveItem.siteKeyOrNull(): String? {
        val uri = (this as? AutofillSaveItem.Login)?.uri?.trim()?.lowercase() ?: return null
        val site = if (uri.isAndroidApp()) {
            uri
        } else {
            uri.getDomainOrNull(resourceCacheManager = resourceCacheManager) ?: return null
        }
        return MessageDigest
            .getInstance("SHA-256")
            .digest(site.toByteArray())
            .joinToString(separator = "") { "%02x".format(it) }
    }
}
