import SwiftUI
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

/// Plays an instrument on a computer, with the phone as its keys.
public struct MidiControllerView: View {
    @Environment(\.dismiss) var dismiss
    @Environment(\.studioPalette) private var palette
    @ObservedObject private var midi = MidiOutputEngine.shared

    enum Surface: String, CaseIterable {
        case piano = "Piano"
        case guitar = "Guitar"
        case drums = "Drums"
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
        ("E5", [40, 47, 52])
    ]

    private let isSheet: Bool

    public init(isSheet: Bool = false) { self.isSheet = isSheet }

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
            case .piano: pianoControllerSurface
            case .guitar: guitarControllerSurface
            case .drums: drumControllerSurface
            }

            Spacer(minLength: 8)
        }
        .background(palette.background.ignoresSafeArea())
        .navigationTitle("MIDI controller")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            if isSheet {
                ToolbarItem(placement: .navigationBarLeading) { Button("Close") { dismiss() } }
            }
            ToolbarItem(placement: .navigationBarTrailing) {
                Button {
                    showConnectionSheet = true
                } label: {
                    HStack(spacing: 5) {
                        SwiftUI.Circle()
                            .fill(midi.hasReceiver ? palette.good : palette.warn)
                            .frame(width: 8, height: 8)
                        Text("Connect")
                            .font(.subheadline.weight(.semibold))
                    }
                }
            }
        }
        .sheet(isPresented: $showConnectionSheet) {
            NavigationStack { connectionSetupSheet }
        }
        .onAppear {
            manualIpInput = midi.wifiHost
            midi.controllerOpened()
        }
        // Nothing may go on sounding on the computer.
        .onDisappear { silence() }
        .onChange(of: surface) { _ in silence() }
    }

    private var statusHeaderBar: some View {
        HStack(spacing: 10) {
            Button {
                showConnectionSheet = true
            } label: {
                HStack(spacing: 6) {
                    Image(systemName: "antenna.radiowaves.left.and.right")
                        .foregroundColor(midi.wifiConnected ? palette.good : palette.primary)
                    VStack(alignment: .leading, spacing: 1) {
                        Text(midi.wifiConnected ? "Woodshed: \(midi.wifiHost)" : midi.coreMidiDestinations.first ?? "No device")
                            .font(.subheadline.weight(.bold))
                            .foregroundColor(palette.onSurface)
                            .lineLimit(1)
                        Text(midi.hasReceiver ? "Channel \(midi.channel) · \(midi.packetsSent) sent" : "Tap to connect")
                            .font(.caption)
                            .foregroundColor(palette.onSurfaceVariant)
                            .lineLimit(1)
                            .minimumScaleFactor(0.75)
                    }
                }
                .padding(.horizontal, 10)
                .padding(.vertical, 6)
                .background(palette.surfaceContainerLow)
                .clipShape(RoundedRectangle(cornerRadius: StudioRadius.sm, style: .continuous))
            }
            .buttonStyle(.plain)

            Spacer()

            Button { midi.muteLocalAudio.toggle() } label: {
                Image(systemName: midi.muteLocalAudio ? "speaker.slash.fill" : "speaker.wave.2.fill")
                    .font(.subheadline)
                    .frame(width: 38, height: 36)
                    .background(midi.muteLocalAudio ? palette.warn.opacity(0.22) : palette.surfaceContainerHigh)
                    .foregroundColor(midi.muteLocalAudio ? palette.warn : palette.onSurface)
                    .clipShape(RoundedRectangle(cornerRadius: 8))
            }
            .accessibilityLabel("Sound of the phone")
            .accessibilityValue(midi.muteLocalAudio ? "Off" : "On")

            Button { midi.toggleSustain() } label: {
                Text("Sustain")
                    .font(.caption.weight(.bold))
                    .padding(.horizontal, 9)
                    .frame(minHeight: 36)
                    .background(midi.sustainOn ? palette.primary : palette.surfaceContainerHigh)
                    .foregroundColor(midi.sustainOn ? palette.onPrimary : palette.onSurface)
                    .clipShape(RoundedRectangle(cornerRadius: 8))
            }
            .accessibilityAddTraits(midi.sustainOn ? .isSelected : [])

            Button {
                silence()
            } label: {
                Text("Silence")
                    .font(.caption.weight(.bold))
                    .padding(.horizontal, 9)
                    .frame(minHeight: 36)
                    .background(palette.recordContainer)
                    .foregroundColor(palette.record)
                    .clipShape(RoundedRectangle(cornerRadius: 8))
            }
        }
        .padding(.horizontal, 16)
        .padding(.top, 6)
    }

    private var pianoControllerSurface: some View {
        VStack(spacing: 12) {
            HStack(spacing: 12) {
                HStack(spacing: 6) {
                    Button { if octaveShift > -2 { octaveShift -= 1 } } label: { Image(systemName: "chevron.left") }
                        .buttonStyle(.bordered)
                        .accessibilityLabel("Octave down")
                    Text("From C\(3 + octaveShift)")
                        .font(.subheadline.monospacedDigit())
                        .foregroundColor(palette.onSurface)
                        .fixedSize()
                    Button { if octaveShift < 2 { octaveShift += 1 } } label: { Image(systemName: "chevron.right") }
                        .buttonStyle(.bordered)
                        .accessibilityLabel("Octave up")
                }
                Spacer()
                VStack(alignment: .trailing, spacing: 2) {
                    Text("Loudness \(midi.velocity)")
                        .font(.caption.monospacedDigit())
                        .foregroundColor(palette.onSurfaceVariant)
                    Slider(value: Binding(
                        get: { Double(midi.velocity) },
                        set: { midi.velocity = Int($0) }
                    ), in: 20...127, step: 1)
                    .frame(width: 110)
                    .tint(palette.primary)
                    .accessibilityLabel("Loudness")
                }
            }
            .padding(.horizontal, 16)

            HStack(spacing: 16) {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Pitch bend").font(.caption).foregroundColor(palette.onSurfaceVariant)
                    Slider(value: $pitchBendValue, in: -8192...8191, onEditingChanged: { editing in
                        if !editing {
                            pitchBendValue = 0
                            midi.sendPitchBend(0)
                        }
                    })
                    .tint(palette.primary)
                    .accessibilityLabel("Pitch bend")
                    .onChange(of: pitchBendValue) { newVal in midi.sendPitchBend(Int16(newVal)) }
                }
                VStack(alignment: .leading, spacing: 2) {
                    Text("Modulation").font(.caption).foregroundColor(palette.onSurfaceVariant)
                    Slider(value: $modWheelValue, in: 0...127)
                        .tint(palette.primary)
                        .accessibilityLabel("Modulation")
                        .onChange(of: modWheelValue) { newVal in midi.sendCC(controller: 1, value: UInt8(newVal)) }
                }
            }
            .padding(.horizontal, 16)

            KeyboardView(lowest: 48 + octaveShift * 12, down: activeNotes, onDown: pressNote, onUp: releaseNote)
                .frame(maxHeight: 300)
                .padding(.horizontal, 10)
        }
    }

    private var guitarControllerSurface: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Text("Chords, as long as you hold them")
                    .font(.subheadline.weight(.semibold)).foregroundColor(palette.onSurfaceVariant)
                    .padding(.horizontal, 16)

                LazyVGrid(columns: [GridItem(.adaptive(minimum: 74), spacing: 10)], spacing: 10) {
                    ForEach(chordPads.indices, id: \.self) { index in
                        let pad = chordPads[index]
                        let isDown = activeChordName == pad.name
                        Text(pad.name).font(.title3.weight(.bold))
                            .foregroundColor(isDown ? palette.onPrimary : palette.onSurface)
                        .frame(maxWidth: .infinity, minHeight: 62)
                        .background(isDown ? palette.primary : palette.surfaceContainerLow)
                        .clipShape(RoundedRectangle(cornerRadius: StudioRadius.sm, style: .continuous))
                        .played(index, name: "Chord \(pad.name)", onDown: { _ in
                            silenceChord()
                            activeChordName = pad.name
                            pad.notes.forEach(pressNote)
                        }, onUp: { _ in
                            if activeChordName == pad.name { silenceChord() }
                        })
                    }
                }
                .padding(.horizontal, 16)

                Text("Strings, up to the seventh fret")
                    .font(.subheadline.weight(.semibold)).foregroundColor(palette.onSurfaceVariant)
                    .padding(.horizontal, 16)

                let openMidis = [64, 59, 55, 50, 45, 40]
                let names = ["e", "B", "G", "D", "A", "E"]
                VStack(spacing: 6) {
                    ForEach(0..<6, id: \.self) { row in
                        HStack(spacing: 4) {
                            Text(names[row])
                                .font(.caption.monospaced().weight(.bold))
                                .frame(width: 18)
                                .foregroundColor(palette.primary)
                            ForEach(0...7, id: \.self) { fret in
                                let note = openMidis[row] + fret
                                let isDown = activeNotes.contains(note)
                                Text("\(fret)")
                                    .font(.caption.monospacedDigit().weight(.bold))
                                    .frame(maxWidth: .infinity, minHeight: 40)
                                    .background(isDown ? palette.primary : palette.surfaceContainerLow)
                                    .foregroundColor(isDown ? palette.onPrimary : palette.onSurface)
                                    .clipShape(RoundedRectangle(cornerRadius: 6))
                                    .played(note, name: "\(names[row]) string, fret \(fret)", onDown: pressNote, onUp: releaseNote)
                            }
                        }
                    }
                }
                .padding(.horizontal, 16)
            }
        }
    }

    private var drumControllerSurface: some View {
        VStack(spacing: 12) {
            Text("Drums are always sent on channel 10.")
                .font(.subheadline)
                .foregroundColor(palette.onSurfaceVariant)

            HStack(spacing: 10) { ForEach(DrumKit.top) { midiDrumPad($0) } }.padding(.horizontal, 16)
            HStack(spacing: 10) { ForEach(DrumKit.bottom) { midiDrumPad($0) } }.padding(.horizontal, 16)
        }
    }

    private func midiDrumPad(_ pad: DrumKit.Pad) -> some View {
        let isDown = activeNotes.contains(pad.midi)
        return VStack(spacing: 4) {
            Text(pad.label).font(.caption.weight(.bold)).lineLimit(2).multilineTextAlignment(.center)
                .foregroundColor(isDown ? palette.onPrimary : palette.onSurface)
            Text("Note \(pad.midi)").font(.caption2)
                .foregroundColor(isDown ? palette.onPrimary.opacity(0.8) : palette.onSurfaceVariant)
        }
        .frame(maxWidth: .infinity, minHeight: 84)
        .background(isDown ? palette.primary : palette.surfaceContainerLow)
        .clipShape(RoundedRectangle(cornerRadius: StudioRadius.md, style: .continuous))
        .played(pad.midi, name: pad.label, onDown: { note in
            guard activeNotes.insert(note).inserted else { return }
            if !midi.muteLocalAudio { SoundPreview.shared.playDrum(note) }
            midi.sendNoteOn(note: note, channel: 10)
        }, onUp: { note in
            guard activeNotes.remove(note) != nil else { return }
            midi.sendNoteOff(note: note, channel: 10)
        })
    }

    private var connectionSetupSheet: some View {
        Form {
            Section {
                Toggle("Send MIDI", isOn: $midi.isEnabled)
                Toggle("Keep the phone silent", isOn: $midi.muteLocalAudio)
                Stepper("Channel \(midi.channel)", value: $midi.channel, in: 1...16)
            }

            Section {
                Button { midi.discoverWoodshedHosts() } label: {
                    HStack {
                        Image(systemName: "magnifyingglass")
                        Text(midi.isScanning ? "Searching…" : "Search for Woodshed")
                        Spacer()
                        if midi.isScanning { ProgressView() }
                    }
                }
                .disabled(midi.isScanning)

                if let problem = midi.scanProblem {
                    Text(problem).font(.subheadline).foregroundColor(.secondary)
                }

                ForEach(midi.discoveredHosts) { host in
                    Button {
                        manualIpInput = host.ip
                        midi.connectWifi(host: host.ip, port: host.midi_port)
                    } label: {
                        HStack {
                            VStack(alignment: .leading) {
                                Text(host.host_name).bold()
                                Text("\(host.ip):\(host.midi_port)").font(.caption.monospaced()).foregroundColor(.secondary)
                            }
                            Spacer()
                            if midi.wifiConnected && midi.wifiHost == host.ip {
                                Image(systemName: "checkmark.circle.fill").foregroundColor(palette.good)
                            }
                        }
                    }
                }

                HStack {
                    TextField("Address, such as 192.168.1.42", text: $manualIpInput)
                        // Not the pad with the digits: in many countries it has a comma instead of the dot.
                        .keyboardType(.numbersAndPunctuation)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .accessibilityLabel("Address of the computer")
                    Button(midi.wifiConnected ? "Reconnect" : "Connect") {
                        midi.connectWifi(host: manualIpInput, port: midi.wifiPort)
                    }
                    .buttonStyle(.borderedProminent)
                    .disabled(manualIpInput.trimmingCharacters(in: .whitespaces).isEmpty)
                }

                if midi.wifiConnected {
                    Button("Disconnect", role: .destructive) { midi.disconnectWifi() }
                }
            } header: {
                Text("Woodshed, over Wi-Fi")
            } footer: {
                Text("Woodshed shows the address of the computer under Inputs & Phone. Both have to be in the same Wi-Fi.")
            }

            Section("Other MIDI devices") {
                Toggle("Send to MIDI devices", isOn: $midi.coreMidiEnabled)
                Toggle("Let Macs connect over the network", isOn: Binding(
                    get: { midi.rtpNetworkSessionActive },
                    set: { midi.setNetworkSession($0) }
                ))
                if midi.coreMidiDestinations.isEmpty {
                    Text("None is connected, by cable, Bluetooth or network.")
                        .font(.subheadline).foregroundColor(.secondary)
                } else {
                    ForEach(midi.coreMidiDestinations, id: \.self) { name in
                        Label(name, systemImage: "cable.connector")
                    }
                }
                Button("Look again") { midi.refreshDestinations() }
            }
        }
        .navigationTitle("Connect")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .navigationBarTrailing) {
                Button("Done") { showConnectionSheet = false }
            }
        }
    }

    private func silence() {
        silenceChord()
        activeNotes.removeAll()
        midi.panicAllNotesOff()
    }

    private func silenceChord() {
        guard let name = activeChordName else { return }
        activeChordName = nil
        chordPads.first { $0.name == name }?.notes.forEach(releaseNote)
    }

    private func pressNote(_ note: Int) {
        guard !activeNotes.contains(note) else { return }
        activeNotes.insert(note)
        if !midi.muteLocalAudio { SoundPreview.shared.playMidi(note, sound: .grand) }
        midi.sendNoteOn(note: note)
    }

    private func releaseNote(_ note: Int) {
        guard activeNotes.contains(note) else { return }
        activeNotes.remove(note)
        midi.sendNoteOff(note: note)
    }
}
