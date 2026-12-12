#if DEBUG
import ChoppedCore
import Foundation

/// App Store captures, as in the hub's DESIGN.md ("Recipe for an app repo"): `-screenshots -screen
/// <name>` opens one screen with the sounds `appstore/capture.sh` put in the app's
/// Documents/Screenshots folder (made by `appstore/make_samples.py`). They go through the real
/// reader and the real core, so a screenshot shows what the app really does with them.
///
/// Debug builds only. Release builds, TestFlight's and the App Store's, have none of this, and
/// there Pro opens only when the Apple account owns it.
@MainActor
enum Screenshots {
    static let active = ProcessInfo.processInfo.arguments.contains("-screenshots")

    /// The screens `-screen` can open.
    enum Screen: String { case start, file, edit, slices, chain, batch, presets, customPreset }

    static func prepare(_ model: AppModel) {
        guard active else { return }
        let dir = URL.documentsDirectory.appending(path: "Screenshots", directoryHint: .isDirectory)
        let loop = dir.appending(path: "Street loop.wav")
        let screen = Screen(rawValue: UserDefaults.standard.string(forKey: "screen") ?? "") ?? .file
        // Every capture starts from the built-in presets, whatever an earlier one left behind.
        for p in model.userPresets { model.removeUserPreset(p.id) }
        if let first = model.presets.first { model.presetID = first.id }
        switch screen {
        case .start:
            break
        case .file:
            model.load(loop)
        case .edit:
            model.load(loop)
            if let audio = model.file?.audio {
                // Trim off the quiet lead-in and the tail, snapped to a zero crossing like the handles do.
                let rate = audio.sampleRate
                var e = Edit()
                e.trimStart = Edit.snap(audio, frame: rate * 30 / 100, radius: rate / 100)
                e.trimEnd = Edit.snap(audio, frame: audio.frameCount - rate * 50 / 100, radius: rate / 100)
                e.fadeInMS = 5
                e.fadeOutMS = 200
                e.curve = .equalPower
                e.normalizeDB = -0.3
                model.setEdit(e)
            }
            model.path.append(.edit)
        case .slices:
            model.load(loop)
            model.setSlices(16)
            model.path.append(.slices)
        case .chain:
            let drums = ["Kick", "Snare", "Hat", "Clap", "Open hat", "Rim", "Tom", "Shaker"]
                .map { dir.appending(path: "Drums/\($0).wav") }
            model.addToChain(drums)
            model.path = [.chain]
        case .batch:
            let out = dir.appending(path: "Out", directoryHint: .isDirectory)
            try? FileManager.default.removeItem(at: out)
            try? FileManager.default.createDirectory(at: out, withIntermediateDirectories: true)
            model.batch.addFolder(dir.appending(path: "Field recordings", directoryHint: .isDirectory))
            if let preset = model.preset {
                model.batch.run(settings: preset.settings(dither: model.dither), into: out)
            }
            model.path = [.batch]
        case .presets:
            // Two of the user's own, made the way the Pro screen makes them; the AIFF one selected.
            model.addUserPreset(Presets.custom(sampleRate: 32000, bits: 16, channels: .left, format: .wav))
            model.addUserPreset(Presets.custom(sampleRate: 44100, bits: 24, channels: .mono, format: .aiff))
            model.path = [.presets]
        case .customPreset:
            model.path = [.customPreset]
        }
    }
}
#endif
