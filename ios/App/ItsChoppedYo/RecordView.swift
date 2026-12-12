import AVFoundation
import ChoppedCore
import IAMJARLDesignTokens
import Observation
import SwiftUI
import UIKit

/// Pro: record from the input the phone uses (the built-in microphone, or another input the system
/// picks) into a WAV file, then open it on the file screen like any other file. Microphone access is
/// asked for the first time Record is tapped. At most `Edit.maxRecordingSeconds`. The recording stays
/// on this phone. The same rules as the recorder in Record.kt on Android.
@Observable
@MainActor
final class Recorder: NSObject, AVAudioRecorderDelegate {
    enum State { case idle, recording, denied }

    private(set) var state = State.idle
    private(set) var elapsed: TimeInterval = 0
    /// The loudest recent level, 0 to 1, for the meter. Display only.
    private(set) var level: Double = 0
    /// The input the system records from, by the name it gives it.
    private(set) var inputName: String?
    var error: String?

    private var recorder: AVAudioRecorder?
    private var timer: Timer?
    private var onDone: ((URL) -> Void)?

    func refreshInput() {
        inputName = AVAudioSession.sharedInstance().currentRoute.inputs.first?.portName
    }

    /// Asks for the microphone if needed, then records until `stop` or the time limit.
    func start(onDone: @escaping (URL) -> Void) async {
        error = nil
        let granted = await AVAudioApplication.requestRecordPermission()
        guard granted else { state = .denied; return }
        let session = AVAudioSession.sharedInstance()
        do {
            try session.setCategory(.playAndRecord, mode: .default, options: [.defaultToSpeaker, .allowBluetoothA2DP])
            try session.setActive(true)
        } catch {
            self.error = "Could not start the microphone."
            return
        }
        refreshInput()
        let now = Calendar.current.dateComponents([.year, .month, .day, .hour, .minute], from: Date())
        let name = Edit.recordingName(year: now.year ?? 0, month: now.month ?? 0, day: now.day ?? 0,
                                      hour: now.hour ?? 0, minute: now.minute ?? 0)
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("rec", isDirectory: true)
        try? FileManager.default.removeItem(at: dir)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let url = dir.appendingPathComponent("\(name).wav")
        let settings: [String: Any] = [
            AVFormatIDKey: kAudioFormatLinearPCM,
            AVSampleRateKey: session.sampleRate,
            AVNumberOfChannelsKey: max(1, min(2, session.inputNumberOfChannels)),
            AVLinearPCMBitDepthKey: 24,
            AVLinearPCMIsFloatKey: false,
            AVLinearPCMIsBigEndianKey: false,
        ]
        do {
            let r = try AVAudioRecorder(url: url, settings: settings)
            r.delegate = self
            r.isMeteringEnabled = true
            guard r.record(forDuration: TimeInterval(Edit.maxRecordingSeconds)) else { throw CocoaError(.fileWriteUnknown) }
            recorder = r
            self.onDone = onDone
            state = .recording
            elapsed = 0
            timer = Timer.scheduledTimer(withTimeInterval: 0.05, repeats: true) { [weak self] _ in
                Task { @MainActor in self?.tick() }
            }
        } catch {
            self.error = "Could not start recording."
        }
    }

    func stop() { recorder?.stop() }

    private func tick() {
        guard let r = recorder, r.isRecording else { return }
        r.updateMeters()
        elapsed = r.currentTime
        // dBFS to 0..1 over the bottom 60 dB. Display only, never audio.
        let db = Double(r.peakPower(forChannel: 0))
        level = max(0, min(1, (db + 60) / 60))
    }

    nonisolated func audioRecorderDidFinishRecording(_ r: AVAudioRecorder, successfully ok: Bool) {
        let url = r.url
        Task { @MainActor in self.finish(url, ok) }
    }

    private func finish(_ url: URL, _ ok: Bool) {
        timer?.invalidate()
        timer = nil
        recorder = nil
        state = .idle
        level = 0
        try? AVAudioSession.sharedInstance().setCategory(.playback)
        if ok { onDone?(url) } else { error = "The recording could not be saved." }
        onDone = nil
    }
}

/// The record screen. Reached from the REC key on the start screen (only in debug builds until
/// purchases exist). The same screen and words as RecordScreen on Android.
struct RecordView: View {
    @Environment(AppModel.self) private var model
    @State private var recorder = Recorder()

    var body: some View {
        PanelScreen {
            PanelHeader(label: "RECORD", title: "Record") {
                recorder.stop()
                model.path.removeLast()
            }

            DisplayPanel {
                HStack {
                    Text(recorder.state == .recording ? "● REC" : "READY")
                    Spacer()
                    if let name = recorder.inputName {
                        Text("IN \(name.uppercased())").foregroundStyle(Panel.displayText3).lineLimit(1)
                    }
                }
                .font(.mono(.xs))
                Spacer(minLength: DesignTokens.Spacing.md)
                Text("\(clock(recorder.elapsed)) / \(clock(TimeInterval(Edit.maxRecordingSeconds)))")
                    .font(.mono(.xl))
                GeometryReader { geo in
                    ZStack(alignment: .leading) {
                        Rectangle().fill(Panel.displayDim)
                        Rectangle().fill(Panel.displayText).frame(width: geo.size.width * recorder.level)
                    }
                }
                .frame(height: 8)
                .clipShape(Capsule())
                .accessibilityHidden(true)
                Text("LEVEL").font(.mono(.xs)).foregroundStyle(Panel.displayText2)
            }
            .accessibilityElement(children: .combine)

            if recorder.state == .denied {
                Text("Microphone access is off for this app. Turn it on in Settings to record.")
                    .font(.token(.sm)).foregroundStyle(DesignTokens.Palette.State.error)
                Button {
                    if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
                } label: {
                    Text("Open Settings").font(.token(.base).weight(.semibold)).frame(maxWidth: .infinity, minHeight: 52)
                }
                .buttonStyle(KeyStyle())
            }
            if let error = recorder.error {
                Text(error).font(.token(.sm)).foregroundStyle(DesignTokens.Palette.State.error)
            }

            Text("Records sound from the microphone so you can turn it into a sample. The recording stays on this device. When you stop, it opens like any other file.")
                .font(.token(.sm)).foregroundStyle(DesignTokens.Palette.Text.tertiary)
        } bottom: {
            Button {
                if recorder.state == .recording {
                    recorder.stop()
                } else {
                    Task { await recorder.start { url in model.load(url) } }
                }
            } label: {
                HStack(spacing: DesignTokens.Spacing.sm) {
                    Image(systemName: recorder.state == .recording ? "stop.fill" : "record.circle")
                    Text(recorder.state == .recording ? "Stop" : "Record")
                }
                .font(.token(.lg).weight(.bold))
                .frame(maxWidth: .infinity, minHeight: 64)
            }
            .buttonStyle(PadStyle())
        }
        .onAppear { recorder.refreshInput() }
        .onDisappear { recorder.stop() }
    }

    private func clock(_ t: TimeInterval) -> String {
        let s = Int(t)
        return "\(s / 60):\(s % 60 < 10 ? "0" : "")\(s % 60)"
    }
}
