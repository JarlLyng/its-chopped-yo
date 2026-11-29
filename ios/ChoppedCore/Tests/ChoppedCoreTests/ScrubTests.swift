import XCTest
@testable import ChoppedCore

/// Scrub: the same cases as ScrubTest.kt, so both apps send the same text.
final class ScrubTests: XCTestCase {
    func testPaths() {
        XCTAssertEqual(Scrub.paths("Could not open kick.wav."), "Could not open <path>.")
        XCTAssertEqual(Scrub.paths("read /var/mobile/Containers/Data/x/tmp/out/loop.aif failed"), "read <path> failed")
        XCTAssertEqual(Scrub.paths("uri content://com.android.providers/document/123 gone"), "uri <path> gone")
        XCTAssertEqual(Scrub.paths("file:///private/tmp/a.WAV"), "<path>")
        XCTAssertEqual(Scrub.paths("pad.AIFC and snare.wave"), "<path> and <path>")
        XCTAssertEqual(Scrub.paths("/storage/emulated/0/Download/kit"), "<path>")
    }

    func testLeavesOtherTextAlone() {
        XCTAssertEqual(Scrub.paths("index out of range"), "index out of range")
        XCTAssertEqual(Scrub.paths("48000 Hz / 2 ch"), "48000 Hz / 2 ch")
        XCTAssertEqual(Scrub.paths("ratio 1/2"), "ratio 1/2")
        XCTAssertEqual(Scrub.paths("https://example.com"), "https://example.com")
        XCTAssertEqual(Scrub.paths("wavelength"), "wavelength")
    }
}
