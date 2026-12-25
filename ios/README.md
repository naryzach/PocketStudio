# Pocket Studio (iOS / Swift — v0.4.1)

A native Swift & SwiftUI pocket studio for song ideas, multi-track recording, procedural loops, 16-pad beatmaking, and songwriting on iOS — at full feature and visual-feel parity with the Android v0.4.1 app.

Record singing and instruments in lossless 16-bit WAV, write lyrics with chords, edit guitar tabs and grand staff sheet music, arrange takes on a multi-track Song Builder timeline, generate procedural drum/bass/pad loops, perform on a 16-pad grid or virtual piano & overhead acoustic drum kit, stream wireless MIDI Out, tune with YIN pitch detection, identify chords live by ear, and back up your library.

---

## Visual Theme & Navigation

- **Warm Parchment & Studio Teal (`PocketStudioTheme`)**: Exact Light (`#F6F3EE` parchment, `#1F6F6B` studio teal, `#E5483D` record red) and Dark (`#14161C` charcoal, `#7FD6C8` teal) palettes with `ThemeMode` (`System` / `Light` / `Dark`), soft tactile rounding (`6/10/14/20/28pt`), and `CollapsibleCard` containers.
- **Studio Bottom Bar (`MainTabView`)**: Four top-level tabs (**Sessions · Tuner · Chords · Theory**) with `primaryContainer` capsule pill indicators and a protruding `64pt` circular `RecordButton` (`5pt` cutout ring). Automatically hides when pushing into detail, studio, record, piano, pads, loops, MIDI editor, settings, or trash screens.

---

## Core Features

- **Sessions (`SessionsView` & `SessionDetailView`)**: Manage song ideas, takes, lyrics, notes, tags, BPM, key, and capo. Real pitch-locked `TakePlayer` (`0.5×–2.0×`) with interactive waveform scrubbing, A–B loop regions, jumpable markers, WAV share/export, inline lyrics transposing, interactive 6-string `TabEditor` with scrolling fret pad, and grand staff score viewer.
- **Real Audio Recording & Shared Microphone (`AudioMicHub`, `AudioRecorder`, `RecordView`)**: Owner-scoped shared `AVAudioEngine` microphone manager cleanly coordinates exclusivity between recording, tuning, chord listening, and scale practice. Lossless 16-bit PCM WAV capture with live waveform peaks, sticky clip detection, count-in click, backing-track overdubbing, pause/resume, and audio file import.
- **Studio & Song Builder (`StudioView`)**:
  - Quick studio toolbar: **Record · Piano · Pads · Loops · MIDI Out**.
  - Multi-track mixer with master level, RBJ biquad shelving EQ (bass/treble), Freeverb room reverb, stereo panning, practice speed, metronome with tap tempo, and real `Mixdown` playback/bouncing.
  - **Song Builder**: 6 layer colors, track mute/volume/delete, clip move/snap (`Bar`/`Beat`/`Segment End`/`Free`), trim, split, fuse (`SongLogic.findFusePartner`/`fuse`), duplicate, **Insert Silent Break** with fractional seconds + **Undo snackbar**, rotation-preserved timeline scroll position, and full arrangement mixdown.
- **Procedural Loops (`LoopsView` & `Loops`)**: 17 zero-sample procedural loop styles across **Pads** (Warm pad, High shimmer, Organ, Offbeat stabs, Arpeggio), **Drums** (Rock, Pop, Hip-hop, Funk, Four on the floor, Shuffle, Ballad), and **Bass** (Long roots, Root and fifth, Driving eighths, Syncopated, Walking) with voice-leading, 1.5s ring-out tail folding for click-free looping, live looping preview, and MIDI note saving.
- **16-Pad Grid (`PadsView`, `PadGridView` & `Pads`)**: 4×4 tactile pad grid with press squash/glow animation, bevels, and touch velocity dynamics across **Drums** (all 16 kit & percussion voices including Rim, Cowbell, Tambourine, Shaker, and High/Low Congas), **Chords** (key diatonic triads/sevenths or song/custom chords), and **Notes** (scale-locked pads). Includes click/count-in, quantize snap (`Off`/`8ths`/`16ths`), roll repeat (`Off`/`8ths`/`16ths`/`32nds`), backing playback, WAV+MIDI recording, and **MIDI Out** routing.
- **Virtual Piano, Acoustic Drum Kit & MIDI Note Editor (`InstrumentView`, `MidiEditorView`, `LiveSynth`)**: Real-time `AVAudioSourceNode` polyphonic synth supporting all 9 `KeySound` voices (Grand/Bright/Soft/Electric Piano, Warm Pad, Lead, Organ, Synth Bass, 16-voice Drum Kit), Ivory/Ebony keyboard, overhead acoustic drum kit, and piano-roll MIDI editor.
- **YIN Pitch Tuner (`TunerHomeView`)**: Live microphone pitch detection via `AudioMicHub` -> `Yin.detect` + `TuneStreak`, 26 presets, chromatic mode, and custom tuning editor.
- **Chords & Music Theory (`ChordsHomeView` & `TheoryView`)**: 19 chord qualities, custom chord designer, Circle of Fifths with outer Major & inner Minor rings, Progression Builder, real-time FFT **ChordEar** (`Fft`, `ChromaAnalyzer`, `ChordMatcher`), 12 scales on guitar/piano, and live microphone **ScalePractice**.
- **MIDI Controller Out (`MidiControllerView` & `MidiOutputEngine`)**: Low-latency Wi-Fi Direct UDP (`WSD1`), CoreMIDI (USB/BLE), and Apple Network RTP-MIDI output.

---

## Building and Testing

### 1. Running Unit Tests via CLI (57 tests across 6 suites)

```bash
DEVELOPER_DIR=/Applications/Xcode.app/Contents/Developer swift test
```

### 2. Building for iOS (Release)

```bash
DEVELOPER_DIR=/Applications/Xcode.app/Contents/Developer xcrun xcodebuild \
  -project PocketStudio.xcodeproj \
  -scheme PocketStudio \
  -configuration Release \
  -destination "generic/platform=iOS" \
  -derivedDataPath build/DerivedData \
  CODE_SIGN_IDENTITY="" CODE_SIGNING_REQUIRED=NO CODE_SIGNING_ALLOWED=NO build
```

---

## License & Privacy

All recordings, takes, chords, and lyrics stay on your device or in your configured personal backup destination. No tracking, accounts, or external analytics.
