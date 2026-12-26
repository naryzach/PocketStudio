import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

/// Beats, bass lines and pads that are made from the tempo and the chords of a session.
public struct LoopsView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.studioPalette) private var palette
    @Environment(\.scenePhase) private var scenePhase
    let ideaId: String

    @State private var kind: Loops.Kind = .pad
    @State private var bpm: Int = 100
    @State private var sliderBpm: Double = 100
    @State private var bars: Int = 4
    @State private var chords: [String] = ["C", "G", "Am", "F"]
    @State private var chordSource: String = "Pop in C"
    @State private var previewingId: String? = nil
    @State private var busyMessage: String? = nil
    @State private var bannerMessage: String? = nil
    @State private var showTypeChords: Bool = false
    @State private var initialized: Bool = false

    public init(ideaId: String) {
        self.ideaId = ideaId
    }

    private var idea: Idea? {
        state.repository.idea(id: ideaId)
    }

    private var musicKey: MusicKey {
        if let raw = idea?.musicalKey, let parsed = MusicKey.parse(raw) {
            return parsed
        }
        return MusicKey(tonic: 0, minor: false)
    }

    private var chordOptions: [ChordOption] {
        guard let idea = idea else { return [] }
        return ChordSources.options(idea: idea, key: musicKey)
    }

    private var longestMixMs: Int64 {
        let mixTakes = state.repository.takes.filter { $0.ideaId == ideaId && $0.inMix }
        return mixTakes.map { $0.durationMs + Int64($0.offsetMs) }.max() ?? 0
    }

    private var wholeMixBars: Int {
        guard longestMixMs > 0 else { return 0 }
        return Int(ceil(Double(longestMixMs) * Double(bpm) / (Double(Loops.beats) * 60000.0)))
    }

    private var availableLengths: [Int] {
        var set = Set([2, 4, 8, 16, bars, max(1, min(Loops.maxBars, chords.count))])
        if wholeMixBars >= 2 && wholeMixBars <= Loops.maxBars {
            set.insert(wholeMixBars)
        }
        return set.sorted()
    }

    public var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                tempoAndLengthCard

                // Kind Tabs (Pads / Drums / Bass)
                Picker("Kind", selection: $kind) {
                    ForEach(Loops.Kind.allCases) { k in
                        Text(k.label).tag(k)
                    }
                }
                .pickerStyle(.segmented)
                .onChange(of: kind) { _ in
                    stopPreview()
                }

                if kind != .drums {
                    chordsCard
                }

                if let busy = busyMessage {
                    VStack(alignment: .leading, spacing: 6) {
                        Text(busy)
                            .font(.caption.weight(.medium))
                            .foregroundColor(palette.onSurface)
                        ProgressView()
                            .progressViewStyle(.linear)
                    }
                }

                VStack(spacing: 8) {
                    ForEach(Loops.of(kind)) { style in
                        styleRow(style)
                    }
                }

                Text("Made from the session's tempo and chords, one chord a bar, and added as a layer in the mix. The pencil on the layer opens its notes, to change them.")
                    .font(.caption)
                    .foregroundColor(palette.onSurfaceVariant)
                    .padding(.top, 4)
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
        }
        .background(palette.background.ignoresSafeArea())
        .navigationTitle(idea.map { $0.title.isEmpty ? "Loops" : "Loops · \($0.title)" } ?? "Loops")
        .navigationBarTitleDisplayMode(.inline)
        .overlay(alignment: .bottom) {
            if let msg = bannerMessage {
                Text(msg)
                    .font(.subheadline.weight(.medium))
                    .foregroundColor(palette.onPrimary)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 10)
                    .background(palette.primary)
                    .clipShape(Capsule())
                    .shadow(radius: 4)
                    .padding(.bottom, 16)
                    .transition(.move(edge: .bottom).combined(with: .opacity))
                    .allowsHitTesting(false)
            }
        }
        .sheet(isPresented: $showTypeChords) {
            TypeChordsSheet(
                initial: chords.joined(separator: " "),
                label: "One chord a bar"
            ) { typed in
                let parsed = ChordSources.parseTyped(typed)
                if !parsed.isEmpty {
                    chords = parsed
                    chordSource = "Typed in"
                    bars = Loops.defaultBars(chordCount: parsed.count)
                    refreshPreviewIfRunning()
                }
            }
        }
        .onAppear {
            if !initialized {
                initialized = true
                let sessionBpm = idea?.bpm ?? 0
                let initialBpm = sessionBpm > 0 ? max(Loops.minBpm, min(Loops.maxBpm, sessionBpm)) : max(Loops.minBpm, min(Loops.maxBpm, state.settings.bpm))
                bpm = initialBpm
                sliderBpm = Double(initialBpm)
                if let first = chordOptions.first {
                    chords = first.chords
                    chordSource = first.label
                    bars = Loops.defaultBars(chordCount: first.chords.count)
                }
            }
        }
        .onDisappear {
            stopPreview()
        }
        .onChange(of: scenePhase) { if $0 == .background { stopPreview() } }
    }

    private var tempoAndLengthCard: some View {
        let sessionBpm = idea?.bpm ?? 0
        return VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("Tempo")
                    .font(.subheadline.weight(.semibold))
                    .foregroundColor(palette.onSurface)
                Spacer()
                Text("\(Int(sliderBpm.rounded())) BPM")
                    .font(.subheadline.weight(.bold).monospacedDigit())
                    .foregroundColor(palette.primary)
            }

            Slider(
                value: $sliderBpm,
                in: Double(Loops.minBpm)...Double(Loops.maxBpm),
                step: 1
            ) { editing in
                if !editing {
                    bpm = Int(sliderBpm.rounded())
                    refreshPreviewIfRunning()
                }
            }
            .tint(palette.primary)
            .accessibilityLabel("Tempo")

            if sessionBpm <= 0 {
                Text("This session has no tempo yet: the first loop you add sets it.")
                    .font(.caption)
                    .foregroundColor(palette.onSurfaceVariant)
            } else if sessionBpm != bpm {
                HStack(spacing: 8) {
                    Text("The session is at \(sessionBpm) BPM; a loop at another tempo will not line up with it.")
                        .font(.caption)
                        .foregroundColor(palette.error)
                    Spacer()
                    Button("Match") {
                        bpm = max(Loops.minBpm, min(Loops.maxBpm, sessionBpm))
                        sliderBpm = Double(bpm)
                        refreshPreviewIfRunning()
                    }
                    .font(.caption.weight(.bold))
                    .foregroundColor(palette.primary)
                }
            } else {
                Text("Same as the session.")
                    .font(.caption)
                    .foregroundColor(palette.onSurfaceVariant)
            }

            Text("Length")
                .font(.subheadline.weight(.semibold))
                .foregroundColor(palette.onSurface)
                .padding(.top, 4)

            FlowLayout(horizontalSpacing: 8, verticalSpacing: 8) {
                ForEach(availableLengths, id: \.self) { n in
                    let isWhole = wholeMixBars >= 2 && n == wholeMixBars
                    StudioChip(
                        isWhole ? "\(n) bars · whole mix" : "\(n) bars",
                        selected: n == bars
                    ) {
                        bars = n
                        refreshPreviewIfRunning()
                    }
                }
            }
        }
        .padding(14)
        .background(palette.surfaceContainerLow)
        .clipShape(RoundedRectangle(cornerRadius: StudioRadius.md, style: .continuous))
    }

    private var chordsCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Chords")
                        .font(.subheadline.weight(.semibold))
                        .foregroundColor(palette.onSurface)
                    if !chordSource.isEmpty {
                        Text(chordSource)
                            .font(.caption)
                            .foregroundColor(palette.onSurfaceVariant)
                    }
                }
                Spacer()
                Menu {
                    ForEach(chordOptions) { option in
                        Button {
                            chords = option.chords
                            chordSource = option.label
                            bars = Loops.defaultBars(chordCount: option.chords.count)
                            refreshPreviewIfRunning()
                        } label: {
                            Text("\(option.label) — \(option.chords.joined(separator: " "))")
                        }
                    }
                    Divider()
                    Button("Type your own…") {
                        showTypeChords = true
                    }
                } label: {
                    Text("Change")
                        .font(.subheadline.weight(.semibold))
                        .foregroundColor(palette.primary)
                }
            }

            FlowLayout(horizontalSpacing: 6, verticalSpacing: 6) {
                ForEach(Array(chords.enumerated()), id: \.offset) { _, chord in
                    Text(chord)
                        .font(.subheadline.weight(.semibold))
                        .padding(.horizontal, 12)
                        .padding(.vertical, 6)
                        .background(palette.secondaryContainer)
                        .foregroundColor(palette.onSecondaryContainer)
                        .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                }
            }
        }
        .padding(14)
        .background(palette.surfaceContainerLow)
        .clipShape(RoundedRectangle(cornerRadius: StudioRadius.md, style: .continuous))
    }

    private func styleRow(_ style: Loops.Style) -> some View {
        let isPlaying = previewingId == style.id
        return HStack(spacing: 10) {
            Button {
                togglePreview(style)
            } label: {
                Image(systemName: isPlaying ? "stop.fill" : "play.fill")
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundColor(isPlaying ? palette.onPrimaryContainer : palette.primary)
                    .frame(width: 38, height: 38)
                    .background(isPlaying ? palette.primary.opacity(0.18) : palette.surfaceContainerLow)
                    .clipShape(SwiftUI.Circle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(isPlaying ? "Stop" : "Hear \(style.label)")

            VStack(alignment: .leading, spacing: 2) {
                Text(style.label)
                    .font(.subheadline.weight(.semibold))
                    .foregroundColor(isPlaying ? palette.onPrimaryContainer : palette.onSurface)
                Text(style.blurb)
                    .font(.caption)
                    .foregroundColor(isPlaying ? palette.onPrimaryContainer.opacity(0.8) : palette.onSurfaceVariant)
            }

            Spacer(minLength: 8)

            Button {
                addLoop(style)
            } label: {
                Label("Add", systemImage: "plus")
                    .font(.subheadline.weight(.bold))
                    .padding(.horizontal, 12)
                    .padding(.vertical, 8)
                    .background(palette.secondaryContainer)
                    .foregroundColor(palette.onSecondaryContainer)
                    .clipShape(Capsule())
            }
            .buttonStyle(.plain)
            .disabled(busyMessage != nil)
            .accessibilityLabel("Add \(style.label)")
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 10)
        .background(isPlaying ? palette.primaryContainer : palette.surfaceVariant)
        .clipShape(RoundedRectangle(cornerRadius: StudioRadius.md, style: .continuous))
    }

    private func togglePreview(_ style: Loops.Style) {
        if previewingId == style.id {
            stopPreview()
            return
        }
        startPreview(style)
    }

    private func startPreview(_ style: Loops.Style) {
        stopPreview()
        previewingId = style.id
        let previewBars = min(bars, style.kind == .drums ? 2 : max(2, min(bars, chords.count)))
        let currentChords = chords
        let currentBpm = bpm
        Task.detached(priority: .userInitiated) {
            let made = Loops.make(style: style, chordNames: currentChords, bpm: currentBpm, bars: previewBars)
            let pcm = Loops.render(made)
            let vol = Loops.mixVolume(pcm: pcm, kind: style.kind)
            let scaled = Loops.scaled(pcm, volume: min(1.0, vol))
            await MainActor.run {
                if self.previewingId == style.id {
                    SoundPreview.shared.startLoop(pcm: scaled, sampleRate: Synth.rate, id: style.id)
                }
            }
        }
    }

    private func refreshPreviewIfRunning() {
        if let id = previewingId, let style = Loops.style(id) {
            startPreview(style)
        }
    }

    private func stopPreview() {
        previewingId = nil
        SoundPreview.shared.stopLoop()
    }

    private func addLoop(_ style: Loops.Style) {
        stopPreview()
        guard let currentIdea = idea else { return }
        busyMessage = "Making \(style.label)…"
        let currentChords = chords
        let currentBpm = bpm
        let currentBars = bars
        let audioDir = state.repository.audioDirectory

        Task.detached(priority: .userInitiated) {
            let made = Loops.make(style: style, chordNames: currentChords, bpm: currentBpm, bars: currentBars)
            let pcm = Loops.render(made)
            let vol = Loops.mixVolume(pcm: pcm, kind: style.kind)
            let fileName = "loop_\(UUID().uuidString).wav"
            let url = audioDir.appendingPathComponent(fileName)

            var savedOk = false
            if let writer = try? WavWriter(url: url, sampleRate: Synth.rate, channels: 1) {
                do {
                    try writer.write(samples: pcm)
                    try writer.close()
                    savedOk = true
                } catch {
                    try? FileManager.default.removeItem(at: url)
                }
            }

            let didSave = savedOk
            let peaks = didSave ? Wav.peaks(url: url, buckets: 128) : []
            let sizeBytes = (try? FileManager.default.attributesOfItem(atPath: url.path)[.size] as? NSNumber)?.int64Value ?? 0

            await MainActor.run {
                self.busyMessage = nil
                guard didSave else {
                    self.showBanner("The loop could not be saved. Is the phone full?")
                    return
                }
                let take = Take(
                    ideaId: currentIdea.id,
                    fileName: fileName,
                    label: Loops.takeName(style),
                    durationMs: Int64(made.lengthMs),
                    sizeBytes: sizeBytes,
                    sampleRate: Synth.rate,
                    channels: 1,
                    peaks: StudioRepository.encodePeaks(peaks),
                    volume: vol,
                    inMix: true,
                    notesJson: MidiCodec.encode(made.notes),
                    noteSound: made.sound.rawValue
                )
                self.state.repository.addTake(take)
                self.state.repository.updateIdea(id: currentIdea.id) { if $0.bpm <= 0 { $0.bpm = currentBpm } }
                self.showBanner("Added \(take.label) to the mix")
            }
        }
    }

    private func showBanner(_ text: String) {
        withAnimation { bannerMessage = text }
        Task {
            try? await Task.sleep(nanoseconds: 2_200_000_000)
            await MainActor.run {
                if bannerMessage == text {
                    withAnimation { bannerMessage = nil }
                }
            }
        }
    }
}

/// Shared custom chords input sheet used by `LoopsView` and `PadsView`.
public struct TypeChordsSheet: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(\.studioPalette) private var palette
    @State private var text: String
    let label: String
    let onUse: (String) -> Void

    public init(initial: String, label: String = "One chord a bar", onUse: @escaping (String) -> Void) {
        self._text = State(initialValue: initial)
        self.label = label
        self.onUse = onUse
    }

    private var tokens: [String] {
        let separators = CharacterSet.whitespacesAndNewlines.union(CharacterSet(charactersIn: ",|"))
        return text.components(separatedBy: separators).filter { !$0.isEmpty }
    }

    private var unknownTokens: [String] {
        tokens.filter { ChordVoicing.parts($0) == nil }
    }

    public var body: some View {
        NavigationStack {
            VStack(alignment: .leading, spacing: 14) {
                Text(label)
                    .font(.subheadline.weight(.semibold))
                    .foregroundColor(palette.onSurface)

                TextField("Am F C G", text: $text)
                    .textFieldStyle(.roundedBorder)
                    .accessibilityLabel(label)
                    .autocorrectionDisabled()
                    .textInputAutocapitalization(.never)

                if !unknownTokens.isEmpty {
                    Text("Not a chord: \(unknownTokens.joined(separator: " "))")
                        .font(.caption)
                        .foregroundColor(palette.error)
                } else {
                    Text("Spaces or commas between them, for example Am F C G7.")
                        .font(.caption)
                        .foregroundColor(palette.onSurfaceVariant)
                }

                Spacer()
            }
            .padding(20)
            .background(palette.background.ignoresSafeArea())
            .navigationTitle("Your chords")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button("Cancel") { dismiss() }
                }
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button("Use") {
                        onUse(text)
                        dismiss()
                    }
                    .bold()
                    .disabled(tokens.isEmpty || !unknownTokens.isEmpty)
                }
            }
        }
    }
}
