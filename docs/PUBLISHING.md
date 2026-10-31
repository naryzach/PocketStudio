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
| Version | `versionCode 8`, `versionName 0.4.0` in `app/build.gradle.kts` (code 1 / 0.1.0 failed before the target SDK was 36; code 2 / 0.1.1 is the one Play reviewed; code 5 / 0.2.0 was the build before the song-builder crash fix; code 6 / 0.2.1 added Undo for silent breaks; code 7 / 0.3.0 added the Loops screen; code 8 / 0.4.0 added the pad grid). Raise the code again for any upload after this one |

## Signing

**The key Play knows is yours.** Version 0.1.1 was uploaded signed with your own key, `..\pocket_studio.jks` (certificate "CN=Ryan Gustafson, ST=Nevada, L=Reno", SHA-256 `76:4D:F0:F5:5B:92:9B:66:28:AB:D0:FE:D7:CD:8C:2E:86:15:1C:0E:07:19:80:84:42:6C:2F:0E:D5:A1:6B:7E`). Every later upload must be signed with that same key, so use it for 0.1.2 and after. The simplest way is Android Studio: **Build > Generate Signed App Bundle** with `pocket_studio.jks`. Keep the file and its passwords somewhere safe; if you enrolled in Play App Signing (the usual choice) Google can reset a lost upload key, but only through a request to Play support.

To build from the command line with that key, copy `keystore.properties.example` to `keystore.properties` (git ignores it), fill in the path, alias and passwords, then run `gradlew bundleRelease`. Gradle reads the file; if it names a key file that does not exist it stops with a message saying so.

**A second key exists but was never used.** While getting ready for signing I also made an upload key, `PocketStudio-signing\pocketstudio-upload.jks` (certificate "CN=Pocket Studio upload key", SHA-256 `42:F7:EC:72:02:1F:ED:64:52:7B:60:EF:EE:6C:29:A8:84:7E:3F:9B:EE:B4:9C:14:6B:7D:2D:8F:DF:EC:72:0F`). Play has never seen it, so a bundle signed with it would be refused. It is only useful if you ever ask Play to reset your upload key and want a fresh one; otherwise delete it.

Without a `keystore.properties` the release build still works and is signed with the debug key, which is fine for installing on your own phone but is **not** accepted by Play.

**Your own phone.** The copy of Pocket Studio you installed from earlier APKs is signed with the debug key. Android will not let an APK signed with a different key replace it, and uninstalling first would delete your recordings. So for your own phone build with the debug key:

```
.\gradlew.bat assembleRelease -PdebugSigned
```

That is the same shrunk release build, signed so that it updates the installed app in place. Once the app is on Play, the Play version has yet another signature (Google's), so to switch you would back up (Settings > Backup & restore), uninstall the sideloaded app, install from Play, and restore.

## Building

```
.\gradlew.bat bundleRelease                    # the file to upload (needs your key in keystore.properties): app\build\outputs\bundle\release\app-release.aab
.\gradlew.bat assembleRelease -PdebugSigned    # an APK for your own phone: app\build\outputs\apk\release\app-release.apk
```

Before every upload raise `versionCode` in `app/build.gradle.kts` by at least one (Play refuses a repeat). The AAB already contains R8's mapping file, so crash reports in Play Console come out readable.

Quick checks on a build (run from this folder; `JAVA_HOME` must point at JDK 21):

```
python tools\check_release.py app\build\outputs\apk\release\app-release.apk
%ANDROID_HOME%\build-tools\36.0.0\apksigner.bat verify --print-certs app\build\outputs\apk\release\app-release.apk
```

## Releases from Forgejo (no PC needed)

A versioned release is made by the homelab runner, from any machine or phone:

1. Raise `versionName` in `app/build.gradle.kts` (and `versionCode`), commit and push.
2. Push a tag equal to it (`git tag v0.5.0 && git push forgejo v0.5.0`), or in the Forgejo web page use Releases > New release with a new tag `v0.5.0`.
3. `.forgejo/workflows/release.yml` runs on the `linux` runner: unit tests, the release build (R8) and the debug build, then it signs and checks the certificate of both. Only if the certificate is the expected one does it publish `PocketStudio-0.5.0.apk`, `PocketStudio-0.5.0-debug.apk`, `PocketStudio-0.5.0-mapping.txt` and `SHA256SUMS` to the release of that tag. Older releases are never touched, and a plain push to `main` publishes nothing (`ci.yml` only tests and builds).
4. To build a tag again (a failed run, or to add a file a newer workflow publishes), use Actions > Release > Run workflow and type the tag. Files of that version with the same names are replaced; nothing else is touched.

The signing key is the Android debug key every sideloaded build has used (certificate SHA-256 `A4:5B:D1:A1:77:85:20:01:14:4E:C4:87:9E:3B:45:10:0E:F8:C0:79:D7:5D:E6:9B:07:AF:4D:6A:6E:D9:AB:84`), so a release installs over the copy already on the phone. It lives in the owner's Forgejo Actions secrets (Settings > Actions > Secrets, user level, shared by every app): `SIDELOAD_KEYSTORE_B64`, `SIDELOAD_KEYSTORE_PASSWORD`, `SIDELOAD_KEY_ALIAS`, `SIDELOAD_KEY_PASSWORD`. A secret cannot be read back, so keep the keystore file itself (`~/.android/debug.keystore`) somewhere safe too.

Google Play is separate on purpose: the bundle for Play is signed with the upload key `pocket_studio.jks`, which stays with you and is not on the runner (Build > Generate Signed App Bundle).

## Play Console checklist

1. **Create the app**: name "Pocket Studio" (check it is free), English (US), App, Free.
2. **Store listing**: the text is ready in `docs/play-listing.md`, and the graphics (512 icon, 1024 x 500 feature graphic, eight phone screenshots, all checked against Play's rules) are in `store-assets/`; its README says which file goes where. Tablet screenshots are optional and not made
3. **App content**:
   - *Privacy policy*: Published at `https://naryzach.github.io/privacy/pocketstudio.html` (hosted on GitHub Pages, satisfies Play Console requirements for `RECORD_AUDIO` and data safety).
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

## Play Console's edge-to-edge and large-screen notes (on release 2, 0.1.1)

Play listed three recommendations. None blocks a release; here is what each was and what was done in 0.2.0.

- **"Edge-to-edge may not display for all users"**: a general notice for apps targeting Android 15 or later. The app already calls `enableEdgeToEdge()` and every screen takes its insets (`Scaffold`, or `safeDrawing` padding on the piano). Checked on an emulator with three-button navigation on every main screen, and the landscape piano beside the side navigation bar: nothing sits under a system bar
- **"Uses deprecated APIs or parameters for edge-to-edge"**: two causes. (1) The app's own theme set `android:statusBarColor` and `android:navigationBarColor`, which Android 15 deprecates: removed (`enableEdgeToEdge()` makes the bars see-through anyway). (2) `androidx.activity`'s `enableEdgeToEdge()` helper itself calls `Window.setStatusBarColor` and `setNavigationBarColor`, only on phones older than Android 15. Even the newest version (1.13.0) still contains those calls, so upgrading does not remove them, and Play may keep listing them. They are the library's own version-checked code, not a problem to fix
- **"Remove resizability and orientation restrictions"**: the piano turned the phone sideways with `requestedOrientation`. From Android 16 that is ignored on large screens anyway, so it is now only requested on phones (smallest width under 600 dp); a tablet or an unfolded foldable keeps whatever orientation it is in. The piano keys are capped at 460 dp tall so they stay sensible on a tall window, and the kit scales to fit. Checked on a 800 dp-wide tablet emulator in portrait and landscape. The app declares no `screenOrientation` and no `resizeableActivity` in the manifest, and handles window changes itself (`configChanges`), so it is resizable

## Things I decided or noticed

- **Certificate pinning for self-signed NAS certificates** (`data/backup/PinnedTls.kt`). Lint and Play's scanner dislike custom trust managers. Both are written to be safe: the normal one asks Android's own checker first and only adds the one certificate you approved; the "look at the certificate" one trusts nothing and refuses the connection after reading the fingerprint (so no password or data crosses it). `PinnedTlsTest` covers both
- **Plain HTTP is allowed** (`usesCleartextTraffic="true"`) because many home NAS boxes only offer `http://` on the local network. Play does not forbid it. If you would rather only allow HTTPS, remove that attribute and the Backup screen will need to refuse `http://` addresses
- **Backups through Android are off** (`allowBackup="false"` with empty `data_extraction_rules.xml`): recordings are large and the settings hold the NAS password. The app has its own backup instead
- `versionName` is `0.1.1`; you may prefer `1.0.0` for the first public release
- Dependencies are a year or so behind (Compose BOM 2024.12.01 and others; lint lists them). They work and are not required for Play, but plan an update pass
- `gradle.properties` carries the AGP 9 compatibility switches the upgrade added (`android.newDsl=false`, `android.builtInKotlin=false`, and so on). They keep the old build style working and are scheduled for removal in AGP 10, so the build files will need a tidy then
- The target-SDK rule moves every year: next time expect to need API 37
