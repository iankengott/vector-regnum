#!/usr/bin/env python3
"""Cuts the clips of `local-packaged.py film` to one video, with the sound of the game.

cut-film.py SHOTS CUT.txt OUT.mp4 [--no-pad | --score MUSIC.wav]
SHOTS holds a folder for each reel. A line of CUT.txt:
  <reel>/<shot> <from> <seconds> [gamma=1.2] [sound=<seconds earlier>] [volume=1] [speed=1] [join=] [music=1] [| caption]
  title <seconds> [join=] [music=1] | big line | small line
  fade <seconds>                        crossfade between the clips, for the whole film (default .35)
speed plays a clip faster. join is the crossfade into this clip alone, and 0 is a hard cut. music is 0 for silence, 1 for the chord with a
few plucked notes and 2 with a drum. A beat is .6 s, so hard cuts of 1.2, 1.8 or 2.4 s fall on the beat.
The music is made here from sines and steps back when the game is loud. It is no part of the game, so --no-pad leaves it out.
--score lays other music under the whole film from its first second, for example from score-film.py. It leads, and only steps back for a loud blow.
"""
import array, math, re, subprocess, sys, tempfile, wave
from pathlib import Path

shots, cut, out = map(Path, sys.argv[1:4])
SIZE, RATE = '1920x1080', 60
fonts = subprocess.run(['fc-list', ':', 'file'], capture_output=True, text=True).stdout
large, small = (re.search(rf'^(.*/{name}(?:-Regular)?\.ttf)', fonts, re.M)[1] for name in ('NotoSerifDisplay', 'NotoSerif'))
# One chord for each eight seconds: A minor, F, C, G, low and open.
CHORDS = ((55, 110, 164.81, 261.63), (43.65, 87.31, 174.61, 261.63), (65.41, 130.81, 196, 329.63), (49, 98, 196, 293.66))


BEAT, NOTES = .6, 24000


def score(levels, length, path):
    """A low drum on the beat and a plucked figure over the chords. levels: (second it begins, 0 to 2) for every clip."""
    sound = array.array('d', bytes(8 * int((length + 2) * NOTES)))

    def voice(seconds, wave_at):
        return [wave_at(i / NOTES) * min(1, i / 60) for i in range(int(seconds * NOTES))]

    def play(what, at, volume):
        start = int(at * NOTES)
        for i, v in enumerate(what[:len(sound) - start], start):
            sound[i] += v * volume

    drum = voice(.5, lambda t: math.sin(2 * math.pi * (46 * t + 2.2 * (1 - math.exp(-t * 28)))) * math.exp(-t * 9))
    tick = voice(.06, lambda t: math.sin(2 * math.pi * 5200 * t) * math.sin(2 * math.pi * 3170 * t) * math.exp(-t * 90))
    plucks = {}
    for n in range(int(length / BEAT * 2) + 1):
        at = n * BEAT / 2
        level = max((l for l in levels if l[0] <= at + .02), key=lambda l: l[0])[1]
        if not level:
            continue
        chord = CHORDS[int(at / 8) % 4]
        note = chord[(1, 3, 2, 3, 1, 2, 3, 2)[n % 8]] * (2 if n % 8 in (3, 6) else 1)
        if note not in plucks:
            plucks[note] = voice(1.1, lambda t: math.exp(-t * 4.5) * sum(math.sin(2 * math.pi * note * k * t) * math.exp(-t * 3 * k) / k ** 1.6 for k in (1, 2, 3)))
        play(plucks[note], at, .1 if level < 2 else .16)
        if level >= 2:
            if n % 2 == 0:
                play(drum, at, .55 if n % 8 == 0 else .36)
            else:
                play(tick, at, .05)
    with wave.open(str(path), 'w') as f:
        f.setnchannels(1), f.setsampwidth(2), f.setframerate(NOTES)
        f.writeframes(array.array('h', (int(32000 * math.tanh(v)) for v in sound)).tobytes())


def ffmpeg(*args):
    subprocess.run(['ffmpeg', '-v', 'error', '-y', *map(str, args)], check=True)


def text(where, words, size, y, begin, end, edge=.5):
    file = where.with_suffix(f'.{size}.txt')
    file.write_text(words)
    alpha = f"'max(0,min(1,min((t-{begin})/{edge},({end}-t)/{edge})))'"
    return f"drawtext=fontfile={large if size > 60 else small}:textfile={file}:expansion=none:fontsize={size}:fontcolor=white:borderw=2:bordercolor=black@.35:shadowx=0:shadowy=3:shadowcolor=black@.6:x=(w-text_w)/2:y={y}:alpha={alpha}"


with tempfile.TemporaryDirectory(dir=out.parent) as folder:
    folder, fade, parts = Path(folder), .35, []  # a part: file, seconds, crossfade into it, music
    for line in cut.read_text().splitlines():
        if not line.strip() or line.startswith('#'):
            continue
        head, *words = (w.strip() for w in line.split('|'))
        word, *more = head.split()
        if word == 'fade':
            fade = float(more[0])
            continue
        part = folder / f'{len(parts):02}.mkv'
        video = ['-c:v', 'libx264', '-preset', 'veryfast', '-crf', '12', '-pix_fmt', 'yuv420p', '-r', RATE, '-c:a', 'pcm_s16le', '-ar', 48000, '-ac', 2]
        if word == 'title':
            seconds = float(more[0])
            option = {k: float(v) for k, v in (m.split('=') for m in more[1:])}
            draw = text(part, words[0], 110, '(h-text_h)/2-30', .2, seconds - .1, .8)
            if len(words) > 1:
                draw += ',' + text(part, words[1], 40, 'h/2+75', .7, seconds - .1, .8)
            ffmpeg('-f', 'lavfi', '-i', f'color=c=0x05060a:s={SIZE}:r={RATE}:d={seconds}', '-f', 'lavfi', '-i', 'anullsrc=r=48000:cl=stereo', '-vf', draw, '-t', seconds, *video, part)
        else:
            begin, seconds = map(float, more[:2])
            option = {'gamma': 1.2, 'sound': 0, 'volume': 1, 'speed': 1} | {k: float(v) for k, v in (m.split('=') for m in more[2:])}
            clip = shots / f'{word}.mkv'
            speed = option['speed']
            look = f'setpts=PTS/{speed},eq=gamma={option["gamma"]}:contrast=1.08:saturation=1.05,format=yuv420p'
            if words:
                look += ',' + text(part, words[0], 44, 'h-130', .35, seconds - .25)
            ffmpeg('-ss', begin, '-t', seconds * speed, '-i', clip, '-ss', begin + option['sound'], '-t', seconds * speed, '-i', clip.with_suffix('.wav'),
                   '-filter_complex', f'[0:v]{look}[v];[1:a]{f"atempo={speed}," if speed != 1 else ""}volume={option["volume"]},apad[a]', '-map', '[v]', '-map', '[a]', '-t', seconds, *video, part)
        parts.append((part, seconds, max(option.get('join', fade), 2 / RATE) if parts else 0, option.get('music', 1)))
    length = sum(p[1] - p[2] for p in parts)
    inputs, graph, v, a, at, levels = [], [], '0:v', '0:a', 0, []
    for i, (part, seconds, join, music) in enumerate(parts):
        inputs += ['-i', part]
        if i:
            graph += [f'[{v}][{i}:v]xfade=duration={join:.4f}:offset={at - join:.4f}[v{i}]', f'[{a}][{i}:a]acrossfade=d={join:.4f}[a{i}]']
            v, a, at = f'v{i}', f'a{i}', at - join
        levels.append((at, music))
        at += seconds
    graph.append(f'[{v}]fade=t=in:d=0.6,fade=t=out:st={length - 1:.3f}:d=1[v]')
    if '--no-pad' in sys.argv:
        graph.append(f'[{a}]anull[mix]')
    elif '--score' in sys.argv:
        inputs += ['-i', sys.argv[sys.argv.index('--score') + 1]]
        graph.append(f'[{len(parts)}:a]aresample=48000,aformat=channel_layouts=stereo,apad[music];[{a}]asplit[game][key];'
                     '[music][key]sidechaincompress=threshold=0.16:ratio=2.5:attack=5:release=300[low];[game][low]amix=inputs=2:normalize=0:duration=first[mix]')
    else:
        chords = []
        for i in range(int(length / 8) + 2):
            notes = '+'.join(f'{.5 / (n + 1):.3f}*(sin(2*PI*{f}*t)+sin(2*PI*{f * 1.003:.3f}*t))' for n, f in enumerate(CHORDS[i % 4]))
            ffmpeg('-f', 'lavfi', '-i', f"aevalsrc='{notes}|{notes.replace('1.003', '.997')}':s=48000:d=10", '-af', 'afade=t=in:d=2.5,afade=t=out:st=7:d=3,volume=0.16', folder / f'c{i}.wav')
            inputs += ['-i', folder / f'c{i}.wav']
            chords.append(f'[c{i}]')
            graph.append(f'[{len(parts) + i}:a]adelay={i * 8000}:all=1[c{i}]')
        score(levels, length, folder / 'score.wav')
        inputs += ['-i', folder / 'score.wav']
        quiet = '+'.join(f'between(t,{b:.3f},{e:.3f})' for (b, l), (e, _) in zip(levels, levels[1:] + [(length + 9, 1)]) if not l) or '0'
        graph.append(f'[{len(parts) + len(chords)}:a]aresample=48000,aformat=channel_layouts=stereo,aecho=0.8:0.7:150|300:0.3|0.2[score]')
        graph.append(f'{"".join(chords)}amix=inputs={len(chords)}:normalize=0,lowpass=f=900,aecho=0.8:0.7:180|320:0.35|0.25,volume=0.55[pad];[pad][score]amix=inputs=2:normalize=0,'
                     f"volume='1-min(1,{quiet})':eval=frame[music];[{a}]asplit[game][key];"
                     '[music][key]sidechaincompress=threshold=0.04:ratio=5:attack=8:release=350[low];[game][low]amix=inputs=2:normalize=0:duration=first[mix]')
    graph.append(f'[mix]afade=t=out:st={length - 1.5:.3f}:d=1.5,loudnorm=I={-15 if '--score' in sys.argv else -18}:TP=-2:LRA=18,aresample=48000[a]')
    ffmpeg(*inputs, '-filter_complex', ';'.join(graph), '-map', '[v]', '-map', '[a]', '-t', f'{length:.3f}', '-c:v', 'libx264', '-preset', 'slow', '-crf', 18,
           '-pix_fmt', 'yuv420p', '-r', RATE, '-c:a', 'aac', '-b:a', '192k', '-movflags', '+faststart', out)
print(f'{out} {length:.1f} s')
