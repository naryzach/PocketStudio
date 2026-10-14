# Pocket Studio

A simple pocket studio for song ideas, for Android. Record singing and instruments, keep the lyrics, chords, tabs and notes with each idea, and back everything up to a NAS or a cloud folder.

Kotlin, Jetpack Compose, Room. No account, no network use unless you set up a backup.

## Build

Needs JDK 21 and the Android SDK (`local.properties` with `sdk.dir`).

    gradlew.bat :app:testDebugUnitTest :app:assembleDebug
    gradlew.bat :app:assembleRelease      # signed with the local debug key, for sideloading

## Backup layout

Backups are per file, so only new recordings are uploaded:

    <folder>/audio/<take id>.wav
    <folder>/library/library-<timestamp>.json    (ideas, lyrics, tabs, markers, tags)

The library list is written last, so it never points at audio that isn't there. Restore only adds what is missing and never overwrites.
