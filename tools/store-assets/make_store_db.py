"""Builds a version-6 Pocket Studio database with nice sample sessions (and real audio for every take) for the Google Play screenshots.

usage: python make_store_db.py <path to 6.json> <output dir>   (writes <dir>/pocketstudio.db and <dir>/audio/*.wav)
"""
import base64
import json
import math
import os
import random
import sqlite3
import sys
import time
import wave

import numpy as np

schema_path, out_dir = sys.argv[1], sys.argv[2]
os.makedirs(os.path.join(out_dir, "audio"), exist_ok=True)
db_path = os.path.join(out_dir, "pocketstudio.db")
if os.path.exists(db_path):
    os.remove(db_path)

RATE = 48000
rng = random.Random(7)
NOW = int(time.time() * 1000)
MIN, HOUR, DAY = 60_000, 3_600_000, 86_400_000


def hz(midi):
    return 440.0 * 2 ** ((midi - 69) / 12.0)


# ---- sound: small additive voices, enough to look and sound like takes ---------------------------------------------------------
def add(buf, t0, sig):
    i = max(0, int(t0 * RATE))
    if i >= len(buf):
        return
    n = min(len(sig), len(buf) - i)
    buf[i:i + n] += sig[:n]


def pluck(freq, dur, amp=0.5):
    n = int(dur * RATE)
    t = np.arange(n) / RATE
    sig = np.zeros(n)
    for h in range(1, 9):
        sig += (1.0 / h) * np.sin(2 * math.pi * freq * h * t) * np.exp(-t * (2.2 + 1.4 * h))
    return amp * sig * np.minimum(1, t / 0.004)


def piano(freq, dur, amp=0.5):
    n = int(dur * RATE)
    t = np.arange(n) / RATE
    sig = np.zeros(n)
    for h in range(1, 7):
        sig += (0.75 ** h) * np.sin(2 * math.pi * freq * h * 1.0004 * t) * np.exp(-t * (1.2 + 0.9 * h))
        sig += (0.75 ** h) * 0.6 * np.sin(2 * math.pi * freq * h * 0.9996 * t) * np.exp(-t * (1.2 + 0.9 * h))
    return amp * sig * np.minimum(1, t / 0.003) * np.minimum(1, (dur - t) / 0.12 + 0.0)


def bass(freq, dur, amp=0.6):
    n = int(dur * RATE)
    t = np.arange(n) / RATE
    sig = np.sin(2 * math.pi * freq * t) + 0.45 * np.sin(2 * math.pi * freq * 2 * t) + 0.15 * np.sin(2 * math.pi * freq * 3 * t)
    return amp * sig * np.exp(-t * 1.6) * np.minimum(1, t / 0.01) * np.minimum(1, (dur - t) / 0.05 + 0.0)


def voice(freq, dur, amp=0.5):
    n = int(dur * RATE)
    t = np.arange(n) / RATE
    vib = 1 + 0.006 * np.sin(2 * math.pi * 5.2 * t) * np.minimum(1, t / 0.3)
    ph = 2 * math.pi * np.cumsum(freq * vib) / RATE
    sig = np.sin(ph) + 0.5 * np.sin(2 * ph) + 0.32 * np.sin(3 * ph) + 0.18 * np.sin(4 * ph)
    env = np.minimum(1, t / 0.05) * np.minimum(1, (dur - t) / 0.12 + 0.0)
    return amp * sig * env * (0.85 + 0.15 * np.sin(2 * math.pi * 3.1 * t))


def write_wav(name, buf):
    peak = np.max(np.abs(buf)) or 1.0
    data = (buf / peak * 0.8 * 32767).astype("<i2")
    path = os.path.join(out_dir, "audio", name)
    with wave.open(path, "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(RATE)
        w.writeframes(data.tobytes())
    # the waveform kept with the take: 240 buckets of the loudest sample, shaped like Peaks.fromAmplitudes
    per = len(data) / 240.0
    amps = np.abs(data.astype(np.int32))
    out = bytearray()
    for b in range(240):
        seg = amps[int(b * per):int((b + 1) * per)]
        v = (seg.max() if len(seg) else 0) / 32768.0
        out.append(min(255, int(math.sqrt(v) * 255.0)))
    return os.path.getsize(path), base64.b64encode(bytes(out)).decode()


# ---- the song: Am C G F at 92 BPM -------------------------------------------------------------------------------------------------
BPM = 92
BEAT = 60.0 / BPM
BAR = 4 * BEAT
CHORDS = [  # (name, bass midi, guitar arpeggio midis)
    ("Am", 33, [45, 52, 57, 60, 64, 60, 57, 52]),
    ("C", 36, [48, 55, 60, 64, 67, 64, 60, 55]),
    ("G", 31, [43, 50, 55, 59, 62, 59, 55, 50]),
    ("F", 29, [41, 48, 53, 57, 60, 57, 53, 48]),
]
MELODY = [  # per chord: (beat offset, beats, midi) for the vocal phrase
    [(0.0, 1.5, 69), (1.5, 0.5, 67), (2.0, 1.0, 64), (3.0, 0.8, 67)],
    [(0.0, 1.0, 67), (1.0, 1.0, 72), (2.0, 1.5, 71), (3.5, 0.5, 67)],
    [(0.0, 1.0, 71), (1.0, 0.5, 69), (1.5, 0.5, 67), (2.0, 2.0, 62)],
    [(0.0, 1.5, 65), (1.5, 0.5, 69), (2.0, 1.0, 72), (3.0, 0.9, 69)],
]


def porch_light(seconds, which):
    buf = np.zeros(int(seconds * RATE) + RATE)
    bars = int(seconds / BAR)
    for b in range(bars):
        name, root, arp = CHORDS[b % 4]
        t = b * BAR
        if which == "guitar":
            for k, m in enumerate(arp):
                add(buf, t + k * BEAT / 2 + rng.uniform(-0.006, 0.006), pluck(hz(m), 1.4, 0.5 + 0.25 * (k % 2 == 0)))
        elif which == "bass":
            if b < 1:
                continue
            for beat, ln, m in [(0, 1.4, root), (2, 1.0, root), (3, 1.0, root + 12 if b % 2 else root + 7)]:
                add(buf, t + beat * BEAT, bass(hz(m + 12), ln * BEAT, 0.7))
        elif which == "vocal":
            if b < 2 or b % 4 == 3 and b % 8 == 7:
                continue
            for beat, ln, m in MELODY[b % 4]:
                add(buf, t + beat * BEAT + 0.02, voice(hz(m), ln * BEAT * 0.92, 0.55))
    return buf


def porch_notes():
    """The piano figure as played: left hand chords, right hand melody, a little loose in time and in how hard."""
    notes = []
    for b in range(6):
        name, root, arp = CHORDS[b % 4]
        t0 = int(b * BAR * 1000)
        for m in (root + 12, root + 19, root + 24):
            notes.append(dict(start=max(0, t0 + rng.randint(-14, 22)), dur=int(BAR * 1000 * 0.95), midi=m, vel=rng.randint(66, 86)))
        for beat, ln, m in MELODY[b % 4]:
            notes.append(dict(start=max(0, t0 + int(beat * BEAT * 1000) + rng.randint(-24, 30)), dur=int(ln * BEAT * 1000 * 0.9), midi=m + 12 if m < 67 else m, vel=rng.randint(72, 112)))
    notes.sort(key=lambda n: n["start"])
    return notes


def notes_audio(notes, seconds):
    buf = np.zeros(int(seconds * RATE) + RATE)
    for n in notes:
        add(buf, n["start"] / 1000.0, piano(hz(n["midi"]), n["dur"] / 1000.0 + 0.5, 0.35 * n["vel"] / 100.0))
    return buf


def generic(seconds, chords, kind, seed):
    """A different little take for the other sessions: [(root midi, third offset)] chords cycled, in the given voice."""
    r = random.Random(seed)
    buf = np.zeros(int(seconds * RATE) + RATE)
    step = 2.4
    for i in range(int(seconds / step)):
        root, third = chords[i % len(chords)]
        t = i * step
        if kind == "piano":
            for m in (root, root + third, root + 7, root + 12):
                add(buf, t + r.uniform(0, 0.03), piano(hz(m + 12), step, 0.4))
        elif kind == "hum":
            for k, m in enumerate((root + 24, root + 24 + third, root + 31, root + 24 + third)):
                add(buf, t + k * 0.55 + 0.1, voice(hz(m), 0.5, 0.5))
        else:
            for k in range(8):
                add(buf, t + k * step / 8, pluck(hz(root + 12 + [0, 7, 12, 16, 19, 16, 12, 7][k] + (third - 4)), 0.9, 0.5))
    return buf


# ---- the sheet music and the tab ---------------------------------------------------------------------------------------------------
def ev(at, ln, *steps):
    return dict(at=at, len=ln, notes=[dict(step=s) for s in steps])


SCORE = dict(num=4, den=4, fifths=0, bars=[
    dict(treble=[ev(0, 4, 37), ev(4, 4, 37), ev(8, 4, 36), ev(12, 4, 35)], bass=[ev(0, 8, 21, 25), ev(8, 8, 18, 22)]),
    dict(treble=[ev(0, 4, 36), ev(4, 4, 37), ev(8, 8, 39)], bass=[ev(0, 8, 19, 23), ev(8, 8, 17, 21)]),
    dict(treble=[ev(0, 2, 37), ev(2, 2, 38), ev(4, 4, 39), ev(8, 4, 37), ev(12, 4, 35)], bass=[ev(0, 8, 21, 25), ev(8, 8, 18, 22)]),
    dict(treble=[ev(0, 8, 36), ev(8, 8, 35)], bass=[ev(0, 8, 18, 22), ev(8, 8, 21, 25)]),
])


def tab_bar(frets):  # frets: {string: {step: "0"}}, string 0 = high e
    cells = [""] * (6 * 8)
    for s, steps in frets.items():
        for st, f in steps.items():
            cells[s * 8 + st] = f
    return dict(steps=8, cells=cells)


TAB = dict(sections=[
    dict(name="Intro", bars=[
        tab_bar({4: {0: "0"}, 3: {1: "2", 7: "2"}, 2: {2: "2", 6: "2"}, 1: {3: "1", 5: "1"}, 0: {4: "0"}}),
        tab_bar({4: {0: "3"}, 3: {1: "2", 7: "2"}, 2: {2: "0", 6: "0"}, 1: {3: "1", 5: "1"}, 0: {4: "0"}}),
        tab_bar({5: {0: "3"}, 3: {1: "0", 7: "0"}, 2: {2: "0", 6: "0"}, 1: {3: "0", 5: "0"}, 0: {4: "3"}}),
        tab_bar({3: {0: "3"}, 2: {1: "2", 7: "2"}, 1: {2: "1", 6: "1"}, 0: {3: "1", 5: "1"}, 4: {4: "3"}}),
    ]),
])

LYRICS = """[Verse]
[Am]Porch light's on and the [C]street is still
[G]Coffee's cold on the [F]window sill
[Am]Humming something I [C]can't quite name
[G]Hold it close till it [F]finds a frame

[Chorus]
[C]Leave the light on, [G]leave it on for me
[Am]Every little [F]melody
[C]Walks me home when the [G]night comes down
[F]Porch light's on, I'm [C]coming 'round
"""

# ---- the database ------------------------------------------------------------------------------------------------------------------
schema = json.load(open(schema_path, encoding="utf-8"))["database"]
con = sqlite3.connect(db_path)
tables = {}
for entity in schema["entities"]:
    con.execute(entity["createSql"].replace("${TABLE_NAME}", entity["tableName"]))
    for index in entity.get("indices", []):
        con.execute(index["createSql"].replace("${TABLE_NAME}", entity["tableName"]))
    tables[entity["tableName"]] = entity
for query in schema["setupQueries"]:
    con.execute(query)


def insert(table, values):
    cols = [f["columnName"] for f in tables[table]["fields"]]
    row = []
    for f in tables[table]["fields"]:
        name = f["columnName"]
        if name in values:
            row.append(values[name])
        elif f["affinity"] == "INTEGER":
            row.append(0)
        elif f["affinity"] == "REAL":
            row.append(0.0)
        else:
            row.append("")
    con.execute("INSERT INTO %s (%s) VALUES (%s)" % (table, ",".join(cols), ",".join("?" * len(cols))), row)


def idea(iid, title, lyrics, bpm, key, ago_ms, favorite=0, **extra):
    insert("ideas", dict(id=iid, title=title, lyrics=lyrics, notes=extra.pop("notes", ""), bpm=bpm, musicalKey=key, favorite=favorite,
                         createdAt=NOW - ago_ms - 3 * HOUR, updatedAt=NOW - ago_ms, deletedAt=None, mixMaster=100, **extra))


def take(tid, iid, label, fname, buf, seconds, ago_ms, volume=0.9, pan=0.0, **extra):
    size, peaks = write_wav(fname, buf)
    insert("takes", dict(id=tid, ideaId=iid, fileName=fname, label=label, durationMs=int(seconds * 1000), sizeBytes=size, sampleRate=RATE,
                         channels=1, peaks=peaks, clipped=0, createdAt=NOW - ago_ms, volume=volume, pan=pan, inMix=1, offsetMs=0, **extra))


# the flagship session
idea("porch", "Porch light", LYRICS, BPM, "C", 25 * MIN, favorite=1, notes="Capo on 3 for the second verse. Try a slower last chorus.",
     chordSet="Am C G F", tabJson=json.dumps(TAB), scoreJson=json.dumps(SCORE), reverb=22, mixBass=1, mixTreble=1)
for tag in ("folk", "demo"):
    insert("idea_tags", dict(ideaId="porch", tag=tag))
take("p-voc", "porch", "Vocal sketch", "p-voc.wav", porch_light(48, "vocal"), 48, 2 * HOUR, 0.95, -0.1)
take("p-gtr", "porch", "Acoustic guitar", "p-gtr.wav", porch_light(48, "guitar"), 48, 2 * HOUR + 5 * MIN, 0.8, 0.25, bass=0, treble=1)
take("p-bas", "porch", "Bass line", "p-bas.wav", porch_light(44, "bass"), 44, 2 * HOUR + 9 * MIN, 0.75, 0.0, bass=2)
notes = porch_notes()
take("p-pno", "porch", "Piano figure", "p-pno.wav", notes_audio(notes, 16.5), 16.5, 40 * MIN, 0.7, -0.3,
     notesJson=json.dumps(notes), noteSound="GRAND", reverb=18)
for mid, tid, pos, label in [("m1", "p-voc", 5200, "Verse"), ("m2", "p-voc", 20900, "Chorus"), ("m3", "p-voc", 36500, "Bridge")]:
    insert("markers", dict(id=mid, takeId=tid, positionMs=pos, label=label))

# the song builder: four layers laid out on a timeline
for tid, name, col, vol, order in [("t-voc", "Vocals", 0, 1.0, 0), ("t-gtr", "Guitar", 1, 0.85, 1), ("t-bas", "Bass", 2, 0.8, 2), ("t-pno", "Piano", 3, 0.7, 3)]:
    insert("song_tracks", dict(id=tid, ideaId="porch", name=name, colorIndex=col, volume=vol, muted=0, sortOrder=order))
clips = [
    ("c1", "t-gtr", "p-gtr", 0, 0, 20900), ("c2", "t-gtr", "p-gtr", 20900, 0, 20900), ("c3", "t-gtr", "p-gtr", 41800, 20900, 48000), ("c4", "t-gtr", "p-gtr", 68900, 0, 20900),
    ("c5", "t-voc", "p-voc", 10450, 0, 20900), ("c6", "t-voc", "p-voc", 41800, 20900, 48000), ("c7", "t-voc", "p-voc", 68900, 20900, 36500),
    ("c8", "t-bas", "p-bas", 20900, 0, 26000), ("c9", "t-bas", "p-bas", 46900, 0, 44000),
    ("c10", "t-pno", "p-pno", 31350, 0, 16500), ("c11", "t-pno", "p-pno", 62700, 0, 16500),
]
for cid, tr, tk, start, s0, s1 in clips:
    insert("song_clips", dict(id=cid, ideaId="porch", trackId=tr, takeId=tk, startMs=start, srcStartMs=s0, srcEndMs=s1, volume=1.0))

# five more sessions, so the library looks lived in
idea("bus", "Midnight bus", "[Em]Streetlights slide across the [C]glass\n[G]Everyone I know is [D]fast asleep", 76, "Em", 4 * HOUR, tabJson="", scoreJson="")
insert("idea_tags", dict(ideaId="bus", tag="ballad"))
take("b-hum", "bus", "Hum", "b-hum.wav", generic(18, [(40, 3), (36, 4), (43, 4), (38, 4)], "hum", 1), 18, 4 * HOUR + 10 * MIN, 0.9, 0.0)
take("b-pno", "bus", "Piano chords", "b-pno.wav", generic(21, [(40, 3), (36, 4), (43, 4), (38, 4)], "piano", 2), 21, 4 * HOUR + 30 * MIN, 0.8, 0.0)

idea("sun", "Sunday chorus", "[G]Sing it loud on a [D]Sunday morning\n[Em]Sing it like it's [C]never been sung", 110, "G", 20 * HOUR, favorite=1)
insert("idea_tags", dict(ideaId="sun", tag="upbeat"))
take("s-gtr", "sun", "Strum", "s-gtr.wav", generic(20, [(43, 4), (38, 4), (40, 3), (36, 4)], "guitar", 3), 20, 21 * HOUR, 0.85, 0.2)
take("s-voc", "sun", "Lead vocal", "s-voc.wav", generic(20, [(43, 4), (38, 4), (40, 3), (36, 4)], "hum", 4), 20, 21 * HOUR + 4 * MIN, 0.9, -0.1)
take("s-har", "sun", "Harmony", "s-har.wav", generic(20, [(43, 4), (38, 4), (40, 3), (36, 4)], "hum", 5), 20, 21 * HOUR + 8 * MIN, 0.6, 0.3)

idea("rain", "Rain on the roof", "[Dm]Drip, drip, [Bb]drip, the [F]gutters sing", 64, "Dm", 3 * DAY)
take("r-pno", "rain", "Slow piano", "r-pno.wav", generic(26, [(38, 3), (34, 4), (41, 4), (36, 4)], "piano", 6), 26, 3 * DAY + 5 * MIN, 0.85, 0.0)

idea("capo", "Capo on 3 riff", "", 128, "E", 6 * DAY)
insert("idea_tags", dict(ideaId="capo", tag="riff"))
take("k-gtr", "capo", "Riff", "k-gtr.wav", generic(14, [(40, 4), (45, 4), (47, 3), (45, 4)], "guitar", 7), 14, 6 * DAY + 5 * MIN, 0.9, 0.0)
take("k-gt2", "capo", "Riff, double", "k-gt2.wav", generic(14, [(40, 4), (45, 4), (47, 3), (45, 4)], "guitar", 8), 14, 6 * DAY + 9 * MIN, 0.7, -0.4)

idea("hook", "Hook for the bridge", "[A]Take me back to the [E]river", 100, "A", 12 * DAY)
take("h-voc", "hook", "Voice memo", "h-voc.wav", generic(12, [(45, 4), (40, 4), (42, 3), (40, 4)], "hum", 9), 12, 12 * DAY + 5 * MIN, 0.9, 0.0)

con.execute("PRAGMA user_version = 6")
con.commit()
con.close()
total = sum(os.path.getsize(os.path.join(out_dir, "audio", f)) for f in os.listdir(os.path.join(out_dir, "audio")))
print("built", db_path, "and", len(os.listdir(os.path.join(out_dir, "audio"))), "recordings,", total // 1_000_000, "MB; piano notes:", len(notes))
