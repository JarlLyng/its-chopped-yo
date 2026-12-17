import ChoppedCore
import IAMJARLDesignTokens
import SwiftUI

/// Pro: cut the result into equal slices (spec section 9), after trim, fades and normalize. Reached
/// from the SLICE key on the file screen (only in debug builds until purchases exist). Save on the
/// file screen then writes a folder of numbered files, and Share hands out all of them. The same
/// screen and words as SliceScreen on Android.
struct SliceView: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        PanelScreen {
            PanelHeader(label: "SLICE", title: model.file?.name ?? "") { model.path.removeLast() }

            DisplayPanel {
                HStack {
                    Text(model.sliceCount.map { "SLICES \($0)" } ?? "SLICES OFF")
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
                        WaveformDisplay(buckets: model.output?.waveform ?? [], playing: model.playing, progress: model.progress,
                                        marks: sliceMarks(model.output))
                        if model.working { ProgressView().tint(Panel.displayText) }
                    }
                    .contentShape(Rectangle())
                    .onTapGesture(coordinateSpace: .local) { at in
                        tap(at.x / max(geo.size.width, 1))
                    }
                }
                .frame(height: 120)
                .accessibilityElement()
                .accessibilityLabel(model.sliceCount.map { "\($0) slices" } ?? "Slicing off")
                .accessibilityActions {
                    ForEach(Array((model.output?.slices ?? []).indices), id: \.self) { k in
                        Button("Play slice \(k + 1)") { model.playSlice(k) }
                    }
                }
                Text(footer).font(.mono(.xs)).foregroundStyle(Panel.displayText2)
            }

            SilkLabel("SLICES")
            stepper
            Text("Cuts the result into equal parts after trim, fade and normalize. Save writes them into one folder as numbered files.")
                .font(.token(.sm)).foregroundStyle(DesignTokens.Palette.Text.tertiary)

            if let error = model.error {
                Text(error).font(.token(.sm)).foregroundStyle(DesignTokens.Palette.State.error)
            }
        } bottom: {
            BottomBar {
                Button {
                    model.stop()
                    model.path.removeLast()
                } label: {
                    Text("Done").font(.token(.lg).weight(.bold)).frame(maxWidth: .infinity, minHeight: 64)
                }
                .buttonStyle(PadStyle())
                Button {
                    model.stop()
                    model.setSlices(nil)
                } label: {
                    Text("Off").font(.token(.base).weight(.semibold)).frame(maxWidth: .infinity, minHeight: 64)
                }
                .buttonStyle(KeyStyle(radius: DesignTokens.Radius.lg))
                .disabled(model.sliceCount == nil)
                .sideKey(width: 140)
            }
        }
        .onDisappear { model.stop() }
    }

    /// Minus, the count, plus: off, then `Edit.sliceSteps`.
    private var stepper: some View {
        let steps: [Int?] = [nil] + Edit.sliceSteps.map { Optional($0) }
        let i = steps.firstIndex(of: model.sliceCount) ?? 0
        return HStack(spacing: DesignTokens.Spacing.sm) {
            Button {
                model.stop()
                model.setSlices(steps[i - 1])
            } label: {
                Image(systemName: "minus").frame(width: 56, height: 56)
            }
            .buttonStyle(KeyStyle())
            .disabled(i == 0)
            .accessibilityLabel("Fewer slices")
            Text(model.sliceCount.map(String.init) ?? "OFF")
                .font(.mono(.xl))
                .foregroundStyle(model.sliceCount == nil ? DesignTokens.Palette.Text.tertiary : DesignTokens.Palette.Text.primary)
                .frame(maxWidth: .infinity)
            Button {
                model.stop()
                model.setSlices(steps[i + 1])
            } label: {
                Image(systemName: "plus").frame(width: 56, height: 56)
            }
            .buttonStyle(KeyStyle())
            .disabled(i == steps.count - 1)
            .accessibilityLabel("More slices")
        }
        .adjustable("Slices", value: model.sliceCount.map(String.init) ?? "Off",
                    up: i < steps.count - 1 ? { model.stop(); model.setSlices(steps[i + 1]) } : nil,
                    down: i > 0 ? { model.stop(); model.setSlices(steps[i - 1]) } : nil)
    }

    /// The length of one slice: "EACH 0.25S".
    private var eachText: String {
        guard let o = model.output, let first = o.slices.first else { return "" }
        return "EACH \(Describe.shortDuration(frames: first.end - first.start, sampleRate: o.audio.sampleRate))"
    }

    /// "KICK_01.WAV … KICK_08.WAV", "PLAYING 03", or how to start.
    private var footer: String {
        guard let o = model.output, let first = o.slices.first, let last = o.slices.last else {
            return model.sliceCount == nil ? "ONE FILE" : " "
        }
        if let k = model.playingSlice { return "PLAYING \(k + 1 < 10 ? "0" : "")\(k + 1)" }
        return "\(first.url.lastPathComponent) … \(last.url.lastPathComponent)".uppercased()
    }

    /// The playing slice as a fraction of the result, for the highlight.
    private var playingRange: ClosedRange<Double>? {
        guard let k = model.playingSlice, let o = model.output, o.slices.indices.contains(k), o.audio.frameCount > 0 else { return nil }
        let n = Double(o.audio.frameCount)
        return Double(o.slices[k].start) / n...Double(o.slices[k].end) / n
    }

    private func tap(_ x: Double) {
        guard let o = model.output, !o.slices.isEmpty else { return }
        let f = Int(min(max(x, 0), 1) * Double(o.audio.frameCount))
        let k = o.slices.firstIndex { f >= $0.start && f < $0.end } ?? o.slices.count - 1
        model.playSlice(k)
    }
}
