#!/usr/bin/env python3
"""Composes and renders the orchestral score of the arena film, with every cue on a downbeat.

score-film.py CUES.txt OUT.wav [--keep DIR] [--check]
CUES.txt has lines `name second` (see dev/films/arena-cues.txt). Tempo and number of bars of each section follow from the times.
--keep DIR leaves the MIDI files and the stems there. --check only composes, and lists bars, tempos, ranges and dissonances.

Needs Python 3 and ffmpeg. fluidsynth and the two soundfonts come from `nix build` into the store, nothing is installed.
Without nix set FLUIDSYNTH, SOUNDFONT (FluidR3, MIT in nixpkgs) and SOUNDFONT2 (GeneralUser GS, its licence allows any music, also sold).
SOUNDFONT alone plays both layers, so SOUNDFONT=GeneralUser-GS.sf2 does without FluidR3.
The music is original. The drums, booms, braams, risers, bells of light and short strings are computed here.
"""
import array, itertools, math, os, random, re, struct, subprocess, sys, tempfile
from concurrent.futures import ProcessPoolExecutor, ThreadPoolExecutor
from operator import add, mul
from pathlib import Path

SR = 48000
TAIL = 3.0
NAMES = 'start enter boss fight blink page hit walk ring pour open cross far end'.split()
# Quarter notes a minute that each section would like, and whether it must have whole bars.
TEMPO = dict(start=104, enter=120, boss=120, fight=143, blink=140, page=130, hit=122, walk=130, ring=124, pour=122, open=136, cross=132, far=128, end=80)
WHOLE = {'walk', 'ring', 'open', 'cross', 'far'}

# ---------------------------------------------------------------- notes, chords, theme

PC = dict(C=0, D=2, E=4, F=5, G=7, A=9, B=11)


def pitch(name):
    m = re.fullmatch(r'([A-G])([#b]*)(-?\d)', name)
    return PC[m[1]] + m[2].count('#') - m[2].count('b') + 12 * int(m[3]) + 12


def seq(text, up=0):
    """'D4 1.5 E4 .5' to [(beat, length, pitch)]. A dash is a rest."""
    out, at, words = [], 0, text.split()
    for name, length in zip(words[::2], words[1::2]):
        if name != '-':
            out.append((at, float(length), pitch(name) + up))
        at += float(length)
    return out


KINDS = {'': (0, 4, 7), 'm': (0, 3, 7), '5': (0, 7), 'sus': (0, 5, 7), '7': (0, 4, 7, 10), 'm7': (0, 3, 7, 10), 'add9': (0, 4, 7, 2),
         'open9': (0, 7, 2), 'x': (7, 4)}      # x: third and fifth over the root in the bass, for a tune that passes the seventh


def chord(name, up=0):
    """'F/A' to (pitch classes with the root first, bass pitch class)."""
    m = re.fullmatch(r'([A-G][#b]?)([a-z0-9]*)(?:/([A-G][#b]?))?', name)
    cls = lambda n: (PC[n[0]] + (n[1:] == '#') - (n[1:] == 'b') + up) % 12
    return [(cls(m[1]) + k) % 12 for k in KINDS[m[2]]], cls(m[3] or m[1])


# The theme, eight bars: melody, chords as (beat, name) and the counter-line below it.
# A step and a fifth upward (D E A), answered a third higher (F G C), a climb to the high F and a rise into D major.
MINOR = {
    1: ('D4 1.5 E4 .5 A4 2', [(0, 'Dm')], 'F3 2 A3 1 C4 1'),
    2: ('G4 1 F4 1 D4 2', [(0, 'Bb')], 'Bb3 2 F3 1 G3 1'),
    3: ('F4 1.5 G4 .5 C5 2', [(0, 'F')], 'A3 2.5 Bb3 .5 C4 1'),
    4: ('D5 1 C5 1 G4 2', [(0, 'C')], 'G3 2 C4 1 E4 1'),
    5: ('Bb4 1.5 C5 .5 D5 2', [(0, 'Gm')], 'D4 2 C4 1 Bb3 1'),
    6: ('F5 1.5 E5 .5 C5 1 A4 1', [(0, 'F/A')], 'C4 1 D4 1 F4 2'),
    7: ('Bb4 1 D5 1 C5 1.5 E5 .5', [(0, 'Bb'), (2, 'C')], 'F4 2 E4 1 G4 1'),
    8: ('D5 4', [(0, 'D5')], 'G4 2 F#4 2')}
MAJOR = {
    1: ('D4 1.5 E4 .5 A4 2', [(0, 'D')], 'F#3 2 A3 1 D4 1'),
    2: ('G4 1 F#4 1 D4 2', [(0, 'Gx')], 'B3 2 A3 1 G3 1'),
    3: ('F4 1.5 G4 .5 C5 2', [(0, 'F')], 'A3 2.5 Bb3 .5 C4 1'),
    4: ('D5 1 C5 1 G4 2', [(0, 'C')], 'G3 2 C4 1 E4 1'),
    5: ('B4 1.5 C5 .5 D5 2', [(0, 'G')], 'D4 2 E4 1 G4 1'),
    6: ('F#5 1.5 E5 .5 D5 1 A4 1', [(0, 'D/F#')], 'A4 2 F#4 2'),
    7: ('Bb4 1 D5 1 C5 1.5 E5 .5', [(0, 'Bb'), (2, 'C')], 'F4 2 E4 1 G4 1'),
    8: ('D5 4', [(0, 'D5')], 'G4 2 F#4 2')}


def fit(core, n, drop=(), grow=None):
    """Makes a list n long: leaves items out in the order of `drop`, or repeats the one at `grow`."""
    items = list(core)
    keep = list(range(len(items)))
    for i in drop:
        if len(keep) > n:
            keep.remove(i)
    items = [items[i] for i in keep][-n:] if len(keep) >= n else items
    while len(items) < n:
        at = grow if grow is not None else len(core) - 1
        items.insert(at, core[at])
    return items


# ---------------------------------------------------------------- time

class Section:
    def __init__(self, name, start, stop):
        self.name, self.start, self.stop = name, start, stop
        length = stop - start
        if length < .8:
            sys.exit(f'{name} lasts {length:.2f} s. Every section needs at least .8 s')
        def cost(n):
            odd = 0 if n % 4 == 0 else (99 if name in WHOLE else .05 if n % 2 == 0 else .05 if name == 'blink' else .12)
            return abs(math.log(n * 60 / length / TEMPO[name])) + odd
        self.beats = n = min(range(2, int(length * 5) + 5), key=cost)
        self.bars = math.ceil(n / 4)
        # Relative length of each beat: the pulse leans forward or broadens inside a section, its two ends stay exact.
        ease = lambda i, last, by: 1 + by * max(0, (i - (n - last)) / last)
        shape = {'boss': lambda i: 1.09 - .18 * i / n, 'page': lambda i: 1.1 - .2 * i / n, 'ring': lambda i: ease(i, 4, .1),
                 'pour': lambda i: ease(i, 4, .16), 'cross': lambda i: ease(i, 3, .14), 'far': lambda i: ease(i, 10, .42)}.get(name, lambda i: 1)
        lengths = [shape(i) for i in range(n)]
        scale = length / sum(lengths)
        self.at = [start]
        for v in lengths:
            self.at.append(self.at[-1] + v * scale)
        self.at[-1] = stop

    def t(self, beat):
        if beat <= 0:
            return self.start + beat * (self.at[1] - self.at[0])
        if beat >= self.beats:
            return self.stop + (beat - self.beats) * (self.at[-1] - self.at[-2])
        i = int(beat)
        return self.at[i] + (beat - i) * (self.at[i + 1] - self.at[i])

    def bar(self, i):
        return 4 * i, min(4, self.beats - 4 * i)


def read_cues(path):
    cues = {}
    for line in Path(path).read_text().splitlines():
        words = line.split('#')[0].split()
        if words:
            if len(words) != 2 or words[0] not in NAMES:
                sys.exit(f'{path}: cannot read "{line.strip()}". Names: {" ".join(NAMES)}')
            cues[words[0]] = float(words[1])
    if list(cues) != NAMES or cues['start'] != 0 or sorted(cues.values()) != list(cues.values()):
        sys.exit(f'{path}: needs these cues in rising order, from start 0: {" ".join(NAMES)}')
    return cues


# ---------------------------------------------------------------- the orchestra

# part: stem, attack made up for in ms, lowest and highest note, layers of (font, bank, program, pan, dB, cents).
# Font F is FluidR3, G is GeneralUser GS. Two samples of each section, slightly apart in tuning and place, sound like more players.
PARTS = {
    'horn_far': ('distant', 40, 'B1', 'F5', [('G', 1, 60, 50, 0, 0), ('F', 0, 60, 74, -9, 4)]),
    'horn_solo': ('lead', 30, 'B1', 'F5', [('G', 1, 60, 56, 0, 0), ('F', 0, 60, 70, -7, 5)]),
    'cello_solo': ('lead', 60, 'C2', 'A5', [('G', 0, 42, 74, 0, 0), ('F', 0, 42, 82, -5, 3)]),
    'violin_lead': ('lead', 60, 'G3', 'E7', [('F', 0, 48, 40, -3, 6), ('G', 0, 48, 34, 0, -4), ('F', 0, 40, 46, -7, 0)]),
    'trumpet_lead': ('lead', 12, 'E3', 'C6', [('G', 0, 56, 72, 0, -3), ('F', 0, 56, 58, -4, 4)]),
    'trombone_lead': ('lead', 40, 'E2', 'C5', [('F', 0, 57, 84, -5, -3), ('G', 0, 57, 78, 0, 3)]),
    'horn_lead': ('lead', 40, 'B1', 'F5', [('F', 0, 60, 46, -3, -3), ('G', 0, 60, 54, 0, 4)]),
    'horn_counter': ('counter', 40, 'B1', 'F5', [('F', 0, 60, 40, -2, -3), ('G', 0, 60, 50, 0, 4)]),
    'cello_counter': ('counter', 70, 'C2', 'A5', [('F', 0, 48, 84, -5, 3), ('G', 0, 42, 80, 0, 0)]),
    'cello_short': ('spiccato', 60, 'C2', 'A5', [('G', 0, 42, 80, 0, 0), ('F', 0, 48, 88, -4, 0)]),
    'viola_short': ('spiccato', 35, 'C3', 'E6', [('G', 0, 41, 66, 0, 0), ('F', 0, 41, 74, -4, 0)]),
    'flute': ('counter', 35, 'C4', 'C7', [('G', 0, 73, 60, 0, -14), ('F', 0, 73, 68, -6, 0)]),
    'violin1': ('strings', 60, 'G3', 'E7', [('F', 0, 48, 34, -4, 6), ('G', 0, 48, 28, 0, -5)]),
    'violin2': ('strings', 60, 'G3', 'C7', [('F', 0, 48, 52, -4, 4), ('G', 0, 48, 46, 0, -5)]),
    'viola': ('strings', 60, 'C3', 'E6', [('F', 0, 48, 78, -4, -3), ('G', 0, 48, 74, 0, 4)]),
    'cello': ('strings', 60, 'C2', 'A5', [('F', 0, 48, 90, -4, 3), ('G', 0, 48, 92, 0, -4)]),
    'violin_trem': ('strings', 60, 'G3', 'E7', [('F', 0, 44, 36, -6, 0), ('G', 0, 44, 30, 0, 5)]),
    'viola_trem': ('strings', 60, 'C3', 'E6', [('F', 0, 44, 80, -6, 0), ('G', 0, 44, 76, 0, -5)]),
    'bass': ('low', 60, 'C1', 'G3', [('F', 0, 43, 76, -2, 0), ('G', 0, 48, 82, -2, 3)]),
    'tuba': ('low', 40, 'D1', 'F4', [('F', 0, 58, 72, -2, 0), ('G', 0, 57, 78, -3, 0)]),
    'pizz_low': ('pluck', 45, 'C1', 'A4', [('F', 0, 45, 84, -4, 0), ('G', 0, 45, 88, 0, 0)]),
    'pizz_high': ('pluck', 25, 'G3', 'E6', [('F', 0, 45, 44, -4, 0), ('G', 0, 45, 40, 0, 0)]),
    'harp': ('pluck', 5, 'C1', 'G7', [('F', 0, 46, 36, 0, 0), ('G', 0, 46, 44, -3, 4)]),
    'celesta': ('pluck', 3, 'C4', 'C8', [('F', 0, 8, 88, 0, 0), ('G', 0, 9, 96, -8, 0)]),
    'trombones': ('brass', 40, 'E2', 'C5', [('F', 0, 57, 86, -5, -4), ('G', 0, 57, 76, 0, 4)]),
    'trumpets': ('brass', 15, 'E3', 'C6', [('G', 1, 56, 70, 0, 4), ('F', 8, 61, 64, -6, -4)]),
    'horns': ('brass', 40, 'B1', 'F5', [('F', 0, 60, 42, -2, 4), ('G', 0, 60, 48, 0, -4)]),
    'choir': ('choir', 110, 'D2', 'B5', [('F', 0, 52, 64, 0, 12), ('G', 0, 52, 60, 2, -1)]),
    'voices': ('choir', 30, 'D3', 'B5', [('F', 0, 53, 72, -4, 0), ('G', 0, 53, 50, 0, 5)]),
    'timpani': ('drums', 5, 'C2', 'C4', [('G', 0, 47, 60, 0, 0), ('F', 0, 47, 68, -3, 0)]),
    'bells': ('pluck', 3, 'C3', 'G5', [('F', 0, 14, 80, 0, 0)])}
KIT = dict(bass_drum=36, snare=38, crash=57, cymbal=59)      # General MIDI orchestra kit


class Score:
    def __init__(self, cues):
        self.cues = cues
        self.sections = {n: Section(n, cues[n], cues[m]) for n, m in zip(NAMES, NAMES[1:])}
        self.notes = []         # part, start, end, pitch, velocity, section, beat: as written
        self.levels = {}        # part: [(second, 0 to 1)]
        self.kit = []           # second, key, velocity
        self.fx = []            # stem, sound, second, gain, pan
        self.rng = random.Random(1717)

    def note(self, part, s, beat, length, key, vel):
        if beat < s.beats:
            self.notes.append((part, s.t(beat), s.t(beat + length), key, max(12, min(127, round(vel))), s.name, beat, length))

    def level(self, part, s, points):
        """Expression, as (beat, 0 to 1) with straight lines between."""
        self.levels.setdefault(part, []).append([(s.t(b), v) for b, v in points])

    def line(self, part, s, beat, notes, vel, low=.7, high=1, up=0):
        """A sung line: every long note swells, higher notes are a little stronger, the first note of a group leans in."""
        notes = [(b + beat, d, p + up) for b, d, p in notes if b + beat < s.beats]
        if not notes:
            return
        mean = sum(p for _, _, p in notes) / len(notes)
        points = []
        for i, (b, d, p) in enumerate(notes):
            rise = low + (high - low) * i / max(1, len(notes) - 1)
            self.note(part, s, b, min(d, s.beats - b + (.5 if s.name == 'far' else 0)), p, vel + .8 * (p - mean) + (4 if b % 2 == 0 else -3))
            points += [(b, rise * .9), (b + d * .55, rise), (b + d * .97, rise * (.84 if d >= 1.5 else .95))]
        self.level(part, s, points)

    def pad(self, parts, s, spans, voicings, vel, levels, gap=0):
        """Chords as voices: a voice that keeps its note holds it."""
        for i, part in enumerate(parts):
            held = None
            for (beat, length), voices in zip(spans, voicings):
                key = voices[i]
                if held and held[2] == key and not gap:
                    held[1] += length
                else:
                    if held:
                        self.note(part, s, held[0], held[1] - gap, held[2], vel)
                    held = [beat, length, key]
            if held:
                self.note(part, s, held[0], held[1] - gap, held[2], vel)
        for part in set(parts):
            self.level(part, s, levels)

    def hit(self, key, s, beat, vel):
        self.kit.append((s.t(beat), KIT[key], vel))

    def sound(self, stem, name, second, gain=1, pan=0):
        self.fx.append((stem, name, second, gain, pan))

    def taiko(self, s, beat, size, gain, pan=0):
        self.sound('taiko', f'taiko {size} {self.rng.randrange(3)}', s.t(beat), gain * self.rng.uniform(.93, 1.05), pan)

    def spic(self, s, beat, key, gain, pan):
        self.sound('spiccato', f'spic {key} {self.rng.randrange(2)}', s.t(beat) + self.rng.gauss(0, .003), gain * self.rng.uniform(.88, 1.06), pan)


def voice_lead(chords, ranges, tops=None, avoid=None, start=None):
    """Picks a voicing for each chord: full chords, small steps, no parallel fifths or octaves, no rub with the tune."""
    out, last = [], start
    for i, (pcs, _) in enumerate(chords):
        best = None
        for v in itertools.product(*[[k for k in range(lo, hi + 1) if k % 12 in pcs] for lo, hi in ranges]):
            if any(b <= a for a, b in zip(v, v[1:])):
                continue
            c = sum(.12 * abs(k - (lo + hi) / 2) for k, (lo, hi) in zip(v, ranges))
            have = [k % 12 for k in v]
            c += sum((14 if n == 1 else 7) for n, p in enumerate(pcs[:4]) if p not in have and (len(v) > 2 or n < 2))
            c += 5 * max(0, have.count(pcs[1]) - 1) + sum(3 for a, b in zip(v[1:], v[2:]) if b - a > 12)
            c += sum(9 for a, b in zip(v, v[1:]) if b - a == 1)
            if tops and tops[i] and v[-1] != tops[i]:
                c += 40 + abs(v[-1] - tops[i])
            for m in (avoid[i] if avoid else ()):
                for k in v:
                    d = abs(k - m)
                    c += 30 if d in (1, 13) else 8 if d % 12 in (1, 11) and k > m else 3 if d == 2 else 0
            if last:
                c += sum(abs(a - b) + (4 if abs(a - b) > 5 else 0) for a, b in zip(v, last))
                for (a, a0), (b, b0) in itertools.combinations(zip(v, last), 2):
                    if a != a0 and (a - a0) * (b - b0) > 0 and (b - a) % 12 == (b0 - a0) % 12 and (b - a) % 12 in (0, 7):
                        c += 9
            if best is None or c < best[0]:
                best = (c, v)
        last = best[1]
        out.append(last)
    return out


R = lambda *names: [(pitch(a), pitch(b)) for a, b in (n.split('-') for n in names)]
CHOIR = R('C3-C4', 'G3-F4', 'C4-C5', 'G4-A5')
STRINGS = R('C3-C4', 'F3-F4', 'C4-C5')
TROMBONES = R('A2-A3', 'D3-D4', 'F3-Bb4')
TRUMPETS = R('G3-G4', 'C4-D5', 'F4-A5')


def bass_note(pc, low='C1'):
    low = pitch(low)
    return low + (pc - low) % 12


def ladder(pcs, low, high):
    return [k for k in range(pitch(low), pitch(high) + 1) if k % 12 in pcs]


# ---------------------------------------------------------------- composition

def compose(cues):
    q = Score(cues)
    S = q.sections

    def spans(s, names, up=0):
        """[(beat, length)], [chord] for one chord name each bar, or several as 'Bb C'."""
        at, chords = [], []
        for i, name in enumerate(names):
            begin, length = s.bar(i)
            parts = name.split()
            for j, part in enumerate(parts):
                at.append((begin + length * j / len(parts), length / len(parts)))
                chords.append(chord(part, up))
        return at, chords

    def melody_in(notes, at):
        """The notes longer than a quarter beat that sound during each span."""
        return [[p for b, d, p in notes if b < a + l - .01 and b + d > a + .01] for a, l in at]

    def bass_line(s, at, chords, vel, levels, low='C1', octave=False, tuba=True):
        held = []
        for (b, l), (_, pc) in zip(at, chords):
            key = bass_note(pc, low)
            if held and held[-1][2] == key:
                held[-1][1] += l
            else:
                held.append([b, l, key])
        for b, l, key in held:
            q.note('bass', s, b, l, key, vel)
            if octave:
                q.note('cello', s, b, l, key + 12, vel)
            if tuba:
                q.note('tuba', s, b, l, key + (12 if key < 29 else 0), vel)
        for part in ['bass'] + ['tuba'] * tuba + ['cello'] * octave:
            q.level(part, s, levels)

    def drive(s, begin, stop, pcs, root, gain, high=True, step=.25, rise=0):
        """Short strings: low eighths in 3+3+2, violas and violins in sixteenths over the chord."""
        n = 0
        length = stop - begin
        low, mid, top = bass_note(root, 'C2'), ladder(pcs, 'C4', 'C5'), ladder(pcs, 'G4', 'A5')
        while begin + n * step < stop - .01:
            b = begin + n * step
            g = gain * (1 + rise * n * step / length)
            accent = 1.25 if (b % 4) in (0, 1.5, 3) else 1 if b % 1 == 0 else .72
            if b % .5 == 0:
                key = low + (12 if (b % 4) in (1, 2.5, 3.5) else 0)
                q.spic(s, b, key, 1.15 * g * accent, .35)
                q.spic(s, b, key + 12, .6 * g * accent, .25)
                q.note('cello_short', s, b, .34, key, 60 + 40 * min(1.2, g * accent))
            q.spic(s, b, mid[(0, 1, 0, 2, 0, 1, 2, 1)[n % 8] % len(mid)], .85 * g * accent, .15)
            if accent > 1:
                q.note('viola_short', s, b, .3, mid[0], 62 + 36 * min(1.2, g))
            if high:
                q.spic(s, b, top[(0, 1, 2, 3, 2, 1, 3, 1)[n % 8] % len(top)], .7 * g * accent, -.4)
            n += 1

    def roll(s, begin, stop, key, a, b, part='timpani'):
        n = max(2, round((s.t(stop) - s.t(begin)) * 13))
        for i in range(n):
            at = begin + (stop - begin) * i / n
            v = a + (b - a) * (i / n) ** 1.5
            if part == 'timpani':
                q.note('timpani', s, at, .4, key, v + (3 if i % 2 else -2))
            else:
                q.hit(part, s, at, round(v + (4 if i % 2 else -3)))

    def stab(s, beat, name, vel, length=.4, top=None):
        pcs, bass = chord(name)
        tbn = voice_lead([(pcs, bass)], TROMBONES)[0]
        tpt = voice_lead([(pcs, bass)], TRUMPETS, [top] if top else None)[0]
        for k in tbn:
            q.note('trombones', s, beat, length, k, vel)
        for k in tpt:
            q.note('trumpets', s, beat, length, k, vel - 4)
        q.note('tuba', s, beat, length, bass_note(bass, 'D1'), vel)
        for part in ('trombones', 'trumpets', 'tuba'):
            q.level(part, s, [(beat, 1), (beat + length, .85)])

    # start: open fifth in the low strings, a thread of high violin, the horn far off with the head of the theme.
    s = S['start']
    names = fit(['D5', 'D5', 'Bb'], s.bars, (1, 2), 1)
    at, ch = spans(s, names)
    n = s.beats
    bass_line(s, at, ch, 58, [(0, .35), (n * .4, .8), (n * .8, .7), (n, .8)], tuba=False)
    pads = [(50, 57, 62) if c[1] == 2 else (50, 58, 65) for c in ch]
    q.pad(['cello', 'viola', 'violin2'], s, at, pads, 52, [(0, .3), (n * .4, .75), (n * .8, .7), (n, .85)])
    q.note('violin1', s, 0, n, 81, 40)
    q.level('violin1', s, [(0, .2), (n * .5, .6), (n, .45)])
    last = 4 * (s.bars - 1)
    call = min(1, n / 12)
    q.line('horn_far', s, 2 * call, [(b * call, min(d, 3.6 if s.bars < 2 else (last - .1) / call - 2 - b) * call, p) for b, d, p in seq('D4 1.5 E4 .5 A4 8')], 84, .7, .95)
    if s.bars > 1:
        q.line('horn_far', s, last, seq('G4 1 F4 1 D4 2.6'), 76, .85, .6)
    for i, k in enumerate((74, 81, 86, 88)):
        q.note('celesta', s, 4 * call + 1 + i * .5, 1, k, 46 - 3 * i)
    q.sound('booms', 'boom 36.7 2.2', 0, .3)
    q.taiko(s, last, 'low', .22)

    # enter: the pulse, and a cello that carries the theme on.
    s = S['enter']
    names = fit(['Dm', 'F/A', 'C'], s.bars, (0, 1), 0)
    at, ch = spans(s, names)
    n = s.beats
    tune = []
    for i, bar in zip((s.bars - 2, s.bars - 1), (3, 4)):
        if i >= 0:
            tune += [(b + 4 * i, d, p - 12) for b, d, p in seq(MINOR[bar][0])]
    v = voice_lead(ch, STRINGS[1:], avoid=melody_in(tune, at))
    q.pad(['viola', 'violin2'], s, at, v, 50, [(0, .45), (n, .8)])
    bass_line(s, at, ch, 56, [(0, .5), (n, .85)], tuba=False)
    q.line('cello_solo', s, 0, tune, 88, .8, 1)
    for (b, l), (pcs, root) in zip(at, ch):
        low, mid = bass_note(root, 'C2'), ladder(pcs, 'C4', 'C5')
        for i in range(int(l)):
            grow = (b + i) / n
            q.note('pizz_low', s, b + i, .5, low + (7 if i % 4 == 2 and (root + 7) % 12 in pcs else 0), 62 + 26 * grow)
            if i % 2 == 0:
                q.taiko(s, b + i, 'low', .2 + .16 * grow, -.1)
            for j in range(2):
                e = 2 * i + j
                q.spic(s, b + e / 2, mid[(0, 0, 1, 0, 2, 0, 1, 0)[e % 8] % len(mid)], (.2 + .3 * grow) * (1.2 if e % 4 == 0 else .85), .15)
                if e % 4 in (1, 3):
                    q.note('pizz_high', s, b + e / 2, .4, mid[(e // 2) % len(mid)] + 12, 46 + 24 * grow)
    roll(s, max(0, n - 2), n, 45, 30, 78)
    q.sound('rise', 'swell 1.6', s.stop - 1.6, .35)

    # boss: the bass sinks D, D flat, C, A while the choir climbs A, B flat, C, C sharp.
    s = S['boss']
    names = fit(['Dm', 'Bbm/Db', 'F/C', 'A'], s.bars, (2, 1, 0), 0)
    at, ch = spans(s, names)
    n = s.beats
    tops = dict(zip(['Dm', 'Bbm/Db', 'F/C', 'A'], (69, 70, 72, 73)))
    v = voice_lead(ch, CHOIR, [tops[x] for x in names])
    q.pad(['choir'] * 4, s, at, v, 92, [(0, .38), (n * .6, .72), (n, 1)])
    q.pad(['viola_trem', 'violin_trem', 'violin_trem'], s, at, [(a, b, c) for _, a, b, c in v], 84, [(0, .45), (n, 1)])
    q.pad(['violin_trem'], s, at, [(x[3] + 12,) for x in v], 76, [(0, .4), (n, 1)])
    bass_line(s, at, ch, 100, [(0, .9), (n, 1)], octave=True)
    for i, ((b, l), (pcs, root)) in enumerate(zip(at, ch)):
        low = bass_note(root, 'A2') if i else 50
        if l > 3:       # the growl: the root leans on the half step above
            q.line('trombones', s, b, [(0, 2.5, low), (2.5, .5, low + 1), (3, 1, low)], 96, .8, 1)
        else:
            q.line('trombones', s, b, [(0, l, low)], 96, .9, 1)
        q.note('timpani', s, b, 1, bass_note(root, 'C2'), 104)
        q.taiko(s, b, 'low', .85)
        q.sound('booms', f'boom {440 * 2 ** ((bass_note(root, "C1") - 69) / 12):.1f} 1.6', s.t(b), .55 if i else 1)
        if i % 2 == 0:
            q.sound('braam', f'braam {bass_note(root, "C1")} 3.4', s.t(b), 1 if i == 0 else .75)
        hits = [(), (3,), (1.5, 3), tuple(x / 2 for x in range(1, 8))][min(3, i + max(0, 4 - s.bars))]
        for h in hits:
            if h < l:
                q.taiko(s, b + h, 'mid' if h % 1 else 'low', .35 + .4 * (b + h) / n, .3 if h % 1 else -.2)
        if i >= len(at) / 2:
            drive(s, b, b + l, pcs, root, .35 + .45 * b / n, high=i == len(at) - 1, rise=.2)
    q.hit('crash', s, 0, 96)
    q.hit('bass_drum', s, 0, 112)
    roll(s, max(0, n - 4), n, 45, 40, 112)
    q.sound('rise', 'swell 2.4', s.stop - 2.4, .7)

    # fight: the ostinato, taikos in 3+3+2, brass between the calls of the horns, who play the theme over it.
    s = S['fight']
    n = s.beats
    full = n // 4
    bars = fit([1, 2, 5], full, (1, 2, 0), 1)
    names = [MINOR[b][1][0][1] for b in bars] + (['A'] if n % 4 else [])
    at, ch = spans(s, names)
    tune = [(b + 4 * i, d, p) for i, k in enumerate(bars) for b, d, p in seq(MINOR[k][0])]
    if n % 4:
        tune += [(4 * full, n % 4, 76)] if n % 4 < 2 else [(4 * full, (n % 4) / 2, 76), (4 * full + (n % 4) / 2, (n % 4) / 2, 73)]
    for part, up in (('horn_lead', 0), ('trombone_lead', -12)):
        q.line(part, s, 0, tune, 106, .88, 1, up)
    v = voice_lead(ch, STRINGS, avoid=melody_in(tune, at))
    q.pad(['cello', 'viola', 'violin2'], s, at, v, 84, [(0, .6), (n, .8)])
    for i, ((b, l), (pcs, root)) in enumerate(zip(at, ch)):
        drive(s, b, b + l, pcs, root, .8 + .2 * b / n)
        for h, size, g in ((0, 'low', 1), (.75, 'high', .4), (1.5, 'low', .8), (2, 'high', .45), (2.5, 'mid', .55), (3, 'low', .8), (3.5, 'mid', .6), (3.75, 'high', .5)):
            if h < l:
                q.taiko(s, b + h, size, g * .85, {'low': 0, 'mid': .4, 'high': -.45}[size])
        q.note('timpani', s, b, .8, bass_note(root, 'C2'), 104)
        for h, d in ((0, 1.4), (1.5, 1.4), (3, 1)):
            if h < l:
                q.note('bass', s, b + h, min(d, l - h), bass_note(root), 104)
                q.note('tuba', s, b + h, min(d, l - h) * .6, bass_note(root, 'D1'), 92)
        if i % 2 == 0:
            stab(s, b, names[i], 104)
        if l == 4:
            stab(s, b + 3.5, names[i], 94, .3)
        q.hit('snare', s, b + 2, 74)
    for part in ('bass', 'tuba'):
        q.level(part, s, [(0, 1)])
    for i, b in enumerate(range(0, n, 8)):
        q.hit('crash', s, b, 104 if not i else 88)
    q.hit('bass_drum', s, 0, 118)
    q.sound('booms', 'boom 36.7 1.2', s.start, .8)
    q.sound('rise', 'swell 1.6', s.stop - 1.6, .7)

    # blink: a beat and a half of nothing but light, then the orchestra slams back.
    s = S['blink']
    n = s.beats
    hole = min(1.5, n / 2)
    q.sound('gap', 'shimmer 1.9 86 93 98 101', s.start + .015, 1)
    back = min(.8, s.t(hole) - s.start - .1)
    q.sound('gap', f'swell {back:.2f}', s.t(hole) - back, .55)
    turn = max(hole, n - 2)
    drive(s, hole, turn, chord('Dm')[0], 2, 1)
    drive(s, turn, n, chord('Bb')[0], 10, 1.05)
    v = voice_lead([chord('Dm'), chord('Bb')], CHOIR, [77, 77])
    q.pad(['choir'] * 4, s, [(hole, turn - hole), (turn, n - turn)], v, 100, [(hole, 1), (n, .9)])
    for b, name, vel in ((hole, 'Dm', 118), (hole + 1.5, 'Dm', 104), (hole + 3, 'Dm', 104), (turn, 'Bb', 110), (turn + 1, 'C', 114)):
        if b < n:
            stab(s, b, name, vel, .5)
    b = hole
    while b < n:
        q.taiko(s, b, ('low', 'mid', 'high')[int((b - hole) * 2) % 3], .95 if int((b - hole) * 2) % 3 == 0 else .6, (-.1, .4, -.4)[int((b - hole) * 2) % 3])
        b += .5
    q.note('bass', s, hole, turn - hole, 26, 108)
    q.note('bass', s, turn, n - turn, 34, 108)
    q.level('bass', s, [(0, 1)])
    q.note('timpani', s, hole, 1, 38, 116)
    q.hit('crash', s, hole, 112)
    q.hit('bass_drum', s, hole, 122)
    q.sound('booms', 'boom 36.7 1.6', s.t(hole), 1)
    q.sound('braam', 'braam 26 2.2', s.t(hole), .7)

    # page: half the speed, the head of the theme climbs D, C, F, G, A, and the drums double up bar after bar.
    s = S['page']
    n = s.beats
    core = [('Dm', 74, 'D4 1.5 E4 .5 A4 2'), ('C/E', 76, 'C4 1.5 D4 .5 G4 2'), ('F', 77, 'F4 1.5 G4 .5 C5 2'),
            ('Gm', 79, 'G4 1.5 A4 .5 D5 2'), ('Asus', 81, 'A4 1.5 B4 .5 E5 2'), ('A', 81, 'E5 4')]
    pick = fit(core, s.bars, (1, 3, 4, 2, 0), 0)
    at, ch = spans(s, [c[0] for c in pick])
    tune = [(b + 4 * i, d, p) for i, c in enumerate(pick) for b, d, p in seq(c[2])]
    v = voice_lead(ch, CHOIR, [c[1] for c in pick], melody_in(tune, at))
    q.pad(['choir'] * 4, s, at, v, 104, [(0, .34), (n * .5, .62), (n, 1)])
    q.pad(['cello', 'viola_trem', 'violin_trem', 'violin_trem'], s, at, v, 96, [(0, .36), (n * .5, .65), (n, 1)])
    q.pad(['violin1'], s, at, [(x[3] + 12,) for x in v], 88, [(0, .3), (n, 1)])
    bass_line(s, at, ch, 100, [(0, .6), (n, 1)])
    half = 4 * (s.bars // 2)
    q.line('horn_lead', s, 0, [x for x in tune], 100, .6, 1)
    q.line('trumpet_lead', s, 0, [x for x in tune if x[0] >= half], 100, .75, 1)
    q.line('trombone_lead', s, 0, [(b, d, p - 12) for b, d, p in tune if b >= half], 100, .75, 1)
    for i, (pcs, root) in enumerate(ch):
        b, l = s.bar(i)
        step = [2, 1, .5, .5, 1 / 3, .25][round(5 * i / max(1, s.bars - 1))]
        k = 0
        while k * step < l - .01:
            g = .42 + .5 * (b + k * step) / n
            down = k * step % 2 == 0
            q.taiko(s, b + k * step, 'low' if down else ('mid', 'high')[k % 2], g * (1.05 if down else .62), 0 if down else (-.4, .4)[k % 2])
            k += 1
        tones = ladder(pcs, 'D5', 'D7')
        for k in range(int(l * (2 if i < s.bars / 2 else 4))):
            per = 2 if i < s.bars / 2 else 4
            q.note('celesta', s, b + k / per, .5, tones[(k * 2 if k % 2 == 0 else k + 2) % len(tones)], 60 + 22 * b / n)
        if i >= s.bars / 2 - .5:
            drive(s, b, b + l, pcs, root, .45 + .5 * b / n, rise=.15)
    q.taiko(s, 0, 'low', .9)
    q.hit('bass_drum', s, 0, 104)
    q.hit('cymbal', s, 0, 76)
    q.sound('booms', 'boom 36.7 2.2', s.start, .7)
    roll(s, max(0, n - 8), n, 45, 34, 122)
    roll(s, max(0, n - 4), n, 0, 24, 108, 'snare')
    long = min(5.5, s.stop - s.start - .5)
    q.sound('rise', f'riser {long:.2f}', s.stop - .4 - long, 1)
    q.sound('rise', 'swell 2.4', s.stop - .4 - 2.4, .9)

    # hit: after the silence everything at once, then dust. An open fifth, neither minor nor major yet.
    s = S['hit']
    n = s.beats
    long = n * .5
    for key in (50, 57, 62, 69, 74, 81):
        q.note('choir', s, 0, long, key, 122)
    q.level('choir', s, [(0, 1), (1, .9), (long * .5, .55), (long, .15)])
    for part, keys in (('trombones', (45, 50, 57)), ('trumpets', (62, 69, 74)), ('horns', (57, 62, 69))):
        for key in keys:
            q.note(part, s, 0, long * .8, key, 124)
        q.level(part, s, [(0, 1), (1, .8), (long * .4, .45), (long * .8, .12)])
    for part, keys in (('violin_trem', (74, 81, 86)), ('viola_trem', (62, 69))):
        for key in keys:
            q.note(part, s, 0, n * .7, key, 118)
        q.level(part, s, [(0, 1), (1, .85), (long, .4), (n * .7, .15)])
    q.note('bass', s, 0, n, 26, 122)
    q.note('cello', s, 0, n, 45, 112)
    q.note('tuba', s, 0, long, 38, 122)
    for part in ('bass', 'cello'):
        q.level(part, s, [(0, 1), (1, .85), (long, .45), (n, .4)])
    q.level('tuba', s, [(0, 1), (long, .3)])
    q.note('violin1', s, n * .5, n * .5, 81, 48)
    q.level('violin1', s, [(n * .5, .1), (n * .85, .6), (n, .5)])
    q.note('timpani', s, 0, 2, 38, 127)
    q.note('timpani', s, 0, 2, 45, 120)
    for size, pan in (('low', 0), ('low', -.2), ('mid', .4), ('high', -.4)):
        q.taiko(s, 0, size, .85, pan)
    q.sound('booms', 'boom 36.7 3.6', s.start, 1.2)
    q.sound('braam', 'braam 26 4.2', s.start, 1.05)
    q.sound('rise', 'crash', s.start, 1)
    q.sound('rubble', 'rubble 4.0', s.start + .1, 1)
    q.hit('crash', s, 0, 127)
    q.hit('cymbal', s, 0, 124)
    q.hit('bass_drum', s, 0, 127)
    for b, g in ((n * .3, .42), (n * .45, .22)):        # it falls
        q.taiko(s, b, 'low', g)
        q.sound('booms', 'boom 36.7 1.6', s.t(b), g)
    for i, k in enumerate((62, 69, 74, 76, 81)):
        q.note('harp', s, n * .7 + i * .5, 2, k, 50 + 2 * i)
        q.level('harp', s, [(0, 1)])

    # walk and ring: the theme once whole, horn alone first, then violins with a new voice for each who joins.
    def phrase(table, first, count):
        """The four bars of a half of the theme, held longer or cut to the bars there are. 0 is a bar of rest for the tune."""
        four = [first, first + 1, first + 2, first + 3]
        if count > 7 and first == 1:
            return list(range(1, 9)) + [0] * (count - 8)
        return fit(four, count, (1, 0, 2), None) if count <= 4 else four + [0] * (count - 4)

    def theme(table, bars, up=0):
        tune, counter, names, last = [], [], [], None
        for i, k in enumerate(bars):
            if k:
                tune += [(b + 4 * i, d, p) for b, d, p in seq(table[k][0], up)]
                counter += [(b + 4 * i, d, p) for b, d, p in seq(table[k][2], up)]
                last = ' '.join(c for _, c in table[k][1])
            elif tune[-1][0] + tune[-1][1] == 4 * i:
                b, d, p = tune[-1]
                tune[-1] = (b, d + 2, p)
            names.append(last if k else last.split()[-1])
        return tune, counter, names

    s = S['walk']
    n = s.beats
    tune, counter, names = theme(MINOR, phrase(MINOR, 1, s.bars))
    at, ch = spans(s, names)
    q.line('horn_solo', s, 0, tune, 96, .8, 1)
    v = voice_lead(ch, STRINGS, avoid=melody_in(tune, at))
    q.pad(['cello', 'viola', 'violin2'], s, at, v, 60, [(0, .5), (n, .8)])
    bass_line(s, at, ch, 58, [(0, .55), (n, .75)], tuba=False)
    q.line('cello_counter', s, 0, [x for x in counter if x[0] >= n / 2], 74, .6, .8)
    for (b, l), (pcs, root) in zip(at, ch):
        tones = [bass_note(root, 'C2')] + ladder(pcs, 'A3', 'F5')
        for k in range(int(l * 2)):
            q.note('harp', s, b + k / 2, 1.5, tones[(0, 1, 2, 3, 4, 3, 2, 3)[k % 8] % len(tones)], 62 - (0 if k % 4 == 0 else 8) + 8 * b / n)
    q.level('harp', s, [(0, .9)])
    q.taiko(s, 0, 'low', .22)

    s = S['ring']
    n = s.beats
    tune, counter, names = theme(MINOR, phrase(MINOR, 5, s.bars))
    at, ch = spans(s, names)
    q.line('violin_lead', s, 0, tune, 94, .78, 1)
    q.line('horn_solo', s, 0, [(b, d, p - 12) for b, d, p in tune], 78, .6, .85)
    q.line('cello_counter', s, 0, counter, 90, .75, 1)                              # the second voice
    v = voice_lead(ch, STRINGS, avoid=[a + b for a, b in zip(melody_in(tune, at), melody_in(counter, at))])
    q.pad(['cello', 'viola', 'violin2'], s, at, v, 68, [(0, .6), (n, .95)])
    bass_line(s, at, ch, 70, [(0, .65), (n, .95)], tuba=False)
    join = lambda i: 4 * round(i * s.bars / 4)
    upper = {5: 'D5 2 G5 2', 6: 'A5 2 F5 2', 7: 'F5 2 G5 2', 8: 'A5 4'}
    third = [(b + 4 * i, d, p) for i, k in enumerate(phrase(MINOR, 5, s.bars)) if k for b, d, p in seq(upper[k])]
    q.line('flute', s, 0, [x for x in third if x[0] >= join(1)], 78, .7, .95)      # the third
    for i in range(2, 4):                                                          # men and women of the choir
        b0 = join(i)
        w = voice_lead(ch, CHOIR, avoid=melody_in(tune, at))
        for j in ((1, 2) if i == 2 else (0, 3)):
            sp = [(a, c) for a, c in zip(at, w) if a[0] >= b0]
            if sp:
                q.pad(['voices'], s, [a for a, _ in sp], [(c[j],) for _, c in sp], 74, [(b0, .5), (n, .95)])
    for (b, l), (pcs, root) in zip(at, ch):
        tones = [bass_note(root, 'C2')] + ladder(pcs, 'A3', 'A5')
        for k in range(int(l * 2)):
            q.note('harp', s, b + k / 2, 1.5, tones[(0, 1, 2, 3, 4, 5, 4, 3)[k % 8] % len(tones)], 66 + 10 * b / n - (0 if k % 4 == 0 else 7))
        if b >= join(1):
            for k in range(int(l)):
                q.note('pizz_low', s, b + k, .5, bass_note(root, 'C2'), 56 + 14 * b / n)
            q.taiko(s, b, 'low', .2 + .15 * b / n)
            glow = ladder(pcs, 'D6', 'A7')
            for k in range(int(l)):
                q.note('celesta', s, b + k + .5, 1, glow[(0, 2, 1, 3)[k % 4] % len(glow)], 52 + 14 * b / n)
    q.level('harp', s, [(0, .95)])
    q.sound('rise', 'swell 1.6', s.stop - 1.6, .25)

    # pour: light instead of threat. Triplets run upward, the head of the theme passes from one player to the next.
    s = S['pour']
    n = s.beats
    core = [('D/F#', 69, 'D4 1.5 E4 .5 A4 2', 'horn_lead'), ('G', 71, 'G4 1.5 A4 .5 D5 2', 'violin_lead'), ('Bm', 74, 'B3 1.5 C#4 .5 F#4 2', 'cello_solo'),
            ('Em7', 76, 'E4 1.5 F#4 .5 B4 2', 'horn_lead'), ('Asus A', 76, 'A4 1.5 B4 .5 E5 2', 'trumpet_lead')]
    pick = fit(core, s.bars, (2, 0, 1, 3), 1)
    at, ch = spans(s, [c[0] for c in pick])
    tops = [t for c in pick for t in ([c[1]] * len(c[0].split()))]
    tune = []
    for i, c in enumerate(pick):
        bar = seq(c[2])
        tune += [(b + 4 * i, d, p) for b, d, p in bar]
        q.line(c[3], s, 4 * i, bar, 94 + 3 * i, .82, 1)
        if i >= s.bars - 2:
            q.line('violin_lead', s, 4 * i, bar, 96, .85, 1, 12)
    v = voice_lead(ch, CHOIR, tops, melody_in(tune, at))
    q.pad(['choir'] * 4, s, at, v, 98, [(0, .36), (n * .6, .7), (n, 1)])
    q.pad(['cello', 'viola', 'violin2'], s, at, [x[:3] for x in v], 84, [(0, .5), (n, 1)])
    q.pad(['violin1'], s, at, [(x[3] + 12,) for x in v], 80, [(0, .35), (n, .95)])
    bass_line(s, at, ch, 88, [(0, .55), (n, 1)], tuba=False)
    for (b, l), (pcs, root) in zip(at, ch):
        tones = [bass_note(root, 'C2')] + ladder(pcs, 'D3', 'F#6')
        shine = ladder(pcs, 'A5', 'F#7')
        for k in range(round(l * 3)):
            up = k + (0 if b % 4 == 0 else round(l * 3))
            q.note('harp', s, b + k / 3, 1.2, tones[(up if up < 12 else 24 - up) % len(tones)], 70 + 22 * b / n - (0 if k % 3 == 0 else 8))
            q.note('celesta', s, b + k / 3, .8, shine[(0, 2, 1, 3, 2, 4)[k % 6] % len(shine)], 54 + 26 * b / n)
            q.spic(s, b + k / 3, ladder(pcs, 'A4', 'A5')[(0, 1, 2, 1, 2, 0)[k % 6]], (.16 + .5 * b / n) * (1.2 if k % 3 == 0 else .8), (-.4, .1, .3)[k % 3])
        if b >= n * .55:
            for k in range(round(l * (1 if b < n * .75 else 2))):
                step = 1 if b < n * .75 else .5
                q.taiko(s, b + k * step, 'low' if k * step % 2 == 0 else 'mid', .3 + .5 * (b + k * step) / n, 0 if k % 2 == 0 else .35)
    q.level('harp', s, [(0, .9), (n, 1)])
    q.level('celesta', s, [(0, .8), (n, 1)])
    roll(s, max(0, n - 5), n, 45, 30, 112)
    long = min(4.5, s.stop - s.start)
    q.sound('rise', f'lift {long:.2f}', s.stop - long, .9)
    q.sound('rise', 'swell 2.4', s.stop - 2.4, .9)

    # open, cross, far: the theme in major, in brass and high strings, with the horns against it.
    def triumph(s, bars, up, power, broad=False, extra=None):
        n = s.beats
        tune, counter, names = theme(MAJOR, bars, up)
        if extra:
            names[-1] = extra
        at, ch = spans(s, names, up)
        q.line('trumpet_lead', s, 0, tune, 108 + power, .9, 1)
        q.line('trombone_lead', s, 0, tune, 104 + power, .88, 1, -12)
        q.line('violin_lead', s, 0, tune, 108 + power, .9, 1, 12)
        q.line('horn_counter', s, 0, [(b, d, p - (12 if p > 77 else 0)) for b, d, p in counter], 106 + power, .88, 1)
        both = [a + b for a, b in zip(melody_in(tune, at), melody_in(counter, at))]
        v = voice_lead(ch, CHOIR, avoid=both)
        q.pad(['choir'] * 4, s, at, v, 112 + power, [(0, 1), (n * .3, .84), (n, 1)])
        w = voice_lead(ch, STRINGS, avoid=both)
        q.pad(['cello', 'viola', 'violin2'], s, at, w, 96, [(0, .95), (n, 1)])
        q.pad(['trombones'] * 2, s, at, [x[:2] for x in w], 88, [(0, .9), (n * .3, .7), (n, .9)])
        bass_line(s, at, ch, 106, [(0, 1), (n * .3, .9), (n, 1)])
        for i, ((b, l), (pcs, root)) in enumerate(zip(at, ch)):
            q.note('timpani', s, b, 1, bass_note(root, 'C2'), 100)
            drive(s, b, b + l, pcs, root, .5 if broad else .62, high=not broad)
            tones = [bass_note(root, 'C2')] + ladder(pcs, 'D3', 'F#6')
            for k in range(round(l * 4)):
                kk = k + round((b % 4) * 4)
                q.note('harp', s, b + k / 4, 1, tones[(kk if kk < 8 else 16 - kk) % len(tones)], 84 if k % 4 == 0 else 72)
        for i in range(s.bars):
            b, l = s.bar(i)
            hits = ((0, 'low', 1), (2, 'low', .7), (3, 'mid', .5), (3.5, 'mid', .55)) if broad else \
                   ((0, 'low', 1), (1.5, 'mid', .5), (2, 'low', .75), (2.5, 'high', .4), (3, 'mid', .55), (3.5, 'mid', .6), (3.75, 'high', .45))
            for h, size, g in hits:
                q.taiko(s, b + h, size, g * .85, {'low': 0, 'mid': .4, 'high': -.45}[size])
            if not broad:
                for h, g in ((1, 62), (2, 78), (2.75, 48), (3, 66), (3.5, 60)):
                    q.hit('snare', s, b + h, g)
            if i % 2 == 0:
                q.hit('crash', s, b, 116 if i == 0 else 92)
                q.hit('bass_drum', s, b, 116 if i == 0 else 100)
        q.level('harp', s, [(0, 1)])
        q.note('bells', s, 0, 4, 62 + up, 100)

    s = S['open']
    triumph(s, phrase(MAJOR, 1, s.bars), 0, 6)
    q.sound('booms', 'boom 36.7 2.8', s.start, .85)
    q.sound('braam', 'braam 26 2.6', s.start, .5)
    q.sound('rise', 'crash', s.start, .7)
    q.sound('shine', 'shimmer 4.5 86 90 93 98 102', s.start, .8)

    s = S['cross']
    bars = phrase(MAJOR, 5, s.bars)
    triumph(s, bars, 0, 2, extra='Bb C' if not bars[-1] else None)
    q.sound('booms', 'boom 49.0 1.6', s.start, .7)
    roll(s, max(0, s.beats - 4), s.beats, 48, 36, 112)
    q.sound('rise', 'swell 2.4', s.stop - 2.4, .8)

    s = S['far']
    n = s.beats
    bars = fit([1, 2, 3, 4, 5, 6, 7], s.bars, (1, 3, 4, 2, 0), 0) if s.bars <= 7 else [1, 2, 3, 4, 5, 6, 7]
    if s.bars > 7:          # time to look round first: the open chord alone, then the theme
        bars = [1, 2, 3, 4] * ((s.bars - 7) // 4) + bars
        bars = bars[-s.bars:] if len(bars) >= s.bars else [1, 2] * ((s.bars - len(bars) + 1) // 2) + bars
        bars = bars[-s.bars:]
    triumph(s, bars, 3, 10, broad=True)
    q.sound('booms', 'boom 43.7 3.2', s.start, .85)
    q.sound('rise', 'crash', s.start, .8)
    q.sound('shine', 'shimmer 4.5 89 96 101 103 108', s.start, 1)
    q.sound('shine', 'shimmer 4.5 89 96 101 103 108', s.t(n / 2), .6)
    for k, key in enumerate((89, 96, 91, 84, 96, 101, 91, 96) * (n // 4)):
        q.note('celesta', s, k / 2, 1, key, 66)
        if k / 2 % 4 == 0:
            q.level('celesta', s, [(k / 2, .8)])
    q.notes = [x for x in q.notes if not (x[0] == 'celesta' and x[5] == 'far' and x[6] >= 8)]
    roll(s, max(0, n - 4), n, 48, 40, 118)
    q.sound('rise', 'swell 2.4', s.stop - 2.4, 1)

    # end: the eighth bar of the theme is the last chord, F with its ninth.
    s = Section('end', cues['end'], cues['end'] + TAIL)
    q.sections['end'] = s
    n = s.beats
    fade = [(0, 1), (n * .25, .85), (n * .7, .4), (n, .1)]
    for part, keys, vel in (('trumpet_lead', (77,), 120), ('trombone_lead', (65,), 118), ('violin_lead', (89,), 118), ('horn_counter', (72, 69), 116),
                            ('choir', (53, 60, 69, 77), 122), ('cello', (48, 53), 108), ('viola', (60, 65), 108), ('violin1', (84, 91), 100),
                            ('trombones', (48, 53, 57), 108), ('trumpets', (69, 72), 104), ('bass', (29,), 118), ('tuba', (41,), 116)):
        for key in keys:
            q.note(part, s, 0, n * .72, key, vel)
        q.level(part, s, fade)
    q.note('timpani', s, 0, 2, 41, 122)
    q.note('bells', s, 0, 4, 65, 110)
    for i, k in enumerate((53, 60, 65, 69, 72, 77, 79, 84, 89, 91, 96)):
        q.note('harp', s, i * .12, 3, k, 92)
    q.level('harp', s, [(0, 1)])
    q.taiko(s, 0, 'low', 1.1)
    q.taiko(s, 0, 'mid', .7, .4)
    q.hit('crash', s, 0, 120)
    q.hit('bass_drum', s, 0, 122)
    q.sound('booms', 'boom 43.7 2.8', s.start, .95)
    q.sound('rise', 'crash', s.start, .7)
    q.sound('shine', 'shimmer 2.6 89 96 101 103 108', s.start, .9)
    q.hole = (S['blink'].start, S['blink'].t(hole)), (S['hit'].start - .4, S['hit'].start)
    return q


# ---------------------------------------------------------------- checks on the written notes

def check(q):
    """Lists notes out of range, and half-step rubs (minor second or ninth) that last more than half a beat."""
    problems, rubs = [], []
    for part, a, b, key, vel, name, beat, length in q.notes:
        lo, hi = pitch(PARTS[part][2]), pitch(PARTS[part][3])
        if not lo <= key <= hi:
            problems.append(f'range: {part} plays {key} ({lo} to {hi}) in {name} at beat {beat:g}')
    tuned = sorted((x for x in q.notes if x[0] != 'timpani' and x[0] not in ('harp', 'celesta', 'pizz_high', 'pizz_low', 'bells')), key=lambda x: x[1])
    for i, x in enumerate(tuned):
        for y in tuned[i + 1:]:
            if y[1] >= x[2] - .001:
                continue
            s = q.sections[y[5]]
            beat = (s.stop - s.start) / s.beats
            common = (min(x[2], y[2]) - y[1]) / beat
            gap = abs(x[3] - y[3])
            if common > .55 and gap % 12 == 1 or common > .55 and gap == 11:
                low, high = sorted((x, y), key=lambda z: z[3])
                rubs.append((y[5], round(y[6], 2), f'{low[0]} {low[3]}', f'{high[0]} {high[3]}', gap, round(common, 2)))
    return problems, sorted(set(rubs), key=lambda r: (NAMES.index(r[0]), r[1]))


# ---------------------------------------------------------------- MIDI

def vlq(n):
    out = [n & 127]
    while n := n >> 7:
        out.append(128 | n & 127)
    return bytes(out[::-1])


def midi_files(q, folder):
    """One file for each stem and font. The tempo is in the note times, a tick is a tenth of a millisecond."""
    files, rng = {}, random.Random(42)
    channels = {}
    end = q.cues['end'] + TAIL
    by_part = {}
    for x in q.notes:
        by_part.setdefault(x[0], []).append(x)
    for part, notes in by_part.items():
        stem, lead, _, _, layers = PARTS[part]
        solo = part.endswith(('solo', 'far'))
        for font, bank, program, pan, db, cents in layers:
            events = files.setdefault((stem, font), [])
            c = channels[stem, font] = channels.get((stem, font), -1) + 1
            c += c >= 9
            bend = 8192 + round(cents * 8192 / 200)
            events += [(0, 0, bytes(m)) for m in ((0xb0 | c, 0, bank), (0xc0 | c, program), (0xb0 | c, 10, pan), (0xb0 | c, 7, round(112 * 10 ** (db / 40))),
                                                  (0xe0 | c, bend & 127, bend >> 7), (0xb0 | c, 11, 90))]
            # Expression, a value each 25 ms.
            curves = sorted(q.levels.get(part, []), key=lambda p: p[0][0])
            given = {n for n in q.sections for p in curves if q.sections[n].start - .01 <= p[0][0] < q.sections[n].stop - .01}
            curves += [[(q.sections[n].start, .9)] for n in {x[5] for x in notes} - given]
            for points in sorted(curves, key=lambda p: p[0][0]):
                before = None
                for (t0, v0), (t1, v1) in zip(points, points[1:] or points):
                    steps = max(1, int((t1 - t0) / .025))
                    for k in range(steps + 1):
                        value = max(1, min(127, round(127 * math.sqrt(max(0, v0 + (v1 - v0) * k / steps)))))
                        if value != before:
                            events.append((max(0, t0 + (t1 - t0) * k / steps - lead / 1000), 1, bytes((0xb0 | c, 11, value))))
                            before = value
            ordered = sorted(notes, key=lambda x: (x[3], x[1]))
            for i, (_, a, b, key, vel, name, beat, length) in enumerate(ordered):
                strong = beat == 0
                loose = 0 if strong else .004 if stem in ('drums', 'pluck') else .009
                at = max(0, a - lead / 1000 + max(-2 * loose, min(2 * loose, rng.gauss(0, loose))))
                again = i + 1 < len(ordered) and ordered[i + 1][3] == key and ordered[i + 1][1] < b + .08
                off = max(at + .05, b - lead / 1000 + (-.035 if again else .03 if length >= .5 and stem != 'brass' else 0))
                if again:
                    off = min(off, ordered[i + 1][1] - lead / 1000 - .03)
                v = max(8, min(127, vel + round(rng.gauss(0, 2.2))))
                events += [(at, 3, bytes((0x90 | c, key, v))), (min(end, max(at + .03, off)), 2, bytes((0x80 | c, key, 0)))]
                if solo or part == 'violin_lead':       # vibrato that sets in on long notes
                    events.append((at, 1, bytes((0xb0 | c, 1, 4))))
                    if b - a > .55:
                        events += [(at + .25 + .05 * k, 1, bytes((0xb0 | c, 1, 4 + 4 * k))) for k in range(1, 7) if .25 + .05 * k < b - a]
    for font in 'FG':
        events = files.setdefault(('drums', font), [])
        events.append((0, 0, bytes((0xc9, 48))))
        for at, key, vel in q.kit:
            events += [(at, 3, bytes((0x99, key, min(127, vel)))), (at + .3, 2, bytes((0x89, key, 0)))]
    out = {}
    for (stem, font), events in files.items():
        body, now = b'', 0
        for at, _, data in sorted(events, key=lambda e: (e[0], e[1])):
            tick = round(at * 10000)
            body += vlq(tick - now) + data
            now = tick
        body += vlq(max(0, round(end * 10000) - now)) + b'\xff\x2f\0'
        path = folder / f'{stem}-{font}.mid'
        path.write_bytes(b'MThd' + struct.pack('>IHHH', 6, 0, 1, 5000) + b'MTrk' + struct.pack('>I', len(body)) + body)
        out[stem, font] = path
    return out


def tools():
    """fluidsynth and the two fonts, from the environment or the nix store."""
    def build(attribute):
        return Path(subprocess.run(['nix', 'build', '--no-link', '--print-out-paths', f'nixpkgs#{attribute}'], check=True, capture_output=True, text=True).stdout.split()[0])
    synth = os.environ.get('FLUIDSYNTH') or build('fluidsynth.out') / 'bin/fluidsynth'
    one = os.environ.get('SOUNDFONT')
    two = os.environ.get('SOUNDFONT2') or one or next(build('soundfont-generaluser').rglob('*.sf2'))
    return synth, {'F': one or next(build('soundfont-fluid').rglob('*.sf2')), 'G': two}


# ---------------------------------------------------------------- sounds made here

def lowpass2(x, cutoff, q=.7):
    """State variable filter. cutoff is a number or a function of the sample index, updated every 32 samples."""
    low = band = 0.0
    out = []
    moving = callable(cutoff)
    f = 2 * math.sin(math.pi * min(cutoff if not moving else cutoff(0), SR / 6.5) / SR)
    d = 1 / q
    for i, v in enumerate(x):
        if moving and i & 31 == 0:
            f = 2 * math.sin(math.pi * min(cutoff(i), SR / 6.5) / SR)
        low += f * band
        band += f * (v - low - d * band)
        out.append(low)
    return out


def bandpass(x, cutoff, q=1.2):
    low = band = 0.0
    out = []
    moving = callable(cutoff)
    f = 2 * math.sin(math.pi * min(cutoff if not moving else cutoff(0), SR / 6.5) / SR)
    d = 1 / q
    for i, v in enumerate(x):
        if moving and i & 31 == 0:
            f = 2 * math.sin(math.pi * min(cutoff(i), SR / 6.5) / SR)
        low += f * band
        band += f * (v - low - d * band)
        out.append(band * d)
    return out


def highpass1(x, cutoff):
    a = math.exp(-2 * math.pi * cutoff / SR)
    y = last = 0.0
    out = []
    for v in x:
        y = a * (y + v - last)
        last = v
        out.append(y)
    return out


def stereo(left, right, peak):
    top = max(max(map(abs, left)), max(map(abs, right)), 1e-9)
    out = array.array('f', bytes(8 * len(left)))
    out[::2] = array.array('f', (v * peak / top for v in left))
    out[1::2] = array.array('f', (v * peak / top for v in right))
    return out


def edges(x, a=.002, b=.01):
    n, m = max(1, int(a * SR)), max(1, int(b * SR))
    for i in range(min(n, len(x))):
        x[i] *= i / n
    for i in range(min(m, len(x))):
        x[-1 - i] *= i / m
    return x


def make(name):
    """Renders one sound, stereo floats. The name holds its kind and numbers."""
    kind, *args = name.split()
    rng = random.Random(name)
    noise = lambda n: [rng.uniform(-1, 1) for _ in range(n)]
    tau = 2 * math.pi
    if kind == 'boom':              # sine that falls to the note, with a knock on top
        f, length = map(float, args)
        n, phase, out = int(length * SR), 0.0, []
        knock = lowpass2(noise(int(.06 * SR)), 900)
        for i in range(n):
            t = i / SR
            phase += tau * f * (1 + 2.1 * math.exp(-t * 26) + .5 * math.exp(-t * 6)) / SR
            v = math.tanh(1.9 * math.sin(phase) * math.exp(-t * 3.4 / length ** .8))
            out.append(v + (knock[i] * 1.6 * math.exp(-t * 70) if i < len(knock) else 0))
        edges(out, .0008, .12)
        return stereo(out, out, .9)
    if kind == 'taiko':
        f, decay, slap = dict(low=(58, 5.2, .55), mid=(92, 7.5, .8), high=(146, 11, 1))[args[0]]
        f *= 1 + .018 * (int(args[1]) - 1)
        n = int(SR * 4.2 / decay)
        skin = bandpass(noise(n), 1500 if args[0] != 'low' else 900, .8)
        body = lowpass2(noise(n), 420)
        a = b = c = 0.0
        out = []
        for i in range(n):
            t = i / SR
            bend = 1 + .75 * math.exp(-t * 38) + .06 * math.exp(-t * 9)
            a += tau * f * bend / SR
            b += tau * f * 1.59 * bend / SR
            c += tau * f * 2.3 * bend / SR
            v = math.sin(a) * math.exp(-t * decay) + .5 * math.sin(b) * math.exp(-t * decay * 1.9) + .28 * math.sin(c) * math.exp(-t * decay * 3)
            out.append(math.tanh(1.5 * v) + slap * (1.5 * skin[i] * math.exp(-t * 75) + 2.2 * body[i] * math.exp(-t * 26)))
        edges(out, .0006, .05)
        d = int(.0004 * SR)
        return stereo(out, [0.0] * d + out[:-d], .8)
    if kind == 'braam':             # detuned saws over three octaves behind a filter that opens and shuts
        key, length = int(args[0]), float(args[1])
        n = int(length * SR)
        sides = []
        for side in (0, 1):
            steps = []
            for up, g in ((0, .8), (12, 1), (12, 1), (19, .55), (24, .6), (24, .5)):
                hz = 440 * 2 ** ((key + up - 69 + rng.gauss(0, .06)) / 12)
                steps.append([rng.random(), hz / SR, g])
            mix = [0.0] * n
            for p, step, g in steps:
                for i in range(n):
                    p += step
                    if p >= 1:
                        p -= 1
                    mix[i] += g * (2 * p - 1)
            shape = lambda i: 140 + 2600 * min(1, i / SR / .09) * math.exp(-max(0, i / SR - .09) * 3.6 / length) ** 1.4
            y = lowpass2(mix, shape, 1.1)
            for i in range(n):
                t = i / SR
                y[i] = math.tanh(.75 * y[i] * (1 + .12 * math.sin(tau * 5.3 * t))) * min(1, t / .012) * math.exp(-max(0, t - .35 * length) * 4.2 / length)
            sides.append(edges(highpass1(y, 45), .002, .25))
        return stereo(*sides, .8)
    if kind == 'spic':              # a section of short bows: detuned saws, quick filter, some rosin
        hz = 440 * 2 ** ((int(args[0]) - 69) / 12)
        n = int(SR * (.30 if hz < 200 else .22))
        sides = []
        for side in (0, 1):
            mix = [0.0] * n
            for _ in range(4):
                p, step = rng.random(), hz * 2 ** (rng.gauss(0, .07) / 12) / SR
                late = int(rng.uniform(0, .007) * SR)
                for i in range(late, n):
                    p += step
                    if p >= 1:
                        p -= 1
                    # the corner of the saw is rounded, or it aliases
                    mix[i] += 2 * p - 1 if p > step else (2 * p - 1) + 2 * (1 - p / step) * .5
            rosin = bandpass(noise(n), 2600, .7)
            top = min(6500, 900 + 5 * hz)
            y = lowpass2(mix, lambda i: 300 + hz + top * math.exp(-i / SR * 17), .8)
            fall = 13 if hz < 200 else 18
            y = [(v + 1.1 * r * math.exp(-i / SR * 60)) * min(1, i / SR / .007) * math.exp(-i / SR * fall) for i, (v, r) in enumerate(zip(y, rosin))]
            sides.append(edges(highpass1(y, min(180, hz * .7)), .001, .03))
        return stereo(*sides, .5)
    if kind in ('riser', 'lift'):   # noise that climbs with saws (threat), or with a rising chord of sines (light)
        length = float(args[0])
        n = int(length * SR)
        sides = []
        for side in (0, 1):
            air = bandpass(noise(n), (lambda i: 260 * 26 ** (i / n)) if kind == 'riser' else (lambda i: 900 * 9 ** (i / n)), 1.6)
            tones = [(rng.random(), g, k) for k, g in ((38, 1), (50, .8), (57, .5), (62, .4))] if kind == 'riser' else [(rng.random(), g, k) for k, g in ((69, 1), (76, .7), (81, .6), (88, .4), (93, .3))]
            y = [.55 * v * (i / n) ** 2.2 for i, v in enumerate(air)]
            tone = [0.0] * n
            for p, g, key in tones:
                base = 440 * 2 ** ((key - 69 + rng.gauss(0, .05)) / 12) / SR
                for i in range(n):
                    x = i / n
                    if kind == 'riser':
                        p += base * (1 + x * x)
                        tone[i] += g * (2 * (p % 1) - 1) * x ** 2.4
                    else:
                        p += base
                        tone[i] += g * math.sin(tau * p + .8 * math.sin(tau * p * 2)) * x ** 2 * (.65 + .35 * math.sin(tau * x * length * (3 + 7 * x) + side))
            if kind == 'riser':
                tone = lowpass2(tone, lambda i: 200 + 3800 * (i / n) ** 2, .9)
            sides.append(edges([a + (.42 if kind == 'riser' else .16) * b for a, b in zip(y, tone)], .05, .012))
        return stereo(*sides, .55)
    if kind in ('swell', 'crash'):  # metal: many partials that do not belong together, and hiss
        length = float(args[0]) if args else 4.0
        n = int(length * SR)
        sides = []
        partials = [(rng.uniform(900, 9500) ** 1, rng.uniform(.3, 1)) for _ in range(22)]
        for side in (0, 1):
            y = [.8 * v for v in highpass1(highpass1(noise(n), 3500), 2500)]
            for hz, g in partials:
                c, step = 2 * math.cos(tau * hz / SR), tau * (hz + side) / SR
                a, b = math.sin(rng.uniform(0, 6)), 0.0
                b = math.sin(math.asin(a) - step)
                g *= .09
                for i in range(n):
                    a, b = c * a - b, a
                    y[i] += g * a
            if kind == 'swell':
                y = [v * math.exp((i / n - 1) * 5.2) for i, v in enumerate(y)]
                edges(y, .02, .012)
            else:
                y = lowpass2([v * (.7 * math.exp(-i / SR * 1.5) + .5 * math.exp(-i / SR * 9)) for i, v in enumerate(y)], lambda i: 1800 + 6500 * math.exp(-i / SR * 1.1), .7)
                edges(y, .001, .4)
            sides.append(y)
        return stereo(*sides, .5)
    if kind == 'shimmer':           # small bells of light, scattered
        length, keys = float(args[0]), [int(k) for k in args[1:]]
        n = int(length * SR)
        left, right = [0.0] * n, [0.0] * n
        for j in range(int(26 * length)):
            at = 0 if j < 4 else int(n * .85 * rng.random() ** 1.7)
            hz = 440 * 2 ** ((rng.choice(keys) + rng.choice((0, 0, 12)) - 69 + rng.gauss(0, .04)) / 12)
            g, pan, fall = rng.uniform(.25, 1) * (1 - .6 * at / n), rng.random(), rng.uniform(3, 9)
            for mult, h in ((1, 1), (2.76, .3)):
                if hz * mult > 15000:
                    continue
                c = 2 * math.cos(tau * hz * mult / SR)
                a, b = 0.0, -math.sin(tau * hz * mult / SR)
                keep = math.exp(-fall * mult ** .5 / SR)
                e = g * h
                for i in range(at, min(n, at + int(SR * 6 / fall))):
                    left[i] += a * e * (1 - pan)
                    right[i] += a * e * pan
                    a, b = c * a - b, a
                    e *= keep
        return stereo(edges(left, .001, .3), edges(right, .001, .3), .4)
    if kind == 'rubble':            # stone that settles
        length = float(args[0])
        n = int(length * SR)
        sides = []
        for side in (0, 1):
            y = [v * math.exp(-i / SR * 1.3) for i, v in enumerate(lowpass2(noise(n), 160))]
            for _ in range(46):
                at = int(n * .8 * rng.random() ** 1.5)
                m = int(SR * rng.uniform(.03, .12))
                g = rng.uniform(.1, .7) * (1 - at / n)
                for i, v in enumerate(bandpass(noise(m), rng.uniform(250, 1400), 2)):
                    if at + i < n:
                        y[at + i] += g * v * math.exp(-i * 5 / m)
            sides.append(edges(highpass1(y, 50), .03, .5))
        return stereo(*sides, .4)
    if kind == 'hall':              # impulse response of a hall: early echoes, then a tail that darkens
        n = int(2.9 * SR)
        sides = []
        for side in (0, 1):
            low, mid, high = lowpass2(noise(n), 420), bandpass(noise(n), 1500, .6), highpass1(noise(n), 3800)
            y = [0.0] * n
            begin = int(.032 * SR)
            for i in range(begin, n):
                t = (i - begin) / SR
                y[i] = min(1, t / .03) * (1.5 * low[i] * math.exp(-t * 2.7) + .9 * mid[i] * math.exp(-t * 2.9) + .16 * high[i] * math.exp(-t * 5.2))
            for _ in range(14):
                at = rng.uniform(.011, .085)
                y[int(at * SR)] += rng.choice((-1, 1)) * 5 * math.exp(-at * 22)
            y = highpass1(y, 120)
            edges(y, .0001, .3)
            scale = 1 / math.sqrt(sum(v * v for v in y))
            sides.append([v * scale for v in y])
        out = array.array('f', bytes(8 * n))
        out[::2], out[1::2] = array.array('f', sides[0]), array.array('f', sides[1])
        return out
    raise ValueError(name)


def make_bytes(name):
    return name, make(name).tobytes()


def build_stem(job):
    """Places the sounds of one stem on a stereo track and writes raw floats."""
    path, frames, hits, sounds = job
    track = array.array('f', bytes(8 * frames))
    ready = {}
    for name, second, gain, pan in hits:
        key = name, round(gain, 2), round(pan, 2)
        if key not in ready:
            x = array.array('f', sounds[name])
            left, right = gain * min(1, 1 - pan * .8), gain * min(1, 1 + pan * .8)
            y = array.array('f', bytes(len(x) * 4))
            y[::2] = array.array('f', map(mul, x[::2], itertools.repeat(left)))
            y[1::2] = array.array('f', map(mul, x[1::2], itertools.repeat(right)))
            ready[key] = y
        x = ready[key]
        a = 2 * max(0, round(second * SR))
        b = min(len(track), a + len(x))
        if b > a:
            track[a:b] = array.array('f', map(add, track[a:b], x[:b - a]))
    Path(path).write_bytes(track.tobytes())


# ---------------------------------------------------------------- mix

# stem: level in dB, sent to the hall in dB, filters of its own.
MIX = {
    'lead': (1.5, -9, 'highpass=f=90,equalizer=f=300:t=q:w=1:g=-1.5,equalizer=f=2600:t=q:w=.9:g=2.5'),
    'distant': (-7, 0, 'highpass=f=130,lowpass=f=3200'),
    'counter': (-1.5, -9, 'highpass=f=100,equalizer=f=350:t=q:w=1:g=-1.5'),
    'strings': (2.5, -8, 'highpass=f=110,equalizer=f=320:t=q:w=.9:g=-2.5,equalizer=f=2400:t=q:w=1:g=-1.5,treble=f=7000:g=2,extrastereo=m=1.25:c=0'),
    'brass': (3.5, -9, 'highpass=f=80,equalizer=f=280:t=q:w=1:g=-2'),
    'choir': (-3, -5, 'highpass=f=130,equalizer=f=400:t=q:w=1:g=-2,treble=f=5000:g=2.5,extrastereo=m=1.35:c=0'),
    'low': (0, -16, 'highpass=f=34,equalizer=f=200:t=q:w=1:g=-2,equalizer=f=900:t=q:w=1:g=2'),
    'pluck': (-3, -8, 'highpass=f=70'),
    'drums': (5, -9, 'highpass=f=38'),
    'taiko': (-2, -11, 'highpass=f=42,equalizer=f=240:t=q:w=1:g=-2'),
    'spiccato': (3, -12, 'highpass=f=75,equalizer=f=350:t=q:w=1:g=-2'),
    'booms': (-3, -30, 'highpass=f=26,lowpass=f=1800'),
    'braam': (0, -11, 'highpass=f=36,equalizer=f=220:t=q:w=1:g=-2'),
    'rise': (2, -12, 'highpass=f=160'),
    'shine': (5, -6, 'highpass=f=900'),
    'rubble': (3, -12, 'highpass=f=45')}
# Level of the whole orchestra over time: (section, part of the way through, dB).
RIDE = [('start', 0, 1.5), ('enter', 0, 3), ('enter', 1, 1), ('boss', 0, -1.5), ('boss', .9, 2), ('fight', 0, 2), ('blink', 1, 1), ('page', .1, -3), ('page', 1, 1),
        ('hit', 0, 1.5), ('hit', .3, 1), ('walk', 0, -1), ('ring', 0, -.5), ('pour', 0, -2.5), ('pour', 1, .5), ('open', 0, .5), ('cross', 0, 0), ('cross', 1, 0), ('far', 0, 1), ('end', 1, 1)]


def ffmpeg(*args):
    p = subprocess.run(['ffmpeg', '-hide_banner', '-nostdin', '-y', *map(str, args)], capture_output=True, text=True)
    if p.returncode:
        sys.exit(p.stderr[-3000:])
    return p.stderr


def loudness(*source):
    text = ffmpeg(*source, '-af', 'ebur128=peak=true', '-f', 'null', '-')
    text = text[text.rindex('Summary:'):]
    return [float(re.search(rf'{k}:\s+(-?[\d.]+|-inf)', text)[1]) for k in ('I', 'LRA', 'Peak')]


def shape_time(path, q):
    """Rides the level, then cuts the two silences out of orchestra and hall."""
    x = array.array('f', Path(path).read_bytes())
    ride = [(q.sections[n].start + p * (q.sections[n].stop - q.sections[n].start), db) for n, p, db in RIDE]
    step, k = 96, 0
    for a in range(0, len(x), step):
        t = a / 2 / SR
        while k + 2 < len(ride) and t >= ride[k + 1][0]:
            k += 1
        (t0, v0), (t1, v1) = ride[k], ride[k + 1]
        g = 10 ** ((v0 + (v1 - v0) * max(0, min(1, (t - t0) / max(1e-6, t1 - t0)))) / 20)
        x[a:a + step] = array.array('f', map(mul, x[a:a + step], itertools.repeat(g)))
    for (begin, stop), out in zip(q.hole, (.07, .045)):
        first = round((begin - (.01 if out > .05 else out)) * SR)        # the silence before the hit is whole, the blink rings out for an instant
        a, b, fade = first, round(stop * SR), round(out * SR)
        for i in range(a, b):
            g = .5 + .5 * math.cos(math.pi * (i - a) / fade) if i - a < fade else 0
            x[2 * i] *= g
            x[2 * i + 1] *= g
        for i in range(48):             # one millisecond to open again
            x[2 * (b + i)] *= i / 48
            x[2 * (b + i) + 1] *= i / 48
    end = len(x) // 2
    fade = round(2.2 * SR)
    for i in range(end - fade, end):
        g = (.5 + .5 * math.cos(math.pi * (i - end + fade) / fade)) ** 1.3
        x[2 * i] *= g
        x[2 * i + 1] *= g
    Path(path).write_bytes(x.tobytes())


def render(q, out, folder):
    total = q.cues['end'] + TAIL
    frames = round(total * SR)
    raw = ['-f', 'f32le', '-ar', SR, '-ac', 2]
    synth, fonts = tools()
    files = midi_files(q, folder)

    def play(item):
        (stem, font), path = item
        target = folder / f'{stem}-{font}.raw'
        p = subprocess.run([str(synth), '-niq', '-R', '0', '-C', '0', '-g', '0.6', '-r', str(SR), '-o', 'synth.polyphony=1024', '-O', 'float', '-T', 'raw', '-F', str(target), str(fonts[font]), str(path)],
                           capture_output=True, text=True)
        if p.returncode or not target.exists():
            sys.exit(f'fluidsynth: {p.stderr}')
        return stem, target

    with ThreadPoolExecutor(8) as threads, ProcessPoolExecutor(min(12, os.cpu_count() or 4)) as pool:
        played = threads.map(play, files.items())
        sounds = dict(pool.map(make_bytes, sorted({x[1] for x in q.fx}) + ['hall']))
        (folder / 'hall.raw').write_bytes(sounds.pop('hall'))
        stems = {}
        for stem in dict.fromkeys(x[0] for x in q.fx):
            stems[stem] = [folder / f'{stem}.raw']
        list(pool.map(build_stem, [(str(p[0]), frames, [x[1:] for x in q.fx if x[0] == stem], {x[1]: sounds[x[1]] for x in q.fx if x[0] == stem}) for stem, p in stems.items()]))
        for stem, path in played:
            stems.setdefault(stem, []).append(path)
    gap = stems.pop('gap')[0]

    # Every stem on its own first, filtered and at its level, so that the balance can be measured.
    def finish(item):
        stem, paths = item
        db, _, filters = MIX[stem]
        inputs = [w for p in paths for w in raw + ['-i', p]]
        mixed = ''.join(f'[{i}]' for i in range(len(paths))) + f'amix={len(paths)}:normalize=0:duration=longest'
        ffmpeg(*inputs, '-filter_complex', f'{mixed},{filters},volume={db}dB,apad,atrim=end_sample={frames}', *raw[:2], folder / f'stem-{stem}.f32')
        for p in paths:
            p.unlink()
    with ThreadPoolExecutor(8) as threads:
        list(threads.map(finish, stems.items()))

    names = list(stems)
    inputs = [w for n in names for w in raw + ['-i', folder / f'stem-{n}.f32']] + raw + ['-i', folder / 'hall.raw']
    graph, dry, wet = [], '', ''
    # The accompaniment gives way a little while the tune sounds.
    room = {'strings', 'choir', 'brass', 'pluck', 'spiccato'}
    for i, n in enumerate(names):
        key = f'[{i}]'
        if n == 'lead':
            graph.append(f'[{i}]asplit={2 + len(room & set(names))}[l0][l1]' + ''.join(f'[key{r}]' for r in sorted(room & set(names))))
            graph.append(f'[l1]volume={MIX[n][1]}dB[w{i}]')
            dry += '[l0]'
        else:
            duck = f'[{i}][key{n}]sidechaincompress=threshold=.03:ratio=2:attack=40:release=350:knee=4,' if n in room else f'[{i}]'
            graph.append(f'{duck}asplit[d{i}][x{i}]')
            graph.append(f'[x{i}]volume={MIX[n][1]}dB[w{i}]')
            dry += f'[d{i}]'
        wet += f'[w{i}]'
    count = len(names)
    graph.append(f'{wet}amix={count}:normalize=0,highpass=f=170,lowpass=f=8500[send]')
    graph.append(f'[send][{count}]afir=irnorm=-1:irlink=0,apad,atrim=end_sample={frames}[hall]')
    graph.append(f'{dry}[hall]amix={count + 1}:normalize=0[out]')
    music = folder / 'music.f32'
    ffmpeg(*inputs, '-filter_complex', ';'.join(graph), '-map', '[out]', *raw[:2], music)
    shape_time(music, q)

    # Master: level, then a true-peak limiter at four times the rate. Twice, as the limiter takes some of the level.
    gain = 0
    source = raw + ['-i', music] + raw + ['-i', gap]
    limit = 10 ** (-2.0 / 20)
    for turn in range(4):
        chain = (f'[0][1]amix=2:normalize=0:duration=first,highpass=f=24,treble=f=4500:g=4:w=.6,volume={gain:.2f}dB,aresample={4 * SR},'
                 f'alimiter=limit={limit:.4f}:attack=4:release=120:level=0:latency=1,aresample={SR}')
        ffmpeg(*source, '-filter_complex', chain, '-ar', SR, '-c:a', 'pcm_s24le', '-fflags', '+bitexact', out)
        level, spread, peak = loudness('-i', out)
        if abs(level + 16) < .15 and turn:
            break
        gain += -16 - level
    print(f'master gain {gain:.1f} dB')
    return level, spread, peak


def section_table(q, out):
    p = subprocess.run(['ffmpeg', '-v', 'error', '-i', str(out), '-f', 'f32le', '-'], capture_output=True)
    x = array.array('f', p.stdout)
    db = lambda v: 20 * math.log10(max(v, 1e-9))
    rows = []
    for s in q.sections.values():
        part = x[2 * round(s.start * SR):2 * round(s.stop * SR)]
        window = SR // 5 * 2
        loud = [math.sqrt(sum(v * v for v in part[i:i + window]) / window) for i in range(0, len(part) - window + 1, window)]
        rows.append(f'{s.name:6} {s.start:7.2f} {s.bars:3} bars {s.beats:3} beats {60 * s.beats / (s.stop - s.start):6.1f} bpm   mean {db(math.sqrt(sum(v * v for v in loud) / 1 / len(loud))):6.1f}   '
                    f'softest {db(min(loud)):6.1f}   loudest {db(max(loud)):6.1f}   peak {db(max(map(abs, part))):5.1f} dB')
    return rows


def main():
    args = sys.argv[1:]
    keep = None
    if '--keep' in args:
        i = args.index('--keep')
        keep = Path(args[i + 1])
        del args[i:i + 2]
    only = '--check' in args
    args = [a for a in args if a != '--check']
    if len(args) != (1 if only else 2) and not (only and len(args) == 2):
        sys.exit(__doc__)
    q = compose(read_cues(args[0]))
    problems, rubs = check(q)
    for p in problems:
        print(p)
    print(f'{len(q.notes)} notes, {len(q.kit) + len(q.fx)} drum hits and sounds, {len(problems)} out of range, {len(rubs)} half-step rubs longer than half a beat')
    for r in rubs:
        print('  rub', *r)
    if only:
        for s in q.sections.values():
            print(f'{s.name:6} {s.start:7.2f}  {s.bars} bars, {s.beats} beats, {60 * s.beats / (s.stop - s.start):.1f} bpm')
        return
    with tempfile.TemporaryDirectory(prefix='score-') as temporary:
        folder = keep or Path(temporary)
        folder.mkdir(parents=True, exist_ok=True)
        level, spread, peak = render(q, args[1], folder)
    print('\n'.join(section_table(q, args[1])))
    print(f'{args[1]}: {level} LUFS, range {spread} LU, true peak {peak} dBTP')


if __name__ == '__main__':
    main()
