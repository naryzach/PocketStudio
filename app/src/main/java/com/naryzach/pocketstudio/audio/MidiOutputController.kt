package com.naryzach.pocketstudio.audio

import android.content.Context
import android.media.midi.MidiDevice
import android.media.midi.MidiDeviceInfo
import android.media.midi.MidiInputPort
import android.media.midi.MidiManager
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.Executors

/** Pure MIDI 1.0 & Woodshed Wi-Fi UDP ("WSD1") packet encoder. */
object MidiOutputCodec {
    val WIFI_MAGIC = byteArrayOf(0x57, 0x53, 0x44, 0x31) // "WSD1"
    const val DEFAULT_WIFI_PORT = 5055
    const val DISCOVERY_PORT = 5056
    val DISCOVERY_PROBE = "WOODSHED_DISCOVER_V1".toByteArray(Charsets.UTF_8)

    fun noteOn(channelZeroBased: Int, note: Int, velocity: Int): ByteArray = byteArrayOf(
        (0x90 or (channelZeroBased and 0x0F)).toByte(),
        (note and 0x7F).toByte(),
        (velocity.coerceIn(1, 127) and 0x7F).toByte(),
    )

    fun noteOff(channelZeroBased: Int, note: Int): ByteArray = byteArrayOf(
        (0x80 or (channelZeroBased and 0x0F)).toByte(),
        (note and 0x7F).toByte(),
        0,
    )

    fun controlChange(channelZeroBased: Int, controller: Int, value: Int): ByteArray = byteArrayOf(
        (0xB0 or (channelZeroBased and 0x0F)).toByte(),
        (controller and 0x7F).toByte(),
        (value.coerceIn(0, 127) and 0x7F).toByte(),
    )

    fun pitchBend(channelZeroBased: Int, value: Int): ByteArray {
        val clamped = (value + 8192).coerceIn(0, 16383)
        val lsb = (clamped and 0x7F).toByte()
        val msb = ((clamped shr 7) and 0x7F).toByte()
        return byteArrayOf((0xE0 or (channelZeroBased and 0x0F)).toByte(), lsb, msb)
    }

    /** Wraps raw MIDI bytes in a Woodshed Wi-Fi UDP frame: `[4B "WSD1"][1B len][raw...]`. */
    fun wrapWifiFrame(rawMidi: ByteArray): ByteArray {
        val out = ByteArray(5 + rawMidi.size)
        System.arraycopy(WIFI_MAGIC, 0, out, 0, 4)
        out[4] = rawMidi.size.toByte()
        System.arraycopy(rawMidi, 0, out, 5, rawMidi.size)
        return out
    }
}

data class DiscoveredWoodshedHost(
    val hostName: String,
    val ip: String,
    val midiPort: Int,
)

data class MidiDeviceSummary(
    val id: Int,
    val name: String,
)

data class MidiOutState(
    val enabled: Boolean = false,
    val muteLocalAudio: Boolean = false,
    val channel: Int = 1, // 1..16
    val sustainOn: Boolean = false,
    val wifiHost: String = "",
    val wifiPort: Int = MidiOutputCodec.DEFAULT_WIFI_PORT,
    val wifiConnected: Boolean = false,
    val scanning: Boolean = false,
    val discoveredHosts: List<DiscoveredWoodshedHost> = emptyList(),
    val usbDevices: List<MidiDeviceSummary> = emptyList(),
    val connectedUsbDeviceName: String? = null,
    val packetsSent: Long = 0L,
    val lastEvent: String = "Off",
) {
    val isConnected: Boolean get() = enabled && (wifiConnected || connectedUsbDeviceName != null)
}

/**
 * Turns Pocket Studio on Android into a real-time MIDI output controller over:
 * 1. Android MidiManager (USB MIDI cable / Bluetooth LE MIDI / system virtual MIDI ports)
 * 2. Woodshed Wi-Fi Direct UDP MIDI (port 5055 + LAN auto-discovery on port 5056)
 */
class MidiOutputController(private val context: Context) {
    private val prefs = context.getSharedPreferences("pocketstudio_midi_out", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val txExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val midiManager: MidiManager? =
        context.getSystemService(Context.MIDI_SERVICE) as? MidiManager

    private val _state = MutableStateFlow(
        MidiOutState(
            wifiHost = prefs.getString("wifi_host", "") ?: "",
        )
    )
    val state: StateFlow<MidiOutState> = _state.asStateFlow()

    @Volatile private var udpSocket: DatagramSocket? = null
    @Volatile private var udpTargetAddr: InetAddress? = null
    @Volatile private var udpTargetPort: Int = MidiOutputCodec.DEFAULT_WIFI_PORT

    private var openDevice: MidiDevice? = null
    @Volatile private var openInputPort: MidiInputPort? = null

    init {
        refreshUsbDevices()
    }

    fun setEnabled(enabled: Boolean) {
        _state.update { it.copy(enabled = enabled, lastEvent = if (enabled) "MIDI Out Ready" else "Off") }
        if (enabled && _state.value.wifiHost.isNotBlank() && !_state.value.wifiConnected) {
            connectWifi(_state.value.wifiHost, _state.value.wifiPort)
        }
    }

    fun setMuteLocalAudio(mute: Boolean) {
        _state.update { it.copy(muteLocalAudio = mute) }
    }

    fun setChannel(channel: Int) {
        _state.update { it.copy(channel = channel.coerceIn(1, 16)) }
    }

    fun toggleSustain() {
        val next = !_state.value.sustainOn
        _state.update { it.copy(sustainOn = next) }
        sendControlChange(64, if (next) 127 else 0)
    }

    fun panicAllNotesOff() {
        _state.update { it.copy(sustainOn = false) }
        for (ch in 1..16) {
            sendControlChange(64, 0, channelOverride = ch)
            sendControlChange(123, 0, channelOverride = ch)
        }
        _state.update { it.copy(lastEvent = "All Notes Off") }
    }

    // ---- Android USB / BLE MIDI via MidiManager ----
    @Suppress("DEPRECATION")
    fun refreshUsbDevices() {
        val mgr = midiManager ?: return
        val devices = mgr.devices.filter { it.inputPortCount > 0 }.map { info ->
            val name = info.properties.getString(MidiDeviceInfo.PROPERTY_NAME)
                ?: info.properties.getString(MidiDeviceInfo.PROPERTY_PRODUCT)
                ?: "MIDI Device #${info.id}"
            MidiDeviceSummary(info.id, name)
        }
        _state.update { it.copy(usbDevices = devices) }
    }

    @Suppress("DEPRECATION")
    fun connectUsbDevice(deviceId: Int) {
        val mgr = midiManager ?: return
        val info = mgr.devices.firstOrNull { it.id == deviceId } ?: return
        val name = info.properties.getString(MidiDeviceInfo.PROPERTY_NAME) ?: "MIDI #$deviceId"
        disconnectUsbDevice()
        mgr.openDevice(info, { device ->
            if (device != null) {
                val port = device.openInputPort(0)
                if (port != null) {
                    openDevice = device
                    openInputPort = port
                    _state.update {
                        it.copy(
                            enabled = true,
                            connectedUsbDeviceName = name,
                            lastEvent = "USB MIDI: $name",
                        )
                    }
                } else {
                    runCatching { device.close() }
                }
            }
        }, mainHandler)
    }

    fun disconnectUsbDevice() {
        runCatching { openInputPort?.close() }
        runCatching { openDevice?.close() }
        openInputPort = null
        openDevice = null
        _state.update { it.copy(connectedUsbDeviceName = null) }
    }

    // ---- Woodshed Wi-Fi Direct UDP MIDI ----
    fun connectWifi(host: String, port: Int = MidiOutputCodec.DEFAULT_WIFI_PORT) {
        val clean = host.trim()
        prefs.edit().putString("wifi_host", clean).apply()
        if (clean.isEmpty()) {
            disconnectWifi()
            return
        }
        scope.launch {
            runCatching {
                val addr = InetAddress.getByName(clean)
                val sock = udpSocket ?: DatagramSocket().also { udpSocket = it }
                udpTargetAddr = addr
                udpTargetPort = port
                _state.update {
                    it.copy(
                        enabled = true,
                        wifiHost = clean,
                        wifiPort = port,
                        wifiConnected = true,
                        lastEvent = "Wi-Fi: $clean:$port",
                    )
                }
                // Warm-up check does not throw
                sock.isClosed
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        wifiConnected = false,
                        lastEvent = "Wi-Fi error: ${err.message ?: "unreachable"}",
                    )
                }
            }
        }
    }

    fun disconnectWifi() {
        udpTargetAddr = null
        runCatching { udpSocket?.close() }
        udpSocket = null
        _state.update { it.copy(wifiConnected = false, lastEvent = "Wi-Fi disconnected") }
    }

    fun discoverWoodshedHosts() {
        _state.update { it.copy(scanning = true, discoveredHosts = emptyList()) }
        scope.launch {
            val found = mutableListOf<DiscoveredWoodshedHost>()
            runCatching {
                DatagramSocket().use { sock ->
                    sock.broadcast = true
                    sock.soTimeout = 1300
                    val probe = MidiOutputCodec.DISCOVERY_PROBE
                    val broadcast = InetAddress.getByName("255.255.255.255")
                    sock.send(DatagramPacket(probe, probe.size, broadcast, MidiOutputCodec.DISCOVERY_PORT))

                    val buf = ByteArray(512)
                    repeat(6) {
                        val rx = DatagramPacket(buf, buf.size)
                        sock.receive(rx)
                        val json = JSONObject(String(rx.data, 0, rx.length, Charsets.UTF_8))
                        val hostName = json.optString("host_name", "Woodshed Computer")
                        val midiPort = json.optInt("midi_port", MidiOutputCodec.DEFAULT_WIFI_PORT)
                        val ip = rx.address.hostAddress ?: return@repeat
                        if (found.none { it.ip == ip && it.midiPort == midiPort }) {
                            found.add(DiscoveredWoodshedHost(hostName, ip, midiPort))
                        }
                    }
                }
            }
            _state.update { it.copy(scanning = false, discoveredHosts = found) }
            if (found.isNotEmpty() && !_state.value.wifiConnected) {
                connectWifi(found.first().ip, found.first().midiPort)
            }
        }
    }

    // ---- Real-Time MIDI Transmission ----
    fun noteOn(midi: Int, velocityFloat: Float = 0.85f, channelOverride: Int? = null) {
        val st = _state.value
        if (!st.enabled) return
        val ch = ((channelOverride ?: st.channel) - 1).coerceIn(0, 15)
        val vel = (velocityFloat * 127f).toInt().coerceIn(1, 127)
        dispatch(MidiOutputCodec.noteOn(ch, midi, vel), "NoteOn $midi (ch ${ch + 1})")
    }

    fun noteOff(midi: Int, channelOverride: Int? = null) {
        val st = _state.value
        if (!st.enabled) return
        val ch = ((channelOverride ?: st.channel) - 1).coerceIn(0, 15)
        dispatch(MidiOutputCodec.noteOff(ch, midi), "NoteOff $midi")
    }

    fun sendControlChange(controller: Int, value: Int, channelOverride: Int? = null) {
        val st = _state.value
        if (!st.enabled) return
        val ch = ((channelOverride ?: st.channel) - 1).coerceIn(0, 15)
        dispatch(MidiOutputCodec.controlChange(ch, controller, value), "CC$controller=$value")
    }

    fun sendPitchBend(value: Int, channelOverride: Int? = null) {
        val st = _state.value
        if (!st.enabled) return
        val ch = ((channelOverride ?: st.channel) - 1).coerceIn(0, 15)
        dispatch(MidiOutputCodec.pitchBend(ch, value), "Bend $value")
    }

    private fun dispatch(rawMidi: ByteArray, label: String) {
        // 1. Hardware USB / BLE MIDI port (direct, low-latency)
        openInputPort?.let { port ->
            runCatching { port.send(rawMidi, 0, rawMidi.size) }
        }

        // 2. Woodshed Wi-Fi Direct UDP
        val addr = udpTargetAddr
        val sock = udpSocket
        if (addr != null && sock != null && !sock.isClosed) {
            val frame = MidiOutputCodec.wrapWifiFrame(rawMidi)
            val port = udpTargetPort
            txExecutor.execute {
                runCatching {
                    sock.send(DatagramPacket(frame, frame.size, addr, port))
                }
            }
        }

        _state.update { it.copy(packetsSent = it.packetsSent + 1, lastEvent = label) }
    }
}
