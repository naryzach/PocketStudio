# Pocket Studio

A simple pocket studio for song ideas, for **Android** and **iOS** (`ios/`). Record singing and instruments, write the lyrics, chords, guitar tabs and piano sheet music next to them, generate procedural loops, tap beats on a 16-pad grid, layer takes over each other, and back everything up to a NAS or a cloud folder.

- **Android**: Kotlin, Jetpack Compose, Room.
- **iOS (`ios/`)**: Native Swift & SwiftUI (`PocketStudioKit` + `PocketStudioApp`) at v0.4.1 feature and Warm Parchment & Studio Teal visual parity. See [ios/README.md](ios/README.md).

No account, no network use unless you set up a backup or MIDI Wi-Fi bridge.

<p>
  <img src="store-assets/phone-screenshots/01-studio-mix.png" alt="Studio mix" width="200">
  <img src="store-assets/phone-screenshots/02-song-builder.png" alt="Song builder" width="200">
  <img src="store-assets/phone-screenshots/05-lyrics-and-chords.png" alt="Lyrics and chords" width="200">
  <img src="store-assets/phone-screenshots/06-sheet-music.png" alt="Sheet music" width="200">
  <img src="store-assets/phone-screenshots/07-circle-of-fifths.png" alt="Circle of fifths" width="200">
  <img src="store-assets/phone-screenshots/08-note-editor.png" alt="Piano roll note editor" width="200">
</p>

<p>
  <img src="store-assets/phone-screenshots/03-piano-landscape.png" alt="Piano" width="300">
  <img src="store-assets/phone-screenshots/04-drum-kit-landscape.png" alt="Drum kit" width="300">
</p>

## How it is laid out

A bar at the bottom with **Sessions, Tuner, Record, Chords and Studio**. The red record circle sits half above the bar. Settings is the gear on the Sessions screen: one scrollable page in sections, with Backup and Trash just above Storage & about. Rarely-used options elsewhere live in sections that start collapsed and say what they hold when closed.

- **Playing in the background**: while a take, the mix or the song plays, a notification shows its name and place with Pause / Play and Stop, and keeps the sound going when another app or the lock screen is in front. The first time something plays the app asks (once) for permission to show notifications.
- **Sessions**: every idea holds its takes, lyrics, notes, tags, tempo and key. Search, favorites, trash with undo. Inside a session the tabs are Takes, Lyrics, Music and Notes; tempo, key and tags sit in a collapsed "Details" bar at the bottom (a small info line shows them under the title) and get out of the way while you type.
- **Record**: capture only. Big button, level meter, waveform, count-in/click (collapsed), play-along when adding a layer (collapsed), and "Import audio" for a voice memo you already have. Lossless WAV, markers, quick-record shortcut, keeps going with the screen off. A plain recording can be paused and resumed (a recording over layers or a click cannot, as those keep playing). While it runs, a notification shows the clock with Pause / Resume and Stop and save.
- **Studio**: mixing and editing for a session. Per take: volume in the row, and under the equalizer button its own bass, treble, reverb, pan, speed, loop and timing (the take plays with its own bass, treble and reverb on its own too), trim to a loop with fades, markers. For the mix: play it (with the sheet music or the guitar tab played along, if you want), and a "Mix options" panel with level, bass, treble, reverb, a speed slider that clings to the usual speeds (½×, ¾×, 1×, 1¼×, 1½×, 2×; the pitch is kept) and a loop, then save or share the result. Add a layer, open the piano, and a practice metronome with tap tempo.
- **Song builder**: the button at the top right of the Studio switches to it, in portrait or landscape. Layers (Vocals, Guitar, ...) are lanes along a timeline of bars and beats. Put a take on a layer at the line (the + on the layer), press and hold a clip and drag it to move it in time or onto another layer, tap it to trim its start and end, cut it at the line, repeat it, change its level; mute a layer or set its level; zoom, snap to bar, beat or free. Play the whole song from the line, save it as a take or share it as M4A or WAV. "Start from my takes" makes a layer for each take.
- **Piano and drum kit**: opens sideways from the Studio. The sound menu (it scrolls when the screen is short) has four pianos, three synthesizers and a drum kit: a cartoon of a kit seen from above, big and close together like a real one, with the cymbals hanging over the toms and snare (round), the kick drum as a rectangle with its pedal and a clap pad (ten synthesized sounds, any number of fingers; a drum lights up when hit). Everything played is also kept as notes with the take: a pencil next to the take's play button opens them in a piano roll, where notes can be added, moved, lengthened and removed, the timing tidied, the sound changed, the whole take sped up or moved up and down in pitch, and then played again into the take (or into a new one). A piano take played at another speed in the Studio plays its notes again at that speed instead of stretching a recording. The sheets below describe the piano. Three octaves of keys (two on a narrow phone), any number of fingers, a window showing the chord you are holding, and small arrows to move up and down an octave. The header plays the layers underneath and records what you play as a new layer. A small menu picks the sound (four pianos and three synthesizers: warm pad, lead, organ). With Score or Tab chosen, the keys light as the written music plays them: violet for the sheet music, orange for the tab, and a finger on a key is teal (this can be turned off in Settings). It is recorded from the notes themselves, starting on the same sample as the backing, so it lines up exactly.
- **Tuner**: pitch detection (YIN). An "Any note" switch just names whatever note is played; "Mark tuned strings" (not shown in Any note mode, where there are no strings) turns each string green once it has held in tune, and starts again when you leave or change the tuning. One clean button opens every tuning: guitar (standard, drop D, DADGAD, open tunings, baritone, 7-string...), bass, ukulele, violin family, mandolin, banjo, chromatic, and your own (name, strings, notes). Follows the string you play, or hold one.
- **Music theory** (under the chords, four closed cards): *What chord is this?* listens and names the chord with the notes it hears; (The cards always play with a piano, even when the drum kit is the chosen sound.) *Circle of fifths* is an interactive wheel (tap a key to see its signature, the chords that belong to it and their Roman numerals, hear them, add them to the builder); *Progression builder* picks a key and builds a progression from ready-made ideas or chord by chord, plays it (looping, at the session tempo), and sends the chords to a session; *Scales* shows twelve scales on a guitar neck (your tuning) or piano, plays them, and listens while you play the scale, ticking each note off in turn.
- **Chords**: pick a root and kind of chord (19 kinds) to see open shapes, barre shapes and shapes up the neck, with barres drawn. Design your own on a fretboard (it names the chord for you), keep them under "My chords"; they replace the built-in diagram wherever that chord name appears in your lyrics.
- **Lyrics**: chords written inline as `[Am]`, shown over the words, with transpose, a capo that shows the shapes to play, a capo suggestion and chord diagrams. A Section menu and a Chord menu (main chords of the key or the song, or a list you choose per session) keep the toolbar to one line.
- **Music**: a six-string guitar tab editor (hammer-ons, pull-offs, slides, bends, export as text), and piano sheet music on a grand staff: tap notes in, chords, sharps/flats/naturals, dotted notes, rests filled in for you, beams, key and time signatures, undo/redo, share as image or PDF. A play button in the corner plays what is written (a piano for the score, a plucked string for the tab) at the session's tempo, and the score lights up as it goes (the tab has a line moving along it).
- **Backup**: per file, so only new audio is uploaded, to a WebDAV NAS and/or a cloud folder. Restore only adds what is missing.

## Build

For Google Play (signing, the bundle, the store paperwork) see `docs/PUBLISHING.md`. In short: `gradlew bundleRelease` makes the upload bundle, and `gradlew assembleRelease -PdebugSigned` makes an APK that updates the copy on your own phone.

Needs JDK 21 and the Android SDK (`local.properties` with `sdk.dir`).

    gradlew.bat :app:testDebugUnitTest :app:assembleDebug
    gradlew.bat :app:assembleRelease -PdebugSigned   # signed with the local debug key, for sideloading on your own phone
    gradlew.bat :app:bundleRelease                   # signed with the upload key (keystore.properties), for Google Play

## Backup layout

    <folder>/audio/<take id>.wav
    <folder>/library/library-<timestamp>.json    (ideas, lyrics, chord sets, tabs, sheet music, markers, tags, mixer settings, your chords)

The library list is written last, so it never points at audio that isn't there. Older backups stay readable: fields added later are optional. Custom tunings are kept in the app's settings and are not part of the backup.

## Database

Room schema v6 (exported under `app/schemas`). 1 -> 2 adds the tab, capo and reverb to ideas and the mixer settings to takes. 2 -> 3 adds a session's chord set and sheet music, and the table of your own chord diagrams. 3 -> 4 adds the mix's level, bass and treble. 4 -> 5 adds each take's own bass, treble and reverb, and the song builder's layers and clips. 5 -> 6 adds the notes a piano or drum take was played with.

## Notes on the sheet music

Drawn with lines and curves rather than a music font, so it looks the same on every phone and can be drawn into a PDF with the same code. One voice per hand; an accidental is shown on each note it is put on (it is not carried to later notes in the bar); no ties or tuplets.

Playback is a small built-in synthesizer (no samples): pianos made of decaying partials (grand, bright, soft), an FM electric piano, detuned-saw pad and lead and a drawbar organ, and a Karplus-Strong string for the tab. The sound chosen in Settings is used for the keys and for the sheet music. Tempo is quarter notes a minute, whatever the time signature, taken from the session (or the click's tempo when none is set). A tab bar is four beats, split into its columns. Hammer-ons, pull-offs and slides are played softer, `x` is a dead note, bends and vibrato are not played.
