package com.iamjarl.itschoppedyo.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Edit: trim, fades and normalize from the edit screen. ios/ChoppedCore/Tests/ChoppedCoreTests/EditTests.swift
 * checks the same values, so a gesture or a key gives the same frames on both platforms.
 */
class EditTest {
    // Crossings at 3 (0.3 to -0.2) and 6 (-0.1 to 0.2), plus the two ends, 0 and 10.
    private val wave = Audio(48000, listOf(doubleArrayOf(0.5, 0.4, 0.3, -0.2, -0.4, -0.1, 0.2, 0.3, 0.4, 0.5)))

    @Test
    fun snapFindsTheNearestCrossing() {
        assertEquals(3, Edit.snap(wave, 4, 2))
        assertEquals(6, Edit.snap(wave, 5, 2))
        assertEquals(3, Edit.snap(wave, 3, 0))
        assertEquals(0, Edit.snap(wave, 1, 1))
    }

    @Test
    fun snapStaysWithoutACrossingAndEarlierWinsATie() {
        assertEquals(8, Edit.snap(wave, 8, 1))
        assertEquals(6, Edit.snap(wave, 8, 2))
    }

    @Test
    fun snapClampsToTheFile() {
        assertEquals(0, Edit.snap(wave, -5, 2))
        assertEquals(10, Edit.snap(wave, 12, 2))
    }

    @Test
    fun snapLooksAtTheSumOfTheChannels() {
        // The left channel crosses at every frame, the sum never does.
        val st = Audio(48000, listOf(doubleArrayOf(0.5, -0.5, 0.5, -0.5, 0.5), doubleArrayOf(-0.25, 0.75, -0.25, 0.75, -0.25)))
        assertEquals(2, Edit.snap(st, 2, 1))
        val zero = Audio(48000, listOf(doubleArrayOf(0.5, 0.0, 0.5)))
        assertEquals(1, Edit.snap(zero, 1, 0))
    }

    @Test
    fun millisecondsToFrames() {
        assertEquals(480, Edit.msToFrames(10, 48000))
        assertEquals(220, Edit.msToFrames(5, 44100))
        assertEquals(192_000, Edit.msToFrames(2000, 96000))
        assertEquals(22, Edit.msToFrames(1, 22050))
    }

    @Test
    fun applyAddsTheEditsToThePreset() {
        val preset = Settings(sampleRate = 48000, mono = MonoMode.SUM)
        var e = Edit()
        assertTrue(e.isEmpty)
        assertEquals(preset, e.apply(preset, 1000, 44100))

        e = e.copy(trimStart = 100, fadeInMs = 10, curve = FadeCurve.EQUAL_POWER, normalizeDb = -0.3)
        val s = e.apply(preset, 1000, 44100)
        assertEquals(TrimRange(100, 1000), s.trim)
        assertEquals(Fade(441, FadeCurve.EQUAL_POWER), s.fadeIn)
        assertNull(s.fadeOut)
        assertEquals(-0.3, s.normalizeDb!!, 0.0)
        assertEquals(48000, s.sampleRate)
        assertEquals(MonoMode.SUM, s.mono)

        assertEquals(900, e.copy(trimEnd = 900).apply(preset, 1000, 44100).trim?.end)
    }

    @Test
    fun everyNormalizeStepIsInTheSpecTable() {
        Edit.normalizeSteps.forEach { assertNotNull(Processing.normalizeTargets[it]) }
    }

    @Test
    fun sliceNames() {
        assertEquals("kick_01.wav", Edit.sliceFileName("kick", 0, OutputFormat.WAV))
        assertEquals("kick_10.aif", Edit.sliceFileName("kick", 9, OutputFormat.AIFF))
        assertEquals("a b_64.wav", Edit.sliceFileName("a b", 63, OutputFormat.WAV))
        assertEquals(2, Edit.sliceSteps.first())
        assertEquals(64, Edit.sliceSteps.last())
    }

    @Test
    fun chainSlotsAndName() {
        assertEquals(listOf(3, 4, 8, 16, 32, 64), Edit.chainSlotSteps(3))
        assertEquals(listOf(8, 16, 32, 64), Edit.chainSlotSteps(8))
        assertEquals(listOf(70), Edit.chainSlotSteps(70))
        assertEquals(emptyList<Int>(), Edit.chainSlotSteps(0))
        assertEquals("kick_chain.wav", Edit.chainFileName("kick", OutputFormat.WAV))
        assertEquals("kick_chain.aif", Edit.chainFileName("kick", OutputFormat.AIFF))
    }

    @Test
    fun batchNames() {
        assertTrue(Edit.isAudioName("kick.WAV"))
        assertTrue(Edit.isAudioName("pad.aifc"))
        assertTrue(Edit.isAudioName("a.b.wave"))
        assertFalse(Edit.isAudioName("notes.txt"))
        assertFalse(Edit.isAudioName(".wav"))
        assertFalse(Edit.isAudioName("wav"))
        assertEquals("kicks/808.wav", Edit.batchOutputPath("kicks/808.aiff", OutputFormat.WAV))
        assertEquals("a/b/snare 2.aif", Edit.batchOutputPath("a/b/snare 2.wav", OutputFormat.AIFF))
        assertEquals("loop.v2.wav", Edit.batchOutputPath("loop.v2.wav", OutputFormat.WAV))
        assertEquals("noext.wav", Edit.batchOutputPath("noext", OutputFormat.WAV))
        assertEquals("", Edit.batchOutputPath("", OutputFormat.WAV))
        assertEquals("drums chopped", Edit.batchFolderName("drums"))
        assertEquals("chopped", Edit.batchFolderName(null))
    }

    @Test
    fun recordingName() {
        assertEquals("rec_20261129_0105", Edit.recordingName(2026, 11, 29, 1, 5))
        assertEquals("rec_20270403_2359", Edit.recordingName(2027, 4, 3, 23, 59))
        assertEquals(120, Edit.maxRecordingSeconds)
    }

    @Test
    fun labels() {
        assertEquals(
            listOf("OFF", "5 MS", "10 MS", "20 MS", "50 MS", "100 MS", "200 MS", "500 MS", "1 S", "2 S"),
            Edit.fadeSteps.map(Edit::msLabel),
        )
        assertEquals("1.5 S", Edit.msLabel(1500))
        assertEquals(listOf("0.0", "-0.1", "-0.3", "-0.5", "-1.0", "-3.0", "-6.0"), Edit.normalizeSteps.map(Edit::dbLabel))
    }
}
