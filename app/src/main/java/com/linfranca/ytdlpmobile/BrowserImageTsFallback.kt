package com.linfranca.ytdlpmobile

import org.json.JSONObject
import java.net.URI

/** Snapshot fallback is deliberately scoped to the player and CDN verified in QA. */
internal object BrowserImageTsFallback {
    fun sameHttpsHost(raw: String,host: String): Boolean = runCatching {
        val u=URI(raw); u.scheme=="https" && u.host.equals(host,true) && u.userInfo==null && u.port in setOf(-1,443) && u.fragment==null
    }.getOrDefault(false)
    fun scope(page: String,frame: String,manifest: String) =
        sameHttpsHost(page,"aki-h.com") && sameHttpsHost(frame,"aki-h.stream") && sameHttpsHost(manifest,"aki-h.stream")

    fun isMislabeledTs(mime: String,bytes: ByteArray): Boolean =
        mime in setOf("image/webp","image/png","image/jpeg","image/jpg") && bytes.size>564 &&
            listOf(0,188,376,564).all { bytes[it]==0x47.toByte() }

    fun build(url: String,body: String,page: String,title: String,playerSeconds: Double,observed: Set<String>,verifyFirstSegment: (String)->Boolean = { false },headers: (String)->Map<String,String>): JSONObject {
        require(sameHttpsHost(page,"aki-h.com") && sameHttpsHost(url,"aki-h.stream")) { "Snapshot is outside the verified player scope" }
        require(body.length in 1..96000 && playerSeconds.isFinite() && playerSeconds>0) { "Bounded snapshot and active playback required" }
        val p=HlsDownloadPlan.parse(url,body)
        check(p.ended && !p.encrypted && p.variants.isEmpty() && p.audio.isEmpty() && p.segments in 1..1024) { "Only complete unencrypted media playlists are supported by this fallback" }
        check(kotlin.math.abs(p.duration-playerSeconds)<=maxOf(10.0,playerSeconds*0.03)) { "Browser playlist duration does not match the playing video" }
        val lines=body.trimStart('\uFEFF').lineSequence().map(String::trim).filter(String::isNotEmpty).toList()
        val addresses=mutableListOf<String>()
        var segment=false
        for(line in lines) {
            check(!line.startsWith("#EXT-X-MAP:") && !line.startsWith("#EXT-X-BYTERANGE:") && !line.startsWith("#EXT-X-SESSION-KEY:") && !line.startsWith("#EXT-X-I-FRAMES-ONLY") && !line.startsWith("#EXT-X-DEFINE:")) { "Complex playlist is outside snapshot support" }
            if(line.startsWith("#EXT-X-KEY:")) check(HlsDownloadPlan.attributes(line)["METHOD"]=="NONE") { "Encrypted playlist is outside snapshot support" }
            if(line.startsWith("#EXTINF:")) { check(!segment);segment=true }
            else if(!line.startsWith('#')) {
                check(segment) { "Unexpected playlist address" }
                val u=HlsDownloadPlan.resolve(url,line)
                check(sameHttpsHost(u,"hen01.top")) { "Playlist segment is outside the verified CDN scope" }
                addresses+=u;segment=false
            }
        }
        check(!segment && addresses.size==p.segments) { "Incomplete segment list" }
        check(addresses.any(observed::contains) || verifyFirstSegment(addresses.first())) { "No image-labeled transport segment verified for this active playlist" }
        val plan=HlsDownloadPlan.build(url,body,page,title,headers) { error("This fallback only uses the observed media playlist") }
        plan.getJSONArray("formats").getJSONObject(0).put("hls_media_playlist_data",body)
        return plan
    }
}
