import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

/// Piano-roll MIDI Note Editor for piano, pad, and loop takes, matching Android `MidiEditorScreen.kt`.
public struct MidiEditorView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.studioPalette) private var palette
    @Environment(\.dismiss) private var dismiss

    let takeId: String

    @State private var notes: [MidiNote] = []
    @State private var undoStack: [[MidiNote]] = []
    @State private var selectedIndex: Int? = nil
    @State private var sound: KeySound = .grand
    @State private var speed: Double = 1.0
    @State private var transpose: Int = 0
    @State private var gridDiv: Int = 4 // 0=off, 2=8ths, 4=16ths
    @State private var pxPerSec: CGFloat = 100
    @State private var isPlaying: Bool = false
    @State private var dirty: Bool = false
    @State private var busy: Bool = false
    @State private var bannerMessage: String? = nil
    @State private var initialized: Bool = false

    private let rowHeight: CGFloat = 24
    private let labelWidth: CGFloat = 56
    private let speedOptions: [(Double, String)] = [(0.5, "½×"), (0.75, "¾×"), (1.0, "1×"), (1.25, "1¼×"), (1.5, "1½×"), (2.0, "2×")]

    public init(takeId: String) {
        self.takeId = takeId
    }

    private var take: Take? {
        state.repository.takes.first(where: { $0.id == takeId })
    }

    private var idea: Idea? {
        guard let t = take else { return nil }
        return state.repository.ideas.first(where: { $0.id == t.ideaId })
    }

    private var bpm: Int {
        let b = idea?.bpm ?? 0
        return b > 0 ? b : state.settings.bpm
    }

    private var isDrums: Bool { sound == .drums }

    private var pitchRows: [Int] {
        if isDrums {
            var set = Set(DrumKit.all.map { $0.midi })
            for n in notes { set.insert(n.midi) }
            return set.sorted(by: >)
        } else {
            let minMidi = min(48, (notes.map { $0.midi }.min() ?? 60) - 4)
            let maxMidi = max(76, (notes.map { $0.midi }.max() ?? 72) + 4)
            return Array((max(21, minMidi)...min(108, maxMidi)).reversed())
        }
    }

    private var totalMs: Int {
        max(4000, MidiTools.lengthMs(notes) + 2000)
    }

    public var body: some View {
        VStack(spacing: 0) {
            // Controls bar: Sound, Speed, Transpose, Quantize, Zoom
            controlsBar

            if busy {
                ProgressView()
                    .progressViewStyle(.linear)
            }

            // Piano Roll Grid
            pianoRollGrid

            // Selected Note Inspector Bar
            if let idx = selectedIndex, idx < notes.count {
                noteInspector(index: idx)
            } else {
                HStack {
                    Text("Tap a note to edit it, or tap an empty grid cell to add a note.")
                        .font(.caption)
                        .foregroundColor(palette.onSurfaceVariant)
                    Spacer()
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 10)
                .background(palette.surfaceContainerLow)
            }
        }
        .background(palette.background.ignoresSafeArea())
        .navigationTitle(take.map { "Notes · \($0.label)" } ?? "Notes")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItemGroup(placement: .navigationBarTrailing) {
                Button {
                    undo()
                } label: {
                    Image(systemName: "arrow.uturn.backward")
                }
                .disabled(undoStack.isEmpty)

                Button {
                    if isPlaying {
                        stopPreview()
                    } else {
                        playPreview()
                    }
                } label: {
                    Image(systemName: isPlaying ? "stop.fill" : "play.fill")
                }

                Menu {
                    Button("Replace this take") { save(asNew: false) }
                    Button("Save as a new take") { save(asNew: true) }
                } label: {
                    Text("Save")
                        .fontWeight(.semibold)
                }
                .disabled(!dirty || busy)
            }
        }
        .overlay(alignment: .bottom) {
            if let msg = bannerMessage {
                Text(msg)
                    .font(.subheadline.weight(.medium))
                    .foregroundColor(palette.onPrimary)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 10)
                    .background(palette.primary)
                    .clipShape(Capsule())
                    .padding(.bottom, 54)
            }
        }
        .onAppear {
            if !initialized, let t = take {
                initialized = true
                notes = MidiCodec.decode(t.notesJson)
                sound = KeySound.byName(t.noteSound)
            }
        }
        .onDisappear {
            stopPreview()
        }
    }

    private var controlsBar: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                // Sound menu
                Menu {
                    ForEach(KeySound.allCases) { s in
                        Button {
                            sound = s
                            dirty = true
                        } label: {
                            HStack {
                                Text(s.label)
                                if s == sound { Image(systemName: "checkmark") }
                            }
                        }
                    }
                } label: {
                    controlChip(sound.label, icon: "pianokeys")
                }

                // Speed menu
                Menu {
                    ForEach(speedOptions, id: \.0) { (val, label) in
                        Button("\(label)") {
                            speed = val
                            dirty = true
                        }
                    }
                } label: {
                    let lbl = speedOptions.first(where: { abs($0.0 - speed) < 0.01 })?.1 ?? "1×"
                    controlChip("Speed \(lbl)", icon: "gauge.medium")
                }

                // Transpose (melodic only)
                if !isDrums {
                    HStack(spacing: 4) {
                        Button {
                            transpose -= 1
                            dirty = true
                        } label: {
                            Image(systemName: "minus")
                                .font(.caption.weight(.bold))
                                .padding(6)
                                .background(palette.surfaceContainerHigh)
                                .clipShape(SwiftUI.Circle())
                        }
                        Text(transpose == 0 ? "0 st" : (transpose > 0 ? "+\(transpose) st" : "\(transpose) st"))
                            .font(.caption.monospacedDigit().weight(.semibold))
                            .foregroundColor(palette.onSurface)
                        Button {
                            transpose += 1
                            dirty = true
                        } label: {
                            Image(systemName: "plus")
                                .font(.caption.weight(.bold))
                                .padding(6)
                                .background(palette.surfaceContainerHigh)
                                .clipShape(SwiftUI.Circle())
                        }
                    }
                    .padding(.horizontal, 6)
                }

                // Quantize action
                Menu {
                    Button("Snap to 8ths") { quantize(perBeat: 2) }
                    Button("Snap to 16ths") { quantize(perBeat: 4) }
                } label: {
                    controlChip("Quantize", icon: "square.grid.3x3")
                }

                // Zoom
                HStack(spacing: 4) {
                    Button { pxPerSec = max(45, pxPerSec * 0.8) } label: {
                        Image(systemName: "minus.magnifyingglass")
                    }
                    Button { pxPerSec = min(240, pxPerSec * 1.25) } label: {
                        Image(systemName: "plus.magnifyingglass")
                    }
                }
                .buttonStyle(.bordered)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 8)
        }
        .background(palette.surfaceContainerLow)
    }

    private func controlChip(_ text: String, icon: String) -> some View {
        HStack(spacing: 5) {
            Image(systemName: icon).font(.caption2)
            Text(text).font(.caption.weight(.semibold))
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 6)
        .background(palette.surfaceContainerHigh)
        .foregroundColor(palette.onSurface)
        .clipShape(RoundedRectangle(cornerRadius: StudioRadius.sm, style: .continuous))
    }

    private var pianoRollGrid: some View {
        let rows = pitchRows
        let gridWidth = max(360, CGFloat(Double(totalMs) / 1000.0) * pxPerSec)
        let gridHeight = CGFloat(rows.count) * rowHeight
        let beatMs = SongLogic.beatMs(bpm)
        let beatWidth = CGFloat(beatMs / 1000.0) * pxPerSec
        let totalBeats = max(1, Int(ceil(Double(totalMs) / beatMs)))

        return ScrollView([.horizontal, .vertical]) {
            HStack(spacing: 0) {
                // Pitch Labels column
                VStack(spacing: 0) {
                    ForEach(rows, id: \.self) { midi in
                        let isBlack = !isDrums && [1, 3, 6, 8, 10].contains(midi % 12)
                        HStack {
                            Text(rowLabel(midi))
                                .font(.system(size: 10, weight: midi % 12 == 0 ? .bold : .medium, design: .monospaced))
                                .foregroundColor(isBlack ? palette.onSurfaceVariant : palette.onSurface)
                                .lineLimit(1)
                                .padding(.leading, 6)
                            Spacer()
                        }
                        .frame(width: labelWidth, height: rowHeight)
                        .background(isBlack ? palette.surfaceContainerHigh : palette.surfaceContainerLow)
                        .overlay(alignment: .bottom) {
                            Rectangle().fill(palette.outlineVariant.opacity(0.4)).frame(height: 0.5)
                        }
                    }
                }

                // Grid Canvas + Notes
                ZStack(alignment: .topLeading) {
                    // Row stripes + vertical beat lines
                    Canvas { ctx, size in
                        for (rowIdx, midi) in rows.enumerated() {
                            let y = CGFloat(rowIdx) * rowHeight
                            let isBlack = !isDrums && [1, 3, 6, 8, 10].contains(midi % 12)
                            if isBlack {
                                ctx.fill(Path(CGRect(x: 0, y: y, width: size.width, height: rowHeight)), with: .color(palette.surfaceVariant.opacity(0.45)))
                            }
                            ctx.stroke(
                                Path { p in
                                    p.move(to: CGPoint(x: 0, y: y + rowHeight))
                                    p.addLine(to: CGPoint(x: size.width, y: y + rowHeight))
                                },
                                with: .color(palette.outlineVariant.opacity(0.35)),
                                lineWidth: 0.5
                            )
                        }
                        for b in 0...totalBeats {
                            let x = CGFloat(b) * beatWidth
                            let isBar = b % 4 == 0
                            ctx.stroke(
                                Path { p in
                                    p.move(to: CGPoint(x: x, y: 0))
                                    p.addLine(to: CGPoint(x: x, y: size.height))
                                },
                                with: .color(isBar ? palette.outline.opacity(0.55) : palette.outlineVariant.opacity(0.3)),
                                lineWidth: isBar ? 1.0 : 0.5
                            )
                        }
                    }
                    .frame(width: gridWidth, height: gridHeight)
                    .contentShape(Rectangle())
                    .onTapGesture { location in
                        let rowIdx = Int(location.y / rowHeight)
                        guard rowIdx >= 0, rowIdx < rows.count else { return }
                        let midi = rows[rowIdx]
                        let rawMs = Int(Double(location.x / pxPerSec) * 1000.0)
                        let stepMs = gridDiv > 0 ? Int(round(beatMs / Double(gridDiv))) : 10
                        let startMs = max(0, MidiTools.snap(rawMs, grid: stepMs))
                        let durMs = max(120, Int(round(beatMs / 2.0)))
                        pushUndo()
                        notes.append(MidiNote(start: startMs, dur: durMs, midi: midi, vel: 100))
                        notes.sort { $0.start == $1.start ? $0.midi < $1.midi : $0.start < $1.start }
                        selectedIndex = notes.firstIndex(where: { $0.start == startMs && $0.midi == midi })
                        dirty = true
                        SoundPreview.shared.playMidi(midi, sound: sound)
                    }

                    // Note rectangles
                    ForEach(Array(notes.enumerated()), id: \.offset) { idx, note in
                        if let rowIdx = rows.firstIndex(of: note.midi) {
                            let x = CGFloat(Double(note.start) / 1000.0) * pxPerSec
                            let w = max(12, CGFloat(Double(note.dur) / 1000.0) * pxPerSec)
                            let y = CGFloat(rowIdx) * rowHeight + 2
                            let isSel = selectedIndex == idx

                            RoundedRectangle(cornerRadius: 4, style: .continuous)
                                .fill(isSel ? palette.tertiary : palette.primary)
                                .overlay(
                                    RoundedRectangle(cornerRadius: 4, style: .continuous)
                                        .stroke(isSel ? palette.onSurface : Color.clear, lineWidth: 1.5)
                                )
                                .frame(width: w, height: rowHeight - 4)
                                .offset(x: x, y: y)
                                .onTapGesture {
                                    selectedIndex = isSel ? nil : idx
                                    SoundPreview.shared.playMidi(note.midi + (isDrums ? 0 : transpose), sound: sound)
                                }
                        }
                    }
                }
                .frame(width: gridWidth, height: gridHeight)
            }
        }
    }

    private func noteInspector(index: Int) -> some View {
        let note = notes[index]
        let stepMs = max(30, Int(round(SongLogic.beatMs(bpm) / 4.0)))
        return VStack(spacing: 8) {
            HStack {
                Text("\(rowLabel(note.midi)) · \(note.start)ms · len \(note.dur)ms")
                    .font(.caption.weight(.semibold).monospacedDigit())
                    .foregroundColor(palette.onSurface)
                Spacer()
                Button(role: .destructive) {
                    pushUndo()
                    notes.remove(at: index)
                    selectedIndex = nil
                    dirty = true
                } label: {
                    Image(systemName: "trash")
                        .foregroundColor(palette.error)
                }
            }

            HStack(spacing: 10) {
                Button("◀ Move") {
                    nudgeNote(index: index, dStart: -stepMs)
                }
                Button("Move ▶") {
                    nudgeNote(index: index, dStart: stepMs)
                }
                Button("Shorten") {
                    nudgeNote(index: index, dDur: -stepMs)
                }
                Button("Extend") {
                    nudgeNote(index: index, dDur: stepMs)
                }
                if !isDrums {
                    Button("↓") { nudgeNote(index: index, dMidi: -1) }
                    Button("↑") { nudgeNote(index: index, dMidi: 1) }
                }
                Button("Dup") {
                    pushUndo()
                    let copy = MidiNote(start: note.start + note.dur, dur: note.dur, midi: note.midi, vel: note.vel)
                    notes.append(copy)
                    dirty = true
                }
            }
            .font(.caption.weight(.semibold))
            .buttonStyle(.bordered)
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 10)
        .background(palette.surfaceContainer)
    }

    private func rowLabel(_ midi: Int) -> String {
        if isDrums {
            return DrumKit.padFor(midi: midi)?.label ?? "D\(midi)"
        }
        return Tunings.label(midi)
    }

    private func pushUndo() {
        undoStack.append(notes)
        if undoStack.count > 40 { undoStack.removeFirst() }
    }

    private func undo() {
        guard let prev = undoStack.popLast() else { return }
        notes = prev
        selectedIndex = nil
        dirty = true
    }

    private func nudgeNote(index: Int, dStart: Int = 0, dDur: Int = 0, dMidi: Int = 0) {
        guard index < notes.count else { return }
        pushUndo()
        var n = notes[index]
        n.start = max(0, n.start + dStart)
        n.dur = max(MidiTools.minDurMs, n.dur + dDur)
        n.midi = max(21, min(108, n.midi + dMidi))
        notes[index] = n
        dirty = true
        if dMidi != 0 {
            SoundPreview.shared.playMidi(n.midi, sound: sound)
        }
    }

    private func quantize(perBeat: Int) {
        pushUndo()
        notes = Pads.settle(notes: notes, bpm: bpm, perBeat: perBeat)
        dirty = true
        showBanner("Snapped notes to \(perBeat == 2 ? "8ths" : "16ths")")
    }

    private func playPreview() {
        let events = MidiTools.toEvents(notes, speed: speed, transpose: isDrums ? 0 : transpose)
        guard !events.isEmpty else { return }
        isPlaying = true
        SoundPreview.shared.playEvents(events, sound: sound)
        let durSec = (events.map { $0.at + $0.len }.max() ?? 1.0) + 0.8
        Task {
            try? await Task.sleep(nanoseconds: UInt64(durSec * 1_000_000_000))
            await MainActor.run { isPlaying = false }
        }
    }

    private func stopPreview() {
        isPlaying = false
        SoundPreview.shared.stopAll()
    }

    private func save(asNew: Bool) {
        guard let original = take else { return }
        busy = true
        let finalNotes = MidiTools.transposed(MidiTools.stretched(notes, speed: speed), semitones: isDrums ? 0 : transpose)
        let targetSound = sound
        let fileName = asNew ? "midi_\(UUID().uuidString).wav" : original.fileName
        let url = state.repository.audioFileURL(fileName: fileName)

        Task.detached(priority: .userInitiated) {
            let ok = MidiRender.writeWav(notes: finalNotes, sound: targetSound, outURL: url)
            let peaks = ok ? Wav.peaks(url: url, buckets: 128) : []
            let info = ok ? Wav.info(url: url) : nil
            let sizeBytes = (try? FileManager.default.attributesOfItem(atPath: url.path)[.size] as? NSNumber)?.int64Value ?? 0

            await MainActor.run {
                self.busy = false
                guard ok else {
                    self.showBanner("Couldn't save rendered notes.")
                    return
                }
                if asNew {
                    let copy = Take(
                        ideaId: original.ideaId,
                        fileName: fileName,
                        label: "\(original.label) (edited)",
                        durationMs: info?.durationMs ?? Int64(MidiTools.lengthMs(finalNotes)),
                        sizeBytes: sizeBytes,
                        sampleRate: Synth.rate,
                        channels: 1,
                        peaks: StudioRepository.encodePeaks(peaks),
                        volume: original.volume,
                        inMix: true,
                        notesJson: MidiCodec.encode(finalNotes),
                        noteSound: targetSound.rawValue
                    )
                    self.state.repository.addTake(copy)
                    self.showBanner("Saved as new take")
                } else {
                    var updated = original
                    updated.durationMs = info?.durationMs ?? Int64(MidiTools.lengthMs(finalNotes))
                    updated.sizeBytes = sizeBytes
                    updated.peaks = StudioRepository.encodePeaks(peaks)
                    updated.notesJson = MidiCodec.encode(finalNotes)
                    updated.noteSound = targetSound.rawValue
                    self.state.repository.upsertTake(updated)
                    self.showBanner("Take updated")
                }
                self.notes = finalNotes
                self.speed = 1.0
                self.transpose = 0
                self.dirty = false
            }
        }
    }

    private func showBanner(_ text: String) {
        withAnimation { bannerMessage = text }
        Task {
            try? await Task.sleep(nanoseconds: 2_000_000_000)
            await MainActor.run {
                if bannerMessage == text { withAnimation { bannerMessage = nil } }
            }
        }
    }
}
