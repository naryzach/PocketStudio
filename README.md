# Pocket Studio

A simple pocket studio for song ideas, for Android. Record singing and instruments, write the lyrics, chords and tabs next to them, layer takes over each other, and back everything up to a NAS or a cloud folder.

Kotlin, Jetpack Compose, Room. No account, no network use unless you set up a backup.

## What it does

- **Record**: lossless WAV, count-in metronome, live waveform and level meter, clipping warning, markers, and a quick-record shortcut. Recording carries on with the screen off.
- **Ideas**: every song idea holds its takes, lyrics, notes, tags, tempo and key. Search, favorites, trash with undo, import of existing audio.
- **Listen**: slow-down with the pitch kept, A-B loop, markers.
- **Write**: lyrics with chords written inline as `[Am]`, shown over the words, with transpose, a capo that shows the shapes to play, a capo suggestion, and chord diagrams. A six-string tab editor with a fret pad (hammer-ons, pull-offs, slides, bends), export as text.
- **Follow along**: the lyrics or tab scroll by themselves while you record.
- **Tuner**: pitch detection (YIN) on the microphone.
- **Layers**: switch takes into a mix with their own volume, pan and timing, record new takes over the mix (with headphones), one-knob reverb, save or share the mix, trim a take to a loop with fades.
- **Backup**: per file, so only new audio is uploaded, to a WebDAV NAS and/or a cloud folder. Restore only adds what is missing.

## Build

Needs JDK 21 and the Android SDK (`local.properties` with `sdk.dir`).

    gradlew.bat :app:testDebugUnitTest :app:assembleDebug
    gradlew.bat :app:assembleRelease      # signed with the local debug key, for sideloading

## Backup layout

    <folder>/audio/<take id>.wav
    <folder>/library/library-<timestamp>.json    (ideas, lyrics, tabs, markers, tags, mixer settings)

The library list is written last, so it never points at audio that isn't there. Older backups stay readable: fields added later are optional.

## Database

Room schema v2 (exported under `app/schemas`). Version 1 -> 2 adds the tab, capo and reverb to ideas and the mixer settings to takes.
