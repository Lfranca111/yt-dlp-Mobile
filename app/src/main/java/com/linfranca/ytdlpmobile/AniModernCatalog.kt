package com.linfranca.ytdlpmobile
import java.net.URI
import org.jsoup.Jsoup

/** Episode and audio choices read from the current public controls, not hard-coded tokens. */
internal object AniModernCatalog {
    fun parse(url: String, html: String): AniPlaybackCatalog.Catalog? {
        if(!WatchPageIdentity.currentAniBrowserRoute(url) || WebsitePageFingerprint.challenge(html)) return null
        val raw=URI(url)
        val base=raw.path.trimEnd('/').substringBefore("/ep-")
        val epPattern=Regex("/ep-([0-9]+)$")
        val requested=epPattern.find(raw.path.trimEnd('/'))?.groupValues?.get(1)
        val doc=Jsoup.parse(html,url)
        fun same(u: URI)=u.scheme=="https" && u.host==raw.host && u.userInfo==null && u.port==-1 && u.fragment==null &&
            (u.path.trimEnd('/')==base || u.path.trimEnd('/').substringBefore("/ep-")==base && epPattern.containsMatchIn(u.path.trimEnd('/')))
        val canonical=runCatching { URI(doc.selectFirst("link[rel=canonical]")?.absUrl("href")) }.getOrNull() ?: return null
        if(!same(canonical) || doc.selectFirst("h1")==null) return null
        val choices=linkedMapOf<String, MutableList<AniPlaybackCatalog.Server>>()
        val episodes=mutableSetOf<String>()
        val label=Regex("(?i)Server\\s+([1-9][0-9]?)\\s*$")
        for(node in doc.select("label")) {
            val audio=node.text().trim().removeSuffix(":").lowercase()
            if(audio !in setOf("sub","ssub","dub") || !node.text().trim().endsWith(':')) continue
            val row=node.parent() ?: continue
            if(node.parents().any { it.hasAttr("hidden") || it.attr("aria-hidden")=="true" }) continue
            for(link in row.select("a[href]")) {
                if(link.hasAttr("disabled") || link.attr("aria-disabled")=="true") continue
                val n=label.find(link.text().trim())?.groupValues?.get(1) ?: continue
                val u=runCatching { URI(link.absUrl("href")) }.getOrNull() ?: continue
                if(!same(u) || !u.rawQuery.orEmpty().matches(Regex("src=[0-9]{1,20}"))) continue
                val ep=epPattern.find(u.path.trimEnd('/'))?.groupValues?.get(1) ?: continue
                if(requested!=null && requested!=ep) continue
                episodes.add(ep)
                choices.getOrPut(audio){mutableListOf()}.add(AniPlaybackCatalog.Server("Server $n",u.toString()))
            }
        }
        val episode=episodes.singleOrNull() ?: return null
        val groups=choices.mapNotNull { (audio,servers) ->
            val verified=servers.groupBy { it.name }.values.mapNotNull { it.distinctBy { s->s.token }.singleOrNull() }
            verified.takeIf { it.isNotEmpty() }?.let { AniPlaybackCatalog.Group(audio,audio.uppercase(),it) }
        }
        return groups.takeIf { it.isNotEmpty() }?.let { AniPlaybackCatalog.Catalog(episode,it) }
    }
}
