@file:OptIn(ExperimentalMaterial3Api::class)

package com.naryzach.pocketstudio.ui.piano

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.naryzach.pocketstudio.audio.MidiOutputController

/** Bottom sheet allowing the user to pair Pocket Studio (Android) as a Wi-Fi or USB MIDI output controller. */
@Composable
fun MidiOutSheet(controller: MidiOutputController, onDismiss: () -> Unit) {
    val state by controller.state.collectAsStateWithLifecycle()
    var ipInput by remember(state.wifiHost) { mutableStateOf(state.wifiHost) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Phone MIDI Controller Output",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                "Stream Piano & Drum Kit presses over Wi-Fi to Woodshed (or via USB MIDI cable to any DAW).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Enable MIDI Output", style = MaterialTheme.typography.bodyLarge)
                Switch(checked = state.enabled, onCheckedChange = controller::setEnabled)
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Mute Phone Synth", style = MaterialTheme.typography.bodyLarge)
                    Text("Use phone as a silent controller for computer audio", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = state.muteLocalAudio, onCheckedChange = controller::setMuteLocalAudio)
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Channel ${state.channel}", fontWeight = FontWeight.SemiBold)
                OutlinedButton(onClick = { controller.setChannel(state.channel - 1) }) { Text("-") }
                OutlinedButton(onClick = { controller.setChannel(state.channel + 1) }) { Text("+") }
                Spacer(Modifier.weight(1f))
                FilledTonalButton(onClick = controller::toggleSustain) {
                    Text(if (state.sustainOn) "Sustain ON" else "Sustain")
                }
                OutlinedButton(onClick = controller::panicAllNotesOff) { Text("All Off") }
            }

            HorizontalDivider()

            Text("Wi-Fi Direct MIDI (Woodshed UDP 5055)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = controller::discoverWoodshedHosts, enabled = !state.scanning) {
                    Text(if (state.scanning) "Scanning..." else "Auto-Discover Woodshed")
                }
                if (state.wifiConnected) {
                    OutlinedButton(onClick = controller::disconnectWifi) { Text("Disconnect") }
                }
            }

            state.discoveredHosts.forEach { host ->
                FilledTonalButton(
                    onClick = {
                        ipInput = host.ip
                        controller.connectWifi(host.ip, host.midiPort)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Connect: ${host.hostName} (${host.ip}:${host.midiPort})")
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = ipInput,
                    onValueChange = { ipInput = it },
                    label = { Text("Computer IP Address") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Button(onClick = { controller.connectWifi(ipInput) }) {
                    Text(if (state.wifiConnected) "Link" else "Connect")
                }
            }

            HorizontalDivider()

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("USB / Bluetooth MIDI Devices", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                OutlinedButton(onClick = controller::refreshUsbDevices) { Text("Scan") }
            }
            if (state.usbDevices.isEmpty()) {
                Text(
                    "No USB/BLE MIDI receivers detected. Plug in USB and switch Android USB mode to MIDI to connect directly to a computer or DAW.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                state.usbDevices.forEach { dev ->
                    FilledTonalButton(
                        onClick = { controller.connectUsbDevice(dev.id) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        val active = state.connectedUsbDeviceName == dev.name
                        Text(if (active) "Connected: ${dev.name}" else "Connect: ${dev.name}")
                    }
                }
            }

            Text(
                "Status: ${state.lastEvent} · Packets TX: ${state.packetsSent}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}
