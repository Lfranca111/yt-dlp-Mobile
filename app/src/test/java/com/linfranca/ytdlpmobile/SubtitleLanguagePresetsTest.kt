package com.linfranca.ytdlpmobile

import org.junit.Test
import org.junit.Assert.*

class SubtitleLanguagePresetsTest {
    @Test fun englishFirstAndOriginalImmediatelyAfterEachLanguage() {
        val entries=SubtitleLanguagePresets.entries
        assertEquals("en.*",entries[0].expression)
        assertEquals("en-orig",entries[1].expression)
        assertEquals("all",entries.last().expression)
        entries.dropLast(1).chunked(2).forEach { pair ->
            assertEquals(pair[0].expression.removeSuffix(".*")+"-orig",pair[1].expression)
            assertEquals(pair[0].label+" (Original)",pair[1].label)
        }
        assertEquals(entries.size,entries.map { it.expression }.distinct().size)
    }
}
