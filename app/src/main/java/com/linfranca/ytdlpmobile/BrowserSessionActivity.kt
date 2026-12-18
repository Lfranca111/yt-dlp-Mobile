package com.linfranca.ytdlpmobile

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.webkit.CookieManager
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.linfranca.ytdlpmobile.databinding.ActivityBrowserSessionBinding
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class BrowserSessionActivity : DisplayActivity() {
    private var downloadDiscovery: BrowserDownloadDiscovery?=null

    private lateinit var binding: ActivityBrowserSessionBinding
    private val mediaCandidates = ConcurrentHashMap<String, MediaCandidate>()
    private lateinit var pageUrl: String
    private val mediaState get() = recoveryTaskId.takeIf { it.isNotBlank() }?.let {
        MediaTaskRuntime.manualState(it) ?: MediaTaskState()
    } ?: MediaTaskRuntime.state(captureLease,pageUrl,false)
    private var recoveryTaskId = ""
    private lateinit var mode: String
    private val pollHandler = Handler(Looper.getMainLooper())
    private var captureActive = false
    private var startPending = false
    private var stopRequested = false
    private var polling = false
    private var capturedBytes = 0L
    private var receiverRegistered = false
    private var stateReceiverRegistered = false
    private var refreshReceiverRegistered = false
    private var nativeRecordingActive = false
    private var nativeRecordingCompleted = false
    private var renewalVideoUrl = ""
    private var renewalAudioUrl = ""
    private val lastRenewalOffer = mutableMapOf<String, String>()
    private var waitingForActualStream = false
    private var recoveryGeneration = 0
    private val verifiedRecoveryTracks = mutableSetOf<String>()
    private val renewalChecks = mutableSetOf<String>()
    private val deliveryObservations = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private var streamDiagnostics = "No playlist body inspected; delivery unknown."
    @Volatile private var pageRequestUrl = ""
    @Volatile private var pageRequestHeaders: Map<String, String> = emptyMap()
    private var pageLoadObservation = "no completed page load observed"
    private var mainPageHttpError: Int? = null
    private var lastPageReloadAt = 0L
    private val renewalPoll = object : Runnable {
        override fun run() {
            if (!nativeRecordingActive || isFinishing || isDestroyed) return
            syncRecorderRenditions()
            recordBrowserEvent("browser_renewal_poll")
            if (waitingForActualStream) {
                checkPlayerAfterReload()
            } else {
                offerRenewal("video")
                offerRenewal("audio")
            }
            pollHandler.postDelayed(this, 20_000L)
        }
    }
    private val refreshReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val incoming=intent?.getStringExtra(TransferQueue.JOB).orEmpty()
            if(incoming.isNotBlank() && incoming!=captureLease && incoming!=MediaTaskRuntime.idForPage(pageUrl,false)) return

            if (intent?.action != RecordingService.ACTION_BROWSER_REFRESH_REQUEST || !nativeRecordingActive) return
            recordBrowserEvent("browser_refresh_request_received")
            if (binding.streamRecoveryControls.visibility == View.VISIBLE && hasWindowFocus()) {
                recordBrowserEvent("browser_refresh_deferred_during_manual_recovery")
                return
            }
            val now = SystemClock.elapsedRealtime()
            if (now - lastPageReloadAt < 60_000L) {
                recordBrowserEvent("browser_reload_skipped_cooldown")
                return
            }
            lastPageReloadAt = now
            beginFreshRecovery("automatic")
            recordBrowserEvent("browser_page_reload_attempt")
            binding.webView.reload()
        }
    }
    private val stopReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val incoming=intent?.getStringExtra(TransferQueue.JOB).orEmpty()
            if(incoming.isNotBlank() && incoming!=captureLease && incoming!=MediaTaskRuntime.idForPage(pageUrl,false)) return

            when (intent?.action) {
                RecordingService.ACTION_BROWSER_STOP_REQUEST -> stopBrowserRecording()
                RecordingService.ACTION_BROWSER_FINALIZING -> if (nativeRecordingActive) {
                    pollHandler.removeCallbacks(renewalPoll)
                    waitingForActualStream = false
                    binding.webView.stopLoading()
                    binding.webView.loadUrl("about:blank")
                    binding.browserStatus.text = "Recording stopped. Saving the captured media…"
                }
            }
        }
    }
    private val recordingStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val incoming=intent?.getStringExtra(TransferQueue.JOB).orEmpty()
            if(incoming.isNotBlank() && incoming!=captureLease && incoming!=MediaTaskRuntime.idForPage(pageUrl,false)) return

            val update = intent ?: return
            if (!nativeRecordingActive || update.action != DownloadService.ACTION_STATE) return
            if (update.getBooleanExtra(DownloadService.EXTRA_RUNNING, true)) {
                if (!update.getBooleanExtra(RecordingService.EXTRA_403_RECOVERY_AVAILABLE, false)) {
                    binding.streamRecoveryControls.visibility = View.GONE
                }
                return
            }
            nativeRecordingActive = false
            nativeRecordingCompleted = true
            pollHandler.removeCallbacks(renewalPoll)
            // Close the player only once the capture service has stopped.
            binding.webView.stopLoading()
            binding.webView.loadUrl("about:blank")
            binding.browserStatus.text = update.getStringExtra(DownloadService.EXTRA_STATUS)
                ?: "Recording finished. Check the main screen for details."
            binding.cancelButton.isEnabled = true
            binding.cancelButton.text = "Close"
            binding.streamRecoveryControls.visibility = View.GONE
        }
    }

    private lateinit var cleanProfile: CleanWebsiteSession.Profile
    private var browserInitFailed=false
    private var subresourceErrorsLogged=0

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityBrowserSessionBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applyInsets()

        pageUrl = intent.getStringExtra(EXTRA_PAGE_URL).orEmpty()
        mode = intent.getStringExtra(EXTRA_MODE) ?: MODE_DOWNLOAD
        if (intent.getBooleanExtra(EXTRA_RECOVERY, false)) {
            recoveryTaskId = intent.getStringExtra(TransferQueue.JOB).orEmpty().ifBlank { MediaTaskRuntime.idForPage(pageUrl,false) }
            if (recoveryTaskId.isNotBlank()) captureLease = recoveryTaskId
        }
        if (!pageUrl.startsWith("http://") && !pageUrl.startsWith("https://")) {
            finish()
            return
        }
        val recoveryClean = if(recoveryTaskId.isNotBlank()) runCatching {
            val job=TransferQueue.jobs(this).find { it.optString("id")==recoveryTaskId }
            job?.let { Intent.parseUri(it.getString("payload"),Intent.URI_INTENT_SCHEME).getBooleanExtra(CleanWebsiteSession.EXTRA,false) } ?: false
        }.getOrDefault(false) else false
        cleanProfile = CleanWebsiteSession.Profile(this, intent.getBooleanExtra(CleanWebsiteSession.EXTRA,false) || recoveryClean)
        try { cleanProfile.attach(binding.webView) } catch(e: Exception) {
            browserInitFailed=true
            val warning=if(!CleanWebsiteSession.supported()) CleanWebsiteSession.UNAVAILABLE else "Clean browser initialization failed ("+e.javaClass.simpleName+"); no shared session used."
            MonitoringStore.log(this,warning)
            android.widget.Toast.makeText(this,warning,android.widget.Toast.LENGTH_LONG).show()
            finish();return
        }
        MonitoringStore.log(this,"Browser Assist session started; clean=${cleanProfile.isolated}; host=${android.net.Uri.parse(pageUrl).host}; values omitted")
        if (mode == MODE_RECORD) {
            ContextCompat.registerReceiver(this, refreshReceiver,
                IntentFilter(RecordingService.ACTION_BROWSER_REFRESH_REQUEST), ContextCompat.RECEIVER_NOT_EXPORTED)
            refreshReceiverRegistered = true
            ContextCompat.registerReceiver(this, stopReceiver,
                IntentFilter().apply {
                    addAction(RecordingService.ACTION_BROWSER_STOP_REQUEST)
                    addAction(RecordingService.ACTION_BROWSER_FINALIZING)
                }, ContextCompat.RECEIVER_NOT_EXPORTED)
            receiverRegistered = true
            ContextCompat.registerReceiver(this, recordingStateReceiver,
                IntentFilter(DownloadService.ACTION_STATE), ContextCompat.RECEIVER_NOT_EXPORTED)
            stateReceiverRegistered = true
            binding.audioSyncControls.visibility = View.VISIBLE
            val savedMs = getSharedPreferences("recording_audio_sync", MODE_PRIVATE)
                .getInt(audioSyncPreferenceKey(), 0)
            binding.audioDelayInput.setText(String.format(Locale.US, "%.2f", savedMs / 1000.0))
        }

        cleanProfile.cookies.apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(binding.webView, true)
        }

        binding.webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = true
            databaseEnabled = true
            loadsImagesAutomatically = true
        }
        BrowserCookieInterception.enable(binding.webView.settings)
        BrowserPageZoom.install(binding.webView,binding.browserZoomInButton,
            binding.browserZoomOutButton,binding.browserResetZoomButton)
        binding.browserBackButton.setOnClickListener {
            if(binding.webView.canGoBack()) {
                binding.webView.goBack()
                MonitoringStore.log(this,"Browser Assist back navigation; recording state retained")
            }
        }
        val browserNavigation = BrowserWebNavigation.Session()
        var appLinkBlocked = false
        fun handleAppLink(request: WebResourceRequest?): Boolean {
            if (request == null) return false
            val link = request.url
            if (!BrowserWebNavigation.isAppScheme(link.scheme)) return false
            if (request.isForMainFrame && !captureActive && !nativeRecordingActive && !nativeRecordingCompleted) {
                val webTarget = browserNavigation.recover(link.toString(), request.hasGesture() && !request.isRedirect)
                appLinkBlocked = webTarget == null
                if (webTarget != null) binding.webView.loadUrl(webTarget)
                else binding.browserStatus.text = BrowserWebNavigation.APP_LINK_BLOCKED
            }
            return true
        }
        // Keep multi-window dispatch enabled so target=_blank cannot replace the main page.
        binding.webView.settings.javaScriptCanOpenWindowsAutomatically = false
        binding.webView.settings.setSupportMultipleWindows(true)
        binding.webView.webChromeClient = object : android.webkit.WebChromeClient() {
            override fun onCreateWindow(view: WebView?, dialog: Boolean, userGesture: Boolean,
                                        message: android.os.Message?): Boolean {
                MonitoringStore.log(this@BrowserSessionActivity,
                    "Browser popup blocked; userGesture=$userGesture; dialog=$dialog; historyAvailable=${binding.webView.canGoBack()}; URL values omitted")
                return false
            }
        }
        if(mode==MODE_DOWNLOAD) downloadDiscovery=BrowserDownloadDiscovery(this,binding.webView,pageUrl,
            status={ binding.browserStatus.text=it },completed={ setResult(Activity.RESULT_OK,it.putExtra(CleanWebsiteSession.EXTRA,cleanProfile.isolated));finish() }, cookieManager=cleanProfile.cookies)
        binding.webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                if (handleAppLink(request)) return true
                if (request?.isForMainFrame == true && request.hasGesture() && !request.isRedirect &&
                    BrowserWebNavigation.isWebScheme(request.url.scheme)) {
                    appLinkBlocked = false
                    val original = request.url.toString()
                    val target = browserNavigation.open(original)
                    if (target != original && view != null) {
                        view.loadUrl(target)
                        return true
                    }
                }
                return false
            }
            override fun doUpdateVisitedHistory(view: WebView?,url: String?,isReload: Boolean) {
                if (mode == MODE_TEXT && url == binding.webView.url && url != postDocumentUrl) {
                    postDocumentUrl = url
                    resetPostSelection(cleanPage = true)
                }
                binding.browserBackButton.isEnabled=binding.webView.canGoBack()
            }
            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): android.webkit.WebResourceResponse? {
                if (mode == MODE_TEXT) return super.shouldInterceptRequest(view, request)
                request?.url?.toString()?.let { candidate ->
                    downloadDiscovery?.observe(candidate,request.requestHeaders)
                    if (request.isForMainFrame) {
                        pageRequestUrl = candidate
                        pageRequestHeaders = WebpageAccessDiagnostic.pageHeaders(request.requestHeaders)
                    }
                    val path = request.url.path.orEmpty().lowercase()
                    val observation = when {
                        path.endsWith(".m3u8") -> "delivery_hls_request_observed"
                        path.endsWith(".mpd") -> "delivery_dash_request_observed"
                        path.endsWith(".mp4") || path.endsWith(".webm") -> "delivery_direct_media_request_observed"
                        else -> null
                    }
                    if (observation != null && deliveryObservations.add(observation)) {
                        binding.webView.post { recordBrowserEvent(observation) }
                    }
                    if (request.requestHeaders.keys.any { it.equals("range", true) } &&
                        deliveryObservations.add("delivery_byte_range_request_observed")) {
                        binding.webView.post { recordBrowserEvent("delivery_byte_range_request_observed") }
                    }
                    if (MediaUrlClassifier.isDirectMediaUrl(candidate)) {
                        val now = System.currentTimeMillis()
                        val headers = request.requestHeaders
                            .filterKeys { it.lowercase() in SAFE_CAPTURED_HEADERS }
                        if (mode == MODE_RECORD && MouflonPlaylistResolver.observe(candidate, headers +
                                mapOf("Cookie" to (headers.entries.firstOrNull { it.key.equals("cookie", true) }?.value
                                    ?: cleanProfile.cookies.getCookie(candidate).orEmpty())))) {
                            if (nativeRecordingActive) binding.webView.post {
                                recordBrowserEvent("mouflon_browser_request_observed",
                                    if (path.endsWith(".m3u8")) "playlist request; values omitted" else "segment/init request; values omitted")
                            }
                        }
                        mediaCandidates.compute(candidate) { _, existing ->
                            MediaCandidate(candidate, now, headers.ifEmpty { existing?.headers.orEmpty() })
                        }
                        if (MediaUrlClassifier.isContinuousManifest(candidate)) {
                            binding.webView.post {
                                if (nativeRecordingActive && !waitingForActualStream) {
                                    syncRecorderRenditions()
                                    if (sameRendition(renewalVideoUrl, candidate)) offerRenewal("video")
                                    if (sameRendition(renewalAudioUrl, candidate)) offerRenewal("audio")
                                }
                            }
                        }
                    }
                }
                return super.shouldInterceptRequest(view, request)
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                downloadDiscovery?.navigation()
                if (mode == MODE_TEXT) {
                    postDocumentUrl = url
                    resetPostSelection(cleanPage = false)
                }
                mainPageHttpError = null
                subresourceErrorsLogged=0
                pageLoadObservation = "navigation started; result not yet observed"
                super.onPageStarted(view, url, favicon)
            }

            override fun onReceivedHttpError(view: WebView?, request: WebResourceRequest?, response: android.webkit.WebResourceResponse?) {
                if (request?.isForMainFrame == true) {
                    mainPageHttpError = response?.statusCode
                    val warning=CleanWebsiteSession.httpWarning(response?.statusCode ?: 0,cleanProfile.isolated)
                    binding.browserStatus.text=warning
                    MonitoringStore.log(this@BrowserSessionActivity, "Browser Assist main-frame HTTP; clean=${cleanProfile.isolated}; host=${request.url.host}; $warning")
                    pageLoadObservation = "main-frame HTTP error=${response?.statusCode}; page rendering not verified"
                    if (nativeRecordingActive) recordBrowserEvent("browser_page_http_error", "HTTP=${response?.statusCode}")
                }
                if(request?.isForMainFrame==false && (response?.statusCode ?: 0) in setOf(401,403,429,500,502,503) && subresourceErrorsLogged++<12) {
                    MonitoringStore.log(this@BrowserSessionActivity,"Browser Assist subresource HTTP; status=${response?.statusCode}; host=${request.url.host}; media=${MediaUrlClassifier.isDirectMediaUrl(request.url.toString())}; clean=${cleanProfile.isolated}; not proof of page failure")
                }
                super.onReceivedHttpError(view, request, response)
            }

            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: android.webkit.WebResourceError?) {
                if (request?.isForMainFrame == true) {
                    mainPageHttpError = -1
                    val warning=CleanWebsiteSession.networkWarning(error?.errorCode ?: 0)
                    binding.browserStatus.text=warning
                    MonitoringStore.log(this@BrowserSessionActivity, "Browser Assist main-frame network failure; clean=${cleanProfile.isolated}; host=${request.url.host}; $warning")
                    pageLoadObservation = "main-frame network error=${error?.errorCode}"
                }
                super.onReceivedError(view, request, error)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                if (mode != MODE_TEXT) view?.let { if(!cleanProfile.isolated) MonitoringSession.observePage(it,"browser-page-finished") }
                if (mainPageHttpError == null) browserNavigation.pageVisible(url)
                downloadDiscovery?.ready()
                binding.browserBackButton.isEnabled=binding.webView.canGoBack()
                if (mainPageHttpError == null) pageLoadObservation = "page-finished observed; no main-frame HTTP error observed; content/playback not verified"
                if (nativeRecordingActive) {
                    recordBrowserEvent("browser_page_finished", pageLoadObservation)
                    checkPlayerAfterReload()
                    return
                }
                if (captureActive || nativeRecordingActive || nativeRecordingCompleted ||
                    (mode == MODE_TEXT && (manualPostFormat != null || postCaptureBusy))) return
                if(mainPageHttpError != null) return
                val completedUrl=url
                view?.let { browser ->
                    val script=runCatching { assets.open("monitoring/interaction-state.js").bufferedReader().use { it.readText() } }.getOrNull()
                    if(script!=null) browser.evaluateJavascript(script) { raw ->
                        val gate=runCatching { org.json.JSONTokener(raw).nextValue() as? String }.getOrNull()
                        if(gate in setOf("age","agreement","login","verification") && browser.url==completedUrl && mainPageHttpError==null && !nativeRecordingActive && !captureActive) {
                            MonitoringStore.log(this@BrowserSessionActivity,"Browser Assist page interaction detected; gate=$gate; clean=${cleanProfile.isolated}; HTTP success does not establish usable media")
                            binding.browserStatus.text=MonitoringInteractionPolicy.message(gate.orEmpty())+if(cleanProfile.isolated) " Clean session active." else " Try Clean Browser Assist if the same page works in Chrome."
                        }
                    }
                }
                binding.browserStatus.text = when {
                    appLinkBlocked -> BrowserWebNavigation.APP_LINK_BLOCKED
                    mode == MODE_TEXT -> "Open the full post, then tap Save post."
                    mode == MODE_RECORD -> (if(cleanProfile.isolated) "Clean session active. " else "")+"Play and unmute the actual video, then tap Find stream & record."
                    else -> (if(cleanProfile.isolated) "Clean session active. " else "")+"Play the video briefly, then tap Detect and download."
                }
            }
        }

        binding.cancelButton.setOnClickListener {
            when {
                captureActive -> discardBrowserRecording()
                nativeRecordingActive -> {
                    binding.cancelButton.isEnabled = false
                    binding.browserStatus.text = "Stopping and saving the recording…"
                    startService(Intent(this, RecordingService::class.java)
                        .setAction(RecordingService.ACTION_STOP_SAVE).putExtra(TransferQueue.JOB,captureLease.ifBlank { MediaTaskRuntime.idForPage(pageUrl,false) }))
                }
                else -> finish()
            }
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if(binding.webView.canGoBack()) { binding.webView.goBack();return }
                if (nativeRecordingActive) {
                    AlertDialog.Builder(this@BrowserSessionActivity)
                        .setTitle("Leave the playing stream?")
                        .setMessage("This site may stop supplying new live segments if its player closes. Keep this browser page open until you stop and save the recording.")
                        .setPositiveButton("Leave anyway") { _, _ -> finish() }
                        .setNegativeButton("Keep page open", null)
                        .show()
                } else finish()
            }
        })
        binding.useMediaButton.setOnClickListener {
            if (mode == MODE_RECORD) {
                if (nativeRecordingActive) {
                    binding.useMediaButton.isEnabled = false
                    binding.cancelButton.isEnabled = false
                    binding.browserStatus.text = "Stopping and saving the recording…"
                    startService(Intent(this, RecordingService::class.java)
                        .setAction(RecordingService.ACTION_STOP_SAVE).putExtra(TransferQueue.JOB,captureLease.ifBlank { MediaTaskRuntime.idForPage(pageUrl,false) }))
                } else findContinuousRecordingStream()
            } else if (mode == MODE_TEXT) choosePostFormat() else detectMedia()
        }
        binding.checkPlayingStreamButton.setOnClickListener {
            if (nativeRecordingActive) {
                recordBrowserEvent("manual_403_stream_check_requested")
                recoveryGeneration++
                lastRenewalOffer.clear()
                verifiedRecoveryTracks.clear()
                waitingForActualStream = true
                binding.browserStatus.text = "Checking the playing video for renewed stream URLs…"
                checkPlayerAfterReload()
            }
        }
        binding.recoveryStopSaveButton.setOnClickListener {
            if (nativeRecordingActive) {
                recordBrowserEvent("manual_403_stop_and_save_requested")
                binding.recoveryStopSaveButton.isEnabled = false
                binding.checkPlayingStreamButton.isEnabled = false
                binding.useMediaButton.isEnabled = false
                binding.cancelButton.isEnabled = false
                binding.browserStatus.text = "Stopping and saving the captured recording…"
                startService(Intent(this, RecordingService::class.java)
                    .setAction(RecordingService.ACTION_STOP_SAVE).putExtra(TransferQueue.JOB,captureLease.ifBlank { MediaTaskRuntime.idForPage(pageUrl,false) }))
            }
        }
        binding.useMediaButton.text = when (mode) {
            MODE_RECORD -> "Find stream & record"
            MODE_TEXT -> getString(R.string.save_post_text)
            else -> "Detect and download"
        }
        if (mode == MODE_TEXT) binding.browserStatus.text = "Loading post…"
        if (intent.getBooleanExtra(EXTRA_RECOVERY, false)) enterRecovery()
        binding.webView.loadUrl(browserNavigation.open(pageUrl))
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_RECOVERY, false)) enterRecovery()
    }

    private fun enterRecovery() {
        if (mode != MODE_RECORD || !mediaState.running ||
            mediaState.operation != mediaState.OPERATION_RECORD ||
            !mediaState.recording403RecoveryAvailable) return
        if (!nativeRecordingActive) {
            renewalVideoUrl = mediaState.recordingVideoUrl
            renewalAudioUrl = mediaState.recordingAudioUrl
            if (renewalVideoUrl.isBlank()) return
            nativeRecordingActive = true
            binding.useMediaButton.text = "Stop & save"
            pollHandler.removeCallbacks(renewalPoll)
            pollHandler.postDelayed(renewalPoll, 20_000L)
        }
        beginFreshRecovery("manual")
        binding.streamRecoveryControls.visibility = View.VISIBLE
        binding.recoveryStopSaveButton.isEnabled = true
        binding.checkPlayingStreamButton.isEnabled = true
        binding.browserStatus.text = "The recorder is still trying automatically. Complete any site check, play the actual stream, then tap Check playing stream. If it ended, tap Stop & save."
        recordBrowserEvent("manual_403_browser_opened")
    }

    private fun findContinuousRecordingStream() {
        if (mediaState.running) {
            binding.browserStatus.text = "Finish the current process before recording."
            return
        }
        binding.browserStatus.text = "Finding the playing video's continuous stream…"
        binding.webView.evaluateJavascript("""
            (function() {
              const video = Array.from(document.querySelectorAll('video'))
                .filter(v => { const r = v.getBoundingClientRect();
                  return r.width > 80 && r.height > 45 && !v.paused && !v.ended; })[0];
              const ad = !!document.querySelector('.ad-showing, .ad-playing, .video-ads, .ima-ad-container, [data-ad-state="playing"]');
              const urls = video ? [video.currentSrc, video.src].concat(
                Array.from(video.querySelectorAll('source')).map(s => s.src)).filter(Boolean) : [];
              return JSON.stringify({playing: !!video, ad: ad, urls: urls,
                resources: performance.getEntriesByType('resource').slice(-500).map(r => r.name),
                blob: !!video && (video.currentSrc || video.src || '').startsWith('blob:'),
                srcObject: !!video && !!video.srcObject,
                drm: !!video && !!video.mediaKeys});
            })();
        """.trimIndent()) { raw ->
            val payload = parseBrowserResponse(raw)
            if (payload?.optBoolean("playing") != true) {
                binding.browserStatus.text = "Play the actual video first, then try again."
                return@evaluateJavascript
            }
            if (payload.optBoolean("ad")) {
                mediaCandidates.clear()
                binding.browserStatus.text = "Wait for the in-video ad to finish, then try again."
                return@evaluateJavascript
            }
            val now = System.currentTimeMillis()
            val activeUrls = payload.optJSONArray("urls").toStringList().toSet()
            payload.optJSONArray("resources").toStringList()
                .filter(MediaUrlClassifier::isContinuousManifest)
                .forEach { url -> mediaCandidates.putIfAbsent(url, MediaCandidate(url, now, emptyMap())) }
            val manifests = mediaCandidates.values.filter {
                now - it.capturedAtMs < 30_000L && MediaUrlClassifier.isContinuousManifest(it.url)
            }
            val primary = manifests.filter { MediaUrlClassifier.streamKind(it.url) != MediaUrlClassifier.StreamKind.AUDIO }
                .maxByOrNull { MediaUrlClassifier.score(it.url, it.url in activeUrls, it.capturedAtMs) }
            val currentPage = binding.webView.url ?: pageUrl
            val youtubePage = runCatching { java.net.URI(currentPage).host.orEmpty().lowercase() }
                .getOrDefault("").let { it == "youtube.com" || it.endsWith(".youtube.com") || it == "youtu.be" }
            if (primary == null && !youtubePage) {
                binding.browserStatus.text = "No continuous HLS/DASH playlist was found. This player may use short segments or a protected stream; it cannot be safely recorded in the background."
                return@evaluateJavascript
            }
            streamDiagnostics = StreamDeliveryDiagnostics.describeUrl(primary?.url.orEmpty()) +
                " Browser evidence: blob=${payload.optBoolean("blob")}, media stream object=${payload.optBoolean("srcObject")}, media keys=${payload.optBoolean("drm")}. " +
                "Blob does not distinguish MediaSource from other blob playback; media stream object does not prove WebRTC."
            binding.useMediaButton.isEnabled = false
            binding.browserStatus.text = "Checking the selected playlist for audio…"
            val userAgent = binding.webView.settings.userAgentString
            val playlistCookie = primary?.let { cleanProfile.cookies.getCookie(it.url).orEmpty() }.orEmpty()
            lifecycleScope.launch {
                val inspection = if (primary != null && MediaUrlClassifier.isContinuousManifest(primary.url)) {
                    withContext(Dispatchers.IO) { inspectRecordingPlaylist(primary, currentPage, userAgent, playlistCookie) }
                } else StreamManifestAudio.Inspection(StreamManifestAudio.Status.UNKNOWN)
                if (isFinishing || isDestroyed) return@launch
                binding.useMediaButton.isEnabled = true
                val pairedVideo = inspection.videoUrl?.takeIf(MediaUrlClassifier::isContinuousManifest)
                val pairedAudio = inspection.audioUrl?.takeIf(MediaUrlClassifier::isContinuousManifest)
                val video = pairedVideo ?: primary?.url ?: currentPage
                val audioFromMaster = if (pairedVideo != null && pairedAudio != null) {
                    mediaCandidates[pairedAudio]?.takeIf { now - it.capturedAtMs < 30_000L }
                        ?: MediaCandidate(pairedAudio, now, emptyMap())
                } else null
                // A sibling audio playlist may be loaded separately by a site's player.
                val observedAudio = if (audioFromMaster == null && primary != null &&
                    inspection.status != StreamManifestAudio.Status.INCLUDED && video.substringBefore('?').endsWith(".m3u8", true)) {
                    manifests.filter { MediaUrlClassifier.streamKind(it.url) == MediaUrlClassifier.StreamKind.AUDIO &&
                        it.url != video && MediaUrlClassifier.sameStreamFamily(video, it.url) }
                        .maxByOrNull(MediaCandidate::capturedAtMs)
                } else null
                val audio = audioFromMaster ?: observedAudio
                val audioConfirmed = inspection.status == StreamManifestAudio.Status.INCLUDED || audioFromMaster != null
                val launch = { launchNativeRecording(video, audio, primary, currentPage) }
                if (!audioConfirmed) {
                    AlertDialog.Builder(this@BrowserSessionActivity)
                        .setTitle("Audio is not confirmed")
                        .setMessage(if (audio == null) {
                            "No separate audio playlist was confirmed. This recording may be silent. Continue anyway, or cancel and unmute the player before trying again."
                        } else {
                            "A possible separate audio playlist was found, but its match could not be confirmed. Continue and check a short recording for sound, or cancel."
                        })
                        .setPositiveButton("Continue") { _, _ -> launch() }
                        .setNegativeButton("Cancel", null)
                        .show()
                } else launch()
            }
        }
    }

    private fun inspectRecordingPlaylist(candidate: MediaCandidate, page: String, userAgent: String, cookie: String): StreamManifestAudio.Inspection =
        runCatching {
            val connection = URL(candidate.url).openConnection() as HttpURLConnection
            connection.connectTimeout = 8_000
            connection.readTimeout = 8_000
            connection.setRequestProperty("User-Agent", candidate.header("user-agent").ifBlank { userAgent })
            connection.setRequestProperty("Referer", candidate.header("referer").ifBlank { page })
            val requestCookie = candidate.header("cookie").ifBlank { cookie }
            if (requestCookie.isNotBlank()) connection.setRequestProperty("Cookie", requestCookie)
            try {
                val status = connection.responseCode
                streamDiagnostics += "\nManifest inspection HTTP=$status; header values omitted."
                val content = InputStreamReader(connection.inputStream, Charsets.UTF_8).use { reader ->
                    val text = StringBuilder()
                    val chars = CharArray(4096)
                    while (text.length < 256_000) {
                        val count = reader.read(chars, 0, minOf(chars.size, 256_000 - text.length))
                        if (count <= 0) break
                        text.append(chars, 0, count)
                    }
                    text.toString()
                }
                streamDiagnostics += "\n" + StreamDeliveryDiagnostics.describe(candidate.url, content)
                StreamManifestAudio.inspect(candidate.url, content)
            } finally { connection.disconnect() }
        }.onFailure {
            streamDiagnostics += "\nManifest inspection failed: ${it.javaClass.simpleName}; live status and tracks unknown."
        }.getOrDefault(StreamManifestAudio.Inspection(StreamManifestAudio.Status.UNKNOWN))

    private fun launchNativeRecording(video: String, audio: MediaCandidate?, primary: MediaCandidate?, page: String) {
        val delaySeconds = binding.audioDelayInput.text.toString().trim().replace(',', '.').toDoubleOrNull()
        if (delaySeconds == null || !delaySeconds.isFinite() || delaySeconds !in -10.0..10.0) {
            binding.browserStatus.text = "Enter an audio sync adjustment between -10 and +10 seconds. Use 0 if unsure."
            return
        }
        val delayMs = (delaySeconds * 1000).toInt()
        // A master playlist and its video/audio playlists can live on different
        // hosts or use different partitioned cookies. Keep each session scoped
        // to the URL that the recorder will actually request.
        fun cookies(url: String, candidate: MediaCandidate?): String =
            candidate?.takeIf { it.url == url }?.header("cookie").orEmpty().ifBlank {
                cleanProfile.cookies.getCookie(url).orEmpty()
            }
        val videoCandidate = mediaCandidates[video]?.takeIf {
            System.currentTimeMillis() - it.capturedAtMs < 30_000L
        } ?: primary?.takeIf { it.url == video }
        val videoHeaders = (videoCandidate?.headers ?: primary?.headers.orEmpty())
            .filterKeys { !it.equals("cookie", ignoreCase = true) }
        val request = Intent(this, RecordingService::class.java).setAction(RecordingService.ACTION_START).putExtra(TransferQueue.JOB,captureLease.ifBlank { MediaTaskRuntime.idForPage(pageUrl,false) }).apply {
            putExtra(RecordingService.EXTRA_URL, video)
            val originalPage = binding.webView.url?.takeIf { it.startsWith("https://") || it.startsWith("http://") } ?: pageUrl
            putExtra(RecordingService.EXTRA_PAGE_URL, originalPage)
            putExtra(CleanWebsiteSession.EXTRA,cleanProfile.isolated)
            putExtra(RecordingService.EXTRA_PAGE_COOKIES, cleanProfile.cookies.getCookie(originalPage).orEmpty())
            putExtra(RecordingService.EXTRA_PAGE_USER_AGENT, binding.webView.settings.userAgentString)
            val capturedPageHeaders = if (WebpageAccessDiagnostic.sameOrigin(pageRequestUrl, originalPage)) pageRequestHeaders else emptyMap()
            putExtra(RecordingService.EXTRA_PAGE_HEADERS_JSON, JSONObject(WebpageAccessDiagnostic.pageHeaders(capturedPageHeaders)).toString())
            putExtra(RecordingService.EXTRA_PAGE_OBSERVATION, pageLoadObservation)
            putExtra(RecordingService.EXTRA_AUDIO_URL, audio?.url.orEmpty())
            putExtra(RecordingService.EXTRA_AUDIO_DELAY_MS, delayMs)
            putExtra(RecordingService.EXTRA_REFERER, primary?.header("referer").orEmpty().ifBlank { page })
            putExtra(RecordingService.EXTRA_COOKIES, cookies(video, videoCandidate))
            putExtra(RecordingService.EXTRA_AUDIO_COOKIES,
                audio?.let { cookies(it.url, it) }.orEmpty())
            putExtra(RecordingService.EXTRA_USER_AGENT, primary?.header("user-agent").orEmpty()
                .ifBlank { binding.webView.settings.userAgentString })
            putExtra(RecordingService.EXTRA_HEADERS_JSON, JSONObject(videoHeaders).toString())
            putExtra(RecordingService.EXTRA_AUDIO_HEADERS_JSON, JSONObject(audio?.headers.orEmpty()).toString())
            putExtra(RecordingService.EXTRA_STREAM_DIAGNOSTICS, streamDiagnostics + "\nNetwork observations: " + synchronized(deliveryObservations) { deliveryObservations.sorted().joinToString(", ") })
        }
        try {
            val id=TransferQueue.submit(this,request,"Browser-assisted stream recording",true,"")
            captureLease=id;captureAttempt=TransferQueue.jobs(this).find { it.optString("id")==id }?.optString("lease").orEmpty()
            if(!TransferQueue.owns(this,id)) {
                binding.browserStatus.text="Live stream queued. Open Queue & history to prioritize it; fresh detection may be needed."
                startActivity(Intent(this,TransferQueueActivity::class.java));return
            }
            getSharedPreferences("recording_audio_sync", MODE_PRIVATE).edit()
                .putInt(audioSyncPreferenceKey(), delayMs).apply()
            // The site may issue fresh short-lived media URLs while its player
            // runs. Keep this browser open so the relay can adopt them.
            nativeRecordingActive = true
            renewalVideoUrl = video
            renewalAudioUrl = audio?.url.orEmpty()
            lastRenewalOffer.clear()
            binding.useMediaButton.text = "Stop & save"
            if (WebViewFeature.isFeatureSupported(WebViewFeature.MUTE_AUDIO)) {
                WebViewCompat.setAudioMuted(binding.webView, true)
                recordBrowserEvent("browser_audio_output_muted")
            } else {
                binding.webView.evaluateJavascript("document.querySelectorAll('video,audio').forEach(m => { m.muted = true; });", null)
                recordBrowserEvent("browser_audio_element_mute_fallback")
            }
            binding.browserStatus.text = "Recording in the background. The browser session will supply fresh stream URLs when available."
            pollHandler.postDelayed(renewalPoll, 20_000L)
            // Keep this activity and its WebView in the task stack while the
            // main screen moves to the front. Do not destroy the browser.
            startActivity(Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        } catch (error: Exception) {
            binding.browserStatus.text = "Could not start background recording: ${error.message}"
        }
    }

    private fun audioSyncPreferenceKey(): String =
        "audio_delay_ms:" + runCatching { java.net.URI(pageUrl).host.orEmpty().lowercase() }.getOrDefault("")

    private fun sameRendition(original: String, fresh: String): Boolean =
        original.isNotBlank() && MediaUrlClassifier.isContinuousManifest(fresh) &&
            RecordingRenewalTarget.sameRoute(original, fresh) &&
            MediaUrlClassifier.sameStreamFamily(original, fresh)

    private fun recordBrowserEvent(code: String, detail: String = "") {
        if (!nativeRecordingActive) return
        runCatching {
            startService(Intent(this, RecordingService::class.java)
                .setAction(RecordingService.ACTION_BROWSER_EVENT).putExtra(TransferQueue.JOB,captureLease.ifBlank { MediaTaskRuntime.idForPage(pageUrl,false) })
                .putExtra(RecordingService.EXTRA_EVENT_CODE, code)
                .putExtra(RecordingService.EXTRA_EVENT_DETAIL, detail))
        }
    }

    private fun beginFreshRecovery(reason: String) {
        recoveryGeneration++
        mediaCandidates.clear()
        lastRenewalOffer.clear()
        verifiedRecoveryTracks.clear()
        waitingForActualStream = true
        // Forget observations, never cookies, DOM storage, or the captured file.
        binding.webView.evaluateJavascript("performance.clearResourceTimings();", null)
        recordBrowserEvent("fresh_detection_started_$reason")
    }

    private fun syncRecorderRenditions() {
        // Preflight may resolve a master to the actual media rendition. Renew
        // that verified track, retaining the existing same-rendition checks.
        if (mediaState.running && mediaState.operation == mediaState.OPERATION_RECORD &&
            mediaState.recordingVideoUrl.isNotBlank()) {
            val video = mediaState.recordingVideoUrl
            val audio = mediaState.recordingAudioUrl
            if (renewalVideoUrl != video || renewalAudioUrl != audio) {
                renewalVideoUrl = video
                renewalAudioUrl = audio
                lastRenewalOffer.clear()
                verifiedRecoveryTracks.clear()
                recordBrowserEvent("browser_renewal_targets_updated_from_recorder")
            }
        }
    }

    private fun checkPlayerAfterReload() {
        syncRecorderRenditions()
        if (!waitingForActualStream || !nativeRecordingActive) return
        binding.webView.evaluateJavascript("""
            (function() {
              const ad = !!document.querySelector('.ad-showing, .ad-playing, .video-ads, .ima-ad-container, [data-ad-state="playing"]');
              const playing = Array.from(document.querySelectorAll('video')).some(v => !v.paused && !v.ended && v.readyState >= 2);
              const media = Array.from(document.querySelectorAll('video,audio'));
              return JSON.stringify({ad:ad, playing:playing,
                urls: media.filter(v => !v.paused && !v.ended).map(v => v.currentSrc || v.src),
                resources: performance.getEntriesByType('resource').slice(-500).map(r => r.name),
                blob: media.some(v => (v.currentSrc || v.src || '').startsWith('blob:')),
                srcObject: media.some(v => !!v.srcObject),
                drm: media.some(v => !!v.mediaKeys)});
            })();
        """.trimIndent()) { raw ->
            if (!nativeRecordingActive || !waitingForActualStream) return@evaluateJavascript
            val result = parseBrowserResponse(raw)
            when {
                result?.optBoolean("ad") == true -> recordBrowserEvent("browser_reload_waiting_for_ad")
                result?.optBoolean("playing") == true -> {
                    val now = System.currentTimeMillis()
                    (result.optJSONArray("urls").toStringList() + result.optJSONArray("resources").toStringList())
                        .filter(MediaUrlClassifier::isContinuousManifest).forEach { url ->
                            mediaCandidates.putIfAbsent(url, MediaCandidate(url, now, emptyMap()))
                        }
                    recordBrowserEvent("browser_reload_actual_stream_playing")
                    if (result.optBoolean("blob")) recordBrowserEvent("delivery_blob_observed")
                    if (result.optBoolean("srcObject")) recordBrowserEvent("delivery_media_stream_object_observed")
                    if (result.optBoolean("drm")) recordBrowserEvent("delivery_media_keys_observed")
                    val recent = mediaCandidates.values.any {
                        System.currentTimeMillis() - it.capturedAtMs in 0L..45_000L &&
                            (sameRendition(renewalVideoUrl, it.url) || sameRendition(renewalAudioUrl, it.url))
                    }
                    offerRenewal("video")
                    offerRenewal("audio")
                    if (binding.streamRecoveryControls.visibility == View.VISIBLE) {
                        binding.browserStatus.text = if (recent)
                            "Fresh media found. The recorder is verifying it; return to the main screen to watch progress."
                        else "The player is running, but no matching fresh media URL was detected yet. Keep it playing and check again, or Stop & save."
                    }
                }
                else -> {
                    recordBrowserEvent("browser_reload_player_not_playing")
                    if (binding.streamRecoveryControls.visibility == View.VISIBLE) {
                        binding.browserStatus.text = "The actual stream is not playing yet. Complete any check or ad, start the video, then tap Check playing stream. If it ended, tap Stop & save."
                    }
                }
            }
        }
    }

    private fun offerRenewal(kind: String) {
        if (!nativeRecordingActive) return
        syncRecorderRenditions()
        // Request callbacks can run before the next 20-second poll. The recorder
        // may already have replaced a master URL with its verified rendition.
        val target = if (kind == "audio") renewalAudioUrl else renewalVideoUrl
        if (target.isBlank()) return
        val now = System.currentTimeMillis()
        val candidate = mediaCandidates.values.filter { media ->
            now - media.capturedAtMs in 0L..45_000L && sameRendition(target, media.url)
        }.maxByOrNull(MediaCandidate::capturedAtMs) ?: run {
            recordBrowserEvent(if (kind == "audio") "audio_renewal_no_fresh_candidate" else "video_renewal_no_fresh_candidate")
            return
        }
        if (waitingForActualStream) {
            if (!renewalChecks.add(kind)) return
            val generation = recoveryGeneration
            recordBrowserEvent("${kind}_recovery_verification_started")
            val agent = binding.webView.settings.userAgentString
            val page = binding.webView.url ?: pageUrl
            val cookie = candidate.header("cookie").ifBlank {
                cleanProfile.cookies.getCookie(candidate.url).orEmpty()
            }
            val verifiedCandidate = candidate.copy(headers = candidate.headers + mapOf(
                "Cookie" to cookie, "User-Agent" to candidate.header("user-agent").ifBlank { agent },
                "Referer" to candidate.header("referer").ifBlank { page }))
            lifecycleScope.launch {
                val valid = withContext(Dispatchers.IO) {
                    StreamDeliveryDiagnostics.verifyHls(candidate.url, verifiedCandidate.header("user-agent"),
                        verifiedCandidate.header("referer"), cookie, verifiedCandidate.headers)
                }
                renewalChecks.remove(kind)
                if (!nativeRecordingActive || generation != recoveryGeneration) return@launch
                syncRecorderRenditions()
                val activeTarget = if (kind == "audio") renewalAudioUrl else renewalVideoUrl
                if (!sameRendition(activeTarget, verifiedCandidate.url)) {
                    recordBrowserEvent("${kind}_recovery_stale_target_discarded")
                    return@launch
                }
                recordBrowserEvent("${kind}_recovery_verification_" + (if (valid.valid) "passed" else "failed"), valid.detail)
                if (valid.valid) {
                    // Keep the candidate that was actually verified, not a newer unverified request.
                    if (!offerVerifiedRenewal(kind, verifiedCandidate, true)) return@launch
                    verifiedRecoveryTracks.add(kind)
                    if ("video" in verifiedRecoveryTracks &&
                        (renewalAudioUrl.isBlank() || "audio" in verifiedRecoveryTracks)) {
                        waitingForActualStream = false
                        recordBrowserEvent("recovery_handoff_sent_waiting_for_media")
                    }
                }
            }
            return
        }
        offerVerifiedRenewal(kind, candidate, false)
    }

    private fun offerVerifiedRenewal(kind: String, candidate: MediaCandidate, force: Boolean): Boolean {
        val cookie = candidate.header("cookie").ifBlank {
            cleanProfile.cookies.getCookie(candidate.url).orEmpty()
        }
        val headers = candidate.headers.filterKeys { !it.equals("cookie", true) }
        // LL-HLS sequence/part directives change every poll; they are not a
        // renewed session. Ignore them when deciding whether to send an update.
        val stableQuery = candidate.url.substringAfter('?', "").split('&').filter { parameter ->
                parameter.substringBefore('=').lowercase() !in
                    setOf("_hls_msn", "_hls_part", "_hls_skip")
            }.filter(String::isNotEmpty).joinToString("&")
        val stableUrl = candidate.url.substringBefore('?') +
            (if (stableQuery.isNotEmpty()) "?$stableQuery" else "")
        val signature = stableUrl + "\n" + cookie + "\n" + headers.toSortedMap().toString()
        if (!force && lastRenewalOffer[kind] == signature) {
            recordBrowserEvent(if (kind == "audio") "audio_renewal_credentials_unchanged" else "video_renewal_credentials_unchanged")
            return false
        }
        recordBrowserEvent(if (kind == "audio") "audio_renewal_offer_attempt" else "video_renewal_offer_attempt")
        val update = Intent(this, RecordingService::class.java).setAction(RecordingService.ACTION_RENEW_STREAM).putExtra(TransferQueue.JOB,captureLease.ifBlank { MediaTaskRuntime.idForPage(pageUrl,false) }).apply {
            putExtra(RecordingService.EXTRA_RENEW_KIND, kind)
            putExtra(RecordingService.EXTRA_RENEW_FORCE, force)
            putExtra(RecordingService.EXTRA_URL, candidate.url)
            putExtra(RecordingService.EXTRA_COOKIES, cookie)
            putExtra(RecordingService.EXTRA_REFERER, candidate.header("referer").ifBlank { pageUrl })
            putExtra(RecordingService.EXTRA_USER_AGENT, candidate.header("user-agent")
                .ifBlank { binding.webView.settings.userAgentString })
            putExtra(RecordingService.EXTRA_HEADERS_JSON, JSONObject(headers).toString())
        }
        return runCatching { startService(update) }
            .onSuccess {
                lastRenewalOffer[kind] = signature
                recordBrowserEvent(if (kind == "audio") "audio_renewal_offer_sent" else "video_renewal_offer_sent")
            }
            .onFailure {
                recordBrowserEvent(if (kind == "audio") "audio_renewal_offer_failed" else "video_renewal_offer_failed")
            }.isSuccess
    }

    private var captureLease = ""
    private var captureAttempt = ""
    private fun startBrowserRecording() {
        val reserveRequest=Intent(this,RecordingService::class.java).setAction(RecordingService.ACTION_BROWSER_START).putExtra(CleanWebsiteSession.EXTRA,cleanProfile.isolated).putExtra(TransferQueue.JOB,captureLease.ifBlank { MediaTaskRuntime.idForPage(pageUrl,false) })
            .putExtra(RecordingService.EXTRA_PAGE_URL,pageUrl)
        val lease=TransferQueue.reserve(this,reserveRequest,"Browser element recording","")
        if(lease==null) {
            TransferQueue.submit(this,reserveRequest,"Browser element recording",true,"")
            binding.browserStatus.text="Queued. Open Queue & history to prioritize; return here for fresh browser detection."
            startActivity(Intent(this,TransferQueueActivity::class.java));return
        }
        captureLease=lease;captureAttempt=TransferQueue.jobs(this).find { it.optString("id")==lease }?.optString("lease").orEmpty()
        binding.useMediaButton.isEnabled = false
        binding.cancelButton.isEnabled = false
        startPending = true
        val script = assets.open("media-element-recorder.js").bufferedReader().use { it.readText() }
        binding.webView.evaluateJavascript(script + "\nwindow.__ytdlpCaptureStartResult = ''; window.__ytdlpElementCapture.start().then(result => { window.__ytdlpCaptureStartResult = result; }); 'starting';") {
            pollCaptureStart(0)
        }
    }

    private fun pollCaptureStart(attempt: Int) {
        if (!startPending || isFinishing) return
        binding.webView.evaluateJavascript("window.__ytdlpCaptureStartResult || ''") { raw ->
            if (!startPending || isFinishing) return@evaluateJavascript
            val result = parseBrowserResponse(raw)
            if (result == null && attempt < 30) {
                pollHandler.postDelayed({ pollCaptureStart(attempt + 1) }, 200L)
                return@evaluateJavascript
            }
            startPending = false
            binding.cancelButton.isEnabled = true
            if (result?.optBoolean("ok") != true) {
                val reason = (if (result == null || result.isNull("error")) "" else result.optString("error"))
                    .ifBlank { "Android WebView timed out while preparing the video element." }
                binding.browserStatus.text = reason
                TransferQueue.complete(this,captureLease,reason,"",false,captureAttempt)
                mediaState.log = (mediaState.log + "\nBrowser recording setup: " + reason).takeLast(16_000)
                binding.useMediaButton.isEnabled = true
                return@evaluateJavascript
            }
            try {
                BrowserCaptureStore.begin(applicationContext)
                TransferQueue.launchReserved(this,captureLease,Intent(this,RecordingService::class.java).setAction(RecordingService.ACTION_BROWSER_START).putExtra(CleanWebsiteSession.EXTRA,cleanProfile.isolated).putExtra(TransferQueue.JOB,captureLease.ifBlank { MediaTaskRuntime.idForPage(pageUrl,false) }),captureAttempt)
            } catch (error: Exception) {
                binding.webView.evaluateJavascript("window.__ytdlpElementCapture.discard()", null)
                BrowserCaptureStore.discard()
                binding.browserStatus.text = "Could not start recorder: ${error.message}"
                binding.useMediaButton.isEnabled = true
                return@evaluateJavascript
            }
            captureActive = true
            stopRequested = false
            binding.useMediaButton.text = "Stop & save"
            binding.useMediaButton.isEnabled = true
            binding.cancelButton.text = "Discard"
            val audio = result.optInt("audioTracks")
            binding.browserStatus.text = "Recording ${result.optInt("width")}×${result.optInt("height")} • 1 video + $audio audio track(s)"
            pollCapture()
            if (audio == 0) {
                AlertDialog.Builder(this)
                    .setTitle("No audio track detected")
                    .setMessage("The player exposed video but no audio. This recording may be silent. You can continue or discard it and try again after unmuting.")
                    .setPositiveButton("Continue", null)
                    .setNegativeButton("Discard") { _, _ -> discardBrowserRecording() }
                    .show()
            }
        }
    }

    private fun parseBrowserResponse(raw: String?): JSONObject? = runCatching {
        val encoded = JSONTokener(raw ?: "null").nextValue() as? String ?: return@runCatching null
        JSONObject(encoded)
    }.getOrNull()

    private fun pollCapture() {
        if (!captureActive || polling) return
        polling = true
        binding.webView.evaluateJavascript("window.__ytdlpElementCapture.poll()") { raw ->
            polling = false
            if (!captureActive) return@evaluateJavascript
            val response = parseBrowserResponse(raw)
            val error = if (response == null || response.isNull("error")) "" else response.optString("error")
            if (response == null || error.isNotBlank()) {
                abortBrowserRecording(error.ifBlank { "The player stopped responding." })
                return@evaluateJavascript
            }
            try {
                val chunk = response.optString("chunk")
                if (chunk.isNotEmpty()) capturedBytes = BrowserCaptureStore.append(chunk)
            } catch (error: Exception) {
                abortBrowserRecording(error.message ?: "Android could not save a recording chunk.")
                return@evaluateJavascript
            }
            if (response.optBoolean("done")) {
                captureActive = false
                binding.browserStatus.text = "Saving ${capturedBytes / 1024} KiB of captured video…"
                startService(Intent(this, RecordingService::class.java)
                    .setAction(RecordingService.ACTION_BROWSER_FINISH).putExtra(TransferQueue.JOB,captureLease.ifBlank { MediaTaskRuntime.idForPage(pageUrl,false) }))
                finish()
            } else {
                if (capturedBytes > 0L) binding.browserStatus.text = "Recording video + available audio • ${capturedBytes / 1024} KiB"
                pollHandler.postDelayed({ pollCapture() }, 100L)
            }
        }
    }

    private fun stopBrowserRecording() {
        if (!captureActive || stopRequested) return
        stopRequested = true
        binding.useMediaButton.isEnabled = false
        binding.browserStatus.text = "Finishing recording; saving the final audio and video chunks…"
        binding.webView.evaluateJavascript("window.__ytdlpElementCapture.stop()", null)
    }

    private fun discardBrowserRecording() {
        if (!captureActive) return
        captureActive = false
        binding.webView.evaluateJavascript("window.__ytdlpElementCapture.discard()", null)
        startService(Intent(this, RecordingService::class.java).setAction(RecordingService.ACTION_CANCEL).putExtra(TransferQueue.JOB,captureLease.ifBlank { MediaTaskRuntime.idForPage(pageUrl,false) }))
        finish()
    }

    private fun abortBrowserRecording(message: String) {
        mediaState.log = (mediaState.log + "\nBrowser recording stopped unexpectedly: " + message).takeLast(16_000)
        captureActive = false
        stopRequested = false
        capturedBytes = 0L
        binding.webView.evaluateJavascript("window.__ytdlpElementCapture.discard()", null)
        BrowserCaptureStore.discard()
        startService(Intent(this, RecordingService::class.java).setAction(RecordingService.ACTION_CANCEL).putExtra(TransferQueue.JOB,captureLease.ifBlank { MediaTaskRuntime.idForPage(pageUrl,false) }))
        binding.browserStatus.text = "Recording failed: $message"
        binding.useMediaButton.text = "Try recording again"
        binding.useMediaButton.isEnabled = true
        binding.cancelButton.text = "Close"
    }

    @Deprecated("Back navigation is handled here so an active recording is never discarded silently.")
    override fun onBackPressed() {
        if (!captureActive) { super.onBackPressed(); return }
        AlertDialog.Builder(this)
            .setTitle("Recording is still running")
            .setMessage("Save this recording before leaving the browser?")
            .setPositiveButton("Stop & save") { _, _ -> stopBrowserRecording() }
            .setNeutralButton("Keep recording", null)
            .setNegativeButton("Discard") { _, _ -> discardBrowserRecording() }
            .show()
    }

    private fun choosePostFormat() {
        if (mainPageHttpError != null) {
            binding.browserStatus.text = "The post did not load. Open a readable post and try again."
            return
        }
        manualPostFormat?.takeIf { manualPostPage == binding.webView.url }?.let {
            reviewSelectedPost(it)
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Save post as")
            .setItems(arrayOf("Plain text (.txt)", "HTML copy (.html)")) { _, choice ->
                savePost(if (choice == 0) PostTextExport.Format.TXT else PostTextExport.Format.HTML)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private var manualPostPage: String? = null
    private var manualPostFormat: PostTextExport.Format? = null
    private var postDocumentUrl: String? = null
    private var postDocumentGeneration = 0L
    private var postCaptureBusy = false
    private var pendingPostDraft: PostTextContent.Post? = null
    private var postReviewDialog: AlertDialog? = null
    private val postSelectionAsset by lazy {
        assets.open("post-text-selection.js").bufferedReader().use { it.readText() }
    }

    private fun resetPostSelection(cleanPage: Boolean) {
        postDocumentGeneration++
        postCaptureBusy = false
        manualPostPage = null
        manualPostFormat = null
        pendingPostDraft = null
        postReviewDialog?.dismiss()
        postReviewDialog = null
        if (cleanPage) binding.webView.evaluateJavascript(PostTextContent.endSelection, null)
        binding.useMediaButton.text = getString(R.string.save_post_text)
        binding.useMediaButton.isEnabled = true
    }

    private fun currentPost(page: String, generation: Long) =
        !isFinishing && !isDestroyed && binding.webView.url == page &&
            postDocumentGeneration == generation && mainPageHttpError == null

    private fun startManualPost(page: String, format: PostTextExport.Format) {
        manualPostPage = page
        manualPostFormat = format
        binding.webView.evaluateJavascript(PostTextContent.beginSelection(postSelectionAsset), null)
        binding.useMediaButton.text = "Review selected text"
        binding.browserStatus.text = "Tap or long press the post text, then Review selected text. Review also lets you paste or retry."
    }

    private fun savePost(format: PostTextExport.Format, retry: Boolean = false, reviewAfterRescan: Boolean = false) {
        val current = binding.webView.url ?: return
        if (postCaptureBusy || mainPageHttpError != null) return
        if (!retry && manualPostPage == current) {
            reviewSelectedPost(manualPostFormat ?: format)
            return
        }
        val generation = postDocumentGeneration
        postCaptureBusy = true
        manualPostPage = null
        manualPostFormat = null
        pendingPostDraft = null
        binding.useMediaButton.text = getString(R.string.save_post_text)
        binding.useMediaButton.isEnabled = false
        binding.browserStatus.text = "Reading the post…"
        binding.webView.evaluateJavascript(PostTextContent.capture(postSelectionAsset)) { raw ->
            if (isFinishing || isDestroyed || postDocumentGeneration != generation) return@evaluateJavascript
            lifecycleScope.launch {
                try {
                    val payload = runCatching { JSONObject(raw.orEmpty()) }.getOrNull()
                    val evidence = payload?.optJSONObject("diagnostics")
                    val reason = evidence?.optString("reason").orEmpty().takeIf {
                        it.matches(Regex("[a-z-]{1,40}"))
                    } ?: "unknown"
                    val html = payload?.optString("html").orEmpty()
                    val requiresReview = payload?.optBoolean("review") == true
                    val post = withContext(Dispatchers.Default) {
                        runCatching { PostTextContent.parse(pageUrl, current, payload?.optString("title").orEmpty(), html) }
                            .onFailure {
                                MonitoringStore.log(this@BrowserSessionActivity,
                                    "Post export parse failed; type=${it.javaClass.simpleName}; values omitted")
                            }.getOrNull()
                    }
                    MonitoringStore.log(this@BrowserSessionActivity,
                        "Post export capture; reason=$reason; articles=${evidence?.optInt("articles") ?: 0}; bodies=${evidence?.optInt("bodies") ?: 0}; matched=${evidence?.optInt("matched") ?: 0}; candidates=${evidence?.optInt("candidates") ?: 0}; eligible=${evidence?.optInt("eligible") ?: 0}; htmlChars=${html.length}; parsed=${post != null}; review=$requiresReview; values omitted")
                    if (!currentPost(current, generation)) {
                        if (postDocumentGeneration == generation)
                            binding.browserStatus.text = "The page changed or failed to load. Open the intended post and try again."
                        return@launch
                    }
                    if (post == null || requiresReview || reviewAfterRescan) {
                        startManualPost(current, format)
                        pendingPostDraft = post
                        if (reason == "fb-expand-text-first") {
                            binding.browserStatus.text = "Tap More or See more on the page first, then Review selected text."
                        } else if (post != null) {
                            binding.browserStatus.text =
                                "Possible post text found. Tap Review to check it, or select different text on the page first."
                        }
                        if (reviewAfterRescan && reason != "fb-expand-text-first") {
                            showPostReview(format, current, generation, post?.title ?: payload?.optString("title").orEmpty(),
                                post?.body.orEmpty(), post)
                        }
                        return@launch
                    }
                    val savedName = withContext(Dispatchers.IO) {
                        runCatching { PostTextExport.save(applicationContext, post, format) }.getOrNull()
                    }
                    if (isFinishing || isDestroyed) return@launch
                    if (savedName != null) {
                        Toast.makeText(applicationContext, "Saved $savedName in Downloads/yt-dlp Mobile.", Toast.LENGTH_LONG).show()
                        finish()
                    } else binding.browserStatus.text = "Could not save the file. Check free storage and try again."
                } finally {
                    if (postDocumentGeneration == generation && !isFinishing && !isDestroyed) {
                        postCaptureBusy = false
                        binding.useMediaButton.isEnabled = true
                    }
                }
            }
        }
    }

    private fun reviewSelectedPost(format: PostTextExport.Format) {
        val current = binding.webView.url ?: return
        val generation = postDocumentGeneration
        if (!currentPost(current, generation) || postReviewDialog?.isShowing == true) return
        binding.webView.evaluateJavascript(PostTextContent.readSelection(postSelectionAsset)) { raw ->
            if (!currentPost(current, generation)) return@evaluateJavascript
            val payload = runCatching { JSONObject(raw.orEmpty()) }.getOrNull()
            if (payload?.optBoolean("rescan") == true) {
                pendingPostDraft = null
                savePost(format, retry = true, reviewAfterRescan = true)
                return@evaluateJavascript
            }
            val text = payload?.optString("text").orEmpty().takeIf { it.length <= 300000 }.orEmpty()
            val original = pendingPostDraft?.takeIf { text.isBlank() }
            showPostReview(format, current, generation, original?.title ?: payload?.optString("title").orEmpty(),
                original?.body ?: text, original)
        }
    }

    private fun showPostReview(format: PostTextExport.Format, current: String, generation: Long,
                               title: String, draft: String, original: PostTextContent.Post? = null) {
        if (!currentPost(current, generation) || postReviewDialog?.isShowing == true) return
        val input = android.widget.EditText(this).apply {
            hint = "Paste post text, or go back to select it."
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 4
            maxLines = 12
            filters = arrayOf(android.text.InputFilter.LengthFilter(300000))
            setText(draft)
        }
        val scroll = android.widget.ScrollView(this).apply { addView(input) }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Review selected text")
            .setMessage("Check that this is the intended post. Images and videos are not saved.")
            .setView(scroll).setPositiveButton("Save", null).setNegativeButton("Back to page", null)
            .setNeutralButton("Retry auto") { _, _ ->
                if (currentPost(current, generation)) savePost(format, retry = true)
            }.create()
        postReviewDialog = dialog
        dialog.setOnDismissListener {
            if (postReviewDialog === dialog) postReviewDialog = null
        }
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                if (!currentPost(current, generation)) return@setOnClickListener
                val text = input.text.toString()
                val post = if (original != null && text == draft) original
                    else PostTextContent.fromSelectedText(title, text)
                if (post == null) { input.error = "Select or paste the post text first."; return@setOnClickListener }
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false
                lifecycleScope.launch {
                    val saved = withContext(Dispatchers.IO) {
                        runCatching { PostTextExport.save(applicationContext, post, format) }
                    }
                    if (isFinishing || isDestroyed) return@launch
                    saved.onSuccess {
                        Toast.makeText(applicationContext, "Saved $it in Downloads/yt-dlp Mobile.", Toast.LENGTH_LONG).show()
                        dialog.dismiss()
                        binding.webView.evaluateJavascript(PostTextContent.endSelection, null)
                        finish()
                    }.onFailure {
                        if (dialog.isShowing) {
                            dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = true
                            input.error = "Could not save. Check storage and try again."
                        }
                    }
                }
            }
        }
        dialog.show()
    }

    private fun detectMedia() { downloadDiscovery?.detect() }

    private fun selectBestCandidate(activeUrls: Set<String>): MediaCandidate? {
        // Keep download selection independent of the stream-recording classifier.
        val eligible = mediaCandidates.values.filter { MediaUrlClassifier.isDownloadCandidate(it.url) }
        val active = eligible.filter { it.url in activeUrls }
        val pool = if (active.isNotEmpty()) {
            active
        } else {
            val newest = eligible.maxOfOrNull(MediaCandidate::capturedAtMs) ?: return null
            eligible.filter { it.capturedAtMs >= newest - FRESH_CANDIDATE_WINDOW_MS }
        }
        return pool.maxByOrNull { candidate ->
                MediaUrlClassifier.score(candidate.url, candidate.url in activeUrls, candidate.capturedAtMs)
            }
    }

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return buildList {
            for (index in 0 until length()) {
                optString(index).takeIf(String::isNotBlank)?.let(::add)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        DownloadState.browserVisible = true
        DownloadState.browserVisibilityChangedAt = SystemClock.elapsedRealtime()
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        if (mediaState.running && mediaState.operation == mediaState.OPERATION_RECORD) {
            startService(Intent(this, RecordingService::class.java)
                .setAction(RecordingService.ACTION_USER_INTERACTION).putExtra(TransferQueue.JOB,captureLease.ifBlank { MediaTaskRuntime.idForPage(pageUrl,false) }))
        }
    }

    override fun onResume() {
        super.onResume()
        if(browserInitFailed || !::cleanProfile.isInitialized) return
        DownloadState.browserResumed = true
        if (intent.getBooleanExtra(EXTRA_RECOVERY, false) &&
            binding.streamRecoveryControls.visibility != View.VISIBLE) enterRecovery()
        recordBrowserEvent("browser_activity_resumed")
    }

    override fun onPause() {
        if(browserInitFailed || !::cleanProfile.isInitialized) { super.onPause();return }
        if(!cleanProfile.isolated) MonitoringSession.flush(this,"browser leaving foreground; agreement/session state retained")
        if(!cleanProfile.isolated) MonitoringSession.observePage(binding.webView,"browser-leaving")
        DownloadState.browserResumed = false
        super.onPause()
    }

    override fun onStop() {
        DownloadState.browserVisible = false
        DownloadState.browserVisibilityChangedAt = SystemClock.elapsedRealtime()
        recordBrowserEvent("browser_activity_hidden")
        super.onStop()
    }

    override fun onDestroy() {
        if(browserInitFailed) { binding.webView.destroy();cleanProfile.close();super.onDestroy();return }
        downloadDiscovery?.close()
        if(captureLease.isNotBlank() && TransferQueue.jobs(this).find { it.optString("id")==captureLease }?.optString("state")=="reserved")
            TransferQueue.complete(this,captureLease,"Browser capture setup canceled","",false,captureAttempt)

        recordBrowserEvent("browser_session_destroyed")
        pollHandler.removeCallbacksAndMessages(null)
        if (startPending) binding.webView.evaluateJavascript("window.__ytdlpElementCapture?.discard()", null)
        if (receiverRegistered) unregisterReceiver(stopReceiver)
        if (stateReceiverRegistered) unregisterReceiver(recordingStateReceiver)
        if (refreshReceiverRegistered) unregisterReceiver(refreshReceiver)
        if (captureActive) discardBrowserRecording()
        binding.webView.apply {
            stopLoading()
            loadUrl("about:blank")
            clearHistory()
            removeAllViews()
            destroy()
        }
        if(::cleanProfile.isInitialized) cleanProfile.close()
        super.onDestroy()
    }

    private fun applyInsets() {
        val root = binding.root
        val left = root.paddingLeft
        val top = root.paddingTop
        val right = root.paddingRight
        val bottom = root.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(left + bars.left, top + bars.top, right + bars.right, bottom + bars.bottom)
            insets
        }
    }

    companion object {
        const val EXTRA_PAGE_URL = "page_url"
        const val EXTRA_RECOVERY = "record_403_recovery"
        const val EXTRA_MEDIA_URL = "media_url"
        const val EXTRA_REFERER = "referer"
        const val EXTRA_COOKIES = "cookies"
        const val EXTRA_USER_AGENT = "user_agent"
        const val EXTRA_HEADERS_JSON = "headers_json"
        const val EXTRA_DOWNLOAD_INFO_JSON = "download_info_json"
        const val EXTRA_DOWNLOAD_DIAGNOSTICS = "download_diagnostics"
        const val EXTRA_MODE = "mode"
        const val MODE_DOWNLOAD = "download"
        const val MODE_RECORD = "record"
        const val MODE_TEXT = "text"

        private const val FRESH_CANDIDATE_WINDOW_MS = 10_000L
        private val SAFE_CAPTURED_HEADERS = setOf(
            "accept", "accept-language", "cookie", "origin", "referer", "user-agent",
            "sec-fetch-dest", "sec-fetch-mode", "sec-fetch-site",
            "sec-ch-ua", "sec-ch-ua-mobile", "sec-ch-ua-platform"
        )
    }

    private data class MediaCandidate(
        val url: String,
        val capturedAtMs: Long,
        val headers: Map<String, String>
    ) {
        fun header(name: String): String = headers.entries
            .firstOrNull { it.key.equals(name, ignoreCase = true) }
            ?.value.orEmpty()
    }

}
