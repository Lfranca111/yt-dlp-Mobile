package com.linfranca.ytdlpmobile

import org.junit.Test
import org.junit.Assert.*

class GenericPageEvidenceTest {
    @Test fun genericApplicationSignalsDoNotEstablishSiteIdentity() {
        val html="""<html><head><link rel="canonical" href="/page">
            <script type="module" src="/app.js"></script>
            <script type="application/ld+json">{}</script></head>
            <body><main id="root"><h1>Demo</h1><iframe src="/panel"></iframe>
            <div role="progressbar"></div></main></body></html>"""
        val result=WebsitePageFingerprint.assess("https://example.org/page",html)
        assertNull(result.handler)
        listOf("page_module_scripts","page_application_root","page_embedded_document",
            "page_deferred_scripts","page_structured_metadata","page_canonical_reference",
            "page_progress_indicator").forEach { assertEquals(it,true,result.evidence[it]) }
    }
}
