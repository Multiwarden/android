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
 * Multiwarden: remembers which account was last used for a website or app, to save or to fill in
 * a login. New logins start in that account ("Remember which account to save to") and autofill
 * suggests its items first ("Suggest the last used account first"). Nothing is remembered while
 * both are off.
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
        return saveItem?.uriOrNull()?.let { lastAccountFor(uri = it) }
    }

    /**
     * The user ID of the account last used for the website or app at [uri], or `null`.
     */
    fun lastAccountFor(uri: String): String? = uri.siteKeyOrNull()?.let { readAccounts()[it] }

    /**
     * Remembers that [saveItem] was saved in the account with the given [userId].
     *
     * @param knownUserIds The accounts on this device. What is remembered for others is dropped.
     */
    fun remember(saveItem: AutofillSaveItem?, userId: String, knownUserIds: Set<String>) {
        rememberUri(
            uri = saveItem?.uriOrNull() ?: return,
            userId = userId,
            knownUserIds = knownUserIds,
        )
    }

    /**
     * Remembers that the account with the given [userId] was used for the website or app at [uri].
     *
     * @param knownUserIds The accounts on this device. What is remembered for others is dropped.
     */
    @Synchronized
    fun rememberUri(uri: String, userId: String, knownUserIds: Set<String>) {
        if (!settings.rememberSaveAccountFlow.value && !settings.preferLastUsedAccountFlow.value) {
            return
        }
        val siteKey = uri.siteKeyOrNull() ?: return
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

    private fun AutofillSaveItem.uriOrNull(): String? = (this as? AutofillSaveItem.Login)?.uri

    private fun String.siteKeyOrNull(): String? {
        val uri = trim().lowercase()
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
