package com.linfranca.ytdlpmobile

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CancellationException

class DynamicWebsiteServersTest {
    private val raw="https://changed.example/movie/example-ubbmm"
    private val html="""<title>Example</title><h1>Example</h1><link rel="canonical" href="/movie/example-ubbmm">
        <div class="detail-hero"><button id="detail-player-trigger">Play</button></div>
        <script src="/assets/app.js"></script>"""
    private fun config()=javaClass.getResource("/h123/current-server-config.js")!!.readText()
    private fun controls(number: Int,url: String)=html+"""<div class="detail-server-list"><button class="detail-server-button" data-server="$number" aria-pressed="true">Server $number</button></div><div id="detail-player-frame"><iframe src="$url"></iframe></div>"""
    @Test fun capturedConfigurationRecognizesWithoutOldProviderOrOldPageDomain() {
        assertFalse(config().contains("moviesapi.to"))
        val a=WebsitePageFingerprint.assess(raw,html,config())
        assertEquals("h123movies",a.handler)
        assertTrue(a.evidence["h123_player_config"]==true)
        assertEquals("76600",WebsiteSourceResolver.decodeH123("ubbmm",config()))
        val map=H123ServerConfig.parse(config(),"movie/76600")
        assertEquals((1..6).toList(),map.map { it.number })
        assertEquals("https://www.vidy.st/movie/76600?autoplay=true",map.first().url)
        assertEquals("https://www.viduki.net/1/movie/76600",map.last().url)
    }
    @Test fun scopedRenderedControlsCanSupplyPlayerEvidenceWithoutStaticMap() {
        val identity=config().substringAfter("h=Object.freeze").substringBefore(";\n")
        val assets="const h=Object.freeze$identity;"
        val body=controls(17,"https://future.example/embed/movie/76600")
        assertEquals("h123movies",WebsitePageFingerprint.detect(raw,body,assets))
        assertNull(WebsitePageFingerprint.detect(raw,body.replace("/movie/example-ubbmm\"", "/movie/other-ubbmm\""),assets))
    }
    @Test fun futureNamesPathsAndNumbersAreReadFromPageNotKnownList() {
        val s="""{"17":{"tv":"https://new.example/v3/tv/","movie":"https://new.example/v3/movie/"},42:{movie:'https://another.example/embed/movie/',tv:'https://another.example/embed/tv/'}}"""
        val map=H123ServerConfig.parse(s,"tv/42/2/8")
        assertEquals(listOf(17,42),map.map { it.number })
        assertEquals("https://new.example/v3/tv/42/2/8",map.first().url)
        assertEquals(17,H123RenderedServer.choice(raw,controls(17,map.first().url),"tv/42/2/8",17)?.number)
    }
    @Test fun titleAndEpisodeMismatchNeverPassedAsSelectedPlayer() {
        val body=controls(42,"https://future.example/embed/tv/42/2/8?autoplay=1")
        assertNotNull(H123RenderedServer.choice(raw,body,"tv/42/2/8",42))
        assertNull(H123RenderedServer.choice(raw,body,"tv/42/2/9",42))
        assertNull(H123RenderedServer.choice(raw,body,"tv/42/2/8",17))
        assertFalse(H123ServerConfig.matchesContent("https://future.example/movie/42?id=99","movie/42"))
    }
    @Test fun malformedConflictingAndLocalDestinationsRejected() {
        val good="""{17:{movie:"https://new.example/v3/movie/",tv:"https://new.example/v3/tv/"}}"""
        assertTrue(H123ServerConfig.parse(good+good.replace("new.example","other.example"),"movie/1").isEmpty())
        for(bad in listOf("http://new.example","https://127.0.0.1","https://[::1]","https://localhost","https://new.example:8080","https://user@new.example")) {
            assertTrue(bad,H123ServerConfig.parse(good.replace("https://new.example",bad),"movie/1").isEmpty())
        }
        assertTrue(H123ServerConfig.parse(good.replace("v3/tv/","other/tv/"),"movie/1").isEmpty())
        assertFalse(H123ServerConfig.matchesContent("https://new.example/../movie/1","movie/1"))
    }
    @Test fun genericAppAndProviderPairAloneDoNotEstablishHandler() {
        val generic="""<title>Demo</title><div id="root"></div><video></video>"""
        assertNull(WebsitePageFingerprint.detect("https://unrelated.example/page",generic,config()))
        assertNull(WebsitePageFingerprint.detect(raw,html,config().replace("detail-server-button data-server","")))
    }
    @Test fun explicitUnmappedServerCannotBecomeAnotherServer() {
        WebsiteDomains.recognize(raw,"h123movies")
        var attempts=0
        val resolver=WebsiteSourceResolver(get={u,_,_->if(u.endsWith(".js")) config() else html},browserPlayback={attempts++;it})
        try { resolver.resolve("$raw?ydlp_server=17");fail("Unmapped server accepted") } catch(e: IllegalStateException) { assertTrue(e.message.orEmpty().contains("Selected website server unavailable")) }
        assertEquals(0,attempts)
    }
    @Test fun allCapturedServerSeedsCanUseExistingBrowserFallback() {
        WebsiteDomains.recognize(raw,"h123movies")
        for(n in 1..6) {
            val tried=mutableListOf<Int>()
            val r=WebsiteSourceResolver(get={u,_,_->if(u.endsWith(".js")) config() else html},browserPlayback={tried+=it.playerServer;it.copy(url="https://media.example/test.m3u8")})
            val out=r.resolve("$raw?ydlp_server=$n")
            assertEquals(listOf(n),tried);assertEquals(n,out.playerServer)
        }
    }
    @Test fun automaticTriesNextButExplicitFailureDoesNot() {
        WebsiteDomains.recognize(raw,"h123movies")
        val tried=mutableListOf<Int>()
        fun resolver()=WebsiteSourceResolver(get={u,_,_->if(u.endsWith(".js")) config() else html},browserPlayback={
            tried+=it.playerServer;if(it.playerServer==1) error("Provider unavailable") else it.copy(url="https://media.example/movie.mp4")
        })
        assertEquals(2,resolver().resolve(raw).playerServer);assertEquals(listOf(1,2),tried)
        tried.clear()
        try { resolver().resolve("$raw?ydlp_server=1");fail("Should fail") } catch(_: IllegalStateException) {}
        assertEquals(listOf(1),tried)
    }
    @Test fun renderedOnlyAutomaticCatalogResolvesLazily() {
        WebsiteDomains.recognize(raw,"h123movies")
        val identityOnly=config().substringAfter("h=Object.freeze").substringBefore(";\n")
        val script="const h=Object.freeze$identityOnly;"
        val tried=mutableListOf<Int>()
        val r=WebsiteSourceResolver(get={u,_,_->if(u.endsWith(".js")) script else html},renderedH123Catalog={listOf(17,42)},
            renderedH123Server={_,suffix,n->tried+=n;H123ServerConfig.Server(n,"https://future.example/embed/$suffix")},
            browserPlayback={it.copy(url="https://media.example/movie.mp4")})
        assertEquals(17,r.resolve(raw).playerServer);assertEquals(listOf(17),tried)
    }
    @Test fun modulePreloadedConfigurationCanBeResolvedWithoutFixedScriptName() {
        WebsiteDomains.recognize(raw,"h123movies")
        val page=html.replace("<script src=\"/assets/app.js\"></script>","<link rel=\"modulepreload\" href=\"/renamed-module.mjs\">")
        val r=WebsiteSourceResolver(get={u,_,_->if(u.endsWith(".mjs")) config() else page},browserPlayback={it.copy(url="https://media.example/video.mp4")})
        assertEquals(3,r.resolve("$raw?ydlp_server=3").playerServer)
    }
    @Test fun cancellationIsNotSwallowedByFallback() {
        WebsiteDomains.recognize(raw,"h123movies")
        val r=WebsiteSourceResolver(get={u,_,_->if(u.endsWith(".js")) config() else html},browserPlayback={throw CancellationException("stop")})
        try { r.resolve(raw);fail("Cancellation swallowed") } catch(_: CancellationException) {}
    }
}
