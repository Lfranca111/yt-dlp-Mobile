package com.linfranca.ytdlpmobile

import java.net.URI
import java.net.URLEncoder

/** Read literal server definitions, never execute scripts or infer provider ownership from names.
 * A candidate needs a paired movie/TV base with the same origin and prefix. */
internal object H123ServerConfig {
    data class Server(val number: Int,val url: String)
    private val suffixPattern=Regex("movie/[0-9]+|tv/[0-9]+/[0-9]+/[0-9]+")
    private val entry=Regex("""(?:^|(?<=[,{}\s]))["']?([1-9][0-9]{0,2})["']?\s*:\s*\{([^{}]{1,4096})\}""")
    private val property=Regex("""(?:^|,)\s*["']?(movie|tv)["']?\s*:\s*(["'])(https:[^"']+)\2\s*(?=,|$)""")
    /** No userinfo, local/opaque addresses, custom ports or active URL schemes. */
    fun publicPlayer(raw: String): URI? = runCatching {
        val u=URI(raw)
        val h=u.host?.lowercase() ?: return null
        if(u.scheme!="https" || u.userInfo!=null || u.port !in setOf(-1,443) || u.fragment!=null ||
            raw.any { it.isWhitespace() || it.isISOControl() } || !h.contains('.') ||
            h.endsWith(".localhost") || h.endsWith(".local") || h.endsWith(".internal") ||
            h.matches(Regex("[0-9.]+")) || ':' in h) return null
        u
    }.getOrNull()
    fun matchesContent(raw: String,suffix: String): Boolean {
        if(!suffixPattern.matches(suffix)) return false
        val u=publicPlayer(raw) ?: return false
        // Decode neither path separators nor dot segments; require an exact title/episode path.
        val p=u.rawPath.orEmpty().trimEnd('/')
        if(Regex("(?i)%2f|%5c").containsMatchIn(p) || p.split('/').any { segment ->
            val decoded=runCatching { java.net.URLDecoder.decode(segment,"UTF-8") }.getOrDefault(segment)
            decoded=="." || decoded==".."
        }) return false
        if(!p.endsWith("/$suffix") || u.normalize().rawPath!=u.rawPath) return false
        val identityKeys=setOf("id","tmdb","tmdb_id","movie_id","tv_id","season","episode")
        val wanted=suffix.split('/')
        return u.rawQuery.orEmpty().split('&').all { part ->
            val key=runCatching { java.net.URLDecoder.decode(part.substringBefore('='),"UTF-8") }.getOrDefault("").lowercase()
            val value=runCatching { java.net.URLDecoder.decode(part.substringAfter('=',""),"UTF-8") }.getOrDefault("")
            key !in identityKeys || value==when(key) { "season" -> wanted.getOrNull(2);"episode" -> wanted.getOrNull(3);else -> wanted[1] }
        }
    }
    fun parse(script: String,suffix: String): List<Server> {
        require(suffixPattern.matches(suffix))
        val kind=suffix.substringBefore('/')
        val options=entry.findAll(script).mapNotNull { m ->
            val pairs=Regex("""(?:^|,)\s*["']?(\w+)["']?\s*:\s*["']([^"']*)["']\s*(?=,|$)""")
                .findAll(m.groupValues[2]).map { it.groupValues[1] to it.groupValues[2] }.toList()
            pairs.takeIf { it.isNotEmpty() && it.all { p ->
                p.first in setOf("autoplay","autoPlay","sub","lang","ds_lang","welcome_page") && p.second.matches(Regex("[A-Za-z0-9_-]{1,20}"))
            } }?.let { m.groupValues[1].toInt() to it }
        }.groupBy({it.first},{it.second}).mapValues { (_,v)->v.distinct().singleOrNull().orEmpty() }
        return entry.findAll(script).mapNotNull { m ->
            val fields=property.findAll(m.groupValues[2]).toList().groupBy { it.groupValues[1] }
            if(fields["movie"]?.size!=1 || fields["tv"]?.size!=1) return@mapNotNull null
            val movie=fields.getValue("movie").single().groupValues[3].replace("\\/","/")
            val tv=fields.getValue("tv").single().groupValues[3].replace("\\/","/")
            val a=publicPlayer(movie) ?: return@mapNotNull null
            val b=publicPlayer(tv) ?: return@mapNotNull null
            if(!a.path.endsWith("/movie/") || !b.path.endsWith("/tv/") ||
                a.rawAuthority!=b.rawAuthority || a.path.removeSuffix("movie/")!=b.path.removeSuffix("tv/") ||
                a.rawQuery!=null || b.rawQuery!=null || a.normalize().rawPath!=a.rawPath || b.normalize().rawPath!=b.rawPath) return@mapNotNull null
            val number=m.groupValues[1].toInt()
            val query=options[number].orEmpty().joinToString("&") { (k,v)->"$k=${URLEncoder.encode(v,"UTF-8")}" }
            val url=(if(kind=="movie") movie else tv)+suffix.substringAfter('/')+if(query.isBlank()) "" else "?$query"
            if(!matchesContent(url,suffix)) return@mapNotNull null
            Server(number,url)
        }.toList().groupBy { it.number }.values.mapNotNull { choices ->
            // Conflicting maps are not permission to guess a destination.
            choices.distinctBy { it.url }.singleOrNull()
        }.sortedBy { it.number }
    }
}
