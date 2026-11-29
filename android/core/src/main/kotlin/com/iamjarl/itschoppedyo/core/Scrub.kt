package com.iamjarl.itschoppedyo.core

/**
 * Keeps the user's content out of crash reports (AGENTS.md, "Telemetry"): sample file names and
 * paths become "<path>" in messages, exception values and breadcrumbs. The same rules as
 * Scrub.swift, so a report reads the same from both apps. Never applied to audio.
 */
object Scrub {
    private val rules = listOf(
        // content:// and file:// URLs, up to a space or a quote.
        Regex("""(?:content|file)://[^\s"'<>]+""") to "<path>",
        // Absolute paths with at least two parts: /a/b, /storage/emulated/0/x.wav.
        Regex("""(?<![\w.:])/(?:[^\s"'<>/]+/)+[^\s"'<>]*""") to "<path>",
        // A bare audio file name, as far back as the last space or slash.
        Regex("""[^\s"'<>/]+\.(?:[Ww][Aa][Vv][Ee]?|[Aa][Ii][Ff][FfCc]?)(?![\w])""") to "<path>",
    )

    /** The text with every file name and path replaced by "<path>". */
    fun paths(text: String): String = rules.fold(text) { s, (re, with) -> re.replace(s, with) }
}
