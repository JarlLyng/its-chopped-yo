import ChoppedCore
import IAMJARLDesignTokens
import SwiftUI

/// Pro: trim, fade and normalize on the open file. Reached from the EDIT keys on the file screen
/// (debug and TestFlight builds until purchases exist). Every change runs the file again, so PLAY
/// here and on the file screen plays the edited result. The same screen and words as EditScreen on Android.
struct EditView: View {
    @Environment(AppModel.self) private var model

    enum Handle { case start, end }
    /// While a finger moves a trim handle; written to the model when it lifts, so the file is
    /// processed once per drag, not once per movement.
    @State private var liveStart: Int?
    @State private var liveEnd: Int?
    @State private var handle: Handle?

    var body: some View {
        PanelScreen {
            PanelHeader(label: "EDIT", title: model.file?.name ?? "") { model.path.removeLast() }
            if let file = model.file { editor(file) }
        } bottom: {
            HStack(spacing: DesignTokens.Spacing.sm) {
                Button {
                    model.path.removeLast()
                } label: {
                    Text("Done").font(.token(.lg).weight(.bold)).frame(maxWidth: .infinity, minHeight: 64)
                }
                .buttonStyle(PadStyle())
                Button {
                    model.setEdit(Edit())
                } label: {
                    Text("Reset all").font(.token(.base).weight(.semibold)).frame(maxWidth: .infinity, minHeight: 64)
                }
                .buttonStyle(KeyStyle(radius: DesignTokens.Radius.lg))
                .disabled(model.edit.isEmpty)
                .frame(maxWidth: 140)
            }
        }
        .onDisappear { model.stop() }
    }

    @ViewBuilder
    private func editor(_ file: LoadedFile) -> some View {
        let n = file.audio.frameCount
        let rate = file.audio.sampleRate
        let edit = model.edit
        let start = liveStart ?? edit.trimStart
        let end = liveEnd ?? edit.trimEnd ?? n

        DisplayPanel {
            HStack {
                Text("START \(Describe.shortDuration(frames: start, sampleRate: rate))")
                Spacer()
                Text("END \(Describe.shortDuration(frames: end, sampleRate: rate))")
            }
            .font(.mono(.xs))
            GeometryReader { geo in
                TrimDisplay(
                    buckets: file.waveform, frames: n, start: start, end: end,
                    fadeIn: Edit.msToFrames(edit.fadeInMS, sampleRate: rate),
                    fadeOut: Edit.msToFrames(edit.fadeOutMS, sampleRate: rate),
                    curve: edit.curve
                )
                .contentShape(Rectangle())
                .gesture(trimDrag(file, width: geo.size.width, start: start, end: end))
            }
            .frame(height: 120)
            .accessibilityElement()
            .accessibilityLabel("Trim")
            .accessibilityValue("Start \(Describe.duration(frames: start, sampleRate: rate)), end \(Describe.duration(frames: end, sampleRate: rate))")
            HStack {
                Text("LEN \(Describe.shortDuration(frames: max(end - start, 0), sampleRate: rate))")
                Spacer()
                Text(edit.normalizeDB.map { "NORM \(Edit.dbLabel($0))" } ?? "NORM OFF")
            }
            .font(.mono(.xs))
            .foregroundStyle(Panel.displayText2)
        }

        PlayResultKey()

        SilkLabel(title: "TRIM") {
            Button {
                var e = model.edit
                e.trimStart = 0
                e.trimEnd = nil
                model.setEdit(e)
            } label: {
                Text("RESET").font(.mono(.xs)).tracking(1.5)
                    .foregroundStyle(edit.isTrimmed ? DesignTokens.Palette.Text.secondary : DesignTokens.Palette.Text.disabled)
                    .frame(minHeight: 44)
            }
            .disabled(!edit.isTrimmed)
            .accessibilityLabel("Reset trim")
        }
        Text("Drag the start or the end on the display. It snaps to the nearest zero crossing.")
            .font(.token(.sm)).foregroundStyle(DesignTokens.Palette.Text.tertiary)

        SilkLabel("FADE")
        FadeStepper(label: "IN", ms: edit.fadeInMS) { ms in
            var e = model.edit
            e.fadeInMS = ms
            model.setEdit(e)
        }
        FadeStepper(label: "OUT", ms: edit.fadeOutMS) { ms in
            var e = model.edit
            e.fadeOutMS = ms
            model.setEdit(e)
        }
        HStack(spacing: DesignTokens.Spacing.sm) {
            curveKey("LINEAR", .linear)
            curveKey("EQUAL POWER", .equalPower)
        }

        SilkLabel("NORMALIZE")
        LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: DesignTokens.Spacing.sm), count: 4), spacing: DesignTokens.Spacing.sm) {
            normalizeKey(nil)
            ForEach(Edit.normalizeSteps, id: \.self) { normalizeKey($0) }
        }
        Text("Sets the loudest sample to this level, in dBFS.")
            .font(.token(.sm)).foregroundStyle(DesignTokens.Palette.Text.tertiary)
    }

    /// Moves the nearer trim handle, snapped to a zero crossing within 10 ms.
    private func trimDrag(_ file: LoadedFile, width: CGFloat, start: Int, end: Int) -> some Gesture {
        let n = file.audio.frameCount
        func frame(_ x: CGFloat) -> Int {
            Int((min(max(x / max(width, 1), 0), 1) * CGFloat(n)).rounded())
        }
        return DragGesture(minimumDistance: 0)
            .onChanged { g in
                if handle == nil {
                    let f = frame(g.startLocation.x)
                    handle = abs(f - start) <= abs(f - end) ? .start : .end
                }
                let f = Edit.snap(file.audio, frame: frame(g.location.x), radius: file.audio.sampleRate / 100)
                if handle == .start {
                    liveStart = min(f, (liveEnd ?? end) - 1)
                } else {
                    liveEnd = max(f, (liveStart ?? start) + 1)
                }
            }
            .onEnded { _ in
                var e = model.edit
                if let s = liveStart { e.trimStart = max(s, 0) }
                if let x = liveEnd { e.trimEnd = x >= n ? nil : x }
                liveStart = nil
                liveEnd = nil
                handle = nil
                model.setEdit(e)
            }
    }

    private func curveKey(_ title: String, _ curve: FadeCurve) -> some View {
        let on = model.edit.curve == curve
        return Button {
            var e = model.edit
            e.curve = curve
            model.setEdit(e)
        } label: {
            HStack(spacing: DesignTokens.Spacing.sm) {
                LED(on: on, size: 8)
                Text(title).font(.mono(.xs)).tracking(1)
                Spacer(minLength: 0)
            }
            .padding(.horizontal, DesignTokens.Spacing.md)
            .frame(maxWidth: .infinity, minHeight: 48)
        }
        .buttonStyle(KeyStyle(selected: on))
        .accessibilityAddTraits(on ? .isSelected : [])
    }

    private func normalizeKey(_ db: Double?) -> some View {
        let on = model.edit.normalizeDB == db
        return Button {
            var e = model.edit
            e.normalizeDB = db
            model.setEdit(e)
        } label: {
            VStack(alignment: .leading, spacing: DesignTokens.Spacing.xs) {
                LED(on: on, size: 8)
                Text(db.map(Edit.dbLabel) ?? "OFF").font(.mono(.sm))
            }
            .padding(DesignTokens.Spacing.sm)
            .frame(maxWidth: .infinity, minHeight: 56, alignment: .leading)
        }
        .buttonStyle(KeyStyle(selected: on))
        .accessibilityLabel(db.map { "\(Edit.dbLabel($0)) dBFS" } ?? "Off")
        .accessibilityAddTraits(on ? .isSelected : [])
    }
}

/// A fade length: minus, the value, plus, through `Edit.fadeSteps`.
private struct FadeStepper: View {
    var label: String
    var ms: Int
    var set: (Int) -> Void

    var body: some View {
        let steps = Edit.fadeSteps
        let i = steps.firstIndex(of: ms) ?? 0
        HStack(spacing: DesignTokens.Spacing.sm) {
            Text(label).font(.mono(.xs)).tracking(1.5).foregroundStyle(DesignTokens.Palette.Text.tertiary)
                .frame(width: 40, alignment: .leading)
            Button { set(steps[i - 1]) } label: {
                Image(systemName: "minus").frame(width: 56, height: 48)
            }
            .buttonStyle(KeyStyle())
            .disabled(i == 0)
            .accessibilityLabel("Shorter fade \(label.lowercased())")
            Text(Edit.msLabel(ms))
                .font(.mono(.base))
                .foregroundStyle(ms == 0 ? DesignTokens.Palette.Text.tertiary : DesignTokens.Palette.Text.primary)
                .frame(maxWidth: .infinity)
            Button { set(steps[i + 1]) } label: {
                Image(systemName: "plus").frame(width: 56, height: 48)
            }
            .buttonStyle(KeyStyle())
            .disabled(i == steps.count - 1)
            .accessibilityLabel("Longer fade \(label.lowercased())")
        }
        .accessibilityElement(children: .contain)
        .accessibilityLabel("Fade \(label.lowercased())")
    }
}

/// The input's waveform with the trimmed part dimmed, the fades drawn over it and a handle at each
/// end. Display only.
private struct TrimDisplay: View {
    var buckets: [ClosedRange<Double>]
    var frames: Int
    var start: Int
    var end: Int
    var fadeIn: Int
    var fadeOut: Int
    var curve: FadeCurve

    var body: some View {
        Canvas { context, size in
            let mid = size.height / 2
            guard !buckets.isEmpty, frames > 0 else {
                context.fill(Path(CGRect(x: 0, y: mid - 1, width: size.width, height: 2)), with: .color(Panel.displayDim))
                return
            }
            func x(_ f: Int) -> CGFloat { size.width * CGFloat(f) / CGFloat(frames) }
            let w = size.width / CGFloat(buckets.count)
            var kept = Path(), cut = Path()
            for (i, r) in buckets.enumerated() {
                let f = i * frames / buckets.count
                let bx = CGFloat(i) * w + w / 2
                var p = Path()
                p.move(to: CGPoint(x: bx, y: mid - CGFloat(r.upperBound) * mid))
                p.addLine(to: CGPoint(x: bx, y: mid - CGFloat(r.lowerBound) * mid + 1))
                if f >= start && f < end { kept.addPath(p) } else { cut.addPath(p) }
            }
            context.stroke(cut, with: .color(Panel.displayDim), lineWidth: max(1, w * 0.6))
            context.stroke(kept, with: .color(Panel.displayText), lineWidth: max(1, w * 0.6))

            // The fades as gain curves: bottom is silent, top is full level.
            let len = max(end - start, 0)
            func gain(_ t: Double) -> Double { curve == .equalPower ? t.squareRoot() : t }
            func ramp(from a: Int, frames n: Int, rising: Bool) {
                guard n > 0 else { return }
                var p = Path()
                for k in 0...24 {
                    let t = Double(k) / 24
                    let g = gain(rising ? t : 1 - t)
                    let pt = CGPoint(x: x(a) + (x(a + n) - x(a)) * t, y: size.height - CGFloat(g) * size.height)
                    if k == 0 { p.move(to: pt) } else { p.addLine(to: pt) }
                }
                context.stroke(p, with: .color(Panel.playhead), lineWidth: 1.5)
            }
            ramp(from: start, frames: min(fadeIn, len), rising: true)
            ramp(from: end - min(fadeOut, len), frames: min(fadeOut, len), rising: false)

            // The handles.
            for f in [start, end] {
                let hx = min(max(x(f), 1), size.width - 1)
                context.fill(Path(CGRect(x: hx - 1, y: 0, width: 2, height: size.height)), with: .color(Panel.playhead))
                context.fill(Path(roundedRect: CGRect(x: hx - 5, y: 0, width: 10, height: 14), cornerRadius: 2), with: .color(Panel.playhead))
            }
        }
        .accessibilityHidden(true)
    }
}
