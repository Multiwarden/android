package com.x8bit.bitwarden.multiwarden

/**
 * Multiwarden: whether "Archive" is offered. Archiving needs Premium, so with "Hide Premium
 * notices" on it is left out for the items of accounts without it. Archived items stay reachable,
 * also after Premium has ended.
 *
 * An object, because Bitwarden builds its lists and menus in plain functions.
 */
object MultiwardenArchive {
    /**
     * Whether "Hide Premium notices" is on.
     */
    @Volatile
    var arePremiumNoticesHidden: Boolean = false

    /**
     * Whether the owner of each item in the combined vault has Premium, by item ID. Empty outside
     * the combined vault.
     */
    @Volatile
    var isOwnerPremium: Map<String, Boolean> = emptyMap()

    /**
     * Whether an account can be offered to archive its items.
     */
    fun isOffered(isPremium: Boolean): Boolean = isPremium || !arePremiumNoticesHidden

    /**
     * Whether archiving the item with the given [itemId] is offered. The item's own account
     * decides, or [isPremium] when it isn't in the combined vault.
     */
    fun isOffered(itemId: String, isPremium: Boolean): Boolean =
        isOffered(isPremium = isOwnerPremium[itemId] ?: isPremium)
}
