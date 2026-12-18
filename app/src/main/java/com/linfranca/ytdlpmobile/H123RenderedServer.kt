package com.linfranca.ytdlpmobile
import android.content.Context
import java.net.URI
import org.json.JSONObject
import org.jsoup.Jsoup

/** Uses the page's actual numbered control when no verified static provider matches. */
internal object H123RenderedServer {
    fun supports(raw: String): Boolean = runCatching {
        val u=URI(raw)
        u.scheme=="https" && u.userInfo==null && u.port==-1 && H123ServerConfig.publicPlayer(raw)!=null &&
            Regex("^/(?:movie|series|tv)/[^/]+").containsMatchIn(u.path)
    }.getOrDefault(false)
    private fun page(raw: String,html: String): org.jsoup.nodes.Document? {
        if(!supports(raw) || WebsitePageFingerprint.challenge(html)) return null
        val doc=Jsoup.parse(html,raw)
        val expected=URI(raw)
        val canonical=runCatching { URI(doc.selectFirst("link[rel=canonical]")?.absUrl("href")) }.getOrNull() ?: return null
        if(canonical.scheme!="https" || canonical.host!=expected.host || canonical.userInfo!=null ||
            canonical.port!=-1 || canonical.path.trimEnd('/')!=expected.path.trimEnd('/')) return null
        return doc
    }
    private const val SELECTOR=".detail-server-list button.detail-server-button[data-server]"
    fun catalog(raw: String,html: String): List<Int> {
        val doc=page(raw,html) ?: return emptyList()
        return doc.select(SELECTOR).filter { b ->
            !b.hasAttr("disabled") && b.attr("aria-disabled")!="true"
        }.mapNotNull { b -> b.attr("data-server").toIntOrNull()?.takeIf { it in 1..999 } }.distinct()
    }
    fun choice(raw: String,html: String,suffix: String,n: Int): H123ServerConfig.Server? {
        if(n !in catalog(raw,html) || !suffix.matches(Regex("movie/[0-9]+|tv/[0-9]+/[0-9]+/[0-9]+"))) return null
        val doc=page(raw,html) ?: return null
        if(doc.select(".detail-server-list button.detail-server-button[aria-pressed=true]").singleOrNull()
                ?.attr("data-server")!=n.toString()) return null
        val source=doc.select("#detail-player-frame iframe[src],.detail-player-frame iframe[src]").mapNotNull {
            val u=runCatching { URI(it.absUrl("src")) }.getOrNull() ?: return@mapNotNull null
            if(H123ServerConfig.matchesContent(u.toString(),suffix)) u.toString() else null
        }.distinct().singleOrNull() ?: return null
        return H123ServerConfig.Server(n,source)
    }
    fun resolve(c: Context,raw: String,suffix: String,n: Int,cookie: String,agent: String,stopped: ()->Boolean,log: (String)->Unit): H123ServerConfig.Server? {
        if(!supports(raw) || n !in 1..999 || !suffix.matches(Regex("movie/[0-9]+|tv/[0-9]+/[0-9]+/[0-9]+"))) return null
        val expected=JSONObject.quote(URI(raw).path.trimEnd('/'))
        val js="""
            (function(){
                if(location.pathname.replace(/\/+$/, '')!==$expected) return;
                var c=document.querySelector('link[rel=canonical]');
                if(!c || !c.href || new URL(c.href).origin!==location.origin || new URL(c.href).pathname.replace(/\/+$/, '')!==$expected) return;
                if(document.querySelector('#challenge-form,.cf-challenge-running')) return;
                var b=document.querySelectorAll('.detail-server-list button.detail-server-button[data-server="$n"]');
                if(b.length!==1 || b[0].disabled) return;
                if(!b[0].getClientRects().length || b[0].closest('[aria-hidden="true"],[hidden]')) {
                    var player=document.querySelector('button#detail-player-trigger,#detail-player-trigger[role="button"]');
                    if(player && player.getClientRects().length && !player.disabled && !window.__ytdlpOpenedPlayer) {
                        window.__ytdlpOpenedPlayer=true;player.click();
                    }
                    return;
                }
                var s=window.__ytdlpServerProbe || (window.__ytdlpServerProbe={tries:0,last:0});
                if(s.tries>0 && b[0].getAttribute('aria-pressed')==='true' && document.querySelector('#detail-player-frame iframe[src],.detail-player-frame iframe[src]')) return;
                if(s.tries>=5 || Date.now()-s.last<1200) return;
                s.tries++;s.last=Date.now();b[0].click();
            })()
        """.trimIndent()
        var result: H123ServerConfig.Server?=null
        var last=""
        WebsiteRecognitionRenderer.render(c,raw,cookie,agent,stopped,log,probeCommand=js) {
            val d=page(raw,it.html)
            val visible=catalog(raw,it.html)
            val active=d?.select(".detail-server-list button.detail-server-button[aria-pressed=true]")?.singleOrNull()?.attr("data-server")?.toIntOrNull()
            val relevant=d?.select("iframe[src]")?.mapNotNull { frame ->
                runCatching { URI(frame.absUrl("src")) }.getOrNull()?.takeIf { u -> H123ServerConfig.matchesContent(u.toString(),suffix) }
            }.orEmpty()
            val summary="h123 rendered server probe; requested=$n; available="+visible.joinToString(",")+"; active=$active; playerHosts="+
                relevant.mapNotNull { u->u.host }.distinct().joinToString(",")+"; contentMatch="+relevant.any { u->H123ServerConfig.matchesContent(u.toString(),suffix) }
            if(summary!=last) { log(summary);last=summary }
            choice(raw,it.html,suffix,n).also { found->result=found }!=null
        }
        return result
    }
}
