package com.x8bit.bitwarden.multiwarden

import android.content.SharedPreferences
import androidx.core.content.edit
import com.x8bit.bitwarden.data.platform.manager.event.OrganizationEventManager
import com.x8bit.bitwarden.data.platform.manager.model.OrganizationEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Clock

private const val USED_AT_KEY: String = "multiwarden_last_used"
private const val MAX_ITEMS: Int = 1000

/**
 * Multiwarden: remembers on this device when items were last used, for the "Recently used" order.
 * Bitwarden's Android app doesn't keep this. Only item IDs and times are stored.
 */
class MultiwardenLastUsed(
    private val clock: Clock,
    private val sharedPreferences: SharedPreferences,
    private val json: Json,
) {
    private val mutableUsedAtFlow = MutableStateFlow(readUsedAt())

    /**
     * When items were last used, in milliseconds since 1970, by their ID.
     */
    val usedAtFlow: StateFlow<Map<String, Long>> = mutableUsedAtFlow.asStateFlow()

    /**
     * Remembers that the item with the given [cipherId] is used now.
     */
    @Synchronized
    fun markUsed(cipherId: String) {
        // The most recently used ones are at the end.
        val usedAt = (mutableUsedAtFlow.value - cipherId + (cipherId to clock.millis()))
            .entries
            .toList()
            .takeLast(n = MAX_ITEMS)
            .associate { it.key to it.value }
        sharedPreferences.edit { putString(USED_AT_KEY, json.encodeToString(usedAt)) }
        mutableUsedAtFlow.value = usedAt
    }

    private fun readUsedAt(): Map<String, Long> =
        try {
            sharedPreferences
                .getString(USED_AT_KEY, null)
                ?.let { json.decodeFromString<Map<String, Long>>(it) }
                .orEmpty()
        } catch (_: SerializationException) {
            emptyMap()
        }
}

/**
 * Multiwarden: an [OrganizationEventManager] that also remembers when items are used. Bitwarden
 * reports every use of an item to it, and it drops the ones no organization wants to know about.
 */
class MultiwardenEventManager(
    private val organizationEventManager: OrganizationEventManager,
    private val lastUsed: MultiwardenLastUsed,
) : OrganizationEventManager {
    override fun trackEvent(event: OrganizationEvent) {
        when (event) {
            is OrganizationEvent.CipherClientAutoFilled,
            is OrganizationEvent.CipherClientCopiedCardCode,
            is OrganizationEvent.CipherClientCopiedHiddenField,
            is OrganizationEvent.CipherClientCopiedPassword,
            is OrganizationEvent.CipherClientViewed,
            -> event.cipherId?.let { lastUsed.markUsed(cipherId = it) }

            else -> Unit
        }
        organizationEventManager.trackEvent(event = event)
    }
}
