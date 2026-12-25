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
    @Environment(\.dismiss) private var dismiss
    @ObservedObject private var recorder: AudioRecorder

    let ideaId: String?

    @State private var backingEnabled: Bool = false
    @State private var clickEnabled: Bool = false
    @State private var countInEnabled: Bool = true
    @State private var showImporter: Bool = false
    @State private var statusMessage: String? = nil

    public init(ideaId: String? = nil, recorder: AudioRecorder? = nil) {
        self.ideaId = ideaId
        self._recorder = ObservedObject(wrappedValue: recorder ?? AudioRecorder(hub: .shared))
    }

    private var targetIdea: Idea? {
        if let id = ideaId {
            return state.repository.ideas.first(where: { $0.id == id && $0.deletedAt == nil })
        }
        return nil
    }

    private var activeRecorder: AudioRecorder {
        state.recorder
    }

    private var effectiveBpm: Int {
        let b = targetIdea?.bpm ?? 0
        return b > 0 ? b : state.settings.bpm
    }

    public var body: some View {
        VStack(spacing: 20) {
            if let idea = targetIdea {
                HStack(spacing: 8) {
                    Image(systemName: "music.note.list")
                        .foregroundColor(palette.primary)
                    Text("Adding layer to \(idea.title)")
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
            if activeRecorder.countInLeft > 0 {
                VStack(spacing: 6) {
                    Text("\(activeRecorder.countInLeft)")
                        .font(.system(size: 76, weight: .bold, design: .rounded))
                        .foregroundColor(palette.record)
                    Text("Count-in · \(effectiveBpm) BPM")
                        .font(.subheadline.weight(.medium))
                        .foregroundColor(palette.onSurfaceVariant)
                }
            } else {
                VStack(spacing: 6) {
                    Text(formatClockTenths(activeRecorder.elapsedMs))
                        .font(.system(size: 56, weight: .light, design: .monospaced))
                        .foregroundColor(activeRecorder.isRecording ? palette.record : palette.onSurface)

                    if activeRecorder.clipped {
                        Label("Input clipped — step back slightly", systemImage: "exclamationmark.triangle.fill")
                            .font(.caption.weight(.semibold))
                            .foregroundColor(palette.warn)
                    } else if activeRecorder.isPaused {
                        Text("Paused")
                            .font(.subheadline.weight(.semibold))
                            .foregroundColor(palette.warn)
                    } else if activeRecorder.isRecording {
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
                        .fill(activeRecorder.clipped ? palette.record : (activeRecorder.level > 0.75 ? palette.warn : palette.primary))
                        .frame(width: geo.size.width * CGFloat(min(1.0, activeRecorder.level)), height: 8)
                        .animation(.linear(duration: 0.05), value: activeRecorder.level)
                }
            }
            .frame(height: 8)
            .padding(.horizontal, 36)

            if let err = activeRecorder.errorMessage ?? statusMessage {
                Text(err)
                    .font(.caption.weight(.medium))
                    .foregroundColor(palette.error)
                    .multilineTextAlignment(.center)
                    .padding(.horizontal, 24)
            }

            Spacer()

            // Option chips before recording
            if !activeRecorder.isRecording {
                FlowLayout(horizontalSpacing: 8, verticalSpacing: 8) {
                    StudioChip("Count-in", selected: countInEnabled, icon: countInEnabled ? "checkmark" : "timer") {
                        countInEnabled.toggle()
                    }
                    StudioChip("Click (\(effectiveBpm) BPM)", selected: clickEnabled, icon: "metronome") {
                        clickEnabled.toggle()
                    }
                    if targetIdea != nil {
                        StudioChip("Backing", selected: backingEnabled, icon: "headphones") {
                            backingEnabled.toggle()
                        }
                    }
                    StudioChip("Import audio", icon: "square.and.arrow.down") {
                        showImporter = true
                    }
                }
                .padding(.horizontal, 16)
            }

            // Main Transport Controls
            HStack(spacing: 32) {
                if activeRecorder.isRecording {
                    Button {
                        activeRecorder.cancel()
                        statusMessage = "Recording discarded"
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
                    if activeRecorder.isRecording {
                        stopAndSaveRecording()
                    } else {
                        startRecording()
                    }
                } label: {
                    ZStack {
                        SwiftUI.Circle()
                            .stroke(palette.record, lineWidth: 4)
                            .frame(width: 84, height: 84)

                        if activeRecorder.isRecording {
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
                .accessibilityLabel(activeRecorder.isRecording ? "Stop and save recording" : "Start recording")

                if activeRecorder.isRecording {
                    Button {
                        if activeRecorder.isPaused {
                            activeRecorder.resume(bpm: effectiveBpm, clickWhileRecording: clickEnabled)
                        } else {
                            activeRecorder.pause()
                        }
                    } label: {
                        VStack(spacing: 4) {
                            Image(systemName: activeRecorder.isPaused ? "play.fill" : "pause.fill")
                                .font(.title3.weight(.semibold))
                                .frame(width: 50, height: 50)
                                .background(palette.surfaceContainerHigh)
                                .foregroundColor(palette.onSurface)
                                .clipShape(SwiftUI.Circle())
                            Text(activeRecorder.isPaused ? "Resume" : "Pause")
                                .font(.caption2)
                                .foregroundColor(palette.onSurfaceVariant)
                        }
                    }
                    .buttonStyle(.plain)
                } else {
                    Color.clear.frame(width: 50, height: 50)
                }
            }
            .padding(.bottom, 32)
        }
        .background(palette.background.ignoresSafeArea())
        .navigationTitle("Record")
        .navigationBarTitleDisplayMode(.inline)
        .fileImporter(isPresented: $showImporter, allowedContentTypes: [.audio]) { result in
            handleImport(result)
        }
        .onAppear {
            clickEnabled = state.settings.metronome
            countInEnabled = state.settings.countInBeats > 0 && state.settings.metronome
            backingEnabled = targetIdea != nil
        }
        .onDisappear {
            #if os(iOS)
            UIApplication.shared.isIdleTimerDisabled = false
            #endif
        }
    }

    private var liveWaveformView: some View {
        let barCount = 48
        let recent = activeRecorder.recentPeaks
        return HStack(alignment: .center, spacing: 3) {
            ForEach(0..<barCount, id: \.self) { i in
                let offset = recent.count - barCount + i
                let amp: CGFloat = (offset >= 0 && offset < recent.count) ? CGFloat(recent[offset]) : 0.05
                let h = max(6, amp * 82)
                Capsule()
                    .fill(activeRecorder.isRecording ? palette.record : palette.wave)
                    .frame(maxWidth: .infinity)
                    .frame(height: h)
            }
        }
        .frame(height: 86)
        .padding(.horizontal, 12)
        .padding(.vertical, 10)
        .background(palette.surfaceContainerLow)
        .clipShape(RoundedRectangle(cornerRadius: StudioRadius.md, style: .continuous))
    }

    private func startRecording() {
        TakePlayer.shared.stop()
        statusMessage = nil
        #if os(iOS)
        if state.settings.keepScreenOn {
            UIApplication.shared.isIdleTimerDisabled = true
        }
        #endif

        let fileName = "take_\(UUID().uuidString).wav"
        let url = state.repository.audioFileURL(fileName: fileName)
        let ciBeats = countInEnabled ? max(1, state.settings.countInBeats) : 0

        if backingEnabled, let idea = targetIdea {
            let mixTakes = state.repository.takes.filter { $0.ideaId == idea.id && $0.inMix }
            if !mixTakes.isEmpty {
                let backingURL = FileManager.default.temporaryDirectory.appendingPathComponent("rec_backing_\(idea.id).wav")
                let sources = mixTakes.map { t in
                    MixSource(
                        url: state.repository.audioFileURL(fileName: t.fileName),
                        volume: t.volume, pan: t.pan, offsetMs: t.offsetMs,
                        bassDb: t.bass, trebleDb: t.treble, reverbPercent: t.reverb
                    )
                }
                let tone = MixTone(masterPercent: idea.mixMaster, bassDb: idea.mixBass, trebleDb: idea.mixTreble)
                let reverb = idea.reverb
                Task.detached(priority: .userInitiated) {
                    let ok = Mixdown.render(sources: sources, outURL: backingURL, reverbPercent: reverb, tone: tone)
                    await MainActor.run {
                        self.activeRecorder.start(
                            to: url,
                            countInBeats: ciBeats,
                            bpm: self.effectiveBpm,
                            clickWhileRecording: self.clickEnabled,
                            backingURL: ok ? backingURL : nil
                        )
                    }
                }
                return
            }
        }

        activeRecorder.start(
            to: url,
            countInBeats: ciBeats,
            bpm: effectiveBpm,
            clickWhileRecording: clickEnabled,
            backingURL: nil
        )
    }

    private func stopAndSaveRecording() {
        #if os(iOS)
        UIApplication.shared.isIdleTimerDisabled = false
        #endif
        guard let captured = activeRecorder.stop() else {
            statusMessage = "Nothing was recorded."
            return
        }

        let destinationIdea: Idea
        if let existing = targetIdea {
            destinationIdea = existing
        } else {
            destinationIdea = state.createNewIdea()
        }

        let takeCount = state.repository.takes.filter { $0.ideaId == destinationIdea.id }.count + 1
        let sizeBytes = (try? FileManager.default.attributesOfItem(atPath: captured.url.path)[.size] as? NSNumber)?.int64Value ?? 0
        let take = Take(
            ideaId: destinationIdea.id,
            fileName: captured.url.lastPathComponent,
            label: "Take \(takeCount)",
            durationMs: captured.durationMs,
            sizeBytes: sizeBytes,
            sampleRate: captured.sampleRate,
            channels: captured.channels,
            peaks: StudioRepository.encodePeaks(captured.peaks),
            clipped: captured.clipped,
            volume: 1.0,
            inMix: true,
            offsetMs: backingEnabled ? -state.settings.latencyMs : 0
        )
        state.repository.addTake(take)

        if ideaId != nil {
            state.pop()
        } else {
            state.navPath = [.idea(destinationIdea.id)]
        }
    }

    private func handleImport(_ result: Result<URL, Error>) {
        guard case .success(let sourceURL) = result else { return }
        let fileName = "import_\(UUID().uuidString).wav"
        let destURL = state.repository.audioFileURL(fileName: fileName)
        guard let imported = AudioRecorder.importAudioFile(from: sourceURL, to: destURL) else {
            statusMessage = "Couldn't import that audio file."
            return
        }

        let destinationIdea = targetIdea ?? state.createNewIdea()
        let baseName = sourceURL.deletingPathExtension().lastPathComponent
        let sizeBytes = (try? FileManager.default.attributesOfItem(atPath: imported.url.path)[.size] as? NSNumber)?.int64Value ?? 0
        let take = Take(
            ideaId: destinationIdea.id,
            fileName: fileName,
            label: baseName.isEmpty ? "Imported" : baseName,
            durationMs: imported.durationMs,
            sizeBytes: sizeBytes,
            sampleRate: imported.sampleRate,
            channels: imported.channels,
            peaks: StudioRepository.encodePeaks(imported.peaks),
            clipped: imported.clipped,
            inMix: true
        )
        state.repository.addTake(take)

        if ideaId != nil {
            state.pop()
        } else {
            state.navPath = [.idea(destinationIdea.id)]
        }
    }
}
