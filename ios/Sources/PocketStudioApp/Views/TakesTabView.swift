import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

/// The recordings of a session: play them, find a place in them, repeat a part, and mark places.
struct TakesTabView: View {
    @EnvironmentObject var state: AppState
    @Environment(\.studioPalette) private var palette
    @ObservedObject private var player = TakePlayer.shared
    let idea: Idea

    /// Where a new marker goes. Taken when the button is tapped, as the sound plays on while its name is typed.
    @State private var newMarker: NewMarker? = nil
    @State private var renaming: Take? = nil
    @State private var name = ""
    @State private var deleting: Take? = nil

    private struct NewMarker {
        let takeId: String
        let positionMs: Int64
    }

    private let speeds: [Float] = [0.5, 0.75, 1.0, 1.25, 1.5, 2.0]

    private var takes: [Take] {
        state.repository.takes.filter { $0.ideaId == idea.id }
    }

    var body: some View {
        ScrollView {
            LazyVStack(spacing: 12) {
                actions

                if takes.isEmpty {
                    empty
                } else {
                    speedRow
                    if let problem = player.problem {
                        Label(problem, systemImage: "exclamationmark.triangle.fill")
                            .font(.subheadline)
                            .foregroundColor(palette.error)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(.horizontal, 16)
                    }
                    ForEach(takes) { take in takeCard(take) }
                }
            }
            .padding(.bottom, 24)
        }
        .alert("Add a marker", isPresented: isSet($newMarker), presenting: newMarker) { new in
            TextField("Chorus, Solo…", text: $name)
            Button("Add") {
                let label = name.trimmingCharacters(in: .whitespacesAndNewlines)
                state.repository.addMarker(Marker(takeId: new.takeId, positionMs: new.positionMs, label: label.isEmpty ? "Marker" : label))
            }
            Button("Cancel", role: .cancel) {}
        } message: { new in
            Text("At \(formatClock(new.positionMs)).")
        }
        .alert("Rename this take", isPresented: isSet($renaming), presenting: renaming) { take in
            TextField("Name", text: $name)
            Button("Save") {
                let label = name.trimmingCharacters(in: .whitespacesAndNewlines)
                if !label.isEmpty { state.repository.updateTake(id: take.id) { $0.label = label } }
            }
            Button("Cancel", role: .cancel) {}
        }
        .confirmationDialog("Delete this take?", isPresented: isSet($deleting), titleVisibility: .visible, presenting: deleting) { take in
            Button("Delete \(title(take))", role: .destructive) {
                if player.currentId == take.id { player.reset() }
                state.repository.deleteTake(id: take.id)
            }
            Button("Cancel", role: .cancel) {}
        } message: { _ in
            Text("The recording is deleted from this phone, and taken out of the song. It can't be brought back.")
        }
        .onDisappear { player.reset() }
    }

    private func isSet<Value>(_ item: Binding<Value?>) -> Binding<Bool> {
        Binding(get: { item.wrappedValue != nil }, set: { if !$0 { item.wrappedValue = nil } })
    }

    private func title(_ take: Take) -> String { take.label.isEmpty ? "Take" : take.label }

    private var actions: some View {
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

                StudioChip("Studio", icon: "slider.horizontal.3") { state.push(.studio(idea.id)) }
                StudioChip("Pads", icon: "square.grid.4x3.fill") { state.push(.pads(idea.id)) }
                StudioChip("Loops", icon: "repeat") { state.push(.loops(idea.id)) }
            }
            .padding(.horizontal, 16)
        }
        .padding(.top, 4)
    }

    private var empty: some View {
        VStack(spacing: 14) {
            Image(systemName: "waveform")
                .font(.system(size: 46))
                .foregroundColor(palette.onSurfaceVariant)
                .accessibilityHidden(true)
            Text("No recordings in this session yet.")
                .font(.headline)
                .foregroundColor(palette.onSurface)
            Text("Tap Record to capture audio, or open Pads or Loops to play something.")
                .font(.subheadline)
                .foregroundColor(palette.onSurfaceVariant)
                .multilineTextAlignment(.center)
                .padding(.horizontal, 32)
        }
        .padding(.top, 44)
    }

    private var speedRow: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 6) {
                Text("Speed")
                    .font(.caption.weight(.semibold))
                    .foregroundColor(palette.onSurfaceVariant)
                ForEach(speeds, id: \.self) { speed in
                    let selected = abs(player.rate - speed) < 0.01
                    Button(speedLabel(speed)) { player.rate = speed }
                        .buttonStyle(.plain)
                        .font(.caption.weight(.bold))
                        .padding(.horizontal, 10)
                        .padding(.vertical, 7)
                        .background(selected ? palette.primaryContainer : palette.surfaceContainerHigh)
                        .foregroundColor(selected ? palette.onPrimaryContainer : palette.onSurface)
                        .clipShape(Capsule())
                        .accessibilityLabel("Speed \(speedLabel(speed))")
                        .accessibilityAddTraits(selected ? .isSelected : [])
                }
            }
            .padding(.horizontal, 16)
        }
    }

    private func load(_ take: Take) -> Bool {
        player.currentId == take.id || player.load(id: take.id, url: state.repository.audioFileURL(fileName: take.fileName))
    }

    private func askForMarker(_ take: Take) {
        name = ""
        newMarker = NewMarker(takeId: take.id, positionMs: player.currentId == take.id ? player.positionMs : 0)
    }

    private func takeCard(_ take: Take) -> some View {
        let isLoaded = player.currentId == take.id
        let position = isLoaded ? player.positionMs : 0
        let total = max(1, isLoaded && player.durationMs > 0 ? player.durationMs : take.durationMs)
        let loop: ClosedRange<Double>? = {
            guard isLoaded, let from = player.loopStartMs, let to = player.loopEndMs, to > from else { return nil }
            return Double(from) / Double(total)...Double(to) / Double(total)
        }()

        return VStack(alignment: .leading, spacing: 10) {
            header(take, isPlaying: isLoaded && player.isPlaying, position: position)

            Waveform(peaks: StudioRepository.decodePeaks(take.peaks), progress: Double(position) / Double(total), loop: loop) { part in
                if load(take) { player.seek(ms: Int64(part * Double(total))) }
            }

            if isLoaded { loopRow(take, position: position, total: total) }
            markers(take)
        }
        .padding(14)
        .background(palette.surfaceContainerLow)
        .clipShape(RoundedRectangle(cornerRadius: StudioRadius.md, style: .continuous))
        .padding(.horizontal, 16)
    }

    private func header(_ take: Take, isPlaying: Bool, position: Int64) -> some View {
        let url = state.repository.audioFileURL(fileName: take.fileName)
        let hasNotes = !MidiCodec.decode(take.notesJson).isEmpty
        return HStack(spacing: 10) {
            Button {
                player.toggle(id: take.id, url: url)
            } label: {
                Image(systemName: isPlaying ? "pause.circle.fill" : "play.circle.fill")
                    .font(.system(size: 36))
                    .foregroundColor(palette.primary)
                    .frame(width: 44, height: 44)
            }
            .buttonStyle(.plain)
            .accessibilityLabel(isPlaying ? "Pause \(title(take))" : "Play \(title(take))")

            VStack(alignment: .leading, spacing: 2) {
                Text(title(take))
                    .font(.headline)
                    .foregroundColor(palette.onSurface)
                    .lineLimit(2)
                Text(facts(take, position: position))
                    .font(.caption.monospacedDigit())
                    .foregroundColor(palette.onSurfaceVariant)
                if take.clipped {
                    Label("Too loud in places", systemImage: "exclamationmark.triangle.fill")
                        .font(.caption2.weight(.bold))
                        .foregroundColor(palette.warn)
                }
            }

            Spacer(minLength: 0)

            if hasNotes {
                Button {
                    state.push(.midiEditor(takeId: take.id))
                } label: {
                    Image(systemName: "pencil")
                        .font(.caption.weight(.bold))
                        .padding(9)
                        .background(palette.primaryContainer)
                        .foregroundColor(palette.onPrimaryContainer)
                        .clipShape(SwiftUI.Circle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Edit the notes of \(title(take))")
            }

            Menu {
                Button { askForMarker(take) } label: { Label("Add a marker here", systemImage: "bookmark") }
                Button {
                    name = take.label
                    renaming = take
                } label: { Label("Rename", systemImage: "pencil") }
                Button {
                    state.repository.updateTake(id: take.id) { $0.inMix.toggle() }
                } label: {
                    Label(take.inMix ? "Leave out of the mix" : "Include in the mix", systemImage: take.inMix ? "speaker.slash" : "speaker.wave.2")
                }
                if FileManager.default.fileExists(atPath: url.path) {
                    ShareLink(item: url) { Label("Share", systemImage: "square.and.arrow.up") }
                }
                Divider()
                Button(role: .destructive) { deleting = take } label: { Label("Delete take", systemImage: "trash") }
            } label: {
                Image(systemName: "ellipsis")
                    .foregroundColor(palette.onSurfaceVariant)
                    .frame(width: 40, height: 40)
                    .contentShape(Rectangle())
            }
            .accessibilityLabel("More for \(title(take))")
        }
    }

    private func facts(_ take: Take, position: Int64) -> String {
        var parts = ["\(formatClock(position)) / \(formatClock(take.durationMs))"]
        if !take.noteSound.isEmpty { parts.append(KeySound.byName(take.noteSound).label) }
        if !take.inMix { parts.append("not in the mix") }
        return parts.joined(separator: " · ")
    }

    private func loopRow(_ take: Take, position: Int64, total: Int64) -> some View {
        FlowLayout(horizontalSpacing: 8, verticalSpacing: 8) {
            Button(player.loopStartMs.map { "From \(formatClock($0))" } ?? "Repeat from here") {
                // The end stays where it is, unless it would come before the start.
                let end = player.loopEndMs ?? total
                player.setLoop(startMs: position, endMs: end > position + 100 ? end : total)
            }
            Button(player.loopEndMs.map { "To \(formatClock($0))" } ?? "Repeat up to here") {
                let start = player.loopStartMs ?? 0
                player.setLoop(startMs: start < position - 100 ? start : 0, endMs: position)
            }
            if player.loopStartMs != nil {
                Button("Stop repeating") { player.setLoop(startMs: nil, endMs: nil) }
            }
            Button { askForMarker(take) } label: { Label("Marker", systemImage: "bookmark.fill") }
        }
        .font(.caption.weight(.semibold))
        .buttonStyle(.bordered)
    }

    @ViewBuilder
    private func markers(_ take: Take) -> some View {
        let markers = state.repository.markers.filter { $0.takeId == take.id }.sorted { $0.positionMs < $1.positionMs }
        if !markers.isEmpty {
            FlowLayout(horizontalSpacing: 6, verticalSpacing: 6) {
                ForEach(markers) { marker in
                    HStack(spacing: 0) {
                        Button {
                            guard load(take) else { return }
                            player.seek(ms: marker.positionMs)
                            player.play()
                        } label: {
                            Text("\(marker.label) \(formatClock(marker.positionMs))")
                                .font(.caption.weight(.medium))
                                .lineLimit(1)
                                .padding(.leading, 10)
                                .padding(.vertical, 8)
                        }
                        .accessibilityLabel("Play from \(marker.label)")

                        Button {
                            state.repository.deleteMarker(id: marker.id)
                        } label: {
                            Image(systemName: "xmark")
                                .font(.system(size: 9, weight: .bold))
                                .frame(width: 30, height: 32)
                                .contentShape(Rectangle())
                        }
                        .accessibilityLabel("Remove the marker \(marker.label)")
                    }
                    .buttonStyle(.plain)
                    .background(palette.secondaryContainer)
                    .foregroundColor(palette.onSecondaryContainer)
                    .clipShape(Capsule())
                }
            }
        }
    }

    private func speedLabel(_ rate: Float) -> String {
        switch rate {
        case 0.5: return "½×"
        case 0.75: return "¾×"
        case 1.0: return "1×"
        case 1.25: return "1¼×"
        case 1.5: return "1½×"
        default: return "2×"
        }
    }
}
