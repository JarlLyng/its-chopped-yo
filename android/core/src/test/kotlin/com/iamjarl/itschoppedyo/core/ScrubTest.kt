package com.iamjarl.itschoppedyo.core

import org.junit.Assert.assertEquals
import org.junit.Test

/** Scrub: the same cases as ScrubTests.swift, so both apps send the same text. */
class ScrubTest {
    @Test
    fun paths() {
        assertEquals("Could not open <path>.", Scrub.paths("Could not open kick.wav."))
        assertEquals("read <path> failed", Scrub.paths("read /var/mobile/Containers/Data/x/tmp/out/loop.aif failed"))
        assertEquals("uri <path> gone", Scrub.paths("uri content://com.android.providers/document/123 gone"))
        assertEquals("<path>", Scrub.paths("file:///private/tmp/a.WAV"))
        assertEquals("<path> and <path>", Scrub.paths("pad.AIFC and snare.wave"))
        assertEquals("<path>", Scrub.paths("/storage/emulated/0/Download/kit"))
    }

    @Test
    fun leavesOtherTextAlone() {
        assertEquals("index out of range", Scrub.paths("index out of range"))
        assertEquals("48000 Hz / 2 ch", Scrub.paths("48000 Hz / 2 ch"))
        assertEquals("ratio 1/2", Scrub.paths("ratio 1/2"))
        assertEquals("https://example.com", Scrub.paths("https://example.com"))
        assertEquals("wavelength", Scrub.paths("wavelength"))
    }
}
