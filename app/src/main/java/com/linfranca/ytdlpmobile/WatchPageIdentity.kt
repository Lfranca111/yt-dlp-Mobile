package com.linfranca.ytdlpmobile

import java.net.URI

/** Route evidence does not, by itself, establish the site's identity or playback protocol. */
internal object WatchPageIdentity {
    private val suffix = Regex("^/watch/[^/]+-(\\d+)(?:/|$)")
    private val prefix = Regex("^/watch/(\\d+)-[A-Za-z0-9][A-Za-z0-9_-]*(?:/ep-\\d+)?/?$")
    fun leadingId(path: String): String? = prefix.matchEntire(path)?.groupValues?.get(1)
    fun legacyMatches(path: String, domId: String?): Boolean =
        domId != null && domId in candidates(path)
    fun candidates(path: String): Set<String> =
        setOfNotNull(suffix.find(path)?.groupValues?.get(1), leadingId(path))
    fun currentAniBrowserRoute(raw: String): Boolean = runCatching {
        val url = URI(raw)
        url.scheme == "https" && url.userInfo == null && url.port == -1 &&
            WebsiteDomains.host(url.host) == "aniwaves.pro" && leadingId(url.path) != null
    }.getOrDefault(false)
}
