package com.x8bit.bitwarden.multiwarden

/**
 * Multiwarden: matching for Settings → Autofill → Block autofill, the same rules as the browser
 * extension's blocked and excluded domains (spec: wildcard-domains).
 *
 * Bitwarden only blocks a URI that equals an entry exactly, so blocking `https://example.com`
 * left `https://login.example.com` and `http://example.com` alone. Multiwarden matches:
 *
 * - a website entry against the site's host and its subdomains, whatever the scheme (http or
 *   https). An entry with a path still has to match exactly;
 * - `*` as a wildcard in a website host or an app's package name, for example
 *   `https://*.internal.example.com`, `https://192.168.*` or `androidapp://com.example.*`.
 */
fun isBlockedAutofillUri(uri: String?, entries: List<String>): Boolean {
    if (uri == null) return false
    if (uri in entries) return true
    val target = parse(uri) ?: return false
    return entries.any { entry ->
        val blocked = parse(entry) ?: return@any false
        blocked.isApp == target.isApp && blocked.matches(target)
    }
}

/**
 * Multiwarden: whether [entry] uses the `*` wildcard.
 */
fun isBlockedUriPattern(entry: String): Boolean = entry.contains(char = '*')

private const val APP_SCHEME = "androidapp://"

private data class ParsedUri(
    val isApp: Boolean,
    val host: String,
    val hasPath: Boolean,
)

private fun parse(uri: String): ParsedUri? {
    val lower = uri.trim().lowercase()
    val isApp = lower.startsWith(APP_SCHEME)
    val rest = when {
        isApp -> lower.removePrefix(APP_SCHEME)
        lower.startsWith("https://") -> lower.removePrefix("https://")
        lower.startsWith("http://") -> lower.removePrefix("http://")
        else -> return null
    }
    val pathStart = rest.indexOf(char = '/')
    val host = (if (pathStart >= 0) rest.substring(0, pathStart) else rest).substringBefore(':')
    if (host.isEmpty()) return null
    val path = if (pathStart >= 0) rest.substring(pathStart) else ""
    return ParsedUri(isApp = isApp, host = host, hasPath = path.isNotEmpty() && path != "/")
}

private fun ParsedUri.matches(target: ParsedUri): Boolean {
    if (hasPath) return false
    return when {
        isBlockedUriPattern(host) -> host.toWildcardRegex().matches(target.host)
        isApp -> host == target.host
        else -> target.host == host || target.host.endsWith(suffix = ".$host")
    }
}

private fun String.toWildcardRegex(): Regex =
    split("*").joinToString(separator = ".*") { Regex.escape(it) }.toRegex()
