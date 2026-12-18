package com.linfranca.ytdlpmobile

/** Presets only fill the existing editable yt-dlp language expression. */
internal object SubtitleLanguagePresets {
    data class Preset(val label: String, val expression: String)
    val entries: List<Preset> = listOf(
        "English" to "en", "Japanese" to "ja", "Spanish" to "es",
        "French" to "fr", "German" to "de", "Korean" to "ko",
        "Chinese" to "zh", "Portuguese" to "pt", "Italian" to "it",
        "Hindi" to "hi", "Arabic" to "ar", "Russian" to "ru",
        "Dutch" to "nl", "Polish" to "pl", "Turkish" to "tr",
        "Indonesian" to "id", "Vietnamese" to "vi", "Thai" to "th",
        "Ukrainian" to "uk"
    ).flatMap { (name, code) ->
        listOf(Preset(name, "$code.*"), Preset("$name (Original)", "$code-orig"))
    } + Preset("All languages", "all")
}
