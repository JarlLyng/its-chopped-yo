import ChoppedCore
import IAMJARLDesignTokens
import SwiftUI

/// Pro: the user's own preset. Any of `Presets.customRates`, 16 or 24 bit, mono (L+R), left only,
/// right only or stereo, WAV or AIFF. Named by its format like the built-in ones, saved on this phone
/// and selected. Reached from "Make your own preset" in the preset list (only in debug builds until
/// purchases exist). The same screen and words as CustomPresetScreen on Android.
struct CustomPresetView: View {
    @Environment(AppModel.self) private var model
    @State private var rate = 48000
    @State private var bits = 16
    @State private var channels = Preset.Channels.mono
    @State private var format = OutputFormat.wav

    private var preset: Preset { Presets.custom(sampleRate: rate, bits: bits, channels: channels, format: format) }
    private var exists: Bool { model.allPresets.contains { $0.id == preset.id } }

    var body: some View {
        PanelScreen {
            PanelHeader(label: "FORMAT", title: "Your own preset") { model.path.removeLast() }

            DisplayPanel {
                HStack {
                    Text(exists ? "ALREADY SAVED" : "NEW PRESET")
                    Spacer()
                }
                .font(.mono(.xs))
                Text(preset.name).font(.mono(.lg)).lineLimit(2).minimumScaleFactor(0.7)
                Text("OUT \(Describe.shortRate(rate)) · \(bits)B · \(Describe.shortChannels(channels)) · \(format == .aiff ? "AIFF" : "WAV")")
                    .foregroundStyle(Panel.displayText2)
                Text(Describe.channelsLine(channels)).foregroundStyle(Panel.displayText3)
            }
            .font(.mono(.sm))

            SilkLabel("SAMPLE RATE")
            rateStepper

            SilkLabel("BITS")
            HStack(spacing: DesignTokens.Spacing.sm) {
                choice("16", spoken: "16-bit", bits == 16) { bits = 16 }
                choice("24", spoken: "24-bit", bits == 24) { bits = 24 }
            }

            SilkLabel("CHANNELS")
            HStack(spacing: DesignTokens.Spacing.sm) {
                choice("MONO", spoken: "Mono, left and right added", channels == .mono) { channels = .mono }
                choice("LEFT", spoken: "Left only", channels == .left) { channels = .left }
                choice("RIGHT", spoken: "Right only", channels == .right) { channels = .right }
                choice("ST", spoken: "Stereo", channels == .stereo) { channels = .stereo }
            }
            Text("Mono adds left and right together. Left or right keeps one channel. Stereo keeps the file's channels as they are.")
                .font(.token(.sm)).foregroundStyle(DesignTokens.Palette.Text.tertiary)

            SilkLabel("FILE")
            HStack(spacing: DesignTokens.Spacing.sm) {
                choice("WAV", format == .wav) { format = .wav }
                choice("AIFF", format == .aiff) { format = .aiff }
            }
        } bottom: {
            Button {
                model.addUserPreset(preset)
                model.path.removeLast()
            } label: {
                Text(exists ? "Use this preset" : "Save preset").font(.token(.lg).weight(.bold))
                    .frame(maxWidth: .infinity, minHeight: 64)
            }
            .buttonStyle(PadStyle())
        }
    }

    /// Minus, the rate, plus, through `Presets.customRates`.
    private var rateStepper: some View {
        let rates = Presets.customRates
        let i = rates.firstIndex(of: rate) ?? 0
        return HStack(spacing: DesignTokens.Spacing.sm) {
            Button { rate = rates[i - 1] } label: { Image(systemName: "minus").frame(width: 56, height: 56) }
                .buttonStyle(KeyStyle())
                .disabled(i == 0)
                .accessibilityLabel("Lower sample rate")
            Text(Describe.rate(rate)).font(.mono(.lg)).frame(maxWidth: .infinity)
            Button { rate = rates[i + 1] } label: { Image(systemName: "plus").frame(width: 56, height: 56) }
                .buttonStyle(KeyStyle())
                .disabled(i == rates.count - 1)
                .accessibilityLabel("Higher sample rate")
        }
        .adjustable("Sample rate", value: Describe.rate(rate),
                    up: i < rates.count - 1 ? { rate = rates[i + 1] } : nil,
                    down: i > 0 ? { rate = rates[i - 1] } : nil)
    }

    private func choice(_ title: String, spoken: String? = nil, _ on: Bool, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: DesignTokens.Spacing.sm) {
                LED(on: on, size: 8)
                Text(title).font(.mono(.sm)).tracking(1).lineLimit(1).minimumScaleFactor(0.6)
                Spacer(minLength: 0)
            }
            .padding(.horizontal, DesignTokens.Spacing.md)
            .frame(maxWidth: .infinity, minHeight: 52)
        }
        .buttonStyle(KeyStyle(selected: on))
        .accessibilityLabel(spoken ?? title)
        .accessibilityAddTraits(on ? .isSelected : [])
    }
}
