import XCTest
@testable import ChoppedCore

/// Edit: trim, fades and normalize from the edit screen. android/core/src/test/.../EditTest.kt checks
/// the same values, so a gesture or a key gives the same frames on both platforms.
final class EditTests: XCTestCase {
    // Crossings at 3 (0.3 to -0.2) and 6 (-0.1 to 0.2), plus the two ends, 0 and 10.
    let wave = Audio(sampleRate: 48000, channels: [[0.5, 0.4, 0.3, -0.2, -0.4, -0.1, 0.2, 0.3, 0.4, 0.5]])

    func testSnapFindsTheNearestCrossing() {
        XCTAssertEqual(Edit.snap(wave, frame: 4, radius: 2), 3)
        XCTAssertEqual(Edit.snap(wave, frame: 5, radius: 2), 6)
        XCTAssertEqual(Edit.snap(wave, frame: 3, radius: 0), 3)
        XCTAssertEqual(Edit.snap(wave, frame: 1, radius: 1), 0)
    }

    func testSnapStaysWithoutACrossingAndEarlierWinsATie() {
        XCTAssertEqual(Edit.snap(wave, frame: 8, radius: 1), 8)
        XCTAssertEqual(Edit.snap(wave, frame: 8, radius: 2), 6)
    }

    func testSnapClampsToTheFile() {
        XCTAssertEqual(Edit.snap(wave, frame: -5, radius: 2), 0)
        XCTAssertEqual(Edit.snap(wave, frame: 12, radius: 2), 10)
    }

    func testSnapLooksAtTheSumOfTheChannels() {
        // The left channel crosses at every frame, the sum never does.
        let st = Audio(sampleRate: 48000, channels: [[0.5, -0.5, 0.5, -0.5, 0.5], [-0.25, 0.75, -0.25, 0.75, -0.25]])
        XCTAssertEqual(Edit.snap(st, frame: 2, radius: 1), 2)
        let zero = Audio(sampleRate: 48000, channels: [[0.5, 0.0, 0.5]])
        XCTAssertEqual(Edit.snap(zero, frame: 1, radius: 0), 1)
    }

    func testMillisecondsToFrames() {
        XCTAssertEqual(Edit.msToFrames(10, sampleRate: 48000), 480)
        XCTAssertEqual(Edit.msToFrames(5, sampleRate: 44100), 220)
        XCTAssertEqual(Edit.msToFrames(2000, sampleRate: 96000), 192_000)
        XCTAssertEqual(Edit.msToFrames(1, sampleRate: 22050), 22)
    }

    func testApplyAddsTheEditsToThePreset() {
        var preset = Settings()
        preset.sampleRate = 48000
        preset.mono = .sum
        var e = Edit()
        XCTAssertTrue(e.isEmpty)
        XCTAssertEqual(e.apply(to: preset, frames: 1000, sampleRate: 44100), preset)

        e.trimStart = 100
        e.fadeInMS = 10
        e.curve = .equalPower
        e.normalizeDB = -0.3
        let s = e.apply(to: preset, frames: 1000, sampleRate: 44100)
        XCTAssertEqual(s.trim?.start, 100)
        XCTAssertEqual(s.trim?.end, 1000)
        XCTAssertEqual(s.fadeIn, Fade(frames: 441, curve: .equalPower))
        XCTAssertNil(s.fadeOut)
        XCTAssertEqual(s.normalizeDB, -0.3)
        XCTAssertEqual(s.sampleRate, 48000)
        XCTAssertEqual(s.mono, .sum)

        e.trimEnd = 900
        XCTAssertEqual(e.apply(to: preset, frames: 1000, sampleRate: 44100).trim?.end, 900)
    }

    func testEveryNormalizeStepIsInTheSpecTable() {
        for db in Edit.normalizeSteps { XCTAssertNotNil(Processing.normalizeTargets[db]) }
    }

    func testSliceNames() {
        XCTAssertEqual(Edit.sliceFileName("kick", index: 0, format: .wav), "kick_01.wav")
        XCTAssertEqual(Edit.sliceFileName("kick", index: 9, format: .aiff), "kick_10.aif")
        XCTAssertEqual(Edit.sliceFileName("a b", index: 63, format: .wav), "a b_64.wav")
        XCTAssertEqual(Edit.sliceSteps.first, 2)
        XCTAssertEqual(Edit.sliceSteps.last, 64)
    }

    func testChainSlotsAndName() {
        XCTAssertEqual(Edit.chainSlotSteps(count: 3), [3, 4, 8, 16, 32, 64])
        XCTAssertEqual(Edit.chainSlotSteps(count: 8), [8, 16, 32, 64])
        XCTAssertEqual(Edit.chainSlotSteps(count: 70), [70])
        XCTAssertEqual(Edit.chainSlotSteps(count: 0), [])
        XCTAssertEqual(Edit.chainFileName("kick", format: .wav), "kick_chain.wav")
        XCTAssertEqual(Edit.chainFileName("kick", format: .aiff), "kick_chain.aif")
    }

    func testBatchNames() {
        XCTAssertTrue(Edit.isAudioName("kick.WAV"))
        XCTAssertTrue(Edit.isAudioName("pad.aifc"))
        XCTAssertTrue(Edit.isAudioName("a.b.wave"))
        XCTAssertFalse(Edit.isAudioName("notes.txt"))
        XCTAssertFalse(Edit.isAudioName(".wav"))
        XCTAssertFalse(Edit.isAudioName("wav"))
        XCTAssertEqual(Edit.batchOutputPath("kicks/808.aiff", format: .wav), "kicks/808.wav")
        XCTAssertEqual(Edit.batchOutputPath("a/b/snare 2.wav", format: .aiff), "a/b/snare 2.aif")
        XCTAssertEqual(Edit.batchOutputPath("loop.v2.wav", format: .wav), "loop.v2.wav")
        XCTAssertEqual(Edit.batchOutputPath("noext", format: .wav), "noext.wav")
        XCTAssertEqual(Edit.batchOutputPath("", format: .wav), "")
        XCTAssertEqual(Edit.batchFolderName("drums"), "drums chopped")
        XCTAssertEqual(Edit.batchFolderName(nil), "chopped")
    }

    func testRecordingName() {
        XCTAssertEqual(Edit.recordingName(year: 2026, month: 11, day: 29, hour: 1, minute: 5), "rec_20261129_0105")
        XCTAssertEqual(Edit.recordingName(year: 2027, month: 4, day: 3, hour: 23, minute: 59), "rec_20270403_2359")
        XCTAssertEqual(Edit.maxRecordingSeconds, 120)
    }

    func testLabels() {
        XCTAssertEqual(Edit.fadeSteps.map(Edit.msLabel),
                       ["OFF", "5 MS", "10 MS", "20 MS", "50 MS", "100 MS", "200 MS", "500 MS", "1 S", "2 S"])
        XCTAssertEqual(Edit.msLabel(1500), "1.5 S")
        XCTAssertEqual(Edit.normalizeSteps.map(Edit.dbLabel), ["0.0", "-0.1", "-0.3", "-0.5", "-1.0", "-3.0", "-6.0"])
    }
}
