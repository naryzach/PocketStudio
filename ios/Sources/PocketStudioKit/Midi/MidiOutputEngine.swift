import Foundation
#if canImport(CoreMIDI)
import CoreMIDI
#endif
#if canImport(Network)
import Network
#endif
#if canImport(Darwin)
import Darwin
#endif

/// Pure, testable MIDI 1.0 message & Woodshed Wi-Fi UDP ("WSD1") packet codec.
public enum MidiOutputPacket: Equatable, Sendable {
    public static let wifiMagic: [UInt8] = [0x57, 0x53, 0x44, 0x31] // "WSD1"
    public static let defaultWifiPort: UInt16 = 5055
    public static let discoveryPort: UInt16 = 5056
    public static let discoveryProbe = Data("WOODSHED_DISCOVER_V1".utf8)

    case noteOn(channel: UInt8, note: UInt8, velocity: UInt8)
    case noteOff(channel: UInt8, note: UInt8, velocity: UInt8)
    case controlChange(channel: UInt8, controller: UInt8, value: UInt8)
    case pitchBend(channel: UInt8, value: Int16) // -8192...8191
    case programChange(channel: UInt8, program: UInt8)

    public var rawBytes: [UInt8] {
        switch self {
        case let .noteOn(ch, note, vel):
            return [0x90 | (ch & 0x0F), note & 0x7F, vel & 0x7F]
        case let .noteOff(ch, note, vel):
            return [0x80 | (ch & 0x0F), note & 0x7F, vel & 0x7F]
        case let .controlChange(ch, cc, val):
            return [0xB0 | (ch & 0x0F), cc & 0x7F, val & 0x7F]
        case let .pitchBend(ch, val):
            let clamped = max(0, min(16383, Int(val) + 8192))
            let lsb = UInt8(clamped & 0x7F)
            let msb = UInt8((clamped >> 7) & 0x7F)
            return [0xE0 | (ch & 0x0F), lsb, msb]
        case let .programChange(ch, prog):
            return [0xC0 | (ch & 0x0F), prog & 0x7F]
        }
    }

    /// Framed packet for Woodshed Wi-Fi UDP bridge: `[4B "WSD1"][1B len][raw MIDI bytes]`.
    public var wifiFrameData: Data {
        let raw = rawBytes
        var out = Data(capacity: 5 + raw.count)
        out.append(contentsOf: Self.wifiMagic)
        out.append(UInt8(raw.count))
        out.append(contentsOf: raw)
        return out
    }
}

public struct DiscoveredMidiHost: Identifiable, Equatable, Codable, Sendable {
    public var id: String { "\(ip):\(midi_port)" }
    public let app: String
    public let host_name: String
    public let midi_port: UInt16
    public var ip: String

    enum CodingKeys: String, CodingKey {
        case app, host_name, midi_port
    }

    public init(app: String, host_name: String, midi_port: UInt16, ip: String) {
        self.app = app
        self.host_name = host_name
        self.midi_port = midi_port
        self.ip = ip
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.app = try c.decode(String.self, forKey: .app)
        self.host_name = try c.decode(String.self, forKey: .host_name)
        self.midi_port = try c.decode(UInt16.self, forKey: .midi_port)
        self.ip = ""
    }
}

/// Real-time MIDI Output engine turning PocketStudio into a hardware-grade iOS MIDI controller:
/// - Apple CoreMIDI (Network RTP-MIDI session + USB / Bluetooth MIDI destinations)
/// - Woodshed Wi-Fi Direct UDP MIDI (sub-5ms LAN streaming with 1-tap auto-discovery)
@MainActor
public final class MidiOutputEngine: ObservableObject {
    public static let shared = MidiOutputEngine()

    /// Notes that sound when it is switched off would go on sounding.
    @Published public var isEnabled: Bool = true {
        willSet { if isEnabled, !newValue { panicAllNotesOff() } }
    }
    @Published public var muteLocalAudio: Bool = false
    @Published public var channel: Int = 1 // 1..16 display (0..15 wire)
    @Published public var velocity: Int = 105
    @Published public var sustainOn: Bool = false

    @Published public var coreMidiEnabled: Bool = true
    @Published public var coreMidiDestinations: [String] = []
    @Published public var rtpNetworkSessionActive: Bool = false

    @Published public var wifiHost: String = ""
    @Published public var wifiPort: UInt16 = MidiOutputPacket.defaultWifiPort
    @Published public var wifiConnected: Bool = false
    @Published public var isScanning: Bool = false
    @Published public var discoveredHosts: [DiscoveredMidiHost] = []
    @Published public private(set) var scanProblem: String?

    @Published public var packetsSent: Int = 0
    @Published public var lastSentSummary: String = "Ready"

    /// Whether anything listens to what is played.
    public var hasReceiver: Bool { isEnabled && (wifiConnected || (coreMidiEnabled && !coreMidiDestinations.isEmpty)) }

    /// On which channel each note was started, because it has to end there, even if another one is chosen meanwhile.
    private var sounding: [Int: UInt8] = [:]

    private static let networkKey = "pocketstudio.midi.network"

    #if canImport(CoreMIDI)
    private var midiClient: MIDIClientRef = 0
    private var outputPort: MIDIPortRef = 0
    #endif

    #if canImport(Network)
    private var udpConnection: NWConnection?
    private let netQueue = DispatchQueue(label: "com.ryangustafson.pocketstudio.midi.udp", qos: .userInteractive)
    #endif

    private init() {
        setupCoreMidi()
        if let saved = UserDefaults.standard.string(forKey: "pocketstudio.midi.wifiHost"), !saved.isEmpty {
            wifiHost = saved
            connectWifi(host: saved, port: wifiPort)
        }
    }

    // MARK: - CoreMIDI (RTP-MIDI Network Session + USB / BLE MIDI)
    public func setupCoreMidi() {
        #if canImport(CoreMIDI)
        // Only for those who have used it before: iOS asks whether the app may use the network, and nobody expects that from a piano.
        if UserDefaults.standard.bool(forKey: Self.networkKey) { setNetworkSession(true) }

        if midiClient == 0 {
            let status = MIDIClientCreateWithBlock("PocketStudio MIDI Out" as CFString, &midiClient) { [weak self] _ in
                Task { @MainActor in
                    self?.refreshDestinations()
                }
            }
            if status == noErr {
                MIDIOutputPortCreate(midiClient, "PocketStudio Output" as CFString, &outputPort)
            }
        }
        refreshDestinations()
        #endif
    }

    /// The controller was opened: from now on Macs in the network may connect, unless the user has switched that off.
    public func controllerOpened() {
        if UserDefaults.standard.object(forKey: Self.networkKey) == nil { setNetworkSession(true) }
        refreshDestinations()
    }

    /// MIDI over the network, the way Macs do it.
    public func setNetworkSession(_ on: Bool) {
        UserDefaults.standard.set(on, forKey: Self.networkKey)
        #if canImport(CoreMIDI) && os(iOS)
        let session = MIDINetworkSession.default()
        session.connectionPolicy = on ? .anyone : .noOne
        session.isEnabled = on
        rtpNetworkSessionActive = session.isEnabled
        refreshDestinations()
        #endif
    }

    public func refreshDestinations() {
        #if canImport(CoreMIDI)
        let count = MIDIGetNumberOfDestinations()
        var names: [String] = []
        for i in 0..<count {
            let dest = MIDIGetDestination(i)
            var cfName: Unmanaged<CFString>?
            if MIDIObjectGetStringProperty(dest, kMIDIPropertyDisplayName, &cfName) == noErr,
               let name = cfName?.takeRetainedValue() as String? {
                names.append(name)
            } else {
                names.append("MIDI Destination #\(i + 1)")
            }
        }
        coreMidiDestinations = names
        #endif
    }

    // MARK: - Woodshed Wi-Fi Direct UDP MIDI
    public func connectWifi(host: String, port: UInt16 = MidiOutputPacket.defaultWifiPort) {
        let trimmed = host.trimmingCharacters(in: .whitespacesAndNewlines)
        wifiHost = trimmed
        wifiPort = port
        UserDefaults.standard.set(trimmed, forKey: "pocketstudio.midi.wifiHost")

        #if canImport(Network)
        udpConnection?.cancel()
        udpConnection = nil
        wifiConnected = false

        guard !trimmed.isEmpty, let nwPort = NWEndpoint.Port(rawValue: port) else { return }
        let conn = NWConnection(host: NWEndpoint.Host(trimmed), port: nwPort, using: .udp)
        conn.stateUpdateHandler = { [weak self, weak conn] state in
            Task { @MainActor in
                // The connection before this one may still report that it has ended.
                guard let conn, self?.udpConnection === conn else { return }
                switch state {
                case .ready:
                    self?.wifiConnected = true
                    self?.lastSentSummary = "Wi-Fi MIDI linked to \(trimmed):\(port)"
                case .failed, .cancelled:
                    self?.wifiConnected = false
                default:
                    break
                }
            }
        }
        udpConnection = conn
        conn.start(queue: netQueue)
        #endif
    }

    public func disconnectWifi() {
        #if canImport(Network)
        udpConnection?.cancel()
        udpConnection = nil
        #endif
        wifiConnected = false
        lastSentSummary = "Wi-Fi MIDI disconnected"
    }

    /// The other addresses in the network of `address`, at most 254 of them.
    nonisolated static func neighbors(of address: UInt32, mask: UInt32) -> [UInt32] {
        let mask = max(mask, 0xFFFF_FF00)
        let first = address & mask
        let last = first | ~mask
        guard last - first > 1 else { return [] }
        return ((first + 1)..<last).filter { $0 != address }
    }

    #if canImport(Darwin)
    /// The Wi-Fi (or cable) networks the phone is in.
    nonisolated private static func ownNetworks() -> [(address: UInt32, mask: UInt32)] {
        var list: UnsafeMutablePointer<ifaddrs>?
        guard getifaddrs(&list) == 0 else { return [] }
        defer { freeifaddrs(list) }
        func value(_ pointer: UnsafeMutablePointer<sockaddr>) -> UInt32 {
            pointer.withMemoryRebound(to: sockaddr_in.self, capacity: 1) { UInt32(bigEndian: $0.pointee.sin_addr.s_addr) }
        }
        var found: [(address: UInt32, mask: UInt32)] = []
        var next = list
        while let entry = next {
            next = entry.pointee.ifa_next
            guard String(cString: entry.pointee.ifa_name).hasPrefix("en"),
                  let address = entry.pointee.ifa_addr, address.pointee.sa_family == sa_family_t(AF_INET),
                  let mask = entry.pointee.ifa_netmask else { continue }
            found.append((value(address), value(mask)))
        }
        return found
    }
    #endif

    /// Asks the computers in the Wi-Fi whether Woodshed runs on them.
    public func discoverWoodshedHosts() {
        guard !isScanning else { return }
        isScanning = true
        scanProblem = nil
        discoveredHosts = []
        let probeData = MidiOutputPacket.discoveryProbe
        let discoveryPort = MidiOutputPacket.discoveryPort

        DispatchQueue.global(qos: .userInitiated).async {
            var found: [DiscoveredMidiHost] = []
            #if canImport(Darwin)
            let fd = socket(AF_INET, SOCK_DGRAM, IPPROTO_UDP)
            if fd >= 0 {
                defer { close(fd) }
                var yes: Int32 = 1
                setsockopt(fd, SOL_SOCKET, SO_BROADCAST, &yes, socklen_t(MemoryLayout<Int32>.size))
                var tv = timeval(tv_sec: 1, tv_usec: 200_000)
                setsockopt(fd, SOL_SOCKET, SO_RCVTIMEO, &tv, socklen_t(MemoryLayout<timeval>.size))

                func ask(_ address: UInt32) {
                    var dest = sockaddr_in()
                    dest.sin_len = UInt8(MemoryLayout<sockaddr_in>.size)
                    dest.sin_family = sa_family_t(AF_INET)
                    dest.sin_port = discoveryPort.bigEndian
                    dest.sin_addr = in_addr(s_addr: address.bigEndian)
                    _ = probeData.withUnsafeBytes { rawBuf in
                        withUnsafePointer(to: &dest) { ptr in
                            ptr.withMemoryRebound(to: sockaddr.self, capacity: 1) { sa in
                                sendto(fd, rawBuf.baseAddress, probeData.count, 0, sa, socklen_t(MemoryLayout<sockaddr_in>.size))
                            }
                        }
                    }
                }
                // One call to everybody. iPhones only send that with a special permission from Apple, so each one is asked, too.
                ask(0xFFFF_FFFF)
                for network in Self.ownNetworks() {
                    for address in Self.neighbors(of: network.address, mask: network.mask) { ask(address) }
                }

                var rxBuf = [UInt8](repeating: 0, count: 512)
                var fromAddr = sockaddr_in()
                var fromLen = socklen_t(MemoryLayout<sockaddr_in>.size)
                for _ in 0..<6 {
                    let n = withUnsafeMutablePointer(to: &fromAddr) { ptr in
                        ptr.withMemoryRebound(to: sockaddr.self, capacity: 1) { sa in
                            recvfrom(fd, &rxBuf, rxBuf.count, 0, sa, &fromLen)
                        }
                    }
                    if n <= 0 { break }
                    var ipChars = [CChar](repeating: 0, count: Int(INET_ADDRSTRLEN))
                    var addrCopy = fromAddr.sin_addr
                    inet_ntop(AF_INET, &addrCopy, &ipChars, socklen_t(INET_ADDRSTRLEN))
                    let ipStr = String(cString: ipChars)
                    let payload = Data(rxBuf[0..<n])
                    if var reply = try? JSONDecoder().decode(DiscoveredMidiHost.self, from: payload) {
                        reply.ip = ipStr
                        if !found.contains(where: { $0.id == reply.id }) {
                            found.append(reply)
                        }
                    }
                }
            }
            #endif

            Task { @MainActor in
                self.discoveredHosts = found
                self.isScanning = false
                if found.isEmpty {
                    self.scanProblem = "No computer answered. Woodshed has to be open on it, in the same Wi-Fi, and iOS has to allow Pocket Studio the local network (Settings app, Privacy)."
                }
                if let first = found.first, !self.wifiConnected {
                    self.connectWifi(host: first.ip, port: first.midi_port)
                }
            }
        }
    }

    // MARK: - Sending MIDI Events
    public func sendNoteOn(note: Int, velocity overrideVel: Int? = nil, channel overrideCh: Int? = nil) {
        guard isEnabled else { return }
        let ch = UInt8(max(0, min(15, (overrideCh ?? channel) - 1)))
        let n = UInt8(max(0, min(127, note)))
        let v = UInt8(max(1, min(127, overrideVel ?? velocity)))
        sounding[Self.key(note, overrideCh)] = ch
        send(.noteOn(channel: ch, note: n, velocity: v), label: "NoteOn \(n) (ch \(ch + 1))")
    }

    private static func key(_ note: Int, _ channel: Int?) -> Int { (channel ?? 0) * 1000 + note }

    public func sendNoteOff(note: Int, channel overrideCh: Int? = nil) {
        guard isEnabled, let ch = sounding.removeValue(forKey: Self.key(note, overrideCh)) else { return }
        let n = UInt8(max(0, min(127, note)))
        send(.noteOff(channel: ch, note: n, velocity: 0), label: "NoteOff \(n)")
    }

    public func sendCC(controller: UInt8, value: UInt8, channel overrideCh: Int? = nil) {
        guard isEnabled else { return }
        let ch = UInt8(max(0, min(15, (overrideCh ?? channel) - 1)))
        send(.controlChange(channel: ch, controller: controller, value: value), label: "CC\(controller)=\(value)")
    }

    public func sendPitchBend(_ value: Int16, channel overrideCh: Int? = nil) {
        guard isEnabled else { return }
        let ch = UInt8(max(0, min(15, (overrideCh ?? channel) - 1)))
        send(.pitchBend(channel: ch, value: value), label: "Bend \(value)")
    }

    public func toggleSustain() {
        sustainOn.toggle()
        sendCC(controller: 64, value: sustainOn ? 127 : 0)
    }

    public func panicAllNotesOff() {
        sustainOn = false
        sounding.removeAll()
        for ch in 1...16 {
            sendCC(controller: 64, value: 0, channel: ch)
            sendCC(controller: 123, value: 0, channel: ch)
        }
        lastSentSummary = "All Notes Off sent"
    }

    private func send(_ packet: MidiOutputPacket, label: String) {
        let raw = packet.rawBytes

        // 1. Send over Apple CoreMIDI to all connected destinations (Network RTP-MIDI, USB, BLE)
        #if canImport(CoreMIDI)
        if coreMidiEnabled && outputPort != 0 {
            let count = MIDIGetNumberOfDestinations()
            if count > 0 {
                var pktList = MIDIPacketList()
                let pkt = MIDIPacketListInit(&pktList)
                _ = MIDIPacketListAdd(&pktList, MemoryLayout<MIDIPacketList>.size, pkt, 0, raw.count, raw)
                for i in 0..<count {
                    MIDISend(outputPort, MIDIGetDestination(i), &pktList)
                }
            }
        }
        #endif

        // 2. Send over Woodshed Wi-Fi Direct UDP
        #if canImport(Network)
        if let conn = udpConnection, wifiConnected {
            let data = packet.wifiFrameData
            conn.send(content: data, completion: .idempotent)
        }
        #endif

        packetsSent += 1
        lastSentSummary = label
    }
}
