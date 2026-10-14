# Pocket Studio

A simple pocket studio for song ideas, for Android. Record singing and instruments, write the lyrics, chords, guitar tabs and piano sheet music next to them, layer takes over each other, and back everything up to a NAS or a cloud folder.

Kotlin, Jetpack Compose, Room. No account, no network use unless you set up a backup.

## How it is laid out

A bar at the bottom with **Sessions · Tuner · ● Record · Chords · Studio**. The red record circle sits half above the bar. Settings (with Backup and Trash inside) is the gear on the Sessions screen. Rarely-used options live in sections that start collapsed and say what they hold when closed.

- **Sessions**: every idea holds its takes, lyrics, notes, tags, tempo and key. Search, favorites, trash with undo. Inside a session the tabs are Takes, Lyrics, Music and Notes; tempo, key and tags sit in a collapsed "Details" bar at the bottom (a small info line shows them under the title) and get out of the way while you type.
- **Record**: capture only. Big button, level meter, waveform, count-in/click (collapsed), play-along when adding a layer (collapsed), and "Import audio" for a voice memo you already have. Lossless WAV, markers, quick-record shortcut, keeps going with the screen off.
- **Studio**: mixing and editing for a session: per-take volume, pan and timing, reverb, play the mix, save or share it, trim to a loop with fades, slow-down with the pitch kept, A-B loop, markers, record another layer, and a practice metronome with tap tempo.
- **Tuner**: pitch detection (YIN). One clean button opens every tuning: guitar (standard, drop D, DADGAD, open tunings, baritone, 7-string...), bass, ukulele, violin family, mandolin, banjo, chromatic, and your own (name, strings, notes). Follows the string you play, or hold one.
- **Chords**: pick a root and kind of chord (19 kinds) to see open shapes, barre shapes and shapes up the neck, with barres drawn. Design your own on a fretboard (it names the chord for you), keep them under "My chords"; they replace the built-in diagram wherever that chord name appears in your lyrics.
- **Lyrics**: chords written inline as `[Am]`, shown over the words, with transpose, a capo that shows the shapes to play, a capo suggestion and chord diagrams. A Section menu and a Chord menu (main chords of the key or the song, or a list you choose per session) keep the toolbar to one line.
- **Music**: a six-string guitar tab editor (hammer-ons, pull-offs, slides, bends, export as text), and piano sheet music on a grand staff: tap notes in, chords, sharps/flats/naturals, dotted notes, rests filled in for you, beams, key and time signatures, undo/redo, share as image or PDF.
- **Backup**: per file, so only new audio is uploaded, to a WebDAV NAS and/or a cloud folder. Restore only adds what is missing.

## Build

Needs JDK 21 and the Android SDK (`local.properties` with `sdk.dir`).

    gradlew.bat :app:testDebugUnitTest :app:assembleDebug
    gradlew.bat :app:assembleRelease      # signed with the local debug key, for sideloading

## Backup layout

    <folder>/audio/<take id>.wav
    <folder>/library/library-<timestamp>.json    (ideas, lyrics, chord sets, tabs, sheet music, markers, tags, mixer settings, your chords)

The library list is written last, so it never points at audio that isn't there. Older backups stay readable: fields added later are optional. Custom tunings are kept in the app's settings and are not part of the backup.

## Database

Room schema v3 (exported under `app/schemas`). 1 -> 2 adds the tab, capo and reverb to ideas and the mixer settings to takes. 2 -> 3 adds a session's chord set and sheet music, and the table of your own chord diagrams.

## Notes on the sheet music

Drawn with lines and curves rather than a music font, so it looks the same on every phone and can be drawn into a PDF with the same code. One voice per hand; an accidental is shown on each note it is put on (it is not carried to later notes in the bar); no ties or tuplets; no playback yet.
