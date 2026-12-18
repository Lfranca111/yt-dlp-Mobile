package com.linfranca.ytdlpmobile
import org.junit.Assert.*
import org.junit.Test

class CurrentPlayerCatalogTest {
    private val url="https://aniwaves.pro/watch/42-show"
    private val sample="""<link rel="canonical" href="/watch/42-show"><h1>Show</h1>
        <div><label>SUB:</label><a href="/watch/42-show/ep-9?src=123">▶Server 1</a></div>
        <div><label>DUB:</label><a href="/watch/42-show/ep-9?src=999">▶Server 1</a></div>"""
    @Test fun currentAudioOptionsBelongToExactEpisode() {
        val c=AniModernCatalog.parse(url,sample)!!
        assertEquals("9",c.episode)
        assertEquals(listOf("sub","dub"),c.groups.map { it.key })
        assertEquals("AniWaves",WebsitePageFingerprint.detect(url,sample))
        assertNull(AniModernCatalog.parse("$url/ep-10",sample))
        assertNull(AniModernCatalog.parse(url,sample.replace("/watch/42-show/ep-9","https://wrong.test/watch/42-show/ep-9")))
    }
    @Test fun renderedServerMustBeActiveAndSameMovie() {
        val u="https://123moviese.icu/movie/test-title"
        val html="""<link rel="canonical" href="/movie/test-title">
            <div class="detail-server-list"><button class="detail-server-button" data-server="6" aria-pressed="true">Server 6</button></div>
            <div id="detail-player-frame"><iframe src="https://www.viduki.net/1/movie/42"></iframe></div>"""
        val more=html.replace("</button></div>","</button><button class='detail-server-button' data-server='12'>Server 12</button><button class='detail-server-button' data-server='13' disabled>Server 13</button></div>")
        assertEquals(listOf(6,12),H123RenderedServer.catalog(u,more))
        assertEquals(6,H123RenderedServer.choice(u,html,"movie/42",6)?.number)
        val first=html.replace("data-server=\"6\"","data-server=\"1\"").replace("Server 6","Server 1")
            .replace("https://www.viduki.net/1/movie/42","https://www.vidy.st/movie/42?autoplay=1")
        assertEquals("https://www.vidy.st/movie/42?autoplay=1",H123RenderedServer.choice(u,first,"movie/42",1)?.url)
        assertNull(H123RenderedServer.choice(u,first,"movie/42",6))
        assertEquals(1,H123RenderedServer.choice(u,first.replace("autoplay=1","unexpected=1"),"movie/42",1)?.number)
        assertNull(H123RenderedServer.choice(u,html,"movie/41",6))
        assertNull(H123RenderedServer.choice(u,html,"movie/42",5))
        assertEquals(6,H123RenderedServer.choice(u,html.replace("www.viduki.net","new-provider.example"),"movie/42",6)?.number)
        assertNull(H123RenderedServer.choice(u,html.replace("www.viduki.net","127.0.0.1"),"movie/42",6))
    }
}
