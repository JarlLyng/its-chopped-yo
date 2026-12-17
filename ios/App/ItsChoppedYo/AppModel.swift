import AVFoundation
import ChoppedCore
import Foundation
import Observation
import SwiftUI
import UniformTypeIdentifiers

/// Where the navigation stack can go.
enum Route: Hashable {
    case file, edit, slices, chain, batch, record, presets, customPreset, saved, settings, selfTest
}

/// Everything Pro adds. The free app is one file, a built-in preset, then save or share
/// (the owner's decision, hub `ItsChoppedYo/screen-flow.md`); every one of these opens the Pro sheet.
enum ProFeature: String, CaseIterable, Identifiable {
    case trim, fade, normalize, slices, record, batch, chain, customPreset
    var id: String { rawValue }

    /// The label on its key.
    var key: String {
        switch self {
        case .record: return "REC"
        case .batch: return "BATCH"
        case .chain: return "CHAIN"
        case .customPreset: return "PRESETS"
        case .trim: return "TRIM"
        case .fade: return "FADE"
        case .normalize: return "NORM"
        case .slices: return "SLICE"
        }
    }

    var title: String {
        switch self {
        case .record: return "Record"
        case .batch: return "Batch a folder"
        case .chain: return "Sample chains"
        case .customPreset: return "Your own presets"
        case .trim: return "Trim"
        case .fade: return "Fade in and out"
        case .normalize: return "Normalize"
        case .slices: return "Slices"
        }
    }

    var detail: String {
        switch self {
        case .record: return "From the microphone, into a 24-bit WAV."
        case .batch: return "A whole folder or many files in, one folder out, the same preset for all."
        case .chain: return "Several files joined in equal slots, for samplers that slice evenly."
        case .customPreset: return "Your own sample rate, bit depth, channels and WAV or AIFF, saved on this device."
        case .trim: return "Cut the start and the end, snapped to a zero crossing."
        case .fade: return "Linear or equal power, in milliseconds."
        case .normalize: return "Set the peak to a fixed level."
        case .slices: return "Cut a file into 2 to 64 equal parts, saved as numbered files."
        }
    }
}

/// A file the user opened.
struct LoadedFile {
    var name: String   // without the extension
    var audio: Audio
    var waveform: [ClosedRange<Double>]   // the input, for the trim display
}

/// The processed result for the current file and preset.
struct Output {
    var audio: Audio
    var url: URL                  // a temporary file with the final name, for Share and playback
    var data: Data
    var waveform: [ClosedRange<Double>]
    var slices: [SliceFile] = []  // when slicing is on: the numbered files, in order
}

/// One slice of the result, written as its own file (spec section 9).
struct SliceFile {
    var url: URL
    var data: Data
    var start: Int   // frames of the result
    var end: Int
}

/// The app's state. Processing runs off the main thread; results come back here.
@Observable
@MainActor
final class AppModel {
    /// The built-in presets, from presets.json.
    let presets: [Preset]
    /// The user's own presets (Pro), kept on the phone.
    private(set) var userPresets: [Preset]
    /// Built-in first, then the user's own.
    var allPresets: [Preset] { presets + userPresets }
    var path: [Route] = []

    var presetID: String {
        didSet { UserDefaults.standard.set(presetID, forKey: "presetID"); reprocess(); rebuildChain() }
    }
    var dither: Bool {
        didSet { UserDefaults.standard.set(dither, forKey: "dither"); reprocess(); rebuildChain() }
    }

    var file: LoadedFile?
    var output: Output?
    var working = false
    var error: String?
    var note: String?
    var saved: String?        // the saved file's name
    var pro: ProFeature?
    /// The Pro sheet opened from Settings, with no tool tapped.
    var proFromSettings = false
    var playing = false
    /// Trim, fades and normalize on the current file. Cleared for every new file.
    private(set) var edit = Edit()
    /// How many equal slices to cut the result into, or nil for one file. Cleared for every new file.
    private(set) var sliceCount: Int?
    /// The slice that is playing, or nil when the whole result plays.
    private(set) var playingSlice: Int?
    /// How many files the last save wrote: 1, or the number of slices.
    var savedCount = 1
    /// The line under SAVED, and what Share hands out there, set when something is saved.
    var savedSummary: String?
    var savedShareURLs: [URL] = []

    /// Where the system's file picker sends what the user picks.
    enum ImportTarget { case file, chain, batchFiles, batchFolder, batchOutput }
    var importTarget = ImportTarget.file
    /// Whether the picker should offer folders, not audio files.
    var importsFolder: Bool { importTarget == .batchFolder || importTarget == .batchOutput }

    /// Pro: batch, its files and its run.
    let batch: BatchModel

    // The chain (spec section 10): files in order, slots, and the joined result.
    private(set) var chainFiles: [LoadedFile] = []
    /// How many slots, or nil for one per file.
    private(set) var chainSlots: Int?
    var chainOutput: Output?
    var chainWorking = false
    var chainError: String?
    /// Whether the player is playing the chain, not the file screen's result.
    private(set) var playingChain = false
    private var chainGeneration = 0

    /// The Pro purchase (Store.swift). Every build asks StoreKit, TestFlight's and App Review's too.
    let store = Store()
    /// Whether the Pro tools open their screens: only when this Apple account owns Pro. A debug
    /// build started for App Store captures (Screenshots.swift) opens them too.
    var proUnlocked: Bool {
        #if DEBUG
        if Screenshots.active { return true }
        #endif
        return store.ownsPro
    }
    /// Whether the Pro keys carry the PRO tag: until this Apple account owns Pro. A capture for the
    /// App Store keeps the tags, so the store pictures show what is part of Pro.
    var showsProTags: Bool { !store.ownsPro }

    private var generation = 0
    private var player: AVAudioPlayer?
    private let playerDelegate = PlayerDelegate()

    init() {
        batch = BatchModel()
        presets = Self.loadPresets()
        let own = UserDefaults.standard.data(forKey: "userPresets").flatMap { try? Presets.parse($0) } ?? []
        userPresets = own
        let builtIn = presets
        let stored = UserDefaults.standard.string(forKey: "presetID")
        presetID = (builtIn + own).first { $0.id == stored }?.id ?? builtIn.first?.id ?? ""
        dither = UserDefaults.standard.object(forKey: "dither") as? Bool ?? true
        playerDelegate.onFinish = { [weak self] in Task { @MainActor in self?.playing = false } }
    }

    var preset: Preset? { allPresets.first { $0.id == presetID } }

    /// Saves a preset the user made and selects it. The same format twice is one preset.
    func addUserPreset(_ p: Preset) {
        if !allPresets.contains(where: { $0.id == p.id }) {
            userPresets.append(p)
            UserDefaults.standard.set(Presets.encode(userPresets), forKey: "userPresets")
        }
        presetID = p.id
    }

    /// Deletes one of the user's presets. If it was selected, the first built-in one is.
    func removeUserPreset(_ id: String) {
        userPresets.removeAll { $0.id == id }
        UserDefaults.standard.set(Presets.encode(userPresets), forKey: "userPresets")
        if presetID == id, let first = presets.first { presetID = first.id }
    }

    private static func loadPresets() -> [Preset] {
        guard let url = Bundle.main.url(forResource: "presets", withExtension: "json"),
              let data = try? Data(contentsOf: url),
              let list = try? Presets.parse(data) else { return [] }
        return list
    }

    // MARK: Input

    /// Opens the first of the picked files. More than one at a time is Pro (batch).
    func open(_ urls: [URL]) {
        guard let first = urls.first else { return }
        load(first)
        if urls.count > 1, file != nil {
            note = "Opened \(first.lastPathComponent). More than one file at a time is part of Pro."
        }
    }

    func load(_ url: URL) {
        stop()
        error = nil
        note = nil
        saved = nil
        output = nil
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        do {
            let audio = try AudioFile.read(Array(try Data(contentsOf: url)))
            edit = Edit()
            sliceCount = nil
            file = LoadedFile(name: url.deletingPathExtension().lastPathComponent, audio: audio,
                              waveform: Waveform.buckets(audio, count: 160))
            path = [.file]
            reprocess()
        } catch {
            file = nil
            self.error = Self.readError(url.lastPathComponent, error)
        }
    }

    nonisolated static func readError(_ name: String, _ error: Error) -> String {
        switch error as? ChoppedError {
        case .notWave, .notAiff, .noData, .badFormat, .dataBeforeFmt:
            return "\(name) is not a WAV or AIFF file this app can read."
        case .unsupportedFormat, .unsupportedSampleRate:
            return "\(name) uses an encoding this app does not read yet."
        default:
            return "Could not open \(name)."
        }
    }

    // MARK: Process

    /// Runs the current preset on the current file. A newer run wins over an older one.
    func reprocess() {
        guard let file, let preset else { return }
        stop()
        saved = nil
        generation += 1
        let run = generation
        let settings = edit.apply(to: preset.settings(dither: dither), frames: file.audio.frameCount,
                                  sampleRate: file.audio.sampleRate)
        let sliceCount = sliceCount
        working = true
        Task.detached(priority: .userInitiated) {
            let result: Result<Output, Error>
            do {
                let audio = try Processing.process(file.audio, settings)
                let data = Data(try Processing.encode(audio, settings))
                let dir = try Self.runFolder("out", run: run)
                let url = dir.appendingPathComponent("\(file.name).\(AudioFile.fileExtension(settings.format))")
                try data.write(to: url)
                var slices: [SliceFile] = []
                if let n = sliceCount {
                    // Spec section 9: cut after fades and normalize; each slice quantized on its own.
                    let bounds = try Processing.sliceBounds(length: audio.frameCount, count: n)
                    let sliceDir = dir.appendingPathComponent("slices", isDirectory: true)
                    try FileManager.default.createDirectory(at: sliceDir, withIntermediateDirectories: true)
                    for (k, part) in try Processing.slices(audio, count: n).enumerated() {
                        let d = Data(try Processing.encode(part, settings))
                        let u = sliceDir.appendingPathComponent(Edit.sliceFileName(file.name, index: k, format: settings.format))
                        try d.write(to: u)
                        slices.append(SliceFile(url: u, data: d, start: bounds[k], end: bounds[k + 1]))
                    }
                }
                result = .success(Output(audio: audio, url: url, data: data, waveform: Waveform.buckets(audio, count: 160), slices: slices))
            } catch {
                result = .failure(error)
            }
            await MainActor.run {
                guard run == self.generation else { return }
                Self.clearOtherRuns("out", keep: run)
                self.working = false
                switch result {
                case .success(let o): self.output = o; self.error = nil
                case .failure(let e):
                    self.output = nil
                    self.error = (e as? ChoppedError) == .fewerFramesThanSlices
                        ? "The result is too short for \(sliceCount ?? 0) slices."
                        : "Could not convert this file."
                }
            }
        }
    }

    /// A folder of its own for one run, so runs that overlap never delete each other's files.
    nonisolated static func runFolder(_ name: String, run: Int) throws -> URL {
        let dir = FileManager.default.temporaryDirectory
            .appendingPathComponent(name, isDirectory: true)
            .appendingPathComponent(String(run), isDirectory: true)
        try? FileManager.default.removeItem(at: dir)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }

    /// Removes the folders of older runs once a run has answered. A newer run may still be writing,
    /// so its folder is left alone.
    static func clearOtherRuns(_ name: String, keep run: Int) {
        let base = FileManager.default.temporaryDirectory.appendingPathComponent(name, isDirectory: true)
        for url in (try? FileManager.default.contentsOfDirectory(at: base, includingPropertiesForKeys: nil)) ?? []
        where (Int(url.lastPathComponent) ?? Int.min) < run {
            try? FileManager.default.removeItem(at: url)
        }
    }

    // MARK: Edit

    func setEdit(_ e: Edit) {
        guard e != edit else { return }
        edit = e
        reprocess()
    }

    /// Slicing on (2 to 64) or off (nil).
    func setSlices(_ n: Int?) {
        guard n != sliceCount else { return }
        sliceCount = n
        reprocess()
    }

    /// A Pro key was tapped: its screen when Pro is owned, otherwise the Pro sheet.
    func openTool(_ f: ProFeature) {
        if proUnlocked, [.trim, .fade, .normalize].contains(f) {
            path.append(.edit)
        } else if proUnlocked, f == .slices {
            path.append(.slices)
        } else if proUnlocked, f == .chain {
            path.append(.chain)
        } else if proUnlocked, f == .batch {
            path.append(.batch)
        } else if proUnlocked, f == .customPreset {
            path.append(.customPreset)
        } else if proUnlocked, f == .record {
            path.append(.record)
        } else {
            pro = f
        }
    }

    /// Whether a tool is in use on the current file, for its LED.
    func isActive(_ f: ProFeature) -> Bool {
        switch f {
        case .chain: return !chainFiles.isEmpty
        case .batch: return !batch.items.isEmpty
        case .customPreset: return !userPresets.isEmpty
        case .trim: return edit.isTrimmed
        case .fade: return edit.hasFade
        case .normalize: return edit.normalizeDB != nil
        case .slices: return sliceCount != nil
        default: return false
        }
    }

    /// "→ 48 kHz · 16-bit · mono", what the saved file will be.
    var afterText: String? {
        guard let output, let preset else { return nil }
        return "\(Describe.rate(output.audio.sampleRate)) · \(preset.bits)-bit · \(Describe.channels(output.audio.channels.count)) · \(preset.format == .aiff ? "AIFF" : "WAV")"
    }

    var exportType: UTType {
        if output?.slices.isEmpty == false { return .folder }
        return preset?.format == .aiff ? .aiff : .wav
    }

    /// What Save writes: the file, or a folder with the numbered slices in it.
    var exportDocument: ExportDocument? {
        guard let output else { return nil }
        if output.slices.isEmpty { return ExportDocument(data: output.data) }
        return ExportDocument(files: output.slices.map { ($0.url.lastPathComponent, $0.data) })
    }

    /// The name Save suggests: "kick" for one file, "kick slices" for the folder.
    var exportName: String? {
        guard let file else { return nil }
        return output?.slices.isEmpty == false ? "\(file.name) slices" : file.name
    }

    /// What Share hands out: the file, or every slice.
    var shareURLs: [URL] {
        guard let output else { return [] }
        return output.slices.isEmpty ? [output.url] : output.slices.map(\.url)
    }

    // MARK: Play

    func togglePlay() {
        if playing { stop(); return }
        guard let output else { return }
        play(output.url, slice: nil, chain: false)
    }

    /// Plays one slice, or stops if that slice is already playing.
    func playSlice(_ k: Int) {
        if playing && !playingChain && playingSlice == k { stop(); return }
        guard let output, output.slices.indices.contains(k) else { return }
        stop()
        play(output.slices[k].url, slice: k, chain: false)
    }

    /// Plays the whole chain, or stops it.
    func toggleChainPlay() {
        if playing { stop(); return }
        guard let chainOutput else { return }
        play(chainOutput.url, slice: nil, chain: true)
    }

    /// Plays the file in one slot of the chain, or stops if that slot is already playing.
    func playSlot(_ k: Int) {
        if playing && playingChain && playingSlice == k { stop(); return }
        guard let chainOutput, chainOutput.slices.indices.contains(k) else { return }
        stop()
        play(chainOutput.slices[k].url, slice: k, chain: true)
    }

    private func play(_ url: URL, slice: Int?, chain: Bool) {
        do {
            try AVAudioSession.sharedInstance().setCategory(.playback)
            try AVAudioSession.sharedInstance().setActive(true)
            let p = try AVAudioPlayer(contentsOf: url)
            p.delegate = playerDelegate
            p.play()
            player = p
            playing = true
            playingSlice = slice
            playingChain = chain
        } catch {
            self.error = "Could not play the file."
        }
    }

    func stop() {
        player?.stop()
        player = nil
        playing = false
        playingSlice = nil
        playingChain = false
    }

    /// How far playback has come across the whole result, 0 to 1, for the playhead on the display.
    func progress() -> Double {
        guard let player, player.duration > 0 else { return 0 }
        let p = player.currentTime / player.duration
        guard let k = playingSlice, let o = playingChain ? chainOutput : output,
              o.slices.indices.contains(k), o.audio.frameCount > 0 else { return p }
        let s = o.slices[k]
        return (Double(s.start) + p * Double(s.end - s.start)) / Double(o.audio.frameCount)
    }

    // MARK: Save

    func didSave(_ result: Result<URL, Error>) {
        switch result {
        case .success(let url):
            saved = url.lastPathComponent
            savedCount = max(output?.slices.count ?? 0, 1)
            if let output, let preset {
                let what = savedCount > 1 ? "\(savedCount) FILES" : Describe.size(output.data.count)
                savedSummary = String(Describe.outLine(output.audio, bits: preset.bits, format: preset.format).dropFirst(4)) + " · " + what
            }
            savedShareURLs = shareURLs
            if path.last != .saved { path.append(.saved) }
        case .failure(let e):
            if (e as NSError).code != NSUserCancelledError { error = "Could not save the file." }
        }
    }

    func didSaveChain(_ result: Result<URL, Error>) {
        switch result {
        case .success(let url):
            saved = url.lastPathComponent
            savedCount = 1
            if let o = chainOutput, let preset {
                savedSummary = String(Describe.outLine(o.audio, bits: preset.bits, format: preset.format).dropFirst(4))
                    + " · \(chainSlotCount) SLOTS"
                savedShareURLs = [o.url]
            }
            if path.last != .saved { path.append(.saved) }
        case .failure(let e):
            if (e as NSError).code != NSUserCancelledError { chainError = "Could not save the chain." }
        }
    }

    // MARK: Batch

    /// Picked files or folders go to the right place.
    func handlePicked(_ urls: [URL]) {
        switch importTarget {
        case .file: open(urls)
        case .chain: addToChain(urls)
        case .batchFiles: batch.addFiles(urls)
        case .batchFolder: if let u = urls.first { batch.addFolder(u) }
        case .batchOutput:
            if let u = urls.first, let preset { batch.run(settings: preset.settings(dither: dither), into: u) }
        }
    }

    // MARK: Chain

    /// The slots in use: the chosen count, or one per file.
    var chainSlotCount: Int { chainSlots ?? chainFiles.count }

    /// Adds the picked files to the end of the chain. Files that cannot be read are skipped and named.
    func addToChain(_ urls: [URL]) {
        var skipped: [String] = []
        for url in urls {
            let scoped = url.startAccessingSecurityScopedResource()
            defer { if scoped { url.stopAccessingSecurityScopedResource() } }
            do {
                let audio = try AudioFile.read(Array(try Data(contentsOf: url)))
                chainFiles.append(LoadedFile(name: url.deletingPathExtension().lastPathComponent, audio: audio,
                                             waveform: []))
            } catch {
                skipped.append(url.lastPathComponent)
            }
        }
        chainError = skipped.isEmpty ? nil : "Skipped, not a WAV or AIFF file this app can read: \(skipped.joined(separator: ", "))."
        if let n = chainSlots, n < chainFiles.count { chainSlots = nil }
        rebuildChain()
    }

    /// Moves a file one place up (-1) or down (+1).
    func moveInChain(_ i: Int, by d: Int) {
        let j = i + d
        guard chainFiles.indices.contains(i), chainFiles.indices.contains(j) else { return }
        chainFiles.swapAt(i, j)
        rebuildChain()
    }

    func removeFromChain(_ i: Int) {
        guard chainFiles.indices.contains(i) else { return }
        chainFiles.remove(at: i)
        if chainFiles.isEmpty { chainSlots = nil }
        rebuildChain()
    }

    func clearChain() {
        stop()
        chainFiles = []
        chainSlots = nil
        chainError = nil
        rebuildChain()
    }

    /// Slots: nil for one per file, or a count from `Edit.chainSlotSteps`.
    func setChainSlots(_ n: Int?) {
        chainSlots = n == chainFiles.count ? nil : n
        rebuildChain()
    }

    /// Joins the chain with the current preset (spec section 10). Trim, fades and normalize belong to
    /// the file screen and are not used here. A newer run wins over an older one.
    func rebuildChain() {
        if playingChain { stop() }
        chainGeneration += 1
        let run = chainGeneration
        guard let preset, !chainFiles.isEmpty else {
            chainOutput = nil
            chainWorking = false
            return
        }
        let settings = preset.settings(dither: dither)
        let files = chainFiles
        let slots = chainSlots
        chainWorking = true
        Task.detached(priority: .userInitiated) {
            let result: Result<Output, Error>
            do {
                let items = try files.map { try Processing.process($0.audio, settings) }
                let chained = try Processing.chain(items, slots: slots)
                let data = Data(try Processing.encode(chained, settings))
                let dir = try Self.runFolder("chain", run: run)
                let slotDir = dir.appendingPathComponent("slots", isDirectory: true)
                try FileManager.default.createDirectory(at: slotDir, withIntermediateDirectories: true)
                let url = dir.appendingPathComponent(Edit.chainFileName(files[0].name, format: settings.format))
                try data.write(to: url)
                // Each slot's file on its own, to play from the display.
                let size = items.map(\.frameCount).max() ?? 0
                var slotFiles: [SliceFile] = []
                for (j, item) in items.enumerated() {
                    let d = Data(try Processing.encode(item, settings))
                    let u = slotDir.appendingPathComponent("slot_\(j).\(AudioFile.fileExtension(settings.format))")
                    try d.write(to: u)
                    slotFiles.append(SliceFile(url: u, data: d, start: j * size, end: j * size + item.frameCount))
                }
                result = .success(Output(audio: chained, url: url, data: data,
                                         waveform: Waveform.buckets(chained, count: 160), slices: slotFiles))
            } catch {
                result = .failure(error)
            }
            await MainActor.run {
                guard run == self.chainGeneration else { return }
                Self.clearOtherRuns("chain", keep: run)
                self.chainWorking = false
                switch result {
                case .success(let o):
                    self.chainOutput = o
                    if self.chainError?.hasPrefix("A stereo preset") == true { self.chainError = nil }
                case .failure(let e):
                    self.chainOutput = nil
                    self.chainError = (e as? ChoppedError) == .chainMismatch
                        ? "A stereo preset keeps each file as it is, so mono and stereo files cannot share a chain. Pick a mono preset to mix them all to mono."
                        : "Could not join these files."
                }
            }
        }
    }

    func newFile() {
        stop()
        edit = Edit()
        sliceCount = nil
        file = nil
        output = nil
        saved = nil
        note = nil
        error = nil
        path = []
    }
}

private final class PlayerDelegate: NSObject, AVAudioPlayerDelegate {
    var onFinish: (() -> Void)?
    func audioPlayerDidFinishPlaying(_ player: AVAudioPlayer, successfully flag: Bool) { onFinish?() }
}

/// The min and max of each slice of the file, for drawing. Display only.
enum Waveform {
    static func buckets(_ a: Audio, count: Int) -> [ClosedRange<Double>] {
        let n = a.frameCount
        guard n > 0, count > 0 else { return [] }
        return (0..<count).map { b in
            let start = b * n / count
            let end = max(start + 1, (b + 1) * n / count)
            var lo = 0.0, hi = 0.0
            for ch in a.channels {
                for i in start..<min(end, n) {
                    lo = min(lo, ch[i]); hi = max(hi, ch[i])
                }
            }
            return max(-1, lo)...min(1, hi)
        }
    }
}

/// What the system's "save to a folder" sheet writes: one file, or a folder of slices.
struct ExportDocument: FileDocument {
    static var readableContentTypes: [UTType] { [.wav, .aiff, .folder] }
    var data = Data()
    var files: [(name: String, data: Data)]?

    init(data: Data) { self.data = data }
    init(files: [(String, Data)]) { self.files = files.map { (name: $0.0, data: $0.1) } }
    init(configuration: ReadConfiguration) throws { data = configuration.file.regularFileContents ?? Data() }

    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper {
        guard let files else { return FileWrapper(regularFileWithContents: data) }
        var children: [String: FileWrapper] = [:]
        for f in files {
            let w = FileWrapper(regularFileWithContents: f.data)
            w.preferredFilename = f.name
            children[f.name] = w
        }
        return FileWrapper(directoryWithFileWrappers: children)
    }
}
