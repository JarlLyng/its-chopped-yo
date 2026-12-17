import ChoppedCore
import Foundation
import IAMJARLDesignTokens
import Observation
import SwiftUI

/// One file in a batch: where it is, and its path inside what was added ("kicks/808.wav").
struct BatchItem: Identifiable {
    let id = UUID()
    var url: URL
    var relative: String
}

/// Pro: batch. Files or a whole folder in, one preset for all, one folder out with the same
/// subfolders (hub PLAN.md, "Batch"). Files are read, converted and written one at a time, so a big
/// folder does not have to fit in memory. Files that cannot be read are skipped and listed at the
/// end with the reason. The same rules as the batch in AppModel.kt on Android.
@Observable
@MainActor
final class BatchModel {
    private(set) var items: [BatchItem] = []
    /// Files that were skipped before the run because their names are not WAV or AIFF.
    private(set) var notAudio: [String] = []
    /// The added folder's name, which names the output folder; nil when files came one by one.
    private(set) var sourceName: String?

    private(set) var running = false
    private(set) var done = 0
    private(set) var current: String?
    private(set) var written = 0
    private(set) var skipped: [(path: String, reason: String)] = []
    /// The folder the last run wrote, when it has finished.
    private(set) var resultFolder: String?
    var error: String?

    private var openFolders: [URL] = []
    private var stopRequested = false

    var total: Int { items.count }
    var finished: Bool { resultFolder != nil && !running }

    func addFiles(_ urls: [URL]) {
        clearResult()
        for url in urls {
            if Edit.isAudioName(url.lastPathComponent) {
                items.append(BatchItem(url: url, relative: url.lastPathComponent))
            } else {
                notAudio.append(url.lastPathComponent)
            }
        }
    }

    /// Adds every file in a folder and its subfolders, keeping their paths. Hidden files are left out.
    func addFolder(_ folder: URL) {
        clearResult()
        if folder.startAccessingSecurityScopedResource() { openFolders.append(folder) }
        if items.isEmpty && notAudio.isEmpty { sourceName = folder.lastPathComponent }
        let base = folder.standardizedFileURL.path
        guard let walk = FileManager.default.enumerator(at: folder, includingPropertiesForKeys: [.isRegularFileKey],
                                                        options: [.skipsHiddenFiles, .skipsPackageDescendants]) else {
            error = "Could not open \(folder.lastPathComponent)."
            return
        }
        var found: [BatchItem] = []
        for case let url as URL in walk {
            guard (try? url.resourceValues(forKeys: [.isRegularFileKey]))?.isRegularFile == true else { continue }
            var rel = url.standardizedFileURL.path
            if rel.hasPrefix(base) { rel = String(rel.dropFirst(base.count)) }
            while rel.hasPrefix("/") { rel.removeFirst() }
            if Edit.isAudioName(url.lastPathComponent) {
                found.append(BatchItem(url: url, relative: rel))
            } else {
                notAudio.append(rel)
            }
        }
        items += found.sorted { $0.relative.localizedStandardCompare($1.relative) == .orderedAscending }
    }

    func clear() {
        stopRequested = true
        items = []
        notAudio = []
        sourceName = nil
        clearResult()
        for f in openFolders { f.stopAccessingSecurityScopedResource() }
        openFolders = []
    }

    func stop() { stopRequested = true }

    private func clearResult() {
        done = 0
        written = 0
        skipped = []
        resultFolder = nil
        current = nil
        error = nil
    }

    /// Converts every file with `settings` into a new folder inside `destination`.
    func run(settings: Settings, into destination: URL) {
        guard !running, !items.isEmpty else { return }
        clearResult()
        running = true
        stopRequested = false
        let scoped = destination.startAccessingSecurityScopedResource()
        let fm = FileManager.default
        var name = Edit.batchFolderName(sourceName)
        var n = 2
        while fm.fileExists(atPath: destination.appendingPathComponent(name).path) {
            name = "\(Edit.batchFolderName(sourceName)) \(n)"
            n += 1
        }
        let out = destination.appendingPathComponent(name, isDirectory: true)
        let work = items
        Task {
            defer { if scoped { destination.stopAccessingSecurityScopedResource() } }
            do {
                try fm.createDirectory(at: out, withIntermediateDirectories: true)
            } catch {
                self.error = "Could not make the folder \(name)."
                self.running = false
                return
            }
            for item in work {
                if stopRequested { break }
                current = item.relative
                let reason: String? = await Task.detached(priority: .userInitiated) {
                    let access = item.url.startAccessingSecurityScopedResource()
                    defer { if access { item.url.stopAccessingSecurityScopedResource() } }
                    let audio: Audio
                    do {
                        audio = try AudioFile.read(Array(try Data(contentsOf: item.url)))
                    } catch {
                        return AppModel.readError(item.url.lastPathComponent, error)
                    }
                    do {
                        let data = Data(try Processing.encode(try Processing.process(audio, settings), settings))
                        let target = out.appendingPathComponent(Edit.batchOutputPath(item.relative, format: settings.format))
                        try FileManager.default.createDirectory(at: target.deletingLastPathComponent(), withIntermediateDirectories: true)
                        try data.write(to: target)
                        return nil
                    } catch {
                        return "Could not convert \(item.url.lastPathComponent)."
                    }
                }.value
                if let reason { skipped.append((item.relative, reason)) } else { written += 1 }
                done += 1
            }
            skipped += notAudio.map { ($0, "Not a WAV or AIFF file.") }
            current = nil
            resultFolder = name
            running = false
        }
    }
}

/// The batch screen. Reached from the BATCH key on the start screen (only in debug builds until
/// purchases exist). The same screen and words as BatchScreen on Android.
struct BatchView: View {
    @Environment(AppModel.self) private var model
    @Binding var importing: Bool

    var body: some View {
        let batch = model.batch
        PanelScreen {
            PanelHeader(label: "BATCH", title: "Batch") { model.path.removeLast() }

            display(batch)

            if let error = batch.error {
                Text(error).font(.token(.sm)).foregroundStyle(DesignTokens.Palette.State.error)
            }

            SilkLabel(title: "IN") {
                Button { batch.clear() } label: {
                    Text("CLEAR").font(.mono(.xs)).tracking(1.5)
                        .foregroundStyle(batch.items.isEmpty ? DesignTokens.Palette.Text.disabled : DesignTokens.Palette.Text.secondary)
                        .frame(minHeight: 44)
                }
                .disabled(batch.items.isEmpty || batch.running)
                .accessibilityLabel("Clear files")
            }
            HStack(spacing: DesignTokens.Spacing.sm) {
                addKey("FILES", "Add files", icon: "doc.badge.plus", target: .batchFiles)
                addKey("FOLDER", "Add a folder", icon: "folder.badge.plus", target: .batchFolder)
            }
            if batch.items.isEmpty {
                Text("Add files, or a folder with everything in it and its subfolders. Each file is converted with the format below.")
                    .font(.token(.sm)).foregroundStyle(DesignTokens.Palette.Text.tertiary)
            } else {
                LazyVStack(alignment: .leading, spacing: DesignTokens.Spacing.xs) {
                    ForEach(batch.items) { item in
                        Text(item.relative).font(.mono(.xs)).lineLimit(1).truncationMode(.middle)
                            .foregroundStyle(DesignTokens.Palette.Text.secondary)
                    }
                }
            }

            SilkLabel("FORMAT")
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: DesignTokens.Spacing.sm), count: 4), spacing: DesignTokens.Spacing.sm) {
                ForEach(model.presets) { PresetKey(preset: $0) }
            }
            .disabled(batch.running)

            if batch.finished && !batch.skipped.isEmpty {
                SilkLabel("SKIPPED")
                LazyVStack(alignment: .leading, spacing: DesignTokens.Spacing.sm) {
                    ForEach(Array(batch.skipped.enumerated()), id: \.offset) { _, s in
                        VStack(alignment: .leading, spacing: 0) {
                            Text(s.path).font(.mono(.xs)).lineLimit(1).truncationMode(.middle)
                            Text(s.reason).font(.token(.xs)).foregroundStyle(DesignTokens.Palette.Text.tertiary)
                        }
                    }
                }
            }

            Text("Convert asks for a folder to save into. A new folder, \"\(Edit.batchFolderName(batch.sourceName))\", is made there with the same subfolders.")
                .font(.token(.sm)).foregroundStyle(DesignTokens.Palette.Text.tertiary)
        } bottom: {
            if batch.running {
                Button { batch.stop() } label: {
                    Text("Stop").font(.token(.lg).weight(.bold)).frame(maxWidth: .infinity, minHeight: 64)
                }
                .buttonStyle(KeyStyle(radius: DesignTokens.Radius.lg))
            } else {
                Button {
                    model.importTarget = .batchOutput
                    importing = true
                } label: {
                    Label(batch.items.isEmpty ? "Convert" : "Convert \(batch.items.count) file\(batch.items.count == 1 ? "" : "s")",
                          systemImage: "folder")
                        .font(.token(.lg).weight(.bold)).frame(maxWidth: .infinity, minHeight: 64)
                }
                .buttonStyle(PadStyle())
                .disabled(batch.items.isEmpty)
            }
        }
    }

    private func addKey(_ key: String, _ label: String, icon: String, target: AppModel.ImportTarget) -> some View {
        Button {
            model.importTarget = target
            importing = true
        } label: {
            HStack(spacing: DesignTokens.Spacing.sm) {
                Image(systemName: icon)
                Text(key).font(.mono(.sm)).tracking(1).lineLimit(1).minimumScaleFactor(0.5)
                Spacer(minLength: 0)
            }
            .padding(.horizontal, DesignTokens.Spacing.md)
            .frame(maxWidth: .infinity, minHeight: 56)
        }
        .buttonStyle(KeyStyle())
        .disabled(model.batch.running)
        .accessibilityLabel(label)
    }

    private func display(_ batch: BatchModel) -> some View {
        DisplayPanel {
            HStack {
                Text(batch.running ? "CONVERTING" : batch.finished ? "DONE" : "READY")
                Spacer()
                Text("FILES \(batch.total)").foregroundStyle(Panel.displayText3)
            }
            .font(.mono(.xs))
            Spacer(minLength: DesignTokens.Spacing.md)
            Text(headline(batch)).font(.mono(.xl)).lineLimit(1).minimumScaleFactor(0.6)
            GeometryReader { geo in
                ZStack(alignment: .leading) {
                    Rectangle().fill(Panel.displayDim)
                    Rectangle().fill(Panel.displayText)
                        .frame(width: geo.size.width * (batch.total > 0 ? Double(batch.done) / Double(batch.total) : 0))
                }
            }
            .frame(height: 8)
            .clipShape(Capsule())
            Text(footer(batch)).font(.mono(.xs)).foregroundStyle(Panel.displayText2).lineLimit(1).truncationMode(.middle)
        }
        .accessibilityElement(children: .combine)
    }

    private func headline(_ batch: BatchModel) -> String {
        if batch.running { return "\(batch.done) / \(batch.total)" }
        if batch.finished { return "\(batch.written) WRITTEN" }
        return batch.items.isEmpty ? "NO FILES" : "\(batch.total) FILE\(batch.total == 1 ? "" : "S")"
    }

    private func footer(_ batch: BatchModel) -> String {
        if let current = batch.current { return current }
        if batch.finished, let folder = batch.resultFolder {
            return batch.skipped.isEmpty ? folder : "\(folder) · \(batch.skipped.count) SKIPPED"
        }
        guard let p = model.preset else { return " " }
        return "OUT \(Describe.shortRate(p.sampleRate)) · \(p.bits)B · \(Describe.shortChannels(p.channels)) · \(p.format == .aiff ? "AIFF" : "WAV")"
    }
}
