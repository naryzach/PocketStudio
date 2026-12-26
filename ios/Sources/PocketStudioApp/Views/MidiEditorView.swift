import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

/// The notes of a take that was played on the keys, the pads or as a loop, to be changed one by one.
public struct MidiEditorView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.studioPalette) private var palette
    @Environment(\.dismiss) private var dismiss
    @StateObject private var player = NotationPlayer()

    let takeId: String

    /// Everything that is saved, and that can be undone.
    private struct Draft: Equatable {
        var notes: [MidiNote] = []
        var sound = KeySound.grand
        var speed = 1.0
        var transpose = 0
    }

    @State private var draft = Draft()
    @State private var saved = Draft()
    @State private var undone: [Draft] = []
    @State private var selected: Int?
    @State private var pointsPerSec: CGFloat = 100
    @State private var isSaving = false
    @State private var isAsking = false
    @State private var message: String?
    @State private var isLoaded = false

    private static let rowHeight: CGFloat = 26
    private static let labelWidth: CGFloat = 62
    /// How wide a piece of the grid is that is drawn at once. A long take in one piece would be too much for the phone.
    private static let tile: CGFloat = 480
    private static let speeds: [(value: Double, label: String)] = [(0.5, "½×"), (0.75, "¾×"), (1, "1×"), (1.25, "1¼×"), (1.5, "1½×"), (2, "2×")]

    public init(takeId: String) { self.takeId = takeId }

    private var take: Take? { state.repository.take(id: takeId) }
    private var bpm: Int {
        let own = take.flatMap { state.repository.idea(id: $0.ideaId) }?.bpm ?? 0
        return own > 0 ? own : state.settings.bpm
    }
    private var beatMs: Double { SongLogic.beatMs(bpm) }
    private var isChanged: Bool { draft != saved }
    private var isDrums: Bool { draft.sound == .drums }
    private var shift: Int { isDrums ? 0 : draft.transpose }

    private var rows: [Int] {
        let used = draft.notes.map(\.midi)
        if isDrums { return Set(DrumKit.all.map(\.midi) + used).sorted(by: >) }
        let low = max(0, min(48, (used.min() ?? 60) - 4))
        let high = min(127, max(76, (used.max() ?? 72) + 4))
        return Array((low...high).reversed())
    }

    public var body: some View {
        VStack(spacing: 0) {
            controls
            if isSaving { ProgressView().progressViewStyle(.linear) }
            roll
            if let selected, draft.notes.indices.contains(selected) {
                inspector(selected)
            } else {
                Text(draft.notes.isEmpty ? "Tap the grid to add a note." : "Tap a note to change it, or an empty place to add one.")
                    .font(.subheadline)
                    .foregroundColor(palette.onSurfaceVariant)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 10)
                    .background(palette.surfaceContainerLow)
            }
        }
        .background(palette.background.ignoresSafeArea())
        .navigationTitle(take?.label ?? "Notes")
        .navigationBarTitleDisplayMode(.inline)
        .navigationBarBackButtonHidden(isChanged || isSaving)
        .toolbar {
            if isChanged || isSaving {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button("Back") { isAsking = true }.disabled(isSaving)
                }
            }
            ToolbarItemGroup(placement: .navigationBarTrailing) {
                Button { undo() } label: { Image(systemName: "arrow.uturn.backward") }
                    .disabled(undone.isEmpty)
                    .accessibilityLabel("Undo")
                Button {
                    if player.isPlaying { player.stop() } else { play() }
                } label: {
                    Image(systemName: player.isPlaying ? "stop.fill" : "play.fill")
                }
                .disabled(draft.notes.isEmpty)
                .accessibilityLabel(player.isPlaying ? "Stop" : "Play")
                Menu("Save") {
                    Button("Replace this take") { save(asNew: false) }
                    Button("Save as a new take") { save(asNew: true) }
                }
                .disabled(!isChanged || isSaving || draft.notes.isEmpty)
            }
        }
        .confirmationDialog("Keep your changes?", isPresented: $isAsking, titleVisibility: .visible) {
            if !draft.notes.isEmpty {
                Button("Replace this take") { save(asNew: false, thenLeave: true) }
                Button("Save as a new take") { save(asNew: true, thenLeave: true) }
            }
            Button("Discard them", role: .destructive) { dismiss() }
            Button("Stay here", role: .cancel) {}
        }
        .overlay(alignment: .bottom) {
            if let message {
                Text(message)
                    .font(.subheadline.weight(.medium))
                    .foregroundColor(palette.onPrimary)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 10)
                    .background(palette.primary)
                    .clipShape(Capsule())
                    .padding(.bottom, 60)
                    .allowsHitTesting(false)
            }
        }
        .onAppear(perform: load)
        .onDisappear { player.stop() }
        // What is playing was made from the notes before.
        .onChange(of: draft) { _ in player.stop() }
    }

    private func load() {
        guard !isLoaded, let take else { return }
        isLoaded = true
        draft = Draft(notes: MidiCodec.decode(take.notesJson).sorted(by: Self.isBefore), sound: KeySound.byName(take.noteSound))
        saved = draft
    }

    private static func isBefore(_ a: MidiNote, _ b: MidiNote) -> Bool { a.start == b.start ? a.midi < b.midi : a.start < b.start }

    // MARK: - Controls
    private var controls: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                Menu {
                    ForEach(KeySound.allCases) { sound in
                        Button {
                            change { $0.sound = sound }
                        } label: {
                            if sound == draft.sound { Label(sound.label, systemImage: "checkmark") } else { Text(sound.label) }
                        }
                    }
                } label: {
                    chip(draft.sound.label, icon: "pianokeys")
                }
                .accessibilityLabel("Sound, \(draft.sound.label)")

                Menu {
                    ForEach(Self.speeds.indices, id: \.self) { i in
                        Button(Self.speeds[i].label) { change { $0.speed = Self.speeds[i].value } }
                    }
                } label: {
                    chip("Speed \(Self.speeds.first { abs($0.value - draft.speed) < 0.01 }?.label ?? "")", icon: "gauge")
                }

                if !isDrums { transposeControl }

                Menu {
                    Button("To eighths") { snap(perBeat: 2) }
                    Button("To sixteenths") { snap(perBeat: 4) }
                } label: {
                    chip("Snap", icon: "square.grid.3x3")
                }
                .accessibilityLabel("Snap to the beat")

                roundButton("minus.magnifyingglass", "Zoom out") { pointsPerSec = max(40, pointsPerSec * 0.75) }
                roundButton("plus.magnifyingglass", "Zoom in") { pointsPerSec = min(320, pointsPerSec / 0.75) }
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 8)
        }
        .background(palette.surfaceContainerLow)
        .disabled(isSaving)
    }

    private var transposeControl: some View {
        let used = draft.notes.map(\.midi)
        let low = 21 - (used.min() ?? 60), high = 108 - (used.max() ?? 60)
        return HStack(spacing: 2) {
            roundButton("minus", "Lower by a half step") { if draft.transpose > low { change { $0.transpose -= 1 } } }
            Text(draft.transpose == 0 ? "Pitch as is" : String(format: "Pitch %+d", draft.transpose))
                .font(.subheadline.monospacedDigit())
                .foregroundColor(palette.onSurface)
                .fixedSize()
            roundButton("plus", "Higher by a half step") { if draft.transpose < high { change { $0.transpose += 1 } } }
        }
    }

    private func chip(_ text: String, icon: String) -> some View {
        HStack(spacing: 5) {
            Image(systemName: icon).font(.caption).accessibilityHidden(true)
            Text(text).font(.subheadline.weight(.medium)).lineLimit(1)
            Image(systemName: "chevron.down").font(.caption2).accessibilityHidden(true)
        }
        .padding(.horizontal, 11)
        .frame(minHeight: 36)
        .background(palette.surfaceContainerHigh)
        .foregroundColor(palette.onSurface)
        .clipShape(RoundedRectangle(cornerRadius: StudioRadius.sm, style: .continuous))
    }

    private func roundButton(_ icon: String, _ name: String, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: icon)
                .font(.subheadline.weight(.semibold))
                .foregroundColor(palette.primary)
                .frame(width: 38, height: 36)
                .background(palette.surfaceContainerHigh)
                .clipShape(RoundedRectangle(cornerRadius: StudioRadius.sm, style: .continuous))
        }
        .buttonStyle(.plain)
        .accessibilityLabel(name)
    }

    // MARK: - The notes
    private var roll: some View {
        let rows = rows
        let lengthSec = Double(max(4000, MidiTools.lengthMs(draft.notes) + 2000)) / 1000
        let tiles = max(1, Int((CGFloat(lengthSec) * pointsPerSec / Self.tile).rounded(.up)))
        let height = CGFloat(rows.count) * Self.rowHeight
        return ScrollViewReader { pages in
            ScrollView {
                HStack(alignment: .top, spacing: 0) {
                    VStack(spacing: 0) {
                        ForEach(rows, id: \.self) { midi in
                            rowLabel(midi).id(midi)
                        }
                    }
                    ScrollView(.horizontal, showsIndicators: false) {
                        ZStack(alignment: .topLeading) {
                            LazyHStack(spacing: 0) {
                                ForEach(0..<tiles, id: \.self) { index in
                                    piece(index, rows: rows)
                                        .frame(width: Self.tile, height: height)
                                }
                            }
                            .contentShape(Rectangle())
                            .onTapGesture(coordinateSpace: .local) { tap($0, rows: rows) }
                            if let place = player.place {
                                Rectangle()
                                    .fill(palette.tertiary)
                                    .frame(width: 2, height: height)
                                    .offset(x: CGFloat(Double(place.step) / 25 * draft.speed) * pointsPerSec)
                                    .allowsHitTesting(false)
                            }
                        }
                        .frame(height: height)
                    }
                    .accessibilityElement(children: .ignore)
                    .accessibilityLabel("Notes")
                    .accessibilityValue("\(draft.notes.count)")
                }
            }
            .onAppear {
                // Where the notes are, not at the top end of the piano.
                let used = draft.notes.map(\.midi).sorted()
                pages.scrollTo(used.isEmpty ? 60 : used[used.count / 2], anchor: .center)
            }
            .onChange(of: isLoaded) { _ in
                let used = draft.notes.map(\.midi).sorted()
                if !used.isEmpty { pages.scrollTo(used[used.count / 2], anchor: .center) }
            }
        }
    }

    private func rowLabel(_ midi: Int) -> some View {
        let isBlack = !isDrums && PianoLayout.isBlack(midi)
        return Text(name(of: midi))
            .font(.system(size: isDrums ? 11 : 12, weight: midi % 12 == 0 && !isDrums ? .bold : .regular))
            .foregroundColor(isBlack ? palette.onSurfaceVariant : palette.onSurface)
            .lineLimit(1)
            .minimumScaleFactor(0.7)
            .padding(.leading, 8)
            .frame(width: Self.labelWidth, height: Self.rowHeight, alignment: .leading)
            .background(isBlack ? palette.surfaceContainerHigh : palette.surfaceContainerLow)
            .overlay(alignment: .bottom) { Rectangle().fill(palette.outlineVariant.opacity(0.4)).frame(height: 0.5) }
    }

    private func name(of midi: Int) -> String {
        isDrums ? DrumKit.padFor(midi: midi)?.label ?? "Drum \(midi)" : Tunings.label(midi)
    }

    /// Where a note is on the grid, `row` counted from the top.
    private func frame(of note: MidiNote, row: Int) -> CGRect {
        CGRect(
            x: CGFloat(Double(note.start) / 1000) * pointsPerSec, y: CGFloat(row) * Self.rowHeight + 2,
            width: max(12, CGFloat(Double(note.dur) / 1000) * pointsPerSec), height: Self.rowHeight - 4
        )
    }

    private func piece(_ index: Int, rows: [Int]) -> some View {
        let left = CGFloat(index) * Self.tile
        let beatWidth = CGFloat(beatMs / 1000) * pointsPerSec
        let rowOf = Dictionary(uniqueKeysWithValues: rows.enumerated().map { ($1, $0) })
        return Canvas { context, size in
            for (row, midi) in rows.enumerated() {
                let y = CGFloat(row) * Self.rowHeight
                if !isDrums, PianoLayout.isBlack(midi) {
                    context.fill(Path(CGRect(x: 0, y: y, width: size.width, height: Self.rowHeight)), with: .color(palette.surfaceVariant.opacity(0.45)))
                }
                context.fill(Path(CGRect(x: 0, y: y + Self.rowHeight - 0.5, width: size.width, height: 0.5)), with: .color(palette.outlineVariant.opacity(0.5)))
            }
            var beat = Int((left / beatWidth).rounded(.up))
            while CGFloat(beat) * beatWidth < left + size.width {
                let isBar = beat % 4 == 0
                context.fill(
                    Path(CGRect(x: CGFloat(beat) * beatWidth - left, y: 0, width: isBar ? 1 : 0.5, height: size.height)),
                    with: .color(isBar ? palette.outline.opacity(0.6) : palette.outlineVariant.opacity(0.6))
                )
                beat += 1
            }
            for (i, note) in draft.notes.enumerated() {
                guard let row = rowOf[note.midi] else { continue }
                let box = frame(of: note, row: row).offsetBy(dx: -left, dy: 0)
                guard box.maxX > 0, box.minX < size.width else { continue }
                let shape = Path(roundedRect: box, cornerRadius: 4)
                context.fill(shape, with: .color(i == selected ? palette.tertiary : palette.primary))
                if i == selected { context.stroke(shape, with: .color(palette.onSurface), lineWidth: 1.5) }
            }
        }
    }

    private func tap(_ point: CGPoint, rows: [Int]) {
        guard !isSaving else { return }
        let row = Int(point.y / Self.rowHeight)
        guard rows.indices.contains(row) else { return }
        let midi = rows[row]
        // The last one is drawn on top.
        if let hit = draft.notes.lastIndex(where: { $0.midi == midi && frame(of: $0, row: row).insetBy(dx: -4, dy: -2).contains(point) }) {
            selected = selected == hit ? nil : hit
            SoundPreview.shared.playMidi(midi + shift, sound: draft.sound)
            return
        }
        let grid = beatMs / 4
        let start = Int(((Double(point.x / pointsPerSec) * 1000 / grid).rounded(.down) * grid).rounded())
        add(MidiNote(start: max(0, start), dur: max(120, Int((beatMs / 2).rounded())), midi: midi))
        SoundPreview.shared.playMidi(midi + shift, sound: draft.sound)
    }

    private func add(_ note: MidiNote) {
        change {
            $0.notes.append(note)
            $0.notes.sort(by: Self.isBefore)
        }
        selected = draft.notes.lastIndex(of: note)
    }

    // MARK: - One note
    private func inspector(_ index: Int) -> some View {
        let note = draft.notes[index]
        let step = max(30, Int((beatMs / 4).rounded()))
        return VStack(spacing: 8) {
            HStack(spacing: 6) {
                Text(name(of: note.midi)).font(.headline)
                Text("bar \(Int(Double(note.start) / beatMs) / 4 + 1), beat \(Int(Double(note.start) / beatMs) % 4 + 1)")
                    .font(.subheadline)
                    .foregroundColor(palette.onSurfaceVariant)
                    .lineLimit(1)
                Spacer()
                roundButton("plus.square.on.square", "Repeat the note") {
                    add(MidiNote(start: note.start + note.dur, dur: note.dur, midi: note.midi, vel: note.vel))
                }
                Button {
                    selected = nil
                    change { $0.notes.remove(at: index) }
                } label: {
                    Image(systemName: "trash")
                        .font(.subheadline.weight(.semibold))
                        .foregroundColor(palette.error)
                        .frame(width: 38, height: 36)
                        .background(palette.surfaceContainerHigh)
                        .clipShape(RoundedRectangle(cornerRadius: StudioRadius.sm, style: .continuous))
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Delete the note")
            }
            HStack(spacing: 10) {
                pair("Place", ("arrow.left", "Earlier"), ("arrow.right", "Later")) { sign in
                    edit(index) { $0.start = max(0, $0.start + sign * step) }
                }
                pair("Length", ("minus", "Shorter"), ("plus", "Longer")) { sign in
                    edit(index) { $0.dur = max(MidiTools.minDurMs, $0.dur + sign * step) }
                }
                if !isDrums {
                    pair("Pitch", ("arrow.down", "Lower"), ("arrow.up", "Higher")) { sign in
                        edit(index) { $0.midi = max(0, min(127, $0.midi + sign)) }
                        if draft.notes.indices.contains(index) { SoundPreview.shared.playMidi(draft.notes[index].midi + shift, sound: draft.sound) }
                    }
                }
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 10)
        .background(palette.surfaceContainer)
        .disabled(isSaving)
    }

    private func pair(
        _ title: String, _ less: (icon: String, name: String), _ more: (icon: String, name: String), _ action: @escaping (Int) -> Void
    ) -> some View {
        VStack(spacing: 3) {
            Text(title).font(.caption).foregroundColor(palette.onSurfaceVariant)
            HStack(spacing: 4) {
                roundButton(less.icon, less.name) { action(-1) }
                roundButton(more.icon, more.name) { action(1) }
            }
        }
        .frame(maxWidth: .infinity)
    }

    // MARK: - Changing and saving
    private func change(_ edit: (inout Draft) -> Void) {
        var new = draft
        edit(&new)
        guard new != draft else { return }
        undone.append(draft)
        if undone.count > 60 { undone.removeFirst() }
        draft = new
    }

    /// The place in the list stays, so that the note stays selected. They are sorted when they are saved.
    private func edit(_ index: Int, _ edit: (inout MidiNote) -> Void) {
        change { if $0.notes.indices.contains(index) { edit(&$0.notes[index]) } }
    }

    private func undo() {
        guard let last = undone.popLast() else { return }
        selected = nil
        draft = last
    }

    private func snap(perBeat: Int) {
        selected = nil
        change { $0.notes = Pads.settle(notes: $0.notes, bpm: bpm, perBeat: perBeat) }
    }

    private func play() {
        // The place is counted in 25ths of a second.
        player.play(MidiTools.toEvents(draft.notes, speed: draft.speed, transpose: shift), sound: draft.sound) { second in
            TabPosition(section: 0, bar: 0, step: Int(second * 25))
        }
    }

    private func save(asNew: Bool, thenLeave: Bool = false) {
        guard let original = take, !isSaving else { return }
        player.stop()
        isSaving = true
        let draft = draft
        let notes = MidiTools.transposed(MidiTools.stretched(draft.notes, speed: draft.speed), semitones: shift).sorted(by: Self.isBefore)
        // A file of its own also when it replaces the take: if this fails, the one before is still whole.
        let url = state.repository.audioFileURL(fileName: "midi_\(UUID().uuidString).wav")
        Task {
            let made = await Task.detached(priority: .userInitiated) { () -> (length: Int64, size: Int64, peaks: String)? in
                guard MidiRender.writeWav(notes: notes, sound: draft.sound, outURL: url), let info = Wav.info(url: url) else {
                    try? FileManager.default.removeItem(at: url)
                    return nil
                }
                let size = (try? FileManager.default.attributesOfItem(atPath: url.path)[.size] as? NSNumber)?.int64Value ?? 0
                return (info.durationMs, size, StudioRepository.encodePeaks(Wav.peaks(url: url, buckets: 128)))
            }.value
            isSaving = false
            guard let made else {
                show("The notes could not be saved. Is the phone full?")
                return
            }
            func fill(_ take: inout Take) {
                take.fileName = url.lastPathComponent
                take.durationMs = made.length
                take.sizeBytes = made.size
                take.sampleRate = Synth.rate
                take.channels = 1
                take.peaks = made.peaks
                take.notesJson = MidiCodec.encode(notes)
                take.noteSound = draft.sound.rawValue
            }
            if asNew {
                var copy = Take(ideaId: original.ideaId, fileName: "", label: "\(original.label) (edited)", volume: original.volume, inMix: true)
                fill(&copy)
                state.repository.addTake(copy)
            } else {
                state.repository.updateTake(id: takeId) { fill(&$0) }
            }
            state.repository.flush()
            if thenLeave { return dismiss() }
            selected = nil
            undone = []
            self.draft = Draft(notes: notes, sound: draft.sound)
            saved = self.draft
            show(asNew ? "Saved as a new take" : "Saved")
        }
    }

    private func show(_ text: String) {
        withAnimation { message = text }
        Task {
            try? await Task.sleep(nanoseconds: 2_500_000_000)
            if message == text { withAnimation { message = nil } }
        }
    }
}
