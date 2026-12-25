import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

/// Full-featured Phone MIDI Output Controller inside PocketStudio (iOS).
/// Turns iPhone/iPad into a wireless (Wi-Fi Direct UDP + Apple Network RTP-MIDI) & USB/BLE MIDI instrument
/// with Piano Keys, Guitar Fretboard + Chord Strum Pads, and GM Drum Pads.
public struct MidiControllerView: View {
    @Environment(\.dismiss) var dismiss
    @ObservedObject private var midi = MidiOutputEngine.shared

    enum Surface: String, CaseIterable {
        case piano = "Piano"
        case guitar = "Guitar / Chords"
        case drums = "Drum Pads"
    }

    @State private var surface: Surface = .piano
    @State private var octaveShift: Int = 0
    @State private var activeNotes: Set<Int> = []
    @State private var activeChordName: String? = nil
    @State private var pitchBendValue: Double = 0
    @State private var modWheelValue: Double = 0
    @State private var showConnectionSheet: Bool = false
    @State private var manualIpInput: String = ""

    private let chordPads: [(name: String, notes: [Int])] = [
        ("G", [43, 47, 50, 55, 59, 67]),
        ("D", [50, 57, 62, 66]),
        ("Em", [40, 47, 52, 55, 59, 64]),
        ("C", [48, 52, 55, 60, 64]),
        ("Am", [45, 52, 57, 60, 64]),
        ("F", [41, 48, 53, 57, 60, 65]),
        ("A", [45, 52, 57, 61, 64]),
        ("E", [40, 47, 52, 56, 59, 64]),
        ("Dm", [50, 57, 62, 65]),
        ("G7", [43, 47, 50, 55, 59, 65]),
        ("Am7", [45, 52, 55, 60, 64]),
        ("E5", [40, 47, 52]),
    ]

    public init() {}

    public var body: some View {
        VStack(spacing: 12) {
            statusHeaderBar

            Picker("Surface", selection: $surface) {
                ForEach(Surface.allCases, id: \.self) { s in
                    Text(s.rawValue).tag(s)
                }
            }
            .pickerStyle(.segmented)
            .padding(.horizontal, 16)

            switch surface {
            case .piano:
                pianoControllerSurface
            case .guitar:
                guitarControllerSurface
            case .drums:
                drumControllerSurface
            }

            Spacer(minLength: 8)
        }
        .navigationTitle("MIDI Controller Out")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .navigationBarLeading) {
                Button {
                    showConnectionSheet = true
                } label: {
                    HStack(spacing: 5) {
                        SwiftUI.Circle()
                            .fill(midi.wifiConnected || !midi.coreMidiDestinations.isEmpty ? Color.green : Color.orange)
                            .frame(width: 8, height: 8)
                        Text("Connect")
                            .font(.subheadline).bold()
                    }
                }
            }
            ToolbarItem(placement: .navigationBarTrailing) {
                Button("Done") { dismiss() }
            }
        }
        .sheet(isPresented: $showConnectionSheet) {
            NavigationStack {
                connectionSetupSheet
            }
        }
        .onAppear {
            manualIpInput = midi.wifiHost
            midi.refreshDestinations()
        }
    }

    // MARK: - Live MIDI Status & Controls Header
    private var statusHeaderBar: some View {
        HStack(spacing: 10) {
            Button {
                showConnectionSheet = true
            } label: {
                HStack(spacing: 6) {
                    Image(systemName: "antenna.radiowaves.left.and.right")
                        .foregroundColor(midi.wifiConnected ? .green : .accentColor)
                    VStack(alignment: .leading, spacing: 1) {
                        Text(midi.wifiConnected ? "Woodshed: \(midi.wifiHost)" : (midi.coreMidiDestinations.isEmpty ? "Tap to pair computer" : "CoreMIDI (\(midi.coreMidiDestinations.count))"))
                            .font(.caption).bold()
                            .lineLimit(1)
                        Text("TX: \(midi.packetsSent) · Ch \(midi.channel) · \(midi.lastSentSummary)")
                            .font(.system(size: 10, design: .monospaced))
                            .foregroundColor(.secondary)
                            .lineLimit(1)
                    }
                }
                .padding(.horizontal, 10)
                .padding(.vertical, 6)
                .background(Color(uiColor: .secondarySystemBackground))
                .cornerRadius(8)
            }
            .buttonStyle(.plain)

            Spacer()

            Button {
                midi.muteLocalAudio.toggle()
            } label: {
                Image(systemName: midi.muteLocalAudio ? "speaker.slash.fill" : "speaker.wave.2.fill")
                    .font(.caption)
                    .padding(8)
                    .background(midi.muteLocalAudio ? Color.orange.opacity(0.2) : Color(uiColor: .secondarySystemBackground))
                    .foregroundColor(midi.muteLocalAudio ? .orange : .primary)
                    .cornerRadius(8)
            }
            .help("Mute local phone synth when driving computer audio")

            Button {
                midi.toggleSustain()
            } label: {
                Text("SUS")
                    .font(.caption2).bold()
                    .padding(.horizontal, 8)
                    .padding(.vertical, 7)
                    .background(midi.sustainOn ? Color.accentColor : Color(uiColor: .secondarySystemBackground))
                    .foregroundColor(midi.sustainOn ? .white : .primary)
                    .cornerRadius(8)
            }

            Button {
                activeNotes.removeAll()
                midi.panicAllNotesOff()
            } label: {
                Text("OFF")
                    .font(.caption2).bold()
                    .padding(.horizontal, 8)
                    .padding(.vertical, 7)
                    .background(Color.red.opacity(0.15))
                    .foregroundColor(.red)
                    .cornerRadius(8)
            }
        }
        .padding(.horizontal, 16)
        .padding(.top, 6)
    }

    // MARK: - Piano Controller Surface (True Press NoteOn / Release NoteOff)
    private var pianoControllerSurface: some View {
        VStack(spacing: 12) {
            // Octave + Pitch Bend + Mod controls
            HStack(spacing: 12) {
                HStack(spacing: 6) {
                    Button("- Oct") { if octaveShift > -2 { octaveShift -= 1 } }
                        .buttonStyle(.bordered)
                        .font(.caption).bold()
                    Text("C\(4 + octaveShift)")
                        .font(.caption.monospaced()).bold()
                        .frame(width: 28)
                    Button("+ Oct") { if octaveShift < 2 { octaveShift += 1 } }
                        .buttonStyle(.bordered)
                        .font(.caption).bold()
                }

                Spacer()

                VStack(alignment: .trailing, spacing: 2) {
                    Text("Vel \(midi.velocity)")
                        .font(.caption2.monospaced())
                        .foregroundColor(.secondary)
                    Slider(value: Binding(
                        get: { Double(midi.velocity) },
                        set: { midi.velocity = Int($0) }
                    ), in: 20...127, step: 1)
                    .frame(width: 110)
                }
            }
            .padding(.horizontal, 16)

            // Pitch Bend & Mod Wheel
            HStack(spacing: 16) {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Pitch Bend")
                        .font(.caption2).foregroundColor(.secondary)
                    Slider(value: $pitchBendValue, in: -8192...8191, onEditingChanged: { editing in
                        if !editing {
                            pitchBendValue = 0
                            midi.sendPitchBend(0)
                        }
                    })
                    .onChange(of: pitchBendValue) { newVal in
                        midi.sendPitchBend(Int16(newVal))
                    }
                }
                VStack(alignment: .leading, spacing: 2) {
                    Text("Mod (CC1)")
                        .font(.caption2).foregroundColor(.secondary)
                    Slider(value: $modWheelValue, in: 0...127)
                        .onChange(of: modWheelValue) { newVal in
                            midi.sendCC(controller: 1, value: UInt8(newVal))
                        }
                }
            }
            .padding(.horizontal, 16)

            // 2-Octave Touch-Responsive Keyboard (NoteOn on press, NoteOff on release!)
            ScrollView(.horizontal, showsIndicators: false) {
                let baseMidi = 48 + (octaveShift * 12)
                let whiteOffsets = [0, 2, 4, 5, 7, 9, 11, 12, 14, 16, 17, 19, 21, 23]
                let blackKeys: [(off: Int, whiteIdx: Int)] = [
                    (1, 0), (3, 1), (6, 3), (8, 4), (10, 5),
                    (13, 7), (15, 8), (18, 10), (20, 11), (22, 12)
                ]

                ZStack(alignment: .topLeading) {
                    HStack(spacing: 2) {
                        ForEach(whiteOffsets, id: \.self) { off in
                            let note = baseMidi + off
                            let isDown = activeNotes.contains(note)
                            ZStack(alignment: .bottom) {
                                RoundedRectangle(cornerRadius: 6)
                                    .fill(isDown ? Color.accentColor.opacity(0.35) : Color(uiColor: .systemBackground))
                                    .overlay(
                                        RoundedRectangle(cornerRadius: 6)
                                            .stroke(Color.secondary.opacity(0.45), lineWidth: 1)
                                    )
                                if off % 12 == 0 {
                                    Text("C\((note / 12) - 1)")
                                        .font(.system(size: 10, weight: .bold, design: .monospaced))
                                        .foregroundColor(.secondary)
                                        .padding(.bottom, 8)
                                }
                            }
                            .frame(width: 44, height: 195)
                            .gesture(
                                DragGesture(minimumDistance: 0)
                                    .onChanged { _ in pressNote(note) }
                                    .onEnded { _ in releaseNote(note) }
                            )
                        }
                    }

                    ForEach(blackKeys, id: \.off) { item in
                        let note = baseMidi + item.off
                        let isDown = activeNotes.contains(note)
                        let xOff = CGFloat(item.whiteIdx) * 46.0 + 30.0
                        RoundedRectangle(cornerRadius: 4)
                            .fill(isDown ? Color.accentColor : Color.black)
                            .frame(width: 28, height: 118)
                            .offset(x: xOff, y: 0)
                            .gesture(
                                DragGesture(minimumDistance: 0)
                                    .onChanged { _ in pressNote(note) }
                                    .onEnded { _ in releaseNote(note) }
                            )
                    }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 6)
            }
        }
    }

    // MARK: - Guitar Fretboard & Chord Strum Pads Surface
    private var guitarControllerSurface: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Text("Chord Strum Pads (Hold to send full MIDI chord)")
                    .font(.caption).bold().foregroundColor(.secondary)
                    .padding(.horizontal, 16)

                LazyVGrid(columns: [GridItem(.adaptive(minimum: 74), spacing: 10)], spacing: 10) {
                    ForEach(chordPads, id: \.name) { pad in
                        let isDown = activeChordName == pad.name
                        VStack(spacing: 4) {
                            Text(pad.name)
                                .font(.title3).bold()
                                .foregroundColor(isDown ? .white : .primary)
                            Text("\(pad.notes.count) notes")
                                .font(.system(size: 9, design: .monospaced))
                                .foregroundColor(isDown ? .white.opacity(0.8) : .secondary)
                        }
                        .frame(maxWidth: .infinity, minHeight: 62)
                        .background(isDown ? Color.accentColor : Color(uiColor: .secondarySystemBackground))
                        .cornerRadius(12)
                        .gesture(
                            DragGesture(minimumDistance: 0)
                                .onChanged { _ in
                                    if activeChordName != pad.name {
                                        activeChordName = pad.name
                                        for n in pad.notes {
                                            pressNote(n, sound: "Acoustic Piano")
                                        }
                                    }
                                }
                                .onEnded { _ in
                                    if activeChordName == pad.name {
                                        activeChordName = nil
                                        for n in pad.notes {
                                            releaseNote(n)
                                        }
                                    }
                                }
                        )
                    }
                }
                .padding(.horizontal, 16)

                Text("6-String Touch Fretboard (Open – Fret 7)")
                    .font(.caption).bold().foregroundColor(.secondary)
                    .padding(.horizontal, 16)
                    .padding(.top, 4)

                let openMidis = [64, 59, 55, 50, 45, 40] // High e -> Low E
                let names = ["e", "B", "G", "D", "A", "E"]
                VStack(spacing: 6) {
                    ForEach(0..<6, id: \.self) { row in
                        HStack(spacing: 4) {
                            Text(names[row])
                                .font(.caption.monospaced()).bold()
                                .frame(width: 18)
                                .foregroundColor(.accentColor)
                            ForEach(0...7, id: \.self) { fret in
                                let note = openMidis[row] + fret
                                let isDown = activeNotes.contains(note)
                                Text("\(fret)")
                                    .font(.caption2.monospaced()).bold()
                                    .frame(maxWidth: .infinity, minHeight: 34)
                                    .background(isDown ? Color.accentColor : Color(uiColor: .secondarySystemBackground))
                                    .foregroundColor(isDown ? .white : .primary)
                                    .cornerRadius(6)
                                    .gesture(
                                        DragGesture(minimumDistance: 0)
                                            .onChanged { _ in pressNote(note) }
                                            .onEnded { _ in releaseNote(note) }
                                    )
                            }
                        }
                    }
                }
                .padding(.horizontal, 16)
            }
        }
    }

    // MARK: - GM Channel 10 Drum Pad Controller
    private var drumControllerSurface: some View {
        VStack(spacing: 14) {
            Text("Sends General MIDI Drum Notes on Channel 10")
                .font(.caption)
                .foregroundColor(.secondary)

            HStack(spacing: 10) {
                ForEach(DrumKit.top) { pad in
                    midiDrumPad(pad)
                }
            }
            .padding(.horizontal, 16)

            HStack(spacing: 10) {
                ForEach(DrumKit.bottom) { pad in
                    midiDrumPad(pad)
                }
            }
            .padding(.horizontal, 16)
        }
    }

    private func midiDrumPad(_ pad: DrumKit.Pad) -> some View {
        let isDown = activeNotes.contains(pad.midi)
        return VStack(spacing: 4) {
            Text(pad.label)
                .font(.caption).bold()
                .foregroundColor(isDown ? .white : .primary)
            Text("MIDI \(pad.midi)")
                .font(.system(size: 9, design: .monospaced))
                .foregroundColor(isDown ? .white.opacity(0.8) : .secondary)
        }
        .frame(maxWidth: .infinity, minHeight: 84)
        .background(isDown ? Color.accentColor : Color(uiColor: .secondarySystemBackground))
        .cornerRadius(12)
        .gesture(
            DragGesture(minimumDistance: 0)
                .onChanged { _ in
                    if !activeNotes.contains(pad.midi) {
                        activeNotes.insert(pad.midi)
                        if !midi.muteLocalAudio {
                            SoundPreview.shared.playDrum(pad.midi)
                        }
                        midi.sendNoteOn(note: pad.midi, channel: 10)
                    }
                }
                .onEnded { _ in
                    if activeNotes.contains(pad.midi) {
                        activeNotes.remove(pad.midi)
                        midi.sendNoteOff(note: pad.midi, channel: 10)
                    }
                }
        )
    }

    // MARK: - Connection Setup Sheet
    private var connectionSetupSheet: some View {
        Form {
            Section {
                Toggle("Enable MIDI Output", isOn: $midi.isEnabled)
                Toggle("Mute Phone Audio (Controller-Only)", isOn: $midi.muteLocalAudio)
                Stepper("MIDI Channel: \(midi.channel)", value: $midi.channel, in: 1...16)
            } header: {
                Text("MIDI Controller Settings")
            }

            Section {
                Button {
                    midi.discoverWoodshedHosts()
                } label: {
                    HStack {
                        Image(systemName: "magnifyingglass")
                        Text(midi.isScanning ? "Scanning Wi-Fi for Woodshed..." : "Auto-Discover Woodshed on Wi-Fi")
                        Spacer()
                        if midi.isScanning {
                            ProgressView()
                        }
                    }
                }

                ForEach(midi.discoveredHosts) { host in
                    Button {
                        manualIpInput = host.ip
                        midi.connectWifi(host: host.ip, port: host.midi_port)
                    } label: {
                        HStack {
                            VStack(alignment: .leading) {
                                Text(host.host_name).bold()
                                Text("\(host.ip):\(host.midi_port)")
                                    .font(.caption.monospaced())
                                    .foregroundColor(.secondary)
                            }
                            Spacer()
                            if midi.wifiConnected && midi.wifiHost == host.ip {
                                Image(systemName: "checkmark.circle.fill").foregroundColor(.green)
                            }
                        }
                    }
                }

                HStack {
                    TextField("Computer IP (e.g. 192.168.1.42)", text: $manualIpInput)
                        .keyboardType(.decimalPad)
                        .autocorrectionDisabled()
                    Button(midi.wifiConnected ? "Reconnect" : "Connect") {
                        midi.connectWifi(host: manualIpInput, port: midi.wifiPort)
                    }
                    .buttonStyle(.borderedProminent)
                }

                if midi.wifiConnected {
                    Button("Disconnect Wi-Fi Bridge", role: .destructive) {
                        midi.disconnectWifi()
                    }
                }
            } header: {
                Text("Woodshed Wi-Fi Direct MIDI (UDP 5055)")
            } footer: {
                Text("Open Woodshed on your Mac → Inputs & Phone to see its IP address, or tap Auto-Discover on the same Wi-Fi network.")
            }

            Section {
                Toggle("CoreMIDI Output (USB / BLE / Network)", isOn: $midi.coreMidiEnabled)
                HStack {
                    Text("Apple Network RTP-MIDI")
                    Spacer()
                    Text(midi.rtpNetworkSessionActive ? "Active" : "Standby")
                        .foregroundColor(midi.rtpNetworkSessionActive ? .green : .secondary)
                }
                if midi.coreMidiDestinations.isEmpty {
                    Text("No USB/BLE MIDI destinations connected yet. Pair in macOS Audio MIDI Setup → Network, or connect via USB/Bluetooth.")
                        .font(.caption)
                        .foregroundColor(.secondary)
                } else {
                    ForEach(midi.coreMidiDestinations, id: \.self) { name in
                        Label(name, systemImage: "cable.connector")
                    }
                }
                Button("Refresh MIDI Devices") {
                    midi.refreshDestinations()
                }
            } header: {
                Text("Standard CoreMIDI Destinations")
            }
        }
        .navigationTitle("MIDI Out Pairing")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .navigationBarTrailing) {
                Button("Done") { showConnectionSheet = false }
            }
        }
    }

    private func pressNote(_ note: Int, sound: String = "Grand Piano") {
        guard !activeNotes.contains(note) else { return }
        activeNotes.insert(note)
        if !midi.muteLocalAudio {
            SoundPreview.shared.playMidi(note, instrument: sound)
        }
        midi.sendNoteOn(note: note)
    }

    private func releaseNote(_ note: Int) {
        guard activeNotes.contains(note) else { return }
        activeNotes.remove(note)
        midi.sendNoteOff(note: note)
    }
}
