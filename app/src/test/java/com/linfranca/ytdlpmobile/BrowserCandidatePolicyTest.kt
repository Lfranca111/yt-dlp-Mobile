package com.linfranca.ytdlpmobile
import org.junit.Assert.*
import org.junit.Test
class BrowserCandidatePolicyTest {
    @Test fun manifestSurvivesNewerMislabelledMediaRequests() {
        val root = "https://test.example/hls/start.m3u8?value=redacted"
        val requests = listOf("url" to root) + (1..30).map { "hls_hint" to "https://cdn.example/part-$it.mp4" }
        val ranked = requests.sortedByDescending { BrowserCandidatePolicy.priority(it.first,it.second) }
        assertEquals(root,ranked.take(BrowserCandidatePolicy.batchSize).first().second)
        assertTrue(BrowserCandidatePolicy.protects("url",root))
        assertFalse(BrowserCandidatePolicy.protects("hls_hint",requests.last().second))
    }
    @Test fun mimeOnlyHlsHintMustPassPlaylistVerification() {
        assertTrue(BrowserCandidatePolicy.requiresPlaylist("hls_hint"))
        assertTrue(BrowserCandidatePolicy.requiresPlaylist("hls"))
        assertFalse(BrowserCandidatePolicy.requiresPlaylist("player"))
        assertFalse(BrowserCandidatePolicy.requiresPlaylist("video"))
    }
    @Test fun bodyProvenExtensionlessPlaylistHasHighestPriority() {
        val url="https://test.example/content?id=opaque"
        assertTrue(BrowserCandidatePolicy.protects("hls",url))
        assertTrue(BrowserCandidatePolicy.priority("hls",url)>BrowserCandidatePolicy.priority("url","https://test.example/master.m3u8"))
    }
}
