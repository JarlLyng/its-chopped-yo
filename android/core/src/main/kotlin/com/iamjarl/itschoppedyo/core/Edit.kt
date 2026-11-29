package com.iamjarl.itschoppedyo.core

/**
 * The edits Pro adds on the file screen: trim, fades and normalize, as the user sets them. They
 * become Settings for the run (spec sections 4 to 6). The same values and rules as Edit.swift, so a
 * gesture or a key gives the same frames on both platforms.
 */
data class Edit(
    /** The first frame kept, in the input's frames. */
    val trimStart: Int = 0,
    /** The frame after the last one kept, or null for the end of the file. */
    val trimEnd: Int? = null,
    val fadeInMs: Int = 0,
    val fadeOutMs: Int = 0,
    /** One curve for both fades. */
    val curve: FadeCurve = FadeCurve.LINEAR,
    /** A target from [normalizeSteps], or null for no normalize. */
    val normalizeDb: Double? = null,
) {
    val isEmpty: Boolean get() = this == Edit()
    val isTrimmed: Boolean get() = trimStart > 0 || trimEnd != null
    val hasFade: Boolean get() = fadeInMs > 0 || fadeOutMs > 0

    /** The preset's settings with these edits added. [frames] and [sampleRate] are the input's. */
    fun apply(settings: Settings, frames: Int, sampleRate: Int): Settings = settings.copy(
        trim = if (isTrimmed) TrimRange(trimStart, trimEnd ?: frames) else settings.trim,
        fadeIn = if (fadeInMs > 0) Fade(msToFrames(fadeInMs, sampleRate), curve) else settings.fadeIn,
        fadeOut = if (fadeOutMs > 0) Fade(msToFrames(fadeOutMs, sampleRate), curve) else settings.fadeOut,
        normalizeDb = normalizeDb,
    )

    companion object {
        /** The fade lengths the keys step through, in milliseconds. 0 is off. */
        val fadeSteps = listOf(0, 5, 10, 20, 50, 100, 200, 500, 1000, 2000)

        /** The normalize targets the keys offer, all in the spec's table (section 6). */
        val normalizeSteps = listOf(0.0, -0.1, -0.3, -0.5, -1.0, -3.0, -6.0)

        /** Milliseconds to frames at a sample rate, rounded down. */
        fun msToFrames(ms: Int, sampleRate: Int): Int = (ms.toLong() * sampleRate / 1000).toInt()

        /**
         * The nearest zero crossing to [frame], at most [radius] frames away, or [frame] if there is
         * none. A crossing is a frame where the sum of the channels is zero or has changed sign from
         * the frame before. The start and the end of the file always count. Earlier wins a tie.
         */
        fun snap(a: Audio, frame: Int, radius: Int): Int {
            val n = a.frameCount
            val f = frame.coerceIn(0, n)
            if (f == 0 || f == n) return f
            fun sum(i: Int): Double {
                var s = 0.0
                for (ch in a.channels) s = s + ch[i]
                return s
            }
            fun crossing(i: Int): Boolean {
                if (i == 0 || i == n) return true
                val p = sum(i - 1)
                val q = sum(i)
                return q == 0.0 || (p < 0 && q > 0) || (p > 0 && q < 0)
            }
            for (d in 0..maxOf(radius, 0)) {
                if (f - d >= 0 && crossing(f - d)) return f - d
                if (d > 0 && f + d <= n && crossing(f + d)) return f + d
            }
            return f
        }

        /** The slice counts the keys step through (spec section 9 allows 2 to 64). */
        val sliceSteps = listOf(2, 3, 4, 6, 8, 12, 16, 24, 32, 48, 64)

        /** Slice [index] (from 0) of a file called [base]: "kick_01.wav" to "kick_64.wav" (spec section 9). */
        fun sliceFileName(base: String, index: Int, format: OutputFormat): String {
            val n = index + 1
            return "${base}_${if (n < 10) "0" else ""}$n.${AudioFile.fileExtension(format)}"
        }

        /**
         * The slot counts a chain of [count] files can have (spec section 10: at least one slot per
         * file): the file count itself, then the counts samplers often slice by that are larger.
         */
        fun chainSlotSteps(count: Int): List<Int> =
            if (count <= 0) emptyList() else listOf(count) + listOf(2, 4, 8, 16, 32, 64).filter { it > count }

        /** The chain's file: "kick_chain.wav", named after the first file in it. */
        fun chainFileName(base: String, format: OutputFormat): String = "${base}_chain.${AudioFile.fileExtension(format)}"

        /**
         * Whether a file name has an extension this app reads: wav, wave, aif, aiff or aifc, in any
         * case. A batch skips other files without opening them.
         */
        fun isAudioName(name: String): Boolean {
            val dot = name.lastIndexOf('.')
            if (dot <= 0) return false
            return name.substring(dot + 1).lowercase() in setOf("wav", "wave", "aif", "aiff", "aifc")
        }

        /** Where a batch writes one file: the same folders, the name with the format's extension. "kicks/808.aiff" → "kicks/808.wav". */
        fun batchOutputPath(relative: String, format: OutputFormat): String {
            val parts = relative.split('/').filter { it.isNotEmpty() }.toMutableList()
            if (parts.isEmpty()) return ""
            val last = parts.removeAt(parts.lastIndex)
            val dot = last.lastIndexOf('.')
            val base = if (dot > 0) last.substring(0, dot) else last
            parts.add("$base.${AudioFile.fileExtension(format)}")
            return parts.joinToString("/")
        }

        /** The folder a batch writes into: "drums chopped", or "chopped" when the files came one by one. */
        fun batchFolderName(source: String?): String = if (source.isNullOrEmpty()) "chopped" else "$source chopped"

        /** The longest recording, in seconds. The app keeps a whole file in memory, as with an import. */
        const val maxRecordingSeconds = 120

        /**
         * A recording's name from the local time it started: "rec_20261129_0135". No spaces, so
         * samplers that are strict about names take it.
         */
        fun recordingName(year: Int, month: Int, day: Int, hour: Int, minute: Int): String {
            fun two(n: Int) = if (n < 10) "0$n" else "$n"
            return "rec_$year${two(month)}${two(day)}_${two(hour)}${two(minute)}"
        }

        /** "OFF", "10 MS", "1 S", "2 S". */
        fun msLabel(ms: Int): String {
            if (ms == 0) return "OFF"
            if (ms < 1000) return "$ms MS"
            val tenths = ms / 100
            return if (tenths % 10 == 0) "${tenths / 10} S" else "${tenths / 10}.${tenths % 10} S"
        }

        /** -0.3 → "-0.3", 0 → "0.0". */
        fun dbLabel(db: Double): String {
            val tenths = kotlin.math.floor(kotlin.math.abs(db) * 10 + 0.5).toInt()
            return "${if (db < 0 && tenths != 0) "-" else ""}${tenths / 10}.${tenths % 10}"
        }
    }
}
