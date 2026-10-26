# Pocket Studio (iOS / Swift)

A native Swift & SwiftUI pocket studio for song ideas, multi-track recording, and songwriting on iOS. Record singing and instruments, write lyrics with chords, edit guitar tabs and grand staff sheet music, layer takes on a timeline, synthesize instruments in real time, tune your instruments with YIN pitch detection, and back everything up to a WebDAV NAS.

This is a complete Swift rewrite of the original Pocket Studio application, maintaining 100% DSP parity, database and manifest schema compatibility, and acoustic modeling.

---

## Architecture & Layout

The app features a bottom navigation bar: **Sessions · Tuner · ● Record · Chords · Studio**, with the red record circle floating half above the bar.

- **Sessions (`SessionsView`)**: Manage song ideas, takes, lyrics, notes, tags, tempo, and musical keys. Search, favorites, and trash with undo. Inside a session, tabs include **Takes**, **Lyrics**, **Music** (Score & Tab), and **Notes**.
- **Record (`RecordView`)**: Clean capture interface with a large record toggle, live audio waveform visualizer, count-in metronome, and backing layer play-along. Records lossless 16-bit PCM WAV.
- **Studio & Mixer (`StudioView`)**: Multi-track mixing engine. Per-take volume, RBJ biquad shelving EQ (bass/treble), Freeverb plate reverberation, stereo panning, loop points, and speed control (clinging to ½×, ¾×, 1×, 1¼×, 1½×, 2× while preserving pitch).
- **Song Builder**: Layer lanes along a timeline of bars and beats. Move clips in time or across layers, trim start/end boundaries, cut clips at playhead, zoom, and snap to Bar, Beat, Segment, or Free.
- **Synthesizer & Drum Kit**: Real-time physical DSP synthesis (no sample dependencies):
  - **Acoustic Pianos**: Multi-harmonic decaying acoustic partials (Grand, Bright, Soft).
  - **Electric Piano**: Frequency Modulation (FM) chime synthesis.
  - **Plucked Strings**: Karplus-Strong physical modeling algorithm.
  - **Synths & Organ**: Detuned multi-saw filtered oscillators and drawbar tone-wheel organ.
  - **Physical Drum Kit**: 10 synthesized kit pieces (Kick drum, snare with noise burst, hi-hats, toms, ride, crash, hand clap).
- **YIN Pitch Tuner (`TunerHomeView`)**: Real-time autocorrelation pitch detector with parabolic peak refinement. Includes 26 tuning presets (Standard, Drop D, DADGAD, Open tunings, Baritone, 7-string, Bass, Ukulele, Violin, Banjo, Chromatic) and custom string presets.
- **Chords & Music Theory (`ChordsHomeView`)**:
  - Chord library covering 19 qualities with 664 playable chord voicings across open and barre forms (`E_FORM`, `A_FORM`, `D_FORM`, `C_FORM`).
  - Interactive Circle of Fifths wheel with Roman numeral chord resolution.
  - Chord Progression Builder with instant playback.
  - Fretboard scale viewer and interactive chord detector.
- **Music & Tablature**:
  - Grand staff sheet music editor with automatic beat rest filling, accidental resolution, and MIDI conversion.
  - 6-string guitar tablature editor supporting hammer-ons, pull-offs, slides, and bends, with ASCII tab export.
- **Backup & Persistence**:
  - Atomic manifest-based persistence (`ManifestCodec`) matching the library JSON layout.
  - Backward compatibility with legacy library backups.

---

## Directory Structure

```
PocketStudio-Swift/
├── Package.swift                  # Swift Package Manager manifest (PocketStudioKit)
├── PocketStudio.xcodeproj/        # Native Xcode project for iOS
├── run_tests.sh                   # Test runner script with CLT macro flags
├── Sources/
│   ├── PocketStudioKit/           # Core audio DSP, theory, models, & notation library
│   │   ├── Audio/                 # WAV I/O, biquad tone filters, Freeverb, mixdown
│   │   ├── Models/                # Entities, timeline math, manifest codecs
│   │   ├── Notation/              # Grand staff score, guitar tab, MIDI codec
│   │   ├── Storage/               # StudioRepository and filesystem persistence
│   │   ├── Synthesis/             # Physical modeling voices & drum DSP
│   │   ├── Theory/                # Chords, voicings, tunings, circle of fifths
│   │   └── Tuner/                 # YIN autocorrelation pitch detector
│   ├── PocketStudioApp/           # SwiftUI iOS Application
│   │   ├── AppState.swift         # Observable app state & repository bridge
│   │   ├── PocketStudioApp.swift  # @main App entry point
│   │   └── Views/                 # MainTabView, Sessions, Record, Studio, Tuner, Chords
│   └── PocketStudioTests/         # Standalone CLI test & verification executable
└── Tests/
    └── PocketStudioKitTests/      # Swift Testing unit test suites (40 unit tests)
        ├── ChordLibraryTests.swift
        ├── ScoreTests.swift
        ├── SongBuilderTests.swift
        └── TheoryAndTunerTests.swift
```

---

## Building and Testing

### 1. Running Unit Tests via CLI

Run the automated test runner script:

```bash
./run_tests.sh
```

Or run the CLI verification suite:

```bash
swift run PocketStudioTests
```

### 2. Building for iOS in Xcode

Open the Xcode project:

```bash
open PocketStudio.xcodeproj
```

Select an iOS Simulator (e.g., iPhone 15 Pro / iPhone 16) or a connected iOS device and press **Cmd + R** to build and run.

---

## License & Privacy

All recordings, takes, chords, and lyrics stay on your device or in your configured personal backup NAS. No tracking, accounts, or external analytics.
