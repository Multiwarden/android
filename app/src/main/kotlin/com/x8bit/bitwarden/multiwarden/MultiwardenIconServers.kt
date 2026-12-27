package com.x8bit.bitwarden.multiwarden

/**
 * Multiwarden: the icon server of each item's own account. Bitwarden asks the active account's
 * server for the icons of the websites in the list, which would tell that server about the
 * websites of the other accounts in the combined vault.
 *
 * An object, because Bitwarden builds its lists in plain functions.
 */
object MultiwardenIconServers {
    @Volatile
    private var urls: Map<String, String> = emptyMap()

    /**
     * Replaces the known servers with [urls], by item ID. Empty outside the combined vault.
     */
    fun set(urls: Map<String, String>) {
        this.urls = urls
    }

    /**
     * The server for the item with the given [itemId], or [baseIconUrl] when it isn't in the
     * combined vault.
     */
    fun urlFor(itemId: String?, baseIconUrl: String): String =
        itemId?.let { urls[it] } ?: baseIconUrl
}
