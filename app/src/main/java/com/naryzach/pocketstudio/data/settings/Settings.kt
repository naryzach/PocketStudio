package com.naryzach.pocketstudio.data.settings

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

enum class ThemeMode { SYSTEM, LIGHT, DARK }

enum class AutoBackup(val label: String) {
    OFF("Only when I tap Back up"),
    AFTER_RECORDING("Soon after I record or edit"),
    DAILY("Once a day"),
}

/** A backup folder picked with the system file picker: covers Google Drive, Dropbox, OneDrive and mounted NAS shares. */
@Serializable
data class FolderTarget(
    val enabled: Boolean = false,
    val uri: String = "",
    val label: String = "",
    val lastAt: Long = 0,
    val lastOk: Boolean = false,
    val lastMessage: String = "",
) {
    val isActive get() = enabled && uri.isNotBlank()
}

/** A WebDAV server: Synology, QNAP, TrueNAS, Unraid, OpenMediaVault, Nextcloud ... The password is kept in [SecretStore]. */
@Serializable
data class WebDavTarget(
    val enabled: Boolean = false,
    val url: String = "",
    val user: String = "",
    val folder: String = "PocketStudio",
    val trustedCertSha256: String = "",
    val lastAt: Long = 0,
    val lastOk: Boolean = false,
    val lastMessage: String = "",
) {
    val isActive get() = enabled && url.isNotBlank()
}

@Serializable
data class AppSettings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    /** Recording sample rate. 48 kHz is what phones and video use natively. */
    val sampleRate: Int = 48000,
    val bpm: Int = 100,
    val metronome: Boolean = false,
    val countInBeats: Int = 4,
    /** Keep clicking while recording (only when headphones are in, so the click doesn't bleed into the take). */
    val clickWhileRecording: Boolean = true,
    /** How much later than the click's sound its lights are shown, in ms (negative = earlier). Wireless headphones delay the sound. */
    val clickSyncMs: Int = 0,
    /** How fast the lyrics or tab scroll by themselves while recording: 0 = off, 1..10. */
    val scrollSpeed: Int = 3,
    /** Round trip from speaker to microphone, in ms: how far an overdub lags the backing it was played to. See LatencyTest. */
    val latencyMs: Int = 0,
    /** The tuner's chosen tuning (a preset's id or one of [customTunings]). */
    val tuningId: String = "guitar-standard",
    /** The last tuning with strings, so "Any note" can be switched off again. */
    val lastStringTuningId: String = "guitar-standard",
    /** The tuner marks a string green once it has been in tune, so progress through a tuning shows. Starts again whenever the tuner is left or the tuning changes. */
    val tunerMarkTuned: Boolean = true,
    /** What the on-screen keys, and sheet music played back, sound like. */
    val keySound: com.naryzach.pocketstudio.audio.KeySound = com.naryzach.pocketstudio.audio.KeySound.GRAND,
    /** Light up the keys of the notes the sheet music or tab is playing. */
    val showNotesOnKeys: Boolean = true,
    val customTunings: List<com.naryzach.pocketstudio.music.CustomTuning> = emptyList(),
    /** The key the theory section works in ("C", "Am", "Bb" ...) and the progression being built, as Roman numerals in that key. */
    val theoryKey: String = "C",
    val progression: List<String> = listOf("I", "V", "vi", "IV"),
    /** The pad grid: which bank was last open and how it was set up. */
    val pads: PadSettings = PadSettings(),
    val autoBackup: AutoBackup = AutoBackup.OFF,
    val wifiOnly: Boolean = true,
    val folder: FolderTarget = FolderTarget(),
    val webDav: WebDavTarget = WebDavTarget(),
) {
    val anyBackupActive get() = folder.isActive || webDav.isActive
}

/**
 * How the pad grid was left. [bank] is a [com.naryzach.pocketstudio.audio.Pads.Bank] name; [snap] and [repeat] are steps to a beat (0 = off,
 * 2 = eighths, 4 = sixteenths, 8 = thirty-seconds).
 */
@Serializable
data class PadSettings(
    val bank: String = "DRUMS",
    val chordSound: com.naryzach.pocketstudio.audio.KeySound = com.naryzach.pocketstudio.audio.KeySound.PAD,
    val noteSound: com.naryzach.pocketstudio.audio.KeySound = com.naryzach.pocketstudio.audio.KeySound.LEAD,
    val click: Boolean = true,
    val snap: Int = 4,
    val repeat: Int = 0,
    val dynamics: Boolean = true,
)

/** All the app's preferences as one JSON blob, with a StateFlow so screens update when something changes. */
class SettingsRepository(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val _state = MutableStateFlow(load())
    val state: StateFlow<AppSettings> = _state.asStateFlow()

    val current get() = _state.value

    private fun load(): AppSettings =
        prefs.getString(KEY, null)?.let { runCatching { json.decodeFromString<AppSettings>(it) }.getOrNull() } ?: AppSettings()

    @Synchronized
    fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(_state.value)
        _state.value = next
        prefs.edit().putString(KEY, json.encodeToString(AppSettings.serializer(), next)).apply()
    }

    private companion object {
        const val KEY = "json"
    }
}

/** Stores small secrets (the NAS password) encrypted with a key that lives in the Android Keystore and never leaves the device. */
class SecretStore(context: Context) {
    private val prefs = context.getSharedPreferences("secrets", Context.MODE_PRIVATE)

    fun put(name: String, value: String) {
        if (value.isEmpty()) { remove(name); return }
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        prefs.edit().putString(name, Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)).apply()
    }

    fun get(name: String): String? {
        val stored = prefs.getString(name, null) ?: return null
        return try {
            val blob = Base64.decode(stored, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORM)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, blob.copyOfRange(0, IV_SIZE)))
            String(cipher.doFinal(blob.copyOfRange(IV_SIZE, blob.size)), Charsets.UTF_8)
        } catch (e: Exception) {
            null // key lost: the person just enters it again
        }
    }

    fun has(name: String): Boolean = prefs.contains(name)

    fun remove(name: String) { prefs.edit().remove(name).apply() }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    companion object {
        const val WEBDAV_PASSWORD = "webdav_password"
        private const val KEY_ALIAS = "pocketstudio_secrets"
        private const val TRANSFORM = "AES/GCM/NoPadding"
        private const val IV_SIZE = 12
        private const val TAG_BITS = 128
    }
}
