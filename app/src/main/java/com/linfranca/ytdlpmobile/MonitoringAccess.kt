package com.linfranca.ytdlpmobile

import android.content.Context
import android.webkit.CookieManager
import java.io.File
import java.util.UUID

/** Private per-job jar; the user's imported cookie file is never modified. */
object MonitoringAccess {
    fun requestCookie(c: Context,url: String): String {
        if(CleanWebsiteSession.enabled()) return ""
        val imported=File(c.filesDir,"cookies/imported-cookies.txt")
        val scoped=if(imported.isFile) runCatching { WebsiteHandlerBridge.cookieHeader(imported.readLines(),url) }.getOrDefault("") else ""
        return MonitoringCookieHeader.merge(scoped,CleanWebsiteSession.cookies(url).orEmpty())
    }
    fun observe(c: Context,url: String,stage: String,mode: String="mobile") {
        val host=runCatching { java.net.URI(url).host }.getOrNull().orEmpty()
        runCatching {
            val available=runCatching { !CleanWebsiteSession.cookies(url).isNullOrBlank() }.getOrNull()
            MonitoringStore.log(c,"monitoring session; stage=$stage; host=$host; browserMode=$mode; browserCookiesAvailable=${available ?: "unknown"}; importedJarAvailable=${File(c.filesDir,"cookies/imported-cookies.txt").isFile}; sharedWebViewProfile=${!CleanWebsiteSession.enabled()}; cleanSession=${CleanWebsiteSession.enabled()}; importedJarEligible=${!CleanWebsiteSession.enabled() && File(c.filesDir,"cookies/imported-cookies.txt").isFile}; perTabSessionStorageNotCopied=true; agreementStateVerifiedByPage=false; values omitted")
        }
    }
    /** Match Main Download's cookie source. A shared WebView must not
     * overwrite cookies from the signed-in session the user imported. */
    internal fun downloadJar(c: Context,url: String): DownloadJar? {
        if(CleanWebsiteSession.enabled()) return null
        val imported=File(c.filesDir,"cookies/imported-cookies.txt")
        if(imported.isFile) return DownloadJar(MonitoringDownloadCookies.copy(imported,
            File(c.cacheDir,"monitoring-jars")), "imported")
        return cookieJar(c,url)?.let { DownloadJar(it,"browser") }
    }

    internal data class DownloadJar(val file: File,val source: String)

    fun cookieJar(c: Context,url: String): File? {
        if(CleanWebsiteSession.enabled()) return null
        val imported=File(c.filesDir,"cookies/imported-cookies.txt")
        val browser=CleanWebsiteSession.cookies(url).orEmpty()
        if(!imported.isFile && browser.isBlank()) return null
        val file=File(c.cacheDir,"monitoring-jars/${UUID.randomUUID()}.txt").also { it.parentFile?.mkdirs() }
        file.writeText(if(imported.isFile) imported.readText()+"\n" else "# Netscape HTTP Cookie File\n")
        if(browser.isNotBlank()) file.appendText(WebpageAccessDiagnostic.cookieFile(url,browser).lineSequence()
            .filter { !it.startsWith("#") && it.isNotBlank() }.joinToString("\n")+"\n")
        return file
    }
}
