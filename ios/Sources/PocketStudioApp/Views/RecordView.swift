import SwiftUI
import UniformTypeIdentifiers
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

/// Real WAV microphone recorder powered by `AudioRecorder` + `AudioMicHub`,
/// with live amplitude waveform peaks, sticky clipping indicator, pause/resume,
/// count-in click, backing-track overdub playback, and external audio file import.
public struct RecordView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.studioPalette) private var palette
    @ObservedObject private var recorder: AudioRecorder

    let ideaId: String?

    @State private var backingEnabled: Bool = false
    @State private var showImporter: Bool = false
    @State private var asksToDiscard: Bool = false
    @State private var isPreparing: Bool = false
    @State private var isDenied: Bool = false
    @State private var statusMessage: String? = nil

    public init(ideaId: String? = nil, recorder: AudioRecorder) {
        self.ideaId = ideaId
        self.recorder = recorder
    }

    private var targetIdea: Idea? { state.recordingTarget(ideaId) }

    private var hasBacking: Bool {
        guard let idea = targetIdea else { return false }
        return state.repository.takes.contains { $0.ideaId == idea.id && $0.inMix }
    }

    private var effectiveBpm: Int {
        let b = targetIdea?.bpm ?? 0
        return b > 0 ? b : state.settings.bpm
    }

    private var isBusy: Bool { isPreparing || state.job != nil }

    public var body: some View {
        // It scrolls when the phone is held sideways, or the text is large.
        GeometryReader { space in
            ScrollView {
                // On a small phone everything moves closer together, so that the record button is on the screen.
                content(spacing: space.size.height < 640 ? 10 : 20).frame(minHeight: space.size.height)
            }
        }
        .background(palette.background.ignoresSafeArea())
        .navigationTitle("Record")
        .navigationBarTitleDisplayMode(.inline)
        .fileImporter(isPresented: $showImporter, allowedContentTypes: [.audio]) { result in
            handleImport(result)
        }
        .confirmationDialog("Discard this recording?", isPresented: $asksToDiscard, titleVisibility: .visible) {
            Button("Discard", role: .destructive) {
                recorder.cancel()
                statusMessage = "Recording discarded."
            }
            Button("Keep recording", role: .cancel) {}
        } message: {
            Text("It can't be brought back.")
        }
        .onAppear { backingEnabled = hasBacking }
    }

    private func content(spacing: CGFloat) -> some View {
        VStack(spacing: spacing) {
            if let idea = targetIdea {
                HStack(spacing: 8) {
                    Image(systemName: "music.note.list")
                        .foregroundColor(palette.primary)
                    Text("Goes to \(idea.title)")
                        .font(.subheadline.weight(.semibold))
                        .foregroundColor(palette.onSurface)
                    Spacer()
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 10)
                .background(palette.surfaceContainerLow)
                .clipShape(RoundedRectangle(cornerRadius: StudioRadius.md, style: .continuous))
                .padding(.horizontal, 16)
                .padding(.top, 8)
            }

            Spacer()

            // Count-in or Elapsed Timer Display
            if recorder.countInLeft > 0 {
                VStack(spacing: 6) {
                    Text("\(recorder.countInLeft)")
                        .font(.system(size: 76, weight: .bold, design: .rounded))
                        .foregroundColor(palette.record)
                    Text("Count-in · \(effectiveBpm) BPM")
                        .font(.subheadline.weight(.medium))
                        .foregroundColor(palette.onSurfaceVariant)
                }
            } else {
                VStack(spacing: 6) {
                    Text(formatClockTenths(recorder.elapsedMs))
                        .font(.system(size: 56, weight: .light, design: .monospaced))
                        .foregroundColor(recorder.isRecording ? palette.record : palette.onSurface)

                    if recorder.clipped {
                        Label("Input clipped — step back slightly", systemImage: "exclamationmark.triangle.fill")
                            .font(.caption.weight(.semibold))
                            .foregroundColor(palette.warn)
                    } else if recorder.isPaused {
                        Text("Paused")
                            .font(.subheadline.weight(.semibold))
                            .foregroundColor(palette.warn)
                    } else if recorder.isRecording {
                        Text("Recording lossless 16-bit WAV")
                            .font(.caption)
                            .foregroundColor(palette.onSurfaceVariant)
                    } else {
                        Text("Ready to record")
                            .font(.caption)
                            .foregroundColor(palette.onSurfaceVariant)
                    }
                }
            }

            // Live Waveform Meter (from real AudioRecorder.recentPeaks)
            liveWaveformView
                .padding(.horizontal, 20)

            // Live Level Bar
            GeometryReader { geo in
                ZStack(alignment: .leading) {
                    Capsule()
                        .fill(palette.surfaceVariant)
                        .frame(height: 8)
                    Capsule()
                        .fill(recorder.clipped ? palette.record : (recorder.level > 0.75 ? palette.warn : palette.primary))
                        .frame(width: geo.size.width * CGFloat(min(1.0, recorder.level)), height: 8)
                        .animation(.linear(duration: 0.05), value: recorder.level)
                }
            }
            .frame(height: 8)
            .padding(.horizontal, 36)

            if isBusy {
                JobRow(state.job ?? "Mixing the backing…")
            }
            if let err = recorder.errorMessage ?? statusMessage {
                Text(err)
                    .font(.footnote.weight(.medium))
                    .foregroundColor(palette.error)
                    .multilineTextAlignment(.center)
                    .padding(.horizontal, 24)
            }
            if isDenied {
                Button("Open Settings") {
                    if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
                }
                .buttonStyle(.bordered)
            }

            Spacer()

            // Option chips before recording
            if !recorder.isRecording {
                FlowLayout(horizontalSpacing: 8, verticalSpacing: 8) {
                    let countsIn = state.settings.metronome, clicks = state.settings.clickWhileRecording
                    StudioChip("Count-in", selected: countsIn, icon: countsIn ? "checkmark" : "timer") {
                        state.settingsStore.update { $0.metronome.toggle() }
                    }
                    StudioChip("Click (\(effectiveBpm) BPM)", selected: clicks, icon: "metronome") {
                        state.settingsStore.update { $0.clickWhileRecording.toggle() }
                    }
                    if hasBacking {
                        StudioChip("Backing", selected: backingEnabled, icon: "headphones") {
                            backingEnabled.toggle()
                        }
                    }
                    StudioChip("Import audio", icon: "square.and.arrow.down") {
                        showImporter = true
                    }
                }
                .padding(.horizontal, 16)
                .disabled(isBusy)

                if state.settings.clickWhileRecording || (hasBacking && backingEnabled) {
                    Text("Use headphones, or the microphone records the \(hasBacking && backingEnabled ? "backing" : "click") too.")
                        .font(.caption)
                        .foregroundColor(palette.onSurfaceVariant)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 24)
                }
            }

            // Main Transport Controls
            HStack(spacing: 32) {
                if recorder.isRecording {
                    Button {
                        if recorder.elapsedMs == 0 { recorder.cancel() } else { asksToDiscard = true }
                    } label: {
                        VStack(spacing: 4) {
                            Image(systemName: "xmark")
                                .font(.title3.weight(.semibold))
                                .frame(width: 50, height: 50)
                                .background(palette.surfaceContainerHigh)
                                .foregroundColor(palette.onSurface)
                                .clipShape(SwiftUI.Circle())
                            Text("Discard")
                                .font(.caption2)
                                .foregroundColor(palette.onSurfaceVariant)
                        }
                    }
                    .buttonStyle(.plain)
                } else {
                    Color.clear.frame(width: 50, height: 50)
                }

                // Big Record / Stop button
                Button {
                    if recorder.isRecording {
                        stopAndSaveRecording()
                    } else {
                        startRecording()
                    }
                } label: {
                    ZStack {
                        SwiftUI.Circle()
                            .stroke(palette.record, lineWidth: 4)
                            .frame(width: 84, height: 84)

                        if recorder.isRecording {
                            RoundedRectangle(cornerRadius: 8, style: .continuous)
                                .fill(palette.record)
                                .frame(width: 32, height: 32)
                        } else {
                            SwiftUI.Circle()
                                .fill(palette.record)
                                .frame(width: 68, height: 68)
                        }
                    }
                }
                .buttonStyle(.plain)
                .accessibilityLabel(recorder.isRecording ? "Stop and save recording" : "Start recording")
                .disabled(isBusy)

                if recorder.isRecording {
                    Button {
                        if recorder.isPaused {
                            recorder.resume()
                        } else {
                            recorder.pause()
                        }
                    } label: {
                        VStack(spacing: 4) {
                            Image(systemName: recorder.isPaused ? "play.fill" : "pause.fill")
                                .font(.title3.weight(.semibold))
                                .frame(width: 50, height: 50)
                                .background(palette.surfaceContainerHigh)
                                .foregroundColor(palette.onSurface)
                                .clipShape(SwiftUI.Circle())
                            Text(recorder.isPaused ? "Resume" : "Pause")
                                .font(.caption2)
                                .foregroundColor(palette.onSurfaceVariant)
                        }
                    }
                    .buttonStyle(.plain)
                    .disabled(recorder.countInLeft > 0)
                } else {
                    Color.clear.frame(width: 50, height: 50)
                }
            }
            .padding(.bottom, 32)
        }
        .frame(maxWidth: .infinity)
    }

    private var liveWaveformView: some View {
        let barCount = 48
        let recent = recorder.recentPeaks
        return HStack(alignment: .center, spacing: 3) {
            ForEach(0..<barCount, id: \.self) { i in
                let offset = recent.count - barCount + i
                let amp: CGFloat = (offset >= 0 && offset < recent.count) ? CGFloat(recent[offset]) : 0.05
                let h = max(6, amp * 82)
                Capsule()
                    .fill(recorder.isRecording ? palette.record : palette.wave)
                    .frame(maxWidth: .infinity)
                    .frame(height: h)
            }
        }
        .frame(height: 86)
        .padding(.horizontal, 12)
        .padding(.vertical, 10)
        .background(palette.surfaceContainerLow)
        .clipShape(RoundedRectangle(cornerRadius: StudioRadius.md, style: .continuous))
        .accessibilityHidden(true)
    }

    private func startRecording() {
        TakePlayer.shared.stop()
        SoundPreview.shared.stopAll()
        statusMessage = nil
        isDenied = false
        AudioMicHub.shared.askPermission { granted in
            guard granted else {
                statusMessage = AudioMicHub.deniedMessage
                isDenied = true
                return
            }
            prepareBacking { begin(backing: $0) }
        }
    }

    private func begin(backing: URL?) {
        let settings = state.settings
        state.startRecording(
            ideaId: targetIdea?.id,
            countInBeats: settings.metronome ? (settings.countInBeats > 0 ? settings.countInBeats : 4) : 0,
            bpm: effectiveBpm,
            click: settings.clickWhileRecording,
            backing: backing
        )
    }

    /// Mixes what is there already, to play along with.
    private func prepareBacking(_ done: @escaping @MainActor (URL?) -> Void) {
        guard backingEnabled, hasBacking, let idea = targetIdea else { return done(nil) }
        isPreparing = true
        Task {
            let file = await state.render(state.mixSources(of: idea.id), of: idea, as: "rec_backing")
            isPreparing = false
            if file == nil { statusMessage = "The backing could not be mixed, so you record without it." }
            done(file)
        }
    }

    private func stopAndSaveRecording() {
        guard let saved = state.finishRecording() else {
            statusMessage = "Nothing was recorded."
            return
        }
        show(saved)
    }

    /// Goes to the session, or back to it when this screen was opened from there.
    private func show(_ idea: String) {
        if ideaId == idea { state.pop() } else { state.navPath = [.idea(idea)] }
    }

    private func handleImport(_ result: Result<URL, Error>) {
        guard case .success(let source) = result else { return }
        statusMessage = nil
        let target = state.repository.audioFileURL(fileName: "import_\(UUID().uuidString).wav")
        let name = source.deletingPathExtension().lastPathComponent
        let goesTo = targetIdea?.id
        Task {
            do {
                let imported = try await state.run("Importing \(name)…") { _ in
                    guard let audio = AudioRecorder.importAudioFile(from: source, to: target) else {
                        throw BackupError.failed("That file can't be imported. It has no sound the phone can read, or the phone is full.")
                    }
                    return audio
                }
                let idea = goesTo ?? state.createNewIdea().id
                state.addTake(imported, to: idea, label: name.isEmpty ? "Imported" : name)
                show(idea)
            } catch {
                statusMessage = error.localizedDescription
            }
        }
    }
}
