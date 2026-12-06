package com.naryzach.pocketstudio

import android.app.Application
import com.naryzach.pocketstudio.audio.AudioCapture
import com.naryzach.pocketstudio.audio.AudioFiles
import com.naryzach.pocketstudio.audio.BackingPlayer
import com.naryzach.pocketstudio.audio.ChordEar
import com.naryzach.pocketstudio.audio.LiveSynth
import com.naryzach.pocketstudio.audio.Metronome
import com.naryzach.pocketstudio.audio.MidiOutputController
import com.naryzach.pocketstudio.audio.PlaybackService
import com.naryzach.pocketstudio.audio.PracticeClick
import com.naryzach.pocketstudio.audio.RecordingController
import com.naryzach.pocketstudio.audio.TakePlayer
import com.naryzach.pocketstudio.audio.Tuner
import com.naryzach.pocketstudio.data.ChordBook
import com.naryzach.pocketstudio.data.Exporter
import com.naryzach.pocketstudio.data.MixManager
import com.naryzach.pocketstudio.data.NotationAudio
import com.naryzach.pocketstudio.data.StudioRepository
import com.naryzach.pocketstudio.data.backup.SyncManager
import com.naryzach.pocketstudio.data.db.AppDatabase
import com.naryzach.pocketstudio.data.settings.SecretStore
import com.naryzach.pocketstudio.data.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Everything the screens share. Built once, when the app starts. */
class AppContainer(app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val db = AppDatabase.build(app)
    val files = AudioFiles(app)
    val settings = SettingsRepository(app)
    val secrets = SecretStore(app)
    val repo = StudioRepository(app, db, files)
    val exporter = Exporter(app, files)
    val player = TakePlayer()
    val tuner = Tuner(app)
    val ear = ChordEar(app)
    val notation = NotationAudio(files) { settings.current.keySound }
    val mix = MixManager(db, files, notation)
    val chords = ChordBook(db.chords(), scope) { repo.onChanged() }
    val click = PracticeClick()

    /** The on-screen piano's instrument, started and stopped by the piano screen. */
    val keys = LiveSynth()

    /** Real-time MIDI output controller (USB/BLE MidiManager + FretPulse Wi-Fi UDP MIDI). */
    val midiOut = MidiOutputController(app)

    /** The session the Studio tab is working on: set when a session is opened, or picked in the Studio itself. */
    val studioIdea = MutableStateFlow<String?>(null)
    /** A chord requested from the Theory tab to be shown in the Chords tab. */
    val requestedChord = MutableStateFlow<String?>(null)
    val sync = SyncManager(app, db, settings, secrets, files)
    val recording = RecordingController(app, AudioCapture(app), Metronome(), repo, settings, files, scope, mix, BackingPlayer())

    init {
        tuner.onBeforeStart = { ear.stop() }
        ear.onBeforeStart = { tuner.stop() }
        recording.onBeforeStart = {
            tuner.stop()
            ear.stop()
        }
    }
}

class PocketApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.files.clearExports()
        container.repo.onChanged = { container.sync.onDataChanged() }
        // whenever sound starts playing, show it in a notification with Pause and Stop (and keep it going with another app in front)
        container.scope.launch(Dispatchers.Main) {
            container.player.state.map { it.playing }.distinctUntilChanged().collect { playing -> if (playing) PlaybackService.start(this@PocketApp) }
        }
        container.scope.launch {
            container.repo.recoverOrphans()
            container.repo.purgeTrash()
            container.sync.applySchedule()
        }
    }
}
