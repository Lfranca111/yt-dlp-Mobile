package com.linfranca.ytdlpmobile

import java.net.URI

/** Keep actual playlists ahead of optimistic response labels and media chunks. */
internal object BrowserCandidatePolicy {
    const val batchSize = 10
    val kinds = setOf("hls", "hls_hint", "dash", "video", "player", "range", "url")
    private fun playlistPath(url: String): Boolean = runCatching {
        URI(url).path.orEmpty().let { it.endsWith(".m3u8", true) || it.endsWith(".mpd", true) }
    }.getOrDefault(false)
    fun priority(kind: String, url: String): Int = when {
        kind == "hls" -> 5
        playlistPath(url) -> 4
        kind in setOf("dash", "video", "player") -> 3
        kind == "hls_hint" -> 2
        else -> 1
    }
    fun requiresPlaylist(kind: String): Boolean = kind == "hls" || kind == "hls_hint"
    fun protects(kind: String, url: String): Boolean = priority(kind,url) >= 4
}
