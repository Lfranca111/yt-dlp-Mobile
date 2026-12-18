package com.linfranca.ytdlpmobile

import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebView
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.util.UUID

/** Scope is local to the synchronous worker, not a global cookie switch.
 * UI WebViews receive the flag explicitly before their first navigation. */
internal object CleanWebsiteSession {
    const val EXTRA = "clean_website_session"
    private val clean = ThreadLocal<Boolean>()
    private var previousProfilesSwept=false
    fun enabled() = clean.get() == true
    fun enter(value: Boolean): Boolean { val previous=enabled(); clean.set(value); return previous }
    fun restore(previous: Boolean) { if(previous) clean.set(true) else clean.remove() }
    fun cookies(url: String): String = if(enabled()) "" else CookieManager.getInstance().getCookie(url).orEmpty()
    fun accept(url: String,value: String) { if(!enabled()) CookieManager.getInstance().setCookie(url,value) }
    fun flush() { if(!enabled()) CookieManager.getInstance().flush() }
    fun supported() = runCatching { WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) }.getOrDefault(false)
    const val UNAVAILABLE = "Clean browser unavailable: Android System WebView does not support isolated profiles. Update WebView or turn off clean browsing. No shared session was used."
    // Never recycle a profile name, including after process death.
    class Profile(private val context: Context, val isolated: Boolean) {
        private var name: String?=null
        lateinit var cookies: CookieManager
            private set
        fun attach(view: WebView) {
            if(!isolated) { cookies=CookieManager.getInstance();return }
            check(supported()) { UNAVAILABLE }
            val store=ProfileStore.getInstance()
            if(!previousProfilesSwept) {
                previousProfilesSwept=true
                // Android cannot delete profiles loaded in this process. On the next
                // process start remove only names created by this feature.
                val stale=store.getAllProfileNames().filter { it.matches(Regex("ytdlp-clean-[0-9a-f-]{36}")) }
                val deleted=stale.count { runCatching { store.deleteProfile(it) }.getOrDefault(false) }
                MonitoringStore.log(context,"clean profile startup cleanup; stale=${stale.size}; deleted=$deleted")
            }
            val fresh="ytdlp-clean-"+UUID.randomUUID()
            name=fresh
            WebViewCompat.setProfile(view,fresh)
            cookies=store.getOrCreateProfile(fresh).cookieManager
            view.settings.cacheMode=android.webkit.WebSettings.LOAD_NO_CACHE
            MonitoringStore.log(context,"clean browser opened; isolatedProfile=true; existing cookies/storage not loaded; cacheMode=no-cache; values omitted")
        }
        fun close() {
            val old=name ?: return
            name=null
            // Profile deletion can be deferred by WebView while it is loaded; never reuse it.
            if(::cookies.isInitialized) runCatching { cookies.removeAllCookies(null);cookies.flush() }
            runCatching { ProfileStore.getInstance().getProfile(old)?.webStorage?.deleteAllData() }
            val deleted=runCatching { ProfileStore.getInstance().deleteProfile(old) }.getOrDefault(false)
            MonitoringStore.log(context,"clean browser cleanup; profileDeleted=$deleted; never reused; shared session untouched")
        }
    }
    fun httpWarning(status: Int, isolated: Boolean): String {
        val reason=when(status) {
            401 -> "Authentication required"
            403 -> "Website refused access; exact cause unconfirmed"
            429 -> "Website rate limited requests"
            in 500..599 -> "Website/server error"
            else -> "Website returned an error"
        }
        return "HTTP $status: $reason. "+if(isolated) "Clean session is active; saved sign-in/data were not used." else "If this works in normal Chrome, try Clean Browser Assist. Stored website data is one possible cause, not proof."
    }
    fun networkWarning(code: Int): String = when(code) {
        -2 -> "DNS lookup failed"
        -6 -> "Connection failed"
        -8 -> "Connection timed out"
        -11 -> "TLS/SSL handshake failed"
        else -> "WebView network error"
    }+" (code=$code). Check the connection and WebView; this does not prove an IP block."
}
