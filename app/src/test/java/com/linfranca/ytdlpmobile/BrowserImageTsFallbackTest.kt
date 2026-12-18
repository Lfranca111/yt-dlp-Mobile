package com.linfranca.ytdlpmobile
import org.junit.Assert.*
import org.junit.Test
class BrowserImageTsFallbackTest {
    private val url="https://aki-h.stream/path/playlist"
    private val seg="https://hen01.top/chunk/image.webp"
    private val body="#EXTM3U\n#EXT-X-TARGETDURATION:4\n#EXTINF:4,\n$seg\n#EXT-X-ENDLIST"
    private fun build(text: String=body,observed: Set<String> = setOf(seg), seconds: Double=4.0) = BrowserImageTsFallback.build(url,text,"https://aki-h.com/watch/test","fixture",seconds,observed){emptyMap()}
    @Test fun snapshotIsPassedToNativeHlsDownloaderWithoutRefetch() {
        val f=build().getJSONArray("formats").getJSONObject(0)
        assertEquals("m3u8_native",f.getString("protocol"))
        assertEquals(body,f.getString("hls_media_playlist_data"))
        assertEquals(seg,f.getString("_app_first_segment_url"))
    }
    @Test fun rejectsUnrelatedEvidenceAndShortPreview() {
        assertTrue(runCatching { build(observed=setOf("https://hen01.top/other.webp")) }.isFailure)
        assertTrue(runCatching { build(seconds=90.0) }.isFailure)
    }
    @Test fun onlyOneBoundedProbeCanConfirmTheListedSegment() {
        var calls=0
        val info=BrowserImageTsFallback.build(url,body,"https://aki-h.com/watch/test","fixture",4.0,emptySet(),verifyFirstSegment={ u ->
            calls++;assertEquals(seg,u);true
        }) { emptyMap() }
        assertEquals(1,calls)
        assertEquals(1,info.getInt("_app_expected_segments"))
        val binary=ByteArray(752).also { for(i in 0..3) it[i*188]=0x47.toByte() }
        assertTrue(BrowserImageTsFallback.isMislabeledTs("image/webp",binary))
        assertFalse(BrowserImageTsFallback.isMislabeledTs("image/webp","RIFF webp fixture".toByteArray()))
        assertFalse(BrowserImageTsFallback.isMislabeledTs("text/html",binary))
    }
    @Test fun excludesEncryptedLiveAndOutOfScopePlaylists() {
        assertTrue(runCatching { build(body.replace("#EXTINF", "#EXT-X-KEY:METHOD=AES-128,URI=key\n#EXTINF")) }.isFailure)
        assertTrue(runCatching { build(body.removeSuffix("#EXT-X-ENDLIST")) }.isFailure)
        val other="https://elsewhere.example/part.webp"
        assertTrue(runCatching { build(body.replace(seg,other), setOf(other)) }.isFailure)
    }
}
