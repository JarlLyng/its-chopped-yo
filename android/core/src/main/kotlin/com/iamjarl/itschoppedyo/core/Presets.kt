package com.iamjarl.itschoppedyo.core

import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.floor

/**
 * A format preset: a built-in one from presets/presets.json (the same file the iOS app reads), or one
 * the user made (Pro), kept on the phone in the same JSON. Presets are named by format, never by
 * machine (the owner's decision, so the stores accept them).
 */
data class Preset(
    val id: String,
    val name: String,
    val sampleRate: Int,
    val bits: Int,
    val channels: Channels,
    val format: OutputFormat,
) {
    /** MONO sums the channels as (L+R)/2; LEFT and RIGHT keep one channel; STEREO keeps them all. */
    enum class Channels(val json: String) { MONO("mono"), STEREO("stereo"), LEFT("left"), RIGHT("right") }

    /**
     * The processing settings for this preset (spec section 3 for the channels). Nothing else is
     * touched: no trim, fade or normalize.
     */
    fun settings(dither: Boolean): Settings = Settings(
        mono = when (channels) {
            Channels.MONO -> MonoMode.SUM
            Channels.STEREO -> MonoMode.KEEP
            Channels.LEFT -> MonoMode.LEFT
            Channels.RIGHT -> MonoMode.RIGHT
        },
        sampleRate = sampleRate,
        bits = bits,
        dither = dither,
        format = format,
    )
}

object Presets {
    class ParseException(message: String) : Exception(message)

    /** The sample rates a user's own preset can have. */
    val customRates = listOf(8000, 11025, 12000, 16000, 22050, 24000, 32000, 44100, 46875, 48000, 88200, 96000)

    /** A user's own preset, named and given an id by its format, so the same format is one preset. */
    fun custom(sampleRate: Int, bits: Int, channels: Preset.Channels, format: OutputFormat): Preset {
        val ch = when (channels) {
            Preset.Channels.MONO -> "mono"
            Preset.Channels.STEREO -> "stereo"
            Preset.Channels.LEFT -> "left only"
            Preset.Channels.RIGHT -> "right only"
        }
        val fmt = if (format == OutputFormat.AIFF) "aiff" else "wav"
        return Preset(
            id = "own-$sampleRate-$bits-${channels.json}-$fmt",
            name = "${Describe.rate(sampleRate)} · $bits-bit · $ch${if (format == OutputFormat.AIFF) " · AIFF" else ""}",
            sampleRate = sampleRate, bits = bits, channels = channels, format = format,
        )
    }

    /** The same JSON as presets.json, for keeping the user's own presets on the phone. */
    fun encode(list: List<Preset>): String {
        val arr = org.json.JSONArray()
        list.forEach { p ->
            arr.put(
                JSONObject().put("id", p.id).put("name", p.name).put("sampleRate", p.sampleRate).put("bits", p.bits)
                    .put("channels", p.channels.json).put("format", if (p.format == OutputFormat.AIFF) "aiff" else "wav"),
            )
        }
        return JSONObject().put("version", 1).put("presets", arr).toString()
    }

    /**
     * Reads presets.json. Throws on anything the app would not know how to use, so a bad file
     * fails the tests instead of showing a broken list.
     */
    fun parse(json: String): List<Preset> {
        val list = try {
            JSONObject(json).getJSONArray("presets")
        } catch (e: Exception) {
            throw ParseException("no presets list")
        }
        val seen = HashSet<String>()
        return (0 until list.length()).map { i ->
            val p = list.getJSONObject(i)
            val preset = try {
                Preset(
                    id = p.getString("id"),
                    name = p.getString("name"),
                    sampleRate = p.getInt("sampleRate"),
                    bits = p.getInt("bits"),
                    channels = Preset.Channels.entries.firstOrNull { it.json == p.getString("channels") }
                        ?: throw ParseException("bad channels"),
                    format = when (p.getString("format")) {
                        "wav" -> OutputFormat.WAV
                        "aiff" -> OutputFormat.AIFF
                        else -> throw ParseException("bad format")
                    },
                )
            } catch (e: Exception) {
                throw ParseException("bad preset ${p.optString("id", "?")}")
            }
            if ((preset.bits != 16 && preset.bits != 24) || preset.sampleRate <= 0) throw ParseException("bad format in ${preset.id}")
            if (!seen.add(preset.id)) throw ParseException("duplicate id ${preset.id}")
            preset
        }
    }
}

/**
 * Text for the screen. The same strings on iOS and Android, whatever the phone's language, so a
 * rate reads "44.1 kHz" on both (no locale thousands separators). Display only, never audio.
 */
object Describe {
    /** 48000 → "48 kHz", 44100 → "44.1 kHz", 46875 → "46.875 kHz". */
    fun rate(hz: Int): String {
        val whole = hz / 1000
        val frac = hz % 1000
        if (frac == 0) return "$whole kHz"
        return "$whole.${frac.toString().padStart(3, '0').trimEnd('0')} kHz"
    }

    /** A preset's channels on a key: "MONO", "ST", "LEFT", "RIGHT". */
    fun shortChannels(c: Preset.Channels): String = when (c) {
        Preset.Channels.MONO -> "MONO"
        Preset.Channels.STEREO -> "ST"
        Preset.Channels.LEFT -> "LEFT"
        Preset.Channels.RIGHT -> "RIGHT"
    }

    /** What a preset does with the channels, in words for the display. */
    fun channelsLine(c: Preset.Channels): String = when (c) {
        Preset.Channels.MONO -> "LEFT + RIGHT SUMMED"
        Preset.Channels.STEREO -> "CHANNELS AS THEY ARE"
        Preset.Channels.LEFT -> "LEFT CHANNEL ONLY"
        Preset.Channels.RIGHT -> "RIGHT CHANNEL ONLY"
    }

    /** 1 → "mono", 2 → "stereo", n → "n ch". */
    fun channels(n: Int): String = when (n) {
        1 -> "mono"
        2 -> "stereo"
        else -> "$n ch"
    }

    /** Length, rounded down: under a minute "4.25 s", otherwise "1:05". */
    fun duration(frames: Int, sampleRate: Int): String {
        if (sampleRate <= 0) return "0.00 s"
        val centi = (frames.toLong() * 100 / sampleRate).toInt()
        if (centi < 6000) return "${centi / 100}.${(centi % 100).toString().padStart(2, '0')} s"
        val s = centi / 100
        return "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
    }

    /** The highest absolute sample as dBFS with one decimal, or "silent". */
    fun peak(a: Audio): String {
        var p = 0.0
        for (ch in a.channels) for (x in ch) if (abs(x) > p) p = abs(x)
        if (p <= 0.0) return "silent"
        // floor(x + 0.5), as in the Swift twin, so a value on a half rounds the same way on both.
        val db = floor(20 * log10(p) * 10 + 0.5) / 10.0
        val tenths = floor(abs(db) * 10 + 0.5).toInt()
        val sign = if (db < 0 && tenths != 0) "-" else ""
        return "peak $sign${tenths / 10}.${tenths % 10} dBFS"
    }

    /** "96 kHz · stereo · 0.10 s" */
    fun summary(a: Audio): String =
        "${rate(a.sampleRate)} · ${channels(a.channels.size)} · ${duration(a.frameCount, a.sampleRate)}"

    // ---- The display: short uppercase values, like a sampler's screen

    /** 48000 → "48K", 44100 → "44.1K". */
    fun shortRate(hz: Int): String = rate(hz).dropLast(4) + "K"

    /** 1 → "MONO", 2 → "ST", n → "nCH". */
    fun shortChannels(n: Int): String = when (n) {
        1 -> "MONO"
        2 -> "ST"
        else -> "${n}CH"
    }

    /** "1.42S" under a minute, otherwise "1:05". */
    fun shortDuration(frames: Int, sampleRate: Int): String {
        val d = duration(frames, sampleRate)
        return if (d.endsWith(" s")) d.dropLast(2) + "S" else d
    }

    /** "PK -1.9", or "SILENT". */
    fun shortPeak(a: Audio): String {
        val p = peak(a)
        return if (p == "silent") "SILENT" else "PK " + p.drop(5).dropLast(5)
    }

    /** "IN 96K · ST · 1.42S" */
    fun inLine(a: Audio): String =
        "IN ${shortRate(a.sampleRate)} · ${shortChannels(a.channels.size)} · ${shortDuration(a.frameCount, a.sampleRate)}"

    /** "OUT 48K · 16B · MONO · WAV" */
    fun outLine(a: Audio, bits: Int, format: OutputFormat): String =
        "OUT ${shortRate(a.sampleRate)} · ${bits}B · ${shortChannels(a.channels.size)} · ${if (format == OutputFormat.AIFF) "AIFF" else "WAV"}"

    /** A file size: "512 B", "66 KB" (rounded up), "3.2 MB" (rounded down). */
    fun size(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        if (bytes < 1024 * 1024) return "${(bytes + 1023) / 1024} KB"
        val tenths = bytes * 10 / (1024 * 1024)
        return "${tenths / 10}.${tenths % 10} MB"
    }
}
