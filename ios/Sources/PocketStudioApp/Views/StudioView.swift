import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

/// Mixes the layers of a session, and arranges them into a song.
public struct StudioView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.studioPalette) private var palette
    @Environment(\.horizontalSizeClass) private var sizeClass
    @Environment(\.verticalSizeClass) private var heightClass
    @ObservedObject private var player = TakePlayer.shared
    @StateObject private var metronome = Metronome()

    public let initialIdeaId: String?

    @State private var selectedIdeaId: String? = nil
    @State private var isSongBuilder: Bool
    @State private var tapTempo = TapTempo()
    @State private var rendering: Task<Void, Never>? = nil
    @State private var isSaving = false
    /// What the loaded mix was made of, so that it goes on after a pause instead of being made again.
    @State private var renderedMix = ""
    @State private var message: String? = nil

    private static let speeds: [Float] = [0.5, 0.75, 1, 1.25, 1.5, 2]
    private static let speedNames = ["½×", "¾×", "1×", "1¼×", "1½×", "2×"]

    public init(initialIdeaId: String? = nil, isSongBuilder: Bool? = nil) {
        self.initialIdeaId = initialIdeaId
        let initialMode = isSongBuilder ?? (ProcessInfo.processInfo.environment["STUDIO_MODE"] == "builder")
        self._isSongBuilder = State(initialValue: initialMode)
    }

    private var idea: Idea? {
        if let id = selectedIdeaId ?? initialIdeaId, let found = state.repository.idea(id: id), found.deletedAt == nil { return found }
        return state.activeIdea
    }

    private var activeIdeas: [Idea] {
        state.repository.ideas.filter { $0.deletedAt == nil }.sorted { $0.updatedAt > $1.updatedAt }
    }

    public var body: some View {
        // Held sideways, a phone has no height to spare.
        let isFlat = heightClass == .compact
        VStack(spacing: 0) {
            if let idea {
                if !(isSongBuilder && isFlat) { sessionPicker(idea) }
                if isSongBuilder {
                    SongBuilderView(idea: idea).id(idea.id)
                } else {
                    toolBar(idea)
                    mixer(idea)
                }
            } else {
                VStack(spacing: 12) {
                    Image(systemName: "slider.horizontal.3")
                        .font(.system(size: 48))
                        .foregroundColor(palette.onSurfaceVariant)
                        .accessibilityHidden(true)
                    Text("Nothing to mix yet")
                        .font(.headline)
                        .foregroundColor(palette.onSurface)
                    Text("Record something in a session first, then open Studio to mix and edit it.")
                        .font(.subheadline)
                        .foregroundColor(palette.onSurfaceVariant)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 32)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
        .background(palette.background.ignoresSafeArea())
        .navigationTitle(isSongBuilder ? (isFlat ? "Song builder · \(idea?.title ?? "")" : "Song builder") : "Studio")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .navigationBarTrailing) {
                if idea != nil {
                    Button {
                        quiet()
                        withAnimation(.easeInOut(duration: 0.2)) { isSongBuilder.toggle() }
                    } label: {
                        HStack(spacing: 4) {
                            Image(systemName: isSongBuilder ? "slider.horizontal.3" : "rectangle.split.3x1")
                                .accessibilityHidden(true)
                            Text(isSongBuilder ? "Mixer" : "Song builder")
                        }
                        .font(.subheadline.weight(.semibold))
                    }
                }
            }
        }
        .alert("Mix", isPresented: Binding(get: { message != nil }, set: { if !$0 { message = nil } }), presenting: message) { _ in
            Button("OK", role: .cancel) {}
        } message: { Text($0) }
        .onAppear {
            if selectedIdeaId == nil { selectedIdeaId = initialIdeaId ?? state.activeIdeaId }
        }
        .onDisappear(perform: quiet)
    }

    /// A mix that is still being made must not start to play on another screen, least of all while recording there.
    private func quiet() {
        rendering?.cancel()
        rendering = nil
        metronome.stop()
        player.reset()
    }

    // MARK: - Top

    private func sessionPicker(_ idea: Idea) -> some View {
        Menu {
            Picker("Session", selection: Binding(get: { idea.id }, set: { id in
                quiet()
                selectedIdeaId = id
                state.activeIdeaId = id
            })) {
                ForEach(activeIdeas) { item in
                    let count = state.repository.takes.filter { $0.ideaId == item.id }.count
                    Text("\(item.title)  ·  \(count) take\(count == 1 ? "" : "s")").tag(item.id)
                }
            }
        } label: {
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Working on")
                        .font(.caption2)
                        .foregroundColor(palette.onSurfaceVariant)
                    Text(idea.title)
                        .font(.subheadline.weight(.bold))
                        .foregroundColor(palette.onSurface)
                        .lineLimit(1)
                }
                Spacer()
                Image(systemName: "chevron.down")
                    .font(.caption.weight(.semibold))
                    .foregroundColor(palette.onSurfaceVariant)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 8)
            .background(palette.surfaceContainerLow)
            .clipShape(RoundedRectangle(cornerRadius: StudioRadius.md, style: .continuous))
            .padding(.horizontal, 16)
            .padding(.top, 8)
        }
        .buttonStyle(.plain)
        .accessibilityLabel("Working on \(idea.title). Choose another session")
    }

    private func toolBar(_ idea: Idea) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                Button {
                    state.push(.record(ideaId: idea.id))
                } label: {
                    Label("Record", systemImage: "mic.fill")
                        .font(.subheadline.weight(.bold))
                        .padding(.horizontal, 12)
                        .padding(.vertical, 7)
                        .background(palette.record)
                        .foregroundColor(palette.onRecord)
                        .clipShape(Capsule())
                }
                .buttonStyle(.plain)

                StudioChip("Piano", icon: "pianokeys") { state.push(.piano(idea.id)) }
                StudioChip("Pads", icon: "square.grid.4x3.fill") { state.push(.pads(idea.id)) }
                StudioChip("Loops", icon: "repeat") { state.push(.loops(idea.id)) }
                StudioChip("MIDI Out", icon: "antenna.radiowaves.left.and.right") { state.push(.midiController) }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 10)
        }
    }

    // MARK: - Mixer

    private func mixer(_ idea: Idea) -> some View {
        ScrollView {
            if sizeClass == .regular {
                HStack(alignment: .top, spacing: 18) {
                    VStack(spacing: 14) {
                        masterCard(idea)
                        metronomeCard(idea, isOpen: true)
                    }
                    .frame(maxWidth: 400)
                    layersCard(idea).frame(maxWidth: .infinity)
                }
                .padding(16)
            } else {
                VStack(spacing: 14) {
                    masterCard(idea)
                    layersCard(idea)
                    metronomeCard(idea, isOpen: false)
                }
                .padding(.horizontal, 16)
                .padding(.bottom, 24)
            }
        }
    }

    private func change(_ idea: Idea, _ edit: (inout Idea) -> Void) { state.repository.updateIdea(id: idea.id, edit) }

    private func masterCard(_ idea: Idea) -> some View {
        let isMissing = state.mixSources(of: idea.id).isEmpty
        let isPlaying = player.currentId == "mix" && player.isPlaying

        return VStack(alignment: .leading, spacing: 12) {
            HStack {
                Text("Mix")
                    .font(.headline)
                    .foregroundColor(palette.onSurface)
                Spacer()
                Button {
                    isPlaying ? player.pause() : playMix(idea)
                } label: {
                    HStack(spacing: 5) {
                        if rendering != nil || isSaving {
                            ProgressView().controlSize(.mini)
                        } else {
                            Image(systemName: isPlaying ? "pause.fill" : "play.fill")
                        }
                        Text(isPlaying ? "Pause mix" : "Play mix")
                    }
                    .font(.subheadline.weight(.bold))
                    .padding(.horizontal, 12)
                    .padding(.vertical, 8)
                    .background(palette.primary)
                    .foregroundColor(palette.onPrimary)
                    .clipShape(Capsule())
                }

                Button {
                    saveMix(idea)
                } label: {
                    Text("Save as take")
                        .font(.subheadline.weight(.semibold))
                        .padding(.horizontal, 12)
                        .padding(.vertical, 8)
                        .background(palette.secondaryContainer)
                        .foregroundColor(palette.onSecondaryContainer)
                        .clipShape(Capsule())
                }
            }
            .buttonStyle(.plain)
            .disabled(isMissing || rendering != nil || isSaving)
            .opacity(isMissing ? 0.5 : 1)

            slider("Volume", "\(idea.mixMaster)%", Double(idea.mixMaster), 0...150, step: 5) { new in change(idea) { $0.mixMaster = Int(new) } }
            HStack(spacing: 14) {
                slider("Bass", Self.decibels(idea.mixBass), Double(idea.mixBass), -12...12, step: 1) { new in change(idea) { $0.mixBass = Int(new) } }
                slider("Treble", Self.decibels(idea.mixTreble), Double(idea.mixTreble), -12...12, step: 1) { new in change(idea) { $0.mixTreble = Int(new) } }
            }
            slider("Room reverb", "\(idea.reverb)%", Double(idea.reverb), 0...100, step: 5) { new in change(idea) { $0.reverb = Int(new) } }

            VStack(alignment: .leading, spacing: 6) {
                Text("Practice speed").font(.caption.weight(.medium)).foregroundColor(palette.onSurface)
                Picker("Practice speed", selection: $player.rate) {
                    ForEach(Self.speeds.indices, id: \.self) { Text(Self.speedNames[$0]).tag(Self.speeds[$0]) }
                }
                .pickerStyle(.segmented)
            }
        }
        .padding(14)
        .background(palette.surfaceContainerLow)
        .clipShape(RoundedRectangle(cornerRadius: StudioRadius.md, style: .continuous))
    }

    private static func decibels(_ value: Int) -> String { (value > 0 ? "+" : "") + "\(value) dB" }

    private func slider(
        _ name: String, _ shown: String, _ value: Double, _ range: ClosedRange<Double>, step: Double, spoken: String? = nil, _ onChange: @escaping (Double) -> Void
    ) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack {
                Text(name).foregroundColor(palette.onSurface)
                Spacer(minLength: 4)
                Text(shown).monospacedDigit().foregroundColor(palette.onSurfaceVariant)
            }
            .font(.caption.weight(.medium))
            .lineLimit(1)
            .accessibilityHidden(true)
            Slider(value: Binding(get: { value }, set: { new in if new != value { onChange(new) } }), in: range, step: step)
                .tint(palette.primary)
                .accessibilityLabel(spoken ?? name)
                .accessibilityValue(shown)
        }
    }

    // MARK: - Layers

    private func layersCard(_ idea: Idea) -> some View {
        let takes = state.repository.takes.filter { $0.ideaId == idea.id }
        return VStack(alignment: .leading, spacing: 12) {
            HStack {
                Text("Layers (\(takes.count))")
                    .font(.headline)
                    .foregroundColor(palette.onSurface)
                Spacer()
                Button {
                    state.push(.record(ideaId: idea.id))
                } label: {
                    Label("Add layer", systemImage: "plus").font(.subheadline.weight(.semibold))
                }
                .buttonStyle(.bordered)
            }

            if let problem = player.problem {
                Label(problem, systemImage: "exclamationmark.triangle.fill").font(.subheadline).foregroundColor(palette.error)
            }

            if takes.isEmpty {
                VStack(spacing: 10) {
                    Text("No layers in this session yet.")
                        .font(.subheadline)
                    Text("Record audio, tap out beats on Pads, play Piano, or add a loop.")
                        .font(.caption)
                        .multilineTextAlignment(.center)
                }
                .foregroundColor(palette.onSurfaceVariant)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 20)
            } else {
                ForEach(takes) { layer($0) }
            }
        }
        .padding(14)
        .background(palette.surfaceContainerLow)
        .clipShape(RoundedRectangle(cornerRadius: StudioRadius.md, style: .continuous))
    }

    private func layer(_ take: Take) -> some View {
        let isPlaying = player.currentId == take.id && player.isPlaying
        let name = take.label.isEmpty ? "Take" : take.label
        let pan = Int((take.pan * 100).rounded())
        return VStack(spacing: 8) {
            HStack(spacing: 10) {
                Button {
                    player.toggle(id: take.id, url: state.repository.audioFileURL(fileName: take.fileName))
                } label: {
                    Image(systemName: isPlaying ? "pause.circle.fill" : "play.circle.fill")
                        .font(.system(size: 30))
                        .foregroundColor(palette.primary)
                        .frame(width: 40, height: 40)
                }
                .buttonStyle(.plain)
                .accessibilityLabel(isPlaying ? "Pause \(name)" : "Play \(name)")

                VStack(alignment: .leading, spacing: 2) {
                    Text(name)
                        .font(.subheadline.weight(.semibold))
                        .foregroundColor(palette.onSurface)
                        .lineLimit(2)
                    Text(formatClock(take.durationMs) + (take.noteSound.isEmpty ? "" : " · \(KeySound.byName(take.noteSound).label)"))
                        .font(.caption)
                        .foregroundColor(palette.onSurfaceVariant)
                }

                Spacer(minLength: 0)

                if !MidiCodec.decode(take.notesJson).isEmpty {
                    Button {
                        state.push(.midiEditor(takeId: take.id))
                    } label: {
                        Image(systemName: "pencil")
                            .font(.caption.weight(.bold))
                            .padding(8)
                            .background(palette.primaryContainer)
                            .foregroundColor(palette.onPrimaryContainer)
                            .clipShape(SwiftUI.Circle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("Edit the notes of \(name)")
                }

                Toggle("\(name) in the mix", isOn: Binding(
                    get: { take.inMix },
                    set: { new in state.repository.updateTake(id: take.id) { $0.inMix = new } }
                ))
                .labelsHidden()
                .tint(palette.primary)
            }

            HStack(spacing: 14) {
                slider("Volume", "\(Int((take.volume * 100).rounded()))%", Double(take.volume), 0...1.5, step: 0.05, spoken: "Volume of \(name)") { new in
                    state.repository.updateTake(id: take.id) { $0.volume = Float(new) }
                }
                slider("Pan", pan == 0 ? "center" : pan < 0 ? "\(-pan) left" : "\(pan) right", Double(take.pan), -1...1, step: 0.1, spoken: "Pan of \(name)") { new in
                    // The middle has to be exactly the middle, whatever the steps add up to.
                    state.repository.updateTake(id: take.id) { $0.pan = abs(new) < 0.04 ? 0 : Float(new) }
                }
            }
        }
        .padding(12)
        .background(palette.surfaceContainerHigh)
        .clipShape(RoundedRectangle(cornerRadius: StudioRadius.sm, style: .continuous))
    }

    // MARK: - Metronome

    private func metronomeCard(_ idea: Idea, isOpen: Bool) -> some View {
        let bpm = idea.bpm > 0 ? idea.bpm : state.settings.bpm
        let limits = RecordClock.minBpm...RecordClock.maxBpm
        func setBpm(_ new: Int) { change(idea) { $0.bpm = max(limits.lowerBound, min(limits.upperBound, new)) } }

        return CollapsibleCard(title: "Metronome", summary: metronome.isOn ? "\(bpm) BPM, on" : "\(bpm) BPM", icon: "metronome", initiallyExpanded: isOpen) {
            HStack(spacing: 10) {
                roundButton("minus", "Slower") { setBpm(bpm - 1) }
                VStack(spacing: 0) {
                    Text("\(bpm)")
                        .font(.title2.weight(.bold).monospacedDigit())
                        .foregroundColor(palette.onSurface)
                    Text("BPM").font(.caption2).foregroundColor(palette.onSurfaceVariant)
                }
                .frame(minWidth: 52)
                .accessibilityElement(children: .combine)
                roundButton("plus", "Faster") { setBpm(bpm + 1) }

                Spacer(minLength: 0)

                Button {
                    if let tapped = tapTempo.tap() { setBpm(tapped) }
                    if !metronome.isOn { SoundPreview.shared.playClick(accent: true) }
                } label: {
                    Label("Tap", systemImage: "hand.tap.fill")
                        .font(.subheadline.weight(.bold))
                        .padding(.horizontal, 14)
                        .padding(.vertical, 9)
                        .background(palette.secondaryContainer)
                        .foregroundColor(palette.onSecondaryContainer)
                        .clipShape(Capsule())
                }
                .accessibilityLabel("Tap the tempo")

                Button {
                    metronome.isOn ? metronome.stop() : metronome.start(bpm: bpm)
                } label: {
                    Image(systemName: metronome.isOn ? "stop.fill" : "play.fill")
                        .font(.subheadline.weight(.bold))
                        .frame(width: 42, height: 42)
                        .background(metronome.isOn ? palette.record : palette.primary)
                        .foregroundColor(metronome.isOn ? palette.onRecord : palette.onPrimary)
                        .clipShape(SwiftUI.Circle())
                }
                .accessibilityLabel(metronome.isOn ? "Stop the metronome" : "Start the metronome")
            }
            .buttonStyle(.plain)

            Slider(value: Binding(get: { Double(bpm) }, set: { new in if Int(new) != bpm { setBpm(Int(new)) } }), in: Double(limits.lowerBound)...Double(limits.upperBound), step: 1)
                .tint(palette.primary)
                .accessibilityLabel("Tempo")
                .accessibilityValue("\(bpm) beats per minute")
        }
        .onChange(of: bpm) { metronome.follow(bpm: $0) }
    }

    private func roundButton(_ image: String, _ name: String, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: image)
                .frame(width: 38, height: 38)
                .background(palette.surfaceContainerHigh)
                .foregroundColor(palette.onSurface)
                .clipShape(SwiftUI.Circle())
        }
        .accessibilityLabel(name)
    }

    // MARK: - Making the mix

    private func playMix(_ idea: Idea) {
        let sources = state.mixSources(of: idea.id)
        let recipe = "\(sources) \(idea.mixMaster) \(idea.mixBass) \(idea.mixTreble) \(idea.reverb)"
        if player.currentId == "mix", renderedMix == recipe { return player.play() }
        metronome.stop()
        player.stop()
        rendering = Task {
            let mix = await state.render(sources, of: idea, as: "studio_mix")
            guard !Task.isCancelled else { return }
            rendering = nil
            guard let mix, player.load(id: "mix", url: mix) else {
                message = "Nothing in this mix can be played."
                return
            }
            renderedMix = recipe
            player.play()
        }
    }

    private func saveMix(_ idea: Idea) {
        let sources = state.mixSources(of: idea.id)
        isSaving = true
        // Goes on when this screen is left, so that the take is there later.
        Task {
            let mix = await state.render(sources, of: idea, as: "studio_take")
            var isSaved = false
            if let mix { isSaved = await state.keep(mix, in: idea.id, label: "Mixdown") }
            isSaving = false
            message = isSaved ? "The mix is saved as the take Mixdown of this session." : "The mix could not be saved."
        }
    }
}
