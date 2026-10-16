# Publishing Pocket Studio to Google Play

Last checked 2026-10-16. Everything below was verified on this project unless it says "to confirm".

## Where things stand

| | |
|---|---|
| Application ID | `com.naryzach.pocketstudio` (permanent once uploaded; debug builds use `.debug`) |
| SDK | min 26, **target 36**, compile 36. Play requires new apps and updates to target Android 16 (API 36) since 2026-08-31 |
| Toolchain | Gradle 9.6.0, AGP 9.4.1, Kotlin 2.2.10, KSP 2.3.6, Room 2.8.5 (Room 2.6.1 does not work with KSP 2.3: "unexpected jvm signature V") |
| Release build | R8 shrinking and obfuscation on, resources shrunk. The APK is about 2 MB, the bundle about 5 MB |
| Native code | One library (`libandroidx.graphics.path.so`, from Compose), already aligned for 16 KB memory pages, which Play requires |
| Version | `versionCode 1`, `versionName 0.1.0` in `app/build.gradle.kts` |

## Signing

The release build is signed with an **upload key** made for this project:

- keystore: `..\PocketStudio-signing\pocketstudio-upload.jks` (next to this folder, outside the repository), alias `upload`
- passwords: in `keystore.properties` in this folder. Gradle reads it; git ignores it (`/keystore.properties`, `*.jks`, `*.p12`)
- certificate SHA-256: `42:F7:EC:72:02:1F:ED:64:52:7B:60:EF:EE:6C:29:A8:84:7E:3F:9B:EE:B4:9C:14:6B:7D:2D:8F:DF:EC:72:0F`

**Back up both files** (the `.jks` and `keystore.properties`) somewhere safe, such as a password manager's file storage. When you create the app in Play Console, choose **Play App Signing** ("let Google manage and protect your app signing key"). Then this key is only the *upload* key: if you ever lose it, Google can reset it for you. Without Play App Signing, losing the key would mean you could never update the app.

Without `keystore.properties` the release build still works and is signed with the debug key, which is fine for installing on your own phone but is **not** accepted by Play.

**Your own phone.** The copy of Pocket Studio you installed from earlier APKs is signed with the debug key. Android will not let an APK signed with the upload key replace it, and uninstalling first would delete your recordings. So for your own phone build with the debug key:

```
.\gradlew.bat assembleRelease -PdebugSigned
```

That is the same shrunk release build, signed so that it updates the installed app in place. Once the app is on Play, the Play version has yet another signature (Google's), so to switch you would back up (Settings > Backup & restore), uninstall the sideloaded app, install from Play, and restore.

## Building

```
.\gradlew.bat bundleRelease                    # the file to upload: app\build\outputs\bundle\release\app-release.aab
.\gradlew.bat assembleRelease -PdebugSigned    # an APK for your own phone: app\build\outputs\apk\release\app-release.apk
```

Before every upload raise `versionCode` in `app/build.gradle.kts` by at least one (Play refuses a repeat). The AAB already contains R8's mapping file, so crash reports in Play Console come out readable.

Quick checks on a build (run from this folder; `JAVA_HOME` must point at JDK 21):

```
python tools\check_release.py app\build\outputs\apk\release\app-release.apk
%ANDROID_HOME%\build-tools\36.0.0\apksigner.bat verify --print-certs app\build\outputs\apk\release\app-release.apk
```

## Play Console checklist

1. **Create the app**: name "Pocket Studio" (check it is free), English (US), App, Free.
2. **Store listing**: text is ready in `docs/play-listing.md`. Still to make:
   - app icon, 512 x 512 PNG
   - feature graphic, 1024 x 500
   - at least 2 phone screenshots (the long side may be at most twice the short side, so crop a modern tall screenshot, for example to 1080 x 2160). Landscape piano and drum kit screenshots look good
3. **App content**:
   - *Privacy policy*: needed because the app uses the microphone. `docs/PRIVACY.md` is a draft. Put it on a public web page (the repository is private) and fill in the contact line
   - *Ads*: none. *App access*: everything works with no login. *Target audience*: not aimed at children
   - *Content rating*: no violence, no user-generated content shared with others, no purchases
   - *Data safety* (to confirm against Play's wording): the app has no account, no analytics, no ads and no third-party SDKs. Recordings and notes stay on the phone. They leave only if you set up a backup to *your own* NAS or cloud folder, which you start and choose. My reading is "no data collected, no data shared"; check Google's definitions when you fill the form in
   - *Foreground services* (Play asks for a short description and, for some types, a video of the feature):
     - `microphone`: keeps a recording going when the screen turns off or another app is in front; started only by tapping Record, with a visible notification that has Pause and Stop
     - `mediaPlayback`: keeps a take, the mix or the song playing in the background, with a notification that has Pause and Stop
     - `dataSync`: uploads backup files to the NAS or cloud folder you configured (WorkManager)
   - *Permissions*: `RECORD_AUDIO` (recording, the tuner, chord and scale listening; the sound is analyzed on the phone), `POST_NOTIFICATIONS` (the recording and playback notifications), `INTERNET` and `ACCESS_NETWORK_STATE` (backup only), `WAKE_LOCK` and `RECEIVE_BOOT_COMPLETED` (added by WorkManager so backups run on schedule). No location, contacts, camera or storage permissions
4. **Test before production**. Start with *Internal testing* (up to 100 testers, no review wait). If your developer account is a **personal account created after 13 November 2023**, Play will not unlock Production until a *Closed test* has had at least **12 testers opted in for 14 days in a row**. Organization accounts are exempt
5. **Release**: Production, with a staged rollout (for example 20%) for the first version.

## Things I decided or noticed

- **Certificate pinning for self-signed NAS certificates** (`data/backup/PinnedTls.kt`). Lint and Play's scanner dislike custom trust managers. Both are written to be safe: the normal one asks Android's own checker first and only adds the one certificate you approved; the "look at the certificate" one trusts nothing and refuses the connection after reading the fingerprint (so no password or data crosses it). `PinnedTlsTest` covers both
- **Plain HTTP is allowed** (`usesCleartextTraffic="true"`) because many home NAS boxes only offer `http://` on the local network. Play does not forbid it. If you would rather only allow HTTPS, remove that attribute and the Backup screen will need to refuse `http://` addresses
- **Backups through Android are off** (`allowBackup="false"` with empty `data_extraction_rules.xml`): recordings are large and the settings hold the NAS password. The app has its own backup instead
- `versionName` is still `0.1.0`; you may prefer `1.0.0` for the first public release
- Dependencies are a year or so behind (Compose BOM 2024.12.01 and others; lint lists them). They work and are not required for Play, but plan an update pass
- `gradle.properties` carries the AGP 9 compatibility switches the upgrade added (`android.newDsl=false`, `android.builtInKotlin=false`, and so on). They keep the old build style working and are scheduled for removal in AGP 10, so the build files will need a tidy then
- The target-SDK rule moves every year: next time expect to need API 37
