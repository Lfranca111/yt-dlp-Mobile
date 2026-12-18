package com.linfranca.ytdlpmobile

import java.io.DataOutputStream
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class WebsiteCompatibilityAdditionsTest {
    @Test fun legacyWatchStillNeedsMatchingDomAndLeadingIdIsAdditive() {
        val legacy = """<title>Demo</title><div class="layout-page-watchtv" data-id="42"></div>"""
        assertEquals("AniWaves", WebsitePageFingerprint.detect("https://example.test/watch/demo-42", legacy))
        assertEquals("AniWaves", WebsitePageFingerprint.detect("https://example.test/watch/42-demo/ep-7", legacy))
        assertNull(WebsitePageFingerprint.detect("https://example.test/watch/17-demo/ep-7", legacy))
        assertTrue(WebsitePageFingerprint.assess("https://example.test/watch/17-demo", legacy).evidence["content_id_conflict"] == true)
    }

    @Test fun newFrontendHintDoesNotGrantSiteIdentity() {
        val html = """<title>Demo</title><h1>Demo</h1><link rel="canonical" href="/watch/42-demo"><video></video>"""
        val sample = WebsitePageFingerprint.assess("https://aniwaves.pro/watch/42-demo", html, "ani_id ep_id /watch/")
        assertTrue(sample.evidence["page_canonical_matches_route"] == true)
        assertTrue(sample.evidence["page_watch_app_contract"] == true)
        assertNull(sample.handler)
        assertTrue(WatchPageIdentity.currentAniBrowserRoute("https://aniwaves.pro/watch/42-demo/ep-7?src=sub"))
        assertFalse(WatchPageIdentity.currentAniBrowserRoute("https://aniwaves.pro.example.test/watch/42-demo"))
        assertFalse(WatchPageIdentity.currentAniBrowserRoute("https://aniwaves.pro@elsewhere.test/watch/42-demo"))
    }

    @Test fun numberedProvidersAllowQuotedReverseOrderWithoutGuessing() {
        val legacy = """{1:{movie:"https://moviesapi.to/movie/",tv:"https://moviesapi.to/tv/"}}"""
        val updated = """{"6":{"tv":'https://embedmaster.link/tv/',"movie":'https://embedmaster.link/movie/',}}"""
        assertEquals(listOf(1,6), H123ServerConfig.parse("$legacy\n$updated","movie/42").map { it.number })
        assertEquals("https://embedmaster.link/tv/42/2/3", H123ServerConfig.parse(updated,"tv/42/2/3").single().url)
        assertEquals("https://elsewhere.test/tv/42/2/3", H123ServerConfig.parse(updated.replace("embedmaster.link","elsewhere.test"),"tv/42/2/3").single().url)
        assertTrue(H123ServerConfig.parse(updated.replace("https://embedmaster.link","http://elsewhere.test"),"movie/42").isEmpty())
        assertTrue(H123ServerConfig.parse("$legacy\n"+legacy.replace("moviesapi.to","vidcore.io"),"movie/42").isEmpty())
    }

    @Test fun unmappedExplicitServerDoesNotUseLegacyProvider() {
        val requests = mutableListOf<String>()
        val resolver = WebsiteSourceResolver(get = { url, _, _ ->
            requests.add(url)
            if (url.endsWith(".js")) """{1:{movie:"https://moviesapi.to/movie/",tv:"https://moviesapi.to/tv/"}}"""
            else """<title>Test</title><script src="/test.js"></script>"""
        })
        try {
            resolver.resolve("https://h123movies.com/movie/test-42?ydlp_server=6")
            fail("Expected unmapped server")
        } catch (e: IllegalStateException) {
            assertEquals("unmapped-server", WebsiteDownloadFailure.describe(e).kind)
        }
        assertEquals(2, requests.size)
    }

    @Test fun largeHeaderOnlyMp4CannotPassExportPreflight() {
        fun make(vararg boxes: Pair<String,Int>): File = File.createTempFile("mp4-control", ".mp4").also { f ->
            DataOutputStream(f.outputStream()).use { out ->
                for ((name, bytes) in boxes) {
                    out.writeInt(bytes + 8)
                    out.writeBytes(name)
                    out.write(ByteArray(bytes))
                }
            }
        }
        val header = make("ftyp" to 16, "moov" to 1180, "mdat" to 0)
        val payload = make("ftyp" to 16, "mdat" to 8, "moov" to 1180)
        try {
            assertTrue(header.length() > 1024)
            assertTrue(CompletedMediaValidator.isEmptyIsoMedia(header))
            assertFalse(CompletedMediaValidator.isEmptyIsoMedia(payload))
        } finally {
            header.delete()
            payload.delete()
        }
    }
}
