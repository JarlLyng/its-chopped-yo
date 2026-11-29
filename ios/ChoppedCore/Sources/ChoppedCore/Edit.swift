/// The edits Pro adds on the file screen: trim, fades and normalize, as the user sets them. They
/// become Settings for the run (spec sections 4 to 6). The same values and rules as Edit.kt, so a
/// gesture or a key gives the same frames on both platforms.
public struct Edit: Equatable {
    /// The first frame kept, in the input's frames.
    public var trimStart: Int = 0
    /// The frame after the last one kept, or nil for the end of the file.
    public var trimEnd: Int?
    public var fadeInMS: Int = 0
    public var fadeOutMS: Int = 0
    /// One curve for both fades.
    public var curve: FadeCurve = .linear
    /// A target from `normalizeSteps`, or nil for no normalize.
    public var normalizeDB: Double?

    public init() {}

    public var isEmpty: Bool { self == Edit() }
    public var isTrimmed: Bool { trimStart > 0 || trimEnd != nil }
    public var hasFade: Bool { fadeInMS > 0 || fadeOutMS > 0 }

    /// The fade lengths the keys step through, in milliseconds. 0 is off.
    public static let fadeSteps = [0, 5, 10, 20, 50, 100, 200, 500, 1000, 2000]

    /// The normalize targets the keys offer, all in the spec's table (section 6).
    public static let normalizeSteps: [Double] = [0.0, -0.1, -0.3, -0.5, -1.0, -3.0, -6.0]

    /// Milliseconds to frames at a sample rate, rounded down.
    public static func msToFrames(_ ms: Int, sampleRate: Int) -> Int {
        ms * sampleRate / 1000
    }

    /// The preset's settings with these edits added. `frames` and `sampleRate` are the input's.
    public func apply(to settings: Settings, frames: Int, sampleRate: Int) -> Settings {
        var s = settings
        if isTrimmed { s.trim = (start: trimStart, end: trimEnd ?? frames) }
        if fadeInMS > 0 { s.fadeIn = Fade(frames: Edit.msToFrames(fadeInMS, sampleRate: sampleRate), curve: curve) }
        if fadeOutMS > 0 { s.fadeOut = Fade(frames: Edit.msToFrames(fadeOutMS, sampleRate: sampleRate), curve: curve) }
        s.normalizeDB = normalizeDB
        return s
    }

    /// The nearest zero crossing to `frame`, at most `radius` frames away, or `frame` if there is
    /// none. A crossing is a frame where the sum of the channels is zero or has changed sign from
    /// the frame before. The start and the end of the file always count. Earlier wins a tie.
    public static func snap(_ a: Audio, frame: Int, radius: Int) -> Int {
        let n = a.frameCount
        let f = min(max(frame, 0), n)
        if f == 0 || f == n { return f }
        func sum(_ i: Int) -> Double {
            var s = 0.0
            for ch in a.channels { s = s + ch[i] }
            return s
        }
        func crossing(_ i: Int) -> Bool {
            if i == 0 || i == n { return true }
            let p = sum(i - 1), q = sum(i)
            return q == 0 || (p < 0 && q > 0) || (p > 0 && q < 0)
        }
        for d in 0...max(radius, 0) {
            if f - d >= 0, crossing(f - d) { return f - d }
            if d > 0, f + d <= n, crossing(f + d) { return f + d }
        }
        return f
    }

    /// The slice counts the keys step through (spec section 9 allows 2 to 64).
    public static let sliceSteps = [2, 3, 4, 6, 8, 12, 16, 24, 32, 48, 64]

    /// Slice `index` (from 0) of a file called `base`: "kick_01.wav" to "kick_64.wav" (spec section 9).
    public static func sliceFileName(_ base: String, index: Int, format: OutputFormat) -> String {
        let n = index + 1
        return "\(base)_\(n < 10 ? "0" : "")\(n).\(AudioFile.fileExtension(format))"
    }

    /// The slot counts a chain of `count` files can have (spec section 10: at least one slot per file):
    /// the file count itself, then the counts samplers often slice by that are larger.
    public static func chainSlotSteps(count: Int) -> [Int] {
        guard count > 0 else { return [] }
        return [count] + [2, 4, 8, 16, 32, 64].filter { $0 > count }
    }

    /// The chain's file: "kick_chain.wav", named after the first file in it.
    public static func chainFileName(_ base: String, format: OutputFormat) -> String {
        "\(base)_chain.\(AudioFile.fileExtension(format))"
    }

    /// Whether a file name has an extension this app reads: wav, wave, aif, aiff or aifc, in any case.
    /// A batch skips other files without opening them.
    public static func isAudioName(_ name: String) -> Bool {
        guard let dot = name.lastIndex(of: "."), dot != name.startIndex else { return false }
        return ["wav", "wave", "aif", "aiff", "aifc"].contains(name[name.index(after: dot)...].lowercased())
    }

    /// Where a batch writes one file: the same folders, the name with the format's extension.
    /// "kicks/808.aiff" → "kicks/808.wav".
    public static func batchOutputPath(_ relative: String, format: OutputFormat) -> String {
        var parts = relative.split(separator: "/").map(String.init)
        guard let last = parts.popLast() else { return "" }
        var base = last
        if let dot = last.lastIndex(of: "."), dot != last.startIndex { base = String(last[..<dot]) }
        parts.append("\(base).\(AudioFile.fileExtension(format))")
        return parts.joined(separator: "/")
    }

    /// The folder a batch writes into: "drums chopped", or "chopped" when the files came one by one.
    public static func batchFolderName(_ source: String?) -> String {
        guard let source, !source.isEmpty else { return "chopped" }
        return "\(source) chopped"
    }

    /// The longest recording, in seconds. The app keeps a whole file in memory, as with an import.
    public static let maxRecordingSeconds = 120

    /// A recording's name from the local time it started: "rec_20261129_0135". No spaces, so samplers
    /// that are strict about names take it.
    public static func recordingName(year: Int, month: Int, day: Int, hour: Int, minute: Int) -> String {
        func two(_ n: Int) -> String { n < 10 ? "0\(n)" : "\(n)" }
        return "rec_\(year)\(two(month))\(two(day))_\(two(hour))\(two(minute))"
    }

    /// "OFF", "10 MS", "1 S", "2 S".
    public static func msLabel(_ ms: Int) -> String {
        if ms == 0 { return "OFF" }
        if ms < 1000 { return "\(ms) MS" }
        let tenths = ms / 100
        return tenths % 10 == 0 ? "\(tenths / 10) S" : "\(tenths / 10).\(tenths % 10) S"
    }

    /// -0.3 → "-0.3", 0 → "0.0".
    public static func dbLabel(_ db: Double) -> String {
        let tenths = Int((abs(db) * 10 + 0.5).rounded(.down))
        return "\(db < 0 && tenths != 0 ? "-" : "")\(tenths / 10).\(tenths % 10)"
    }
}
