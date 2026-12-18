package com.linfranca.ytdlpmobile

import android.app.Activity
import android.content.Intent
import android.webkit.CookieManager
import android.webkit.WebView
import androidx.appcompat.app.AlertDialog
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONObject
import java.net.URI
import java.util.concurrent.ConcurrentHashMap

/** Download-only observer; existing live recording discovery remains independent. */
internal class BrowserDownloadDiscovery(private val activity: Activity,private val web: WebView,private val initial: String,
    private val status: (String)->Unit,private val completed: (Intent)->Unit, private val cookieManager: CookieManager = CookieManager.getInstance()) {
    private data class Candidate(val url: String,val at: Long,val frame: String="",val mediaKind: String="",val headers: Map<String,String> = emptyMap())
    private data class Player(val frame: String,val at: Long,val duration: Double,val area: Double,val url: String,val title: String,val page: String,val drm: Boolean)
    private val vimeoInitial = VimeoBrowserVod.page(initial)
    private val vimeoHeaders = setOf("accept", "accept-language", "sec-fetch-dest", "sec-fetch-mode", "sec-fetch-site",
        "sec-ch-ua", "sec-ch-ua-mobile", "sec-ch-ua-platform")
    private val adFrames=ConcurrentHashMap<String,Long>()
    private val candidates=ConcurrentHashMap<String,Candidate>();private val players=ConcurrentHashMap<String,Player>()
    private data class BrowserPlaylist(val frame: String,val body: String)
    private val browserPlaylists=linkedMapOf<String,BrowserPlaylist>()
    private val imageTsEvidence=linkedMapOf<String,String>()
    private val checkedUrls=linkedSetOf<String>()
    private val verified=linkedMapOf<String,Pair<Candidate,JSONObject>>()
    private var choice=PlaybackChoice.get(activity,initial);@Volatile private var generation=0L;private var busy=false;private var documentToken="";private var settleUntil=0L;@Volatile private var closed=false
    private val script=activity.assets.open("browser-download-discovery.js").bufferedReader().use { it.readText() }
    init {
        if(WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.addWebMessageListener(web,"YtdlpDownloadEvents",setOf("*")) { _,message,origin,isMainFrame,_->
                if(origin.scheme !in setOf("https","http") || closed) return@addWebMessageListener
                val raw=message.data ?: return@addWebMessageListener
                if(raw.length>112000 || (raw.length>16000 && !BrowserImageTsFallback.sameHttpsHost(origin.toString(),"aki-h.stream"))) return@addWebMessageListener
                val j=runCatching { JSONObject(raw) }.getOrNull() ?: return@addWebMessageListener
                if(raw.length>16000 && j.optString("kind")!="hls_snapshot") return@addWebMessageListener
                val page=j.optString("page")
                if(runCatching { URI(page).host!=origin.host }.getOrDefault(true)) return@addWebMessageListener
                val frame=j.optString("frame").take(100);val now=System.currentTimeMillis()
                if(j.optString("kind")=="document" && isMainFrame) {
                    if(documentToken.isNotBlank() && documentToken!=frame) reset()
                    documentToken=frame
                    return@addWebMessageListener
                }
                if(documentToken.isBlank() || j.optString("session")!=documentToken) return@addWebMessageListener

                when(j.optString("kind")) {
                    "switch","choice" -> if(WebsiteSourceResolver.site(web.url ?: initial)!=null && (isMainFrame || (j.optBoolean("visible") && j.optBoolean("trusted")))) {
                        val a=j.optString("audio").lowercase();val s=j.optString("server").take(60)
                        val next=PlaybackChoice.Choice(if(a in setOf("sub","dub")) a else choice.audio,s.ifBlank { choice.server })
                        if(next!=choice) { choice=next;reset();settleUntil=now+2000;status("Playback choice changed; play the selected version, then detect.") }
                        PlaybackChoice.save(activity,web.url ?: initial,next.audio,next.server)
                    }
                    "ad" -> if(j.optBoolean("playing")) { adFrames[frame]=now;candidates.values.filter { it.frame==frame }.forEach { candidates.remove(it.url) } } else adFrames.remove(frame)
                    "hls_snapshot" -> {
                        val u=j.optString("url");val body=j.optString("body")
                        if(BrowserImageTsFallback.scope(web.url ?: initial,page,u) && body.length in 1..96000 && body.trimStart('\uFEFF',' ','\r','\n','\t').startsWith("#EXTM3U")) {
                            if(u !in browserPlaylists && browserPlaylists.size>=12) browserPlaylists.remove(browserPlaylists.keys.first())
                            browserPlaylists[u]=BrowserPlaylist(frame,body)
                        }
                    }
                    "image_ts" -> {
                        val u=j.optString("url")
                        if(BrowserImageTsFallback.sameHttpsHost(web.url ?: initial,"aki-h.com") && BrowserImageTsFallback.sameHttpsHost(page,"aki-h.stream") && BrowserImageTsFallback.sameHttpsHost(u,"hen01.top") && u !in imageTsEvidence) {
                            if(imageTsEvidence.size>=256) imageTsEvidence.remove(imageTsEvidence.keys.first())
                            val firstForFrame=frame !in imageTsEvidence.values
                            imageTsEvidence[u]=frame
                            if(firstForFrame) checkedUrls.removeAll(browserPlaylists.filterValues { it.frame==frame }.keys)
                        }
                    }
                    "network" -> {
                        val u=j.optString("url");val kind=j.optString("mediaKind")
                        if(allowed(u)) {
                            val old=candidates[u]
                            val stronger=BrowserCandidatePolicy.priority(kind,u)>=BrowserCandidatePolicy.priority(old?.mediaKind.orEmpty(),u)
                            candidates[u]=Candidate(u,old?.at ?: now,frame,if(stronger) kind else old!!.mediaKind,old?.headers.orEmpty().ifEmpty { mapOf("Referer" to page,"Origin" to "${origin.scheme}://${origin.authority}") })
                            trim()
                        }
                    }
                    "player" -> if(j.optBoolean("playing") && j.optBoolean("visible")) {
                        players[frame]=Player(frame,now,j.optDouble("duration",0.0),j.optDouble("area",0.0),j.optString("url"),j.optString("title").take(200),page,j.optBoolean("drm"))
                    } else players.remove(frame)
                }
            }
        }
        if(WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) WebViewCompat.addDocumentStartJavaScript(web,script,setOf("*"))
        else MonitoringStore.log(activity,"download discovery: document-start scripts unavailable; embedded-player coverage may be limited")
    }
    fun navigation() { documentToken="";settleUntil=System.currentTimeMillis()+2000;reset() }
    fun ready() { web.evaluateJavascript(script,null) }
    fun close() { closed=true;reset() }
    private fun reset() { generation++;candidates.clear();players.clear();adFrames.clear();checkedUrls.clear();verified.clear();browserPlaylists.clear();imageTsEvidence.clear() }
    private fun trim() {
        val noisy=candidates.values.filterNot { BrowserCandidatePolicy.protects(it.mediaKind,it.url) }
        if(noisy.size>80) noisy.sortedBy { it.at }.take(noisy.size-80).forEach { candidates.remove(it.url,it) }
    }
    fun observe(url: String,headers: Map<String,String>) {
        if(!allowed(url) || closed) return
        val range=headers.keys.any { it.equals("range",true) }
        if(!range && !MediaUrlClassifier.isDirectMediaUrl(url)) return
        val old=candidates[url]
        candidates[url]=Candidate(url,old?.at ?: System.currentTimeMillis(),old?.frame.orEmpty(),old?.mediaKind ?: if(range) "range" else "url",headers.filterKeys {
            val name = it.lowercase()
            name in setOf("referer","origin","user-agent","cookie","authorization") ||
                (vimeoInitial && name in vimeoHeaders && VimeoBrowserVod.media(url) && URI(url).path.orEmpty().endsWith(".m3u8", true))
        })
        trim()
    }
    private fun allowed(url: String)=MediaUrlClassifier.isPotentialMediaRequest(url)

    fun detect() {
        if(busy || closed) return
        web.evaluateJavascript("window.__ydlpDownloadDiscovery&&window.__ydlpDownloadDiscovery.report()",null)
        // Allow reports from child frames to arrive, including their visibility reply.
        web.postDelayed({ detectReady() },300)
    }
    private fun detectReady() {
        if(busy || closed) return
        val now=System.currentTimeMillis()
        if(now<settleUntil) { status("Wait for the newly selected server or audio version to start playing, then detect again.");return }
        if(adFrames[documentToken]?.let { now-it<5000 }==true) { status("An in-video ad appears to be playing. Wait for the intended video, then detect again.");return }
        val active=players.values.filter { now-it.at<5000 && adFrames[it.frame]?.let { time -> now-time<5000 }!=true }.sortedByDescending { it.area }
        val frameIds=active.map { it.frame }.toSet()
        val eligible=candidates.values.filter { adFrames[it.frame]?.let { time -> now-time<5000 }!=true && it.mediaKind in BrowserCandidatePolicy.kinds && !MediaUrlClassifier.isExpired(it.url) }
        val bound=eligible.filter { it.frame in frameIds }
        val unchecked=eligible.filterNot { it.url in checkedUrls }
        val pool=unchecked.sortedWith(compareByDescending<Candidate> { BrowserCandidatePolicy.priority(it.mediaKind,it.url) }
            .thenByDescending { it.frame in frameIds }.thenBy { it.at }).take(BrowserCandidatePolicy.batchSize)
        verified.entries.removeAll { (url,pair) ->
            val (candidate,info)=pair
            val expected=active.firstOrNull { it.frame==candidate.frame }?.duration ?: active.singleOrNull()?.duration ?: 0.0
            val found=info.optDouble("_app_expected_duration",0.0)
            MediaUrlClassifier.isExpired(url) || adFrames.containsKey(candidate.frame) || (expected>0 && found>0 && kotlin.math.abs(expected-found)>maxOf(10.0,expected*0.03))
        }
        val prior=verified.values.toList()
        val snapshots=browserPlaylists.toMap()
        val observedChunks=imageTsEvidence.toMap()
        if(pool.isEmpty() && prior.isEmpty()) {
            status(if(eligible.isEmpty()) "No verified playback requests yet. Play the intended video, then detect again." else "No complete media could be verified from the requests checked so far. Keep the intended video playing, then detect again to check new requests.")
            MonitoringStore.log(activity,"download detection: pending=0; alreadyChecked=${checkedUrls.size}; activeFrames=${active.size}; URL values omitted")
            return
        }
        MonitoringStore.log(activity,"download detection: eligible=${eligible.size}; pending=${unchecked.size}; batch=${pool.size}; confirmedPlaylists=${unchecked.count { it.mediaKind=="hls" }}; previouslyVerified=${prior.size}; URL values omitted")
        busy=true;val epoch=generation;val page=web.url ?: initial;val agent=web.settings.userAgentString;val pageTitle=web.title.orEmpty();val selectedChoice=choice
        status("Verifying the playing video's playlists and complete duration…")
        Thread {
            val rejected=linkedMapOf<String,Int>()
            val finished=linkedSetOf<String>()
            val results=mutableListOf<Pair<Candidate,JSONObject>>();val deadline=System.nanoTime()+75_000_000_000L
            if (VimeoBrowserVod.page(page) && prior.isEmpty()) {
                val player = active.singleOrNull()
                if (player != null && VimeoBrowserVod.page(player.page) && !player.drm) {
                    val playlists = bound.filter { it.frame == player.frame && VimeoBrowserVod.media(it.url) &&
                        (it.mediaKind == "hls" || URI(it.url).path.orEmpty().endsWith(".m3u8", true)) }
                        .sortedByDescending { it.at }
                    val byUrl = playlists.associateBy { it.url }
                    try {
                        val access = VerifiedMediaAccess(player.page, agent, { url ->
                            val observed = byUrl[url]?.headers.orEmpty()
                            val safe = observed.filterKeys { !it.equals("cookie", true) }
                            val cookie = observed.entries.firstOrNull { it.key.equals("cookie", true) }?.value
                                ?: cookieManager.getCookie(url).orEmpty()
                            safe + mapOf("Cookie" to cookie)
                        }, { closed || generation != epoch }, budgetMs = 18_000, allowedUrl = VimeoBrowserVod::media)
                        val chosen = VimeoBrowserVod.select(page, pageTitle.ifBlank { player.title },
                            playlists.map { VimeoBrowserVod.Observed(it.url, it.frame) }, player.frame, player.duration,
                            { url -> access.read(url, useRange = false).also { check(it.hls) }
                                .let { VimeoBrowserVod.Manifest(it.url, it.text) } }, access::headers)
                        if (chosen != null) {
                            val candidate = byUrl.getValue(chosen.root)
                            access.active()
                            results += candidate to access.completePlan(chosen.info)
                            finished += candidate.url
                            MonitoringStore.log(activity,"Vimeo browser download: verified matching complete video and audio playlists; segments=${chosen.info.optInt("_app_expected_segments")}; URL/header values omitted")
                        } else {
                            MonitoringStore.log(activity,"Vimeo browser download: no matching complete pair; playlistCandidates=${playlists.size}; standard detection retained")
                        }
                    } catch (e: Exception) {
                        MonitoringStore.log(activity,"Vimeo browser download: paired playlist check unavailable (${e.javaClass.simpleName}); URL/header values omitted")
                    }
                }
            }
            for(candidate in pool.takeIf { results.isEmpty() }.orEmpty()) {
                if(closed || generation!=epoch || System.nanoTime()>deadline) break
                val player=active.firstOrNull { it.frame==candidate.frame } ?: active.singleOrNull()
                finished += candidate.url
                try {
                    val access=VerifiedMediaAccess(page,agent,{ target ->
                        val h=if(URI(target).host==URI(candidate.url).host) candidate.headers else candidate.headers.filterKeys { it.lowercase() in setOf("referer","origin","user-agent") }
                        h.filterKeys { !it.equals("cookie",true) } + mapOf("Cookie" to (h.entries.firstOrNull { it.key.equals("cookie",true) }?.value ?: cookieManager.getCookie(target).orEmpty()))
                    },{ closed || generation!=epoch || System.nanoTime()>deadline })
                    val info=try {
                        access.plan(candidate.url,page,pageTitle.ifBlank { player?.title.orEmpty() },player?.duration ?: 0.0,DownloadMediaPolicy.audioOnly(candidate.url), requirePlaylist=BrowserCandidatePolicy.requiresPlaylist(candidate.mediaKind))
                    } catch(e: VerifiedMediaAccess.MissingPlaylist) {
                        val seen=snapshots[candidate.url] ?: throw e
                        if(player==null || player.frame!=seen.frame || player.drm || !BrowserImageTsFallback.scope(page,player.page,candidate.url) || DownloadMediaPolicy.audioOnly(candidate.url)) throw e
                        val matched=observedChunks.filterValues { it==seen.frame }.keys
                        BrowserImageTsFallback.build(candidate.url,seen.body,page,pageTitle.ifBlank { player.title },player.duration,matched, verifyFirstSegment={ segment ->
                            val sample=VerifiedMediaAccess(player.page,agent,{ _ -> emptyMap() },{ closed || generation!=epoch },budgetMs=4500,
                                allowedUrl={ BrowserImageTsFallback.sameHttpsHost(it,"hen01.top") }).read(segment,useRange=false)
                            MonitoringStore.log(activity,"Browser Assist checked first segment bytes; imageLabeledTransport=${sample.mislabeledTs}; URL/header values omitted")
                            sample.mislabeledTs
                        }) { target ->
                            access.headers(target).filterKeys { it.lowercase() in setOf("referer","origin","user-agent") }
                        }.also { MonitoringStore.log(activity,"Browser Assist used the playing frame’s snapshot for image-labeled transport segments; expectedSegments=${it.optInt("_app_expected_segments")}; URL/header values omitted") }
                    }
                    val duration=info.optDouble("_app_expected_duration",0.0);val expected=player?.duration ?: 0.0
                    if(expected>0 && duration>0 && kotlin.math.abs(expected-duration)>maxOf(10.0,expected*0.03)) {
                        MonitoringStore.log(activity,"download candidate rejected: duration mismatch; playerSeconds=${expected.toInt()}; playlistSeconds=${duration.toInt()}; values omitted");continue
                    }
                    val label=listOf(selectedChoice.audio.uppercase(),selectedChoice.server).filter(String::isNotBlank).joinToString(" · ")
                    if(label.isNotBlank()) info.put("title",info.optString("title")+" ["+label+"]")
                    info.put("_app_variant",selectedChoice.variant()).put("_app_audio",selectedChoice.audio).put("_app_server",selectedChoice.server)
                    results+=candidate to info
                    MonitoringStore.log(activity,"download candidate verified; kind=${candidate.mediaKind}; expectedSeconds=${duration.toInt()}; segments=${info.optInt("_app_expected_segments")}; activeFrame=${candidate.frame in frameIds}; URL values omitted")
                } catch(e: Exception) {
                    if(e is java.util.concurrent.CancellationException || System.nanoTime()>deadline) finished.remove(candidate.url)
                    val kind=MonitoringFailure.kind(MonitoringStore.error(e))
                    rejected[kind]=(rejected[kind] ?: 0)+1
                    MonitoringStore.log(activity,"download candidate rejected; kind=${candidate.mediaKind}; reason=$kind; ${MonitoringStore.error(e)}; URL/header values omitted")
                }
            }
            activity.runOnUiThread {
                busy=false
                if(closed || epoch!=generation) { status("Playback changed while checking. Play the new selection and detect again.");return@runOnUiThread }
                checkedUrls.addAll(finished)
                results.forEach { verified[it.first.url]=it }
                val pending=candidates.values.any { it.url !in checkedUrls && it.mediaKind in BrowserCandidatePolicy.kinds && !adFrames.containsKey(it.frame) && !MediaUrlClassifier.isExpired(it.url) }
                val allVerified=verified.values.toList()
                // Prefer the master over its inspected children, retaining all renditions for the preset.
                val children=allVerified.flatMap { (_,info)->val f=info.optJSONArray("formats");(0 until (f?.length() ?: 0)).mapNotNull { f?.optJSONObject(it)?.optString("url") } }.toSet()
                val roots=allVerified.filter { (candidate,info)->candidate.url !in children || (info.optJSONArray("formats")?.length() ?: 0)>1 }.ifEmpty { allVerified }
                if(roots.isEmpty()) { status("No complete media verified in this batch. "+(if(pending) "Tap Detect again to check the remaining requests." else "Keep the video playing, then Detect again to check new requests.")+" See monitoring log for details.");return@runOnUiThread }
                fun choose(pair: Pair<Candidate,JSONObject>) {
                    val (candidate,info)=pair
                    status("Selected ${info.optDouble("_app_expected_duration").toInt()} seconds; preparing download…")
                    fun finishSelection() { completed(Intent().putExtra(BrowserSessionActivity.EXTRA_MEDIA_URL,candidate.url)
                        .putExtra(BrowserSessionActivity.EXTRA_REFERER,page).putExtra(BrowserSessionActivity.EXTRA_USER_AGENT,agent)
                        .putExtra(BrowserSessionActivity.EXTRA_DOWNLOAD_INFO_JSON,info.toString())
                        .putExtra(BrowserSessionActivity.EXTRA_DOWNLOAD_DIAGNOSTICS,(if (info.optBoolean("_app_vimeo_browser_pair")) "Vimeo: matched complete video and audio playlists. " else "") + "Verified content-based playback; audio=${selectedChoice.audio.ifBlank { "default" }}; server=${selectedChoice.server.ifBlank { "selected playback" }}; expectedSegments=${info.optInt("_app_expected_segments")}; URLs omitted")
                        .putExtra(BrowserSessionActivity.EXTRA_MODE,BrowserSessionActivity.MODE_DOWNLOAD)) }
                    if(info.optBoolean("_app_audio_only")) AlertDialog.Builder(activity).setTitle("Only audio selected")
                        .setMessage("This source is an audio rendition. Download audio only, or play the intended video and detect again.")
                        .setPositiveButton("Audio only") { _,_->finishSelection() }.setNegativeButton("Detect again",null).show()
                    else finishSelection()
                }
                if (roots.size == 1 && !pending) {
                    choose(roots[0])
                } else {
                    fun submitAll() {
                        if (closed || busy) return
                        if (epoch != generation) {
                            status("Playback changed. Detect the sources again.")
                            return
                        }
                        busy = true
                        status("Preparing ${roots.size} downloads for the queue…")
                        Thread {
                            val staged = runCatching {
                                val sources = roots.mapIndexed { index, (candidate, originalInfo) ->
                                    val info = JSONObject(originalInfo.toString())
                                    val title = info.optString("title").ifBlank { "Browser selected media" }
                                    info.put("title", "Source ${index + 1} - ${title.take(100)}")
                                    val diagnostics = "Verified browser source ${index + 1} of ${roots.size}; " +
                                        "expectedSegments=${info.optInt("_app_expected_segments")}; URLs omitted"
                                    BrowserDownloadBatch.Source(candidate.url, info, diagnostics)
                                }
                                BrowserDownloadBatch.write(activity, BrowserDownloadBatch.Batch(page, agent, sources))
                            }
                            activity.runOnUiThread {
                                busy = false
                                if (closed || epoch != generation || activity.isFinishing || activity.isDestroyed) {
                                    staged.getOrNull()?.let { BrowserDownloadBatch.discard(activity, it) }
                                    if (!closed && !activity.isFinishing && !activity.isDestroyed)
                                        status("Playback changed. Detect the sources again.")
                                    return@runOnUiThread
                                }
                                staged.onSuccess(completed).onFailure {
                                    status("Could not prepare all sources. Detect again or select one source.")
                                }
                            }
                        }.start()
                    }
                    val hasAudioOnly = roots.any { (_, info) -> info.optBoolean("_app_audio_only") }
                    val labels = roots.mapIndexed { index, (_, info) ->
                        val seconds = info.optDouble("_app_expected_duration", 0.0).toInt()
                        val duration = if (seconds > 0) "$seconds seconds" else "Duration unknown"
                        val type = if (info.optBoolean("_app_audio_only")) "Audio only"
                            else "${info.optJSONArray("formats")?.length() ?: 1} format(s)"
                        "${index + 1}. ${info.optString("title").take(35)} · $duration · $type"
                    }.toTypedArray()
                    status(if(pending) "Choose a verified source or check more requests." else "Choose a source or download all ${roots.size}.")
                    val chooser=AlertDialog.Builder(activity).setTitle("Choose the intended video")
                        .setItems(labels) { _, which -> choose(roots[which]) }
                        .setPositiveButton("Download all") { _, _ ->
                            if (hasAudioOnly) AlertDialog.Builder(activity).setTitle("Include audio-only sources?")
                                .setMessage("Download all adds each listed source, including any marked Audio only.")
                                .setPositiveButton("Download all") { _, _ -> submitAll() }
                                .setNegativeButton("Cancel", null).show()
                            else submitAll()
                        }
                        .setNegativeButton("Cancel", null)
                    if(pending) chooser.setNeutralButton("Check more") { _,_->detect() }
                    chooser.show()
                }
            }
        }.start()
    }
}
