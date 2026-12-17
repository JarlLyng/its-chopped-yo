import ChoppedCore
import IAMJARLDesignTokens
import SwiftUI

/// Pro: a sample chain (spec section 10). Several files in order, each in its own slot as long as the
/// longest file and filled with silence, joined into one file for samplers that slice evenly. Reached
/// from the CHAIN key on the start screen (only in debug builds until purchases exist). Uses the
/// preset only: trim, fades and normalize belong to the file screen. The same screen and words as
/// ChainScreen on Android.
struct ChainView: View {
    @Environment(AppModel.self) private var model
    @Binding var importing: Bool
    @State private var exporting = false

    var body: some View {
        PanelScreen {
            PanelHeader(label: "CHAIN", title: "Sample chain") {
                model.stop()
                model.path.removeLast()
            }

            display

            Button {
                model.toggleChainPlay()
            } label: {
                HStack(spacing: DesignTokens.Spacing.sm + 2) {
                    LED(on: model.playing && model.playingChain && model.playingSlice == nil)
                    Image(systemName: model.playing && model.playingChain ? "stop.fill" : "play.fill")
                    Text(model.playing && model.playingChain ? "STOP" : "PLAY").font(.mono(.sm)).tracking(1)
                    Text("the chain").font(.token(.xs)).foregroundStyle(DesignTokens.Palette.Text.tertiary)
                    Spacer()
                }
                .padding(.horizontal, DesignTokens.Spacing.md + 2)
                .frame(minHeight: 56)
            }
            .buttonStyle(KeyStyle(selected: model.playing && model.playingChain, radius: DesignTokens.Radius.lg - 2))
            .disabled(model.chainOutput == nil)
            .accessibilityLabel(model.playing && model.playingChain ? "Stop the chain" : "Play the chain")

            if let error = model.chainError {
                Text(error).font(.token(.sm)).foregroundStyle(DesignTokens.Palette.State.error)
            }

            SilkLabel(title: "FILES") {
                Button {
                    model.importTarget = .chain
                    importing = true
                } label: {
                    Text("ADD +").font(.mono(.xs)).tracking(1.5).foregroundStyle(DesignTokens.Palette.Text.secondary)
                        .frame(minHeight: 44)
                }
                .accessibilityLabel("Add files")
            }
            if model.chainFiles.isEmpty {
                Button {
                    model.importTarget = .chain
                    importing = true
                } label: {
                    HStack(spacing: DesignTokens.Spacing.sm) {
                        Image(systemName: "doc.badge.plus")
                        Text("ADD FILES").font(.mono(.sm)).tracking(1)
                        Spacer(minLength: 0)
                    }
                    .padding(.horizontal, DesignTokens.Spacing.md)
                    .frame(maxWidth: .infinity, minHeight: 56)
                }
                .buttonStyle(KeyStyle())
                .accessibilityLabel("Add files")
                Text("Add the files to join. Each one gets its own slot, in the order shown.")
                    .font(.token(.sm)).foregroundStyle(DesignTokens.Palette.Text.tertiary)
            }
            VStack(spacing: DesignTokens.Spacing.sm) {
                ForEach(Array(model.chainFiles.enumerated()), id: \.offset) { i, f in
                    fileRow(i, f)
                }
            }

            SilkLabel("SLOTS")
            slotStepper
            Text("Each slot is as long as the longest file; shorter files are followed by silence. Slice the chain on the sampler into as many equal parts as there are slots.")
                .font(.token(.sm)).foregroundStyle(DesignTokens.Palette.Text.tertiary)

            SilkLabel("FORMAT")
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: DesignTokens.Spacing.sm), count: 4), spacing: DesignTokens.Spacing.sm) {
                ForEach(model.presets) { PresetKey(preset: $0) }
            }
        } bottom: {
            BottomBar {
                Button {
                    exporting = true
                } label: {
                    Label("Save chain", systemImage: "folder")
                        .font(.token(.lg).weight(.bold))
                        .frame(maxWidth: .infinity, minHeight: 64)
                }
                .buttonStyle(PadStyle())
                .disabled(model.chainOutput == nil)
                ShareKey(urls: model.chainOutput.map { [$0.url] } ?? []).sideKey(width: 120)
            }
        }
        .fileExporter(
            isPresented: $exporting,
            document: model.chainOutput.map { ExportDocument(data: $0.data) },
            contentType: model.preset?.format == .aiff ? .aiff : .wav,
            defaultFilename: model.chainOutput.map { $0.url.deletingPathExtension().lastPathComponent }
        ) { model.didSaveChain($0) }
        .onDisappear { model.stop() }
    }

    // MARK: Display

    private var display: some View {
        DisplayPanel {
            HStack {
                Text("FILES \(model.chainFiles.count) · SLOTS \(model.chainSlotCount)")
                Spacer()
                Text(eachText)
            }
            .font(.mono(.xs))
            GeometryReader { geo in
                ZStack {
                    Canvas { context, size in
                        guard let r = playingRange else { return }
                        context.fill(Path(CGRect(x: size.width * r.lowerBound, y: 0,
                                                 width: size.width * (r.upperBound - r.lowerBound), height: size.height)),
                                     with: .color(Panel.displayDim))
                    }
                    WaveformDisplay(buckets: model.chainOutput?.waveform ?? [], playing: model.playing && model.playingChain,
                                    progress: model.progress, marks: slotMarks)
                    if model.chainWorking { ProgressView().tint(Panel.displayText) }
                }
                .contentShape(Rectangle())
                .onTapGesture(coordinateSpace: .local) { at in tap(at.x / max(geo.size.width, 1)) }
            }
            .frame(height: 100)
            .accessibilityElement()
            .accessibilityLabel("\(model.chainFiles.count) files in \(model.chainSlotCount) slots")
            .accessibilityActions {
                ForEach(Array((model.chainOutput?.slices ?? []).indices), id: \.self) { k in
                    Button("Play slot \(k + 1)" + (model.chainFiles.indices.contains(k) ? ", \(model.chainFiles[k].name)" : "")) {
                        model.playSlot(k)
                    }
                }
            }
            HStack {
                if let o = model.chainOutput, let p = model.preset {
                    Text(Describe.outLine(o.audio, bits: p.bits, format: p.format))
                        .padding(.horizontal, DesignTokens.Spacing.sm)
                        .padding(.vertical, 2)
                        .background(Panel.displayText, in: RoundedRectangle(cornerRadius: 4))
                        .foregroundStyle(Panel.displayInk)
                    Spacer()
                    Text(Describe.shortDuration(frames: o.audio.frameCount, sampleRate: o.audio.sampleRate))
                        .foregroundStyle(Panel.displayText2)
                } else {
                    Text(model.chainFiles.isEmpty ? "NO FILES" : " ").foregroundStyle(Panel.displayText2)
                }
            }
            .font(.mono(.sm))
        }
    }

    /// The length of one slot: "EACH 0.50S".
    private var eachText: String {
        guard let o = model.chainOutput, model.chainSlotCount > 0 else { return "" }
        return "EACH \(Describe.shortDuration(frames: o.audio.frameCount / model.chainSlotCount, sampleRate: o.audio.sampleRate))"
    }

    /// Where each slot after the first starts, as fractions of the chain.
    private var slotMarks: [Double] {
        let n = model.chainSlotCount
        guard model.chainOutput != nil, n > 1 else { return [] }
        return (1..<n).map { Double($0) / Double(n) }
    }

    private var playingRange: ClosedRange<Double>? {
        guard model.playingChain, let k = model.playingSlice, let o = model.chainOutput,
              o.slices.indices.contains(k), o.audio.frameCount > 0 else { return nil }
        let n = Double(o.audio.frameCount)
        return Double(o.slices[k].start) / n...Double(o.slices[k].end) / n
    }

    private func tap(_ x: Double) {
        guard let o = model.chainOutput, !o.slices.isEmpty, model.chainSlotCount > 0 else { return }
        let slot = Int(min(max(x, 0), 0.999_999) * Double(model.chainSlotCount))
        if o.slices.indices.contains(slot) { model.playSlot(slot) }
    }

    // MARK: Files and slots

    private func fileRow(_ i: Int, _ f: LoadedFile) -> some View {
        HStack(spacing: DesignTokens.Spacing.sm) {
            Text(i + 1 < 10 ? "0\(i + 1)" : "\(i + 1)").font(.mono(.sm)).foregroundStyle(DesignTokens.Palette.Text.tertiary)
            VStack(alignment: .leading, spacing: 0) {
                Text(f.name).font(.token(.base)).lineLimit(1)
                Text("\(Describe.shortRate(f.audio.sampleRate)) · \(Describe.shortChannels(f.audio.channels.count)) · \(Describe.shortDuration(frames: f.audio.frameCount, sampleRate: f.audio.sampleRate))")
                    .font(.mono(.xs)).foregroundStyle(DesignTokens.Palette.Text.tertiary)
            }
            Spacer(minLength: 0)
            smallKey("chevron.up", "Move \(f.name) up", disabled: i == 0) { model.moveInChain(i, by: -1) }
            smallKey("chevron.down", "Move \(f.name) down", disabled: i == model.chainFiles.count - 1) { model.moveInChain(i, by: 1) }
            smallKey("xmark", "Remove \(f.name)", disabled: false) { model.removeFromChain(i) }
        }
        .padding(.leading, DesignTokens.Spacing.md)
        .padding(.trailing, DesignTokens.Spacing.xs)
        .padding(.vertical, DesignTokens.Spacing.xs)
        .background(Panel.key, in: RoundedRectangle(cornerRadius: DesignTokens.Radius.md))
        .overlay(RoundedRectangle(cornerRadius: DesignTokens.Radius.md).strokeBorder(Panel.keyBorder, lineWidth: 1))
    }

    private func smallKey(_ icon: String, _ label: String, disabled: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: icon).frame(width: 44, height: 44)
        }
        .buttonStyle(KeyStyle())
        .disabled(disabled)
        .accessibilityLabel(label)
    }

    /// Minus, the slot count, plus, through `Edit.chainSlotSteps`.
    private var slotStepper: some View {
        let steps = Edit.chainSlotSteps(count: model.chainFiles.count)
        let i = steps.firstIndex(of: model.chainSlotCount) ?? 0
        return HStack(spacing: DesignTokens.Spacing.sm) {
            Button { model.setChainSlots(steps[i - 1]) } label: {
                Image(systemName: "minus").frame(width: 56, height: 56)
            }
            .buttonStyle(KeyStyle())
            .disabled(steps.isEmpty || i == 0)
            .accessibilityLabel("Fewer slots")
            Text(steps.isEmpty ? "–" : "\(model.chainSlotCount)")
                .font(.mono(.xl))
                .frame(maxWidth: .infinity)
            Button { model.setChainSlots(steps[i + 1]) } label: {
                Image(systemName: "plus").frame(width: 56, height: 56)
            }
            .buttonStyle(KeyStyle())
            .disabled(steps.isEmpty || i == steps.count - 1)
            .accessibilityLabel("More slots")
        }
        .adjustable("Slots", value: steps.isEmpty ? "No files" : "\(model.chainSlotCount)",
                    up: !steps.isEmpty && i < steps.count - 1 ? { model.setChainSlots(steps[i + 1]) } : nil,
                    down: !steps.isEmpty && i > 0 ? { model.setChainSlots(steps[i - 1]) } : nil)
    }
}
