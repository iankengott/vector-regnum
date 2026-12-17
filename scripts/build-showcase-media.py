#!/usr/bin/env python3
"""Build a labeled, provenance-backed showcase montage on the Hermes mirror."""

import argparse
import getpass
import hashlib
import json
import math
import os
from pathlib import Path
import re
import shutil
import socket
import subprocess
import sys
import tempfile
from fractions import Fraction

ROOT = Path(__file__).resolve().parent.parent
EVIDENCE = ROOT / 'visual-evidence'
PRIORITY_OUTPUT = EVIDENCE / 'priority30'
DEFAULT_OUTPUT = PRIORITY_OUTPUT / 'showcase-media'
MARKER = ROOT / '.vector-regnum-hermes-worktree'
MARKER_CONTENT = 'vector-regnum-hermes-worktree-v1'
EXPECTED_HOST = 'ian-kengott-GF63-Thin-11SC'
EXPECTED_USER = 'ian-kengott'
FRAME_SIZE = (1280, 720)
VIDEO_SIZE = (1280, 800)
FOOTER_HEIGHT = 80
MAX_SCENES = 10
MAX_SCENE_SECONDS = 20.0
MAX_TOTAL_SECONDS = 90.0
MAX_MANIFEST_BYTES = 1024 * 1024
MAX_VIDEO_BYTES = 1024 * 1024 * 1024
MAX_IMAGE_BYTES = 256 * 1024 * 1024
SCENE_ID = re.compile(r'^[a-z0-9][a-z0-9._-]{0,39}$')
DISCLOSURE = 'Staged demonstration · actual gameplay · 0.1.0-alpha.1'


def require_hermes():
    if socket.gethostname() != EXPECTED_HOST or getpass.getuser() != EXPECTED_USER:
        raise ValueError(f'this tool may run only on {EXPECTED_HOST} as {EXPECTED_USER}')
    if MARKER.is_symlink() or not MARKER.is_file():
        raise ValueError('guarded Hermes worktree marker is missing or unsafe')
    if MARKER.read_text(encoding='utf-8').strip() != MARKER_CONTENT:
        raise ValueError('guarded Hermes worktree marker is invalid')


def inside(path, parent):
    try:
        path.relative_to(parent)
        return True
    except ValueError:
        return False


def check_no_symlink_components(path):
    path = Path(os.path.abspath(path))
    if not inside(path, ROOT):
        raise ValueError(f'path escapes the guarded mirror: {path}')
    current = ROOT
    for component in path.relative_to(ROOT).parts:
        current = current / component
        if current.is_symlink():
            raise ValueError(f'symlinked path component is not allowed: {current}')


def safe_input_path(value, relative_to, label, size_limit):
    if type(value) is not str or not value or '\x00' in value:
        raise ValueError(f'{label} must be a non-empty path string')
    supplied = Path(value)
    candidate = supplied if supplied.is_absolute() else relative_to / supplied
    path = Path(os.path.abspath(candidate))
    if not inside(path, EVIDENCE):
        raise ValueError(f'{label} must be under {EVIDENCE}')
    check_no_symlink_components(path)
    if not path.is_file() or path.stat().st_size == 0:
        raise ValueError(f'{label} is missing, empty, or not a regular file: {path}')
    if path.stat().st_size > size_limit:
        raise ValueError(f'{label} exceeds the {size_limit}-byte input limit')
    return path


def safe_output_directory(value):
    supplied = Path(value)
    candidate = supplied if supplied.is_absolute() else ROOT / supplied
    path = Path(os.path.abspath(candidate))
    if not inside(path, PRIORITY_OUTPUT) or path == PRIORITY_OUTPUT:
        raise ValueError(f'output directory must be inside {PRIORITY_OUTPUT}')
    check_no_symlink_components(path)
    if path.exists() and not path.is_dir():
        raise ValueError(f'output path is not a directory: {path}')
    return path


def sha256(path):
    digest = hashlib.sha256()
    with path.open('rb') as source:
        for block in iter(lambda: source.read(1024 * 1024), b''):
            digest.update(block)
    return digest.hexdigest()


def run_capture(argv, description):
    try:
        result = subprocess.run(argv, check=True, capture_output=True, text=True)
    except FileNotFoundError as exc:
        raise ValueError(f'required program is unavailable: {argv[0]}') from exc
    except subprocess.CalledProcessError as exc:
        detail = (exc.stderr or '').strip()
        raise ValueError(f'{description} failed: {detail[-2000:]}') from exc
    return result.stdout


def probe_video(path, expected_size=FRAME_SIZE):
    raw = run_capture([
        'ffprobe', '-v', 'error', '-show_entries',
        'stream=codec_type,codec_name,width,height,pix_fmt,avg_frame_rate,r_frame_rate,duration',
        '-show_entries', 'format=duration', '-of', 'json', str(path),
    ], f'ffprobe on {path.name}')
    try:
        result = json.loads(raw)
        streams = result['streams']
        videos = [stream for stream in streams if stream.get('codec_type') == 'video']
        if len(videos) != 1:
            raise ValueError('expected exactly one video stream')
        stream = videos[0]
        width, height = int(stream['width']), int(stream['height'])
        if (width, height) != expected_size:
            raise ValueError(
                f'expected {expected_size[0]}x{expected_size[1]}, got {width}x{height}'
            )
        duration = float(stream.get('duration') or result['format']['duration'])
        if not math.isfinite(duration) or duration <= 0:
            raise ValueError('video duration is not finite and positive')
        frame_rate = stream.get('avg_frame_rate') or stream.get('r_frame_rate')
        fps = float(Fraction(frame_rate))
        if not math.isfinite(fps) or fps <= 0:
            raise ValueError('video frame rate is not finite and positive')
    except (KeyError, TypeError, ValueError, ZeroDivisionError, json.JSONDecodeError) as exc:
        raise ValueError(f'invalid video metadata for {path.name}: {exc}') from exc
    return {
        'codec': stream.get('codec_name'),
        'width': width,
        'height': height,
        'pixel_format': stream.get('pix_fmt'),
        'frame_rate': frame_rate,
        'frame_rate_fps': fps,
        'duration_seconds': duration,
    }


def finite_number(value, label, minimum=None, maximum=None):
    if type(value) not in (int, float) or not math.isfinite(value):
        raise ValueError(f'{label} must be a finite number')
    number = float(value)
    if minimum is not None and number < minimum:
        raise ValueError(f'{label} must be at least {minimum}')
    if maximum is not None and number > maximum:
        raise ValueError(f'{label} must be at most {maximum}')
    return number


def display_text(value, label, limit):
    if type(value) is not str:
        raise ValueError(f'{label} must be a string')
    value = value.strip()
    if not value or len(value) > limit or any(ord(ch) < 32 or ord(ch) == 127 for ch in value):
        raise ValueError(f'{label} must contain 1 to {limit} printable characters')
    return value


def load_manifest(path):
    if path.stat().st_size > MAX_MANIFEST_BYTES:
        raise ValueError('manifest exceeds the 1 MiB input limit')
    manifest_bytes = path.read_bytes()
    try:
        data = json.loads(manifest_bytes)
    except (json.JSONDecodeError, UnicodeDecodeError) as exc:
        raise ValueError(f'manifest is not valid UTF-8 JSON: {exc}') from exc
    if type(data) is not dict or set(data) != {'title', 'version', 'disclosure', 'scenes'}:
        raise ValueError('manifest fields must be title, version, disclosure, and scenes')
    title = display_text(data['title'], 'manifest title', 80)
    version = display_text(data['version'], 'manifest version', 40)
    if version != '0.1.0-alpha.1':
        raise ValueError('this release showcase requires version 0.1.0-alpha.1')
    disclosure = display_text(data['disclosure'], 'manifest disclosure', 160)
    if disclosure != DISCLOSURE:
        raise ValueError(f'disclosure must be exactly: {DISCLOSURE}')
    raw_scenes = data['scenes']
    if type(raw_scenes) is not list or not 1 <= len(raw_scenes) <= MAX_SCENES:
        raise ValueError(f'manifest must contain 1 to {MAX_SCENES} scenes')

    scenes = []
    seen_ids = set()
    total_duration = 0.0
    for index, raw in enumerate(raw_scenes, 1):
        label = f'scenes[{index - 1}]'
        if type(raw) is not dict:
            raise ValueError(f'{label} must be an object')
        allowed = {'id', 'title', 'caption', 'video', 'start', 'duration', 'image', 'image_time'}
        required = {'id', 'title', 'caption', 'video', 'start', 'duration'}
        if not required <= set(raw) or set(raw) - allowed:
            raise ValueError(f'{label} has missing or unknown fields')
        scene_id = raw['id']
        if type(scene_id) is not str or not SCENE_ID.fullmatch(scene_id) or scene_id in seen_ids:
            raise ValueError(f'{label}.id must be a unique safe lowercase identifier')
        seen_ids.add(scene_id)
        start = finite_number(raw['start'], f'{label}.start', minimum=0)
        duration = finite_number(raw['duration'], f'{label}.duration', minimum=1, maximum=MAX_SCENE_SECONDS)
        total_duration += duration
        if total_duration > MAX_TOTAL_SECONDS:
            raise ValueError(f'total scene duration exceeds {MAX_TOTAL_SECONDS} seconds')
        video = safe_input_path(raw['video'], path.parent, f'{label}.video', MAX_VIDEO_BYTES)
        image_value = raw.get('image')
        image_time_value = raw.get('image_time')
        if image_value is not None and image_time_value is not None:
            raise ValueError(f'{label} may provide image or image_time, not both')
        image = None
        if image_value is not None:
            image = safe_input_path(image_value, path.parent, f'{label}.image', MAX_IMAGE_BYTES)
        image_time = None
        if image_time_value is not None:
            image_time = finite_number(image_time_value, f'{label}.image_time', minimum=0)
        scenes.append({
            'id': scene_id,
            'title': display_text(raw['title'], f'{label}.title', 56),
            'caption': display_text(raw['caption'], f'{label}.caption', 128),
            'video': video,
            'start': start,
            'duration': duration,
            'image': image,
            'image_time': image_time,
        })
    return {
        'title': title,
        'version': version,
        'disclosure': disclosure,
        'scenes': scenes,
        'manifest_sha256': hashlib.sha256(manifest_bytes).hexdigest(),
    }


def verify_image(path):
    from PIL import Image

    try:
        with Image.open(path) as image:
            image.verify()
        with Image.open(path) as image:
            if image.format not in ('PNG', 'JPEG'):
                raise ValueError('still images must be PNG or JPEG')
            if image.size != FRAME_SIZE:
                raise ValueError(f'expected 1280x720, got {image.width}x{image.height}')
            return {'format': image.format, 'width': image.width, 'height': image.height}
    except (OSError, ValueError) as exc:
        raise ValueError(f'invalid image {path.name}: {exc}') from exc


def font_for(size, bold=False):
    from PIL import ImageFont

    names = (
        ['/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf',
         '/usr/share/fonts/truetype/liberation2/LiberationSans-Bold.ttf']
        if bold else
        ['/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf',
         '/usr/share/fonts/truetype/liberation2/LiberationSans-Regular.ttf']
    )
    for name in names:
        if Path(name).is_file():
            try:
                return ImageFont.truetype(name, size=size)
            except OSError:
                pass
    try:
        return ImageFont.load_default(size=size)
    except TypeError:
        return ImageFont.load_default()


def fit_font(draw, text, size, max_width, bold=False):
    for candidate in range(size, 11, -1):
        font = font_for(candidate, bold=bold)
        if draw.textbbox((0, 0), text, font=font)[2] <= max_width:
            return font
    raise ValueError(f'text does not fit the showcase footer: {text}')


def write_footer(path, title, caption):
    from PIL import Image, ImageDraw

    footer = Image.new('RGB', (1280, FOOTER_HEIGHT), (23, 26, 32))
    draw = ImageDraw.Draw(footer)
    draw.rectangle((0, 0, 1279, 2), fill=(75, 183, 203))
    title_font = fit_font(draw, title, 22, 1216, bold=True)
    caption_font = fit_font(draw, caption, 16, 1216)
    draw.text((32, 10), title, font=title_font, fill=(246, 247, 249))
    draw.text((32, 44), caption, font=caption_font, fill=(190, 198, 207))
    footer.save(path, format='PNG', optimize=True)


def write_labeled_photo(source_path, footer_path, output_path):
    from PIL import Image

    with Image.open(source_path) as source:
        frame = source.convert('RGB')
    with Image.open(footer_path) as footer:
        result = Image.new('RGB', VIDEO_SIZE, (23, 26, 32))
        result.paste(frame, (0, 0))
        result.paste(footer.convert('RGB'), (0, FRAME_SIZE[1]))
    result.save(output_path, format='JPEG', quality=94, subsampling=0, optimize=True)


def write_card(path, heading, version, disclosure):
    from PIL import Image, ImageDraw

    card = Image.new('RGB', VIDEO_SIZE, (20, 23, 29))
    draw = ImageDraw.Draw(card)
    draw.rectangle((64, 376, 1216, 380), fill=(75, 183, 203))
    heading_font = fit_font(draw, heading, 38, 1120, bold=True)
    version_font = fit_font(draw, f'Version {version}', 24, 1120)
    disclosure_font = fit_font(draw, disclosure, 20, 1120)
    draw.text((80, 286), heading, font=heading_font, fill=(246, 247, 249))
    draw.text((80, 326), f'Version {version}', font=version_font, fill=(190, 198, 207))
    draw.text((80, 402), disclosure, font=disclosure_font, fill=(190, 198, 207))
    staging = 'Prepared creative world; development mana and research already unlocked.'
    draw.text((80, 440), staging, font=fit_font(draw, staging, 20, 1120),
              fill=(190, 198, 207))
    card.save(path, format='PNG', optimize=True)


def timestamp(value):
    return f'{value:.9f}'.rstrip('0').rstrip('.') or '0'


def render_video(ffmpeg, scenes, footers, cards, output_path):
    argv = [ffmpeg, '-hide_banner', '-loglevel', 'error', '-nostdin', '-y']
    scene_inputs = []
    footer_inputs = []
    for scene, footer in zip(scenes, footers):
        scene_inputs.append(len([arg for arg in argv if arg == '-i']))
        argv.extend(['-threads', '1', '-ss', timestamp(scene['start']), '-i', str(scene['video'])])
        footer_inputs.append(len([arg for arg in argv if arg == '-i']))
        argv.extend(['-loop', '1', '-framerate', '30', '-i', str(footer)])
    card_inputs = []
    for card in cards:
        card_inputs.append(len([arg for arg in argv if arg == '-i']))
        argv.extend(['-loop', '1', '-framerate', '30', '-i', str(card)])

    filters = []
    ordered_labels = []
    for index, scene in enumerate(scenes):
        duration = timestamp(scene['duration'])
        game = f'game{index}'
        clip = f'clip{index}'
        filters.append(
            f'[{scene_inputs[index]}:v]trim=duration={duration},setpts=PTS-STARTPTS,'
            f'fps=30,setsar=1,pad=1280:800:0:0:color=0x171a20,format=yuv420p[{game}]'
        )
        filters.append(
            f'[{game}][{footer_inputs[index]}:v]overlay=0:720:shortest=1,format=yuv420p[{clip}]'
        )
        ordered_labels.append(f'[{clip}]')
    for index, input_index in enumerate(card_inputs):
        label = f'card{index}'
        filters.append(
            f'[{input_index}:v]trim=duration=3,setpts=PTS-STARTPTS,fps=30,'
            f'setsar=1,format=yuv420p[{label}]'
        )
        if index == 0:
            ordered_labels.insert(0, f'[{label}]')
        else:
            ordered_labels.append(f'[{label}]')
    filters.append(
        ''.join(ordered_labels) + f'concat=n={len(ordered_labels)}:v=1:a=0[outv]'
    )
    argv.extend([
        '-filter_complex_threads', '1', '-filter_complex', ';'.join(filters),
        '-map', '[outv]', '-an', '-map_metadata', '-1',
        '-c:v', 'libx264', '-threads:v', '1', '-preset', 'fast', '-crf', '20', '-pix_fmt', 'yuv420p',
        '-r', '30', '-movflags', '+faststart', str(output_path),
    ])
    run_capture(argv, 'ffmpeg showcase render')


def main():
    try:
        require_hermes()
    except (OSError, ValueError) as exc:
        print(f'error: {exc}', file=sys.stderr)
        return 2

    parser = argparse.ArgumentParser(
        description='Build labeled showcase media from supplied gameplay footage on Hermes.'
    )
    parser.add_argument('manifest', help='JSON manifest path, relative to the repository root')
    parser.add_argument(
        '--output-dir', default=str(DEFAULT_OUTPUT.relative_to(ROOT)),
        help='new outputs directory inside visual-evidence/priority30 (default: %(default)s)',
    )
    parser.add_argument(
        '--cards', action='store_true',
        help='add simple title and disclosure cards at the start and end of the montage',
    )
    args = parser.parse_args()

    try:
        manifest_arg = Path(args.manifest)
        manifest_candidate = manifest_arg if manifest_arg.is_absolute() else ROOT / manifest_arg
        manifest_path = safe_input_path(
            str(manifest_candidate), ROOT, 'manifest', MAX_MANIFEST_BYTES
        )
        output_dir = safe_output_directory(args.output_dir)
        data = load_manifest(manifest_path)
        ffmpeg = shutil.which('ffmpeg')
        ffprobe = shutil.which('ffprobe')
        if not ffmpeg or not ffprobe:
            raise ValueError('ffmpeg and ffprobe must already be installed on Hermes')

        scenes = data['scenes']
        source_metadata = {}
        for scene in scenes:
            key = str(scene['video'])
            if key not in source_metadata:
                source_metadata[key] = probe_video(scene['video'])
            metadata = source_metadata[key]
            end = scene['start'] + scene['duration']
            if end > metadata['duration_seconds'] + 1e-6:
                raise ValueError(
                    f"scene {scene['id']} ends at {end:.6f}s after its source "
                    f"({metadata['duration_seconds']:.6f}s)"
                )
            scene['source_metadata'] = metadata
            if scene['image'] is not None:
                scene['image_metadata'] = verify_image(scene['image'])
            else:
                image_time = scene['image_time']
                if image_time is None:
                    image_time = scene['start'] + scene['duration'] / 2
                if not scene['start'] <= image_time < end:
                    raise ValueError(f"scene {scene['id']} image_time must fall inside its clip")
                if image_time >= metadata['duration_seconds']:
                    raise ValueError(f"scene {scene['id']} image_time is after its source video")
                scene['image_time'] = image_time

        names = ['progression-montage.mp4', 'provenance.json']
        for scene in scenes:
            names.extend([f"scene-{scene['id']}-photo.jpg", f"scene-{scene['id']}-original.png"])
        if args.cards:
            names.extend(['intro-card.png', 'end-card.png'])
        collisions = [name for name in names if (output_dir / name).exists() or (output_dir / name).is_symlink()]
        if collisions:
            raise ValueError('refusing to replace existing output(s): ' + ', '.join(collisions))

        inputs = {str(manifest_path): sha256(manifest_path)}
        for scene in scenes:
            inputs[str(scene['video'])] = sha256(scene['video'])
            if scene['image'] is not None:
                inputs[str(scene['image'])] = sha256(scene['image'])

        output_dir.mkdir(parents=True, exist_ok=True)
        published = []
        with tempfile.TemporaryDirectory(prefix='.showcase-build-', dir=output_dir) as temporary:
            temp = Path(temporary)
            footer_paths = []
            artifact_paths = []
            scene_provenance = []
            for scene in scenes:
                footer = temp / f"{scene['id']}-footer.png"
                write_footer(footer, scene['title'], scene['caption'])
                footer_paths.append(footer)
                raw_image = temp / f"scene-{scene['id']}-original.png"
                if scene['image'] is not None:
                    from PIL import Image

                    with Image.open(scene['image']) as source:
                        source.save(raw_image, format='PNG', optimize=True)
                    photo_source = {
                        'kind': 'supplied_image',
                        'path': scene['image'].relative_to(ROOT).as_posix(),
                        'sha256': inputs[str(scene['image'])],
                        'metadata': scene['image_metadata'],
                    }
                else:
                    run_capture([
                        ffmpeg, '-hide_banner', '-loglevel', 'error', '-nostdin', '-y',
                        '-ss', timestamp(scene['image_time']), '-i', str(scene['video']),
                        '-map', '0:v:0', '-frames:v', '1', '-vf', 'format=rgb24',
                        str(raw_image),
                    ], f"frame extraction for scene {scene['id']}")
                    photo_source = {
                        'kind': 'video_frame',
                        'path': scene['video'].relative_to(ROOT).as_posix(),
                        'video_sha256': inputs[str(scene['video'])],
                        'timestamp_seconds': scene['image_time'],
                    }
                if not raw_image.is_file() or raw_image.stat().st_size == 0:
                    raise ValueError(f"scene {scene['id']} did not produce a raw PNG frame")
                labeled = temp / f"scene-{scene['id']}-photo.jpg"
                write_labeled_photo(raw_image, footer, labeled)
                artifact_paths.extend([
                    (raw_image, f"scene-{scene['id']}-original.png"),
                    (labeled, f"scene-{scene['id']}-photo.jpg"),
                ])
                scene_provenance.append({
                    'id': scene['id'],
                    'title': scene['title'],
                    'caption': scene['caption'],
                    'source_video': scene['video'].relative_to(ROOT).as_posix(),
                    'source_video_sha256': inputs[str(scene['video'])],
                    'source_video_metadata': scene['source_metadata'],
                    'timeline': {
                        'start_seconds': scene['start'],
                        'duration_seconds': scene['duration'],
                        'end_seconds': scene['start'] + scene['duration'],
                    },
                    'photo_source': photo_source,
                    'outputs': {
                        f"scene-{scene['id']}-original.png": sha256(raw_image),
                        f"scene-{scene['id']}-photo.jpg": sha256(labeled),
                    },
                })

            card_paths = []
            if args.cards:
                intro = temp / 'intro-card.png'
                end = temp / 'end-card.png'
                write_card(intro, data['title'], data['version'], data['disclosure'])
                write_card(end, 'Showcase complete', data['version'], data['disclosure'])
                card_paths.extend([intro, end])
                artifact_paths.extend([(intro, 'intro-card.png'), (end, 'end-card.png')])

            montage = temp / 'progression-montage.mp4'
            render_video(ffmpeg, scenes, footer_paths, card_paths, montage)
            output_metadata = probe_video(montage, expected_size=VIDEO_SIZE)
            expected_duration = sum(scene['duration'] for scene in scenes) + len(card_paths) * 3
            duration_tolerance = (len(scenes) + len(card_paths)) / 30 + 0.001
            if abs(output_metadata['duration_seconds'] - expected_duration) > duration_tolerance:
                raise ValueError('rendered montage duration does not match the scene timeline')
            if output_metadata['codec'] != 'h264' or output_metadata['pixel_format'] != 'yuv420p':
                raise ValueError('rendered montage does not meet the H.264/yuv420p output contract')
            if abs(output_metadata['frame_rate_fps'] - 30.0) > 0.01:
                raise ValueError('rendered montage is not 30 fps')
            if any(stream['codec_type'] == 'audio' for stream in json.loads(run_capture([
                    ffprobe, '-v', 'error', '-show_entries', 'stream=codec_type',
                    '-of', 'json', str(montage)], 'ffprobe audio check'))['streams']):
                raise ValueError('rendered montage unexpectedly contains audio')
            artifact_paths.append((montage, 'progression-montage.mp4'))

            for path_string, digest in inputs.items():
                if sha256(Path(path_string)) != digest:
                    raise ValueError(f'input changed during rendering: {path_string}')
            output_hashes = {name: sha256(path) for path, name in artifact_paths}
            provenance = {
                'schema': 1,
                'builder': 'scripts/build-showcase-media.py',
                'builder_sha256': sha256(Path(__file__)),
                'toolchain': {
                    'ffmpeg': run_capture([ffmpeg, '-version'], 'ffmpeg version').splitlines()[0],
                    'ffprobe': run_capture([ffprobe, '-version'], 'ffprobe version').splitlines()[0],
                    'pillow': __import__('PIL').__version__,
                    'python': sys.version.split()[0],
                },
                'execution_host': EXPECTED_HOST,
                'execution_user': EXPECTED_USER,
                'manifest': {
                    'path': manifest_path.relative_to(ROOT).as_posix(),
                    'sha256': data['manifest_sha256'],
                    'title': data['title'],
                    'version': data['version'],
                    'disclosure': data['disclosure'],
                },
                'montage': {
                    'path': 'progression-montage.mp4',
                    'sha256': output_hashes['progression-montage.mp4'],
                    'metadata': output_metadata,
                    'silent': True,
                    'cards_included': args.cards,
                    'expected_duration_seconds': expected_duration,
                    'duration_tolerance_seconds': duration_tolerance,
                },
                'scenes': scene_provenance,
                'outputs_sha256': output_hashes,
            }
            provenance_path = temp / 'provenance.json'
            provenance_path.write_text(
                json.dumps(provenance, ensure_ascii=False, indent=2) + '\n', encoding='utf-8'
            )
            artifact_paths.append((provenance_path, 'provenance.json'))

            try:
                for source, name in artifact_paths:
                    destination = output_dir / name
                    os.link(source, destination)
                    published.append(destination)
            except OSError:
                for destination in published:
                    destination.unlink(missing_ok=True)
                raise

        print(f'Created showcase media in {output_dir}')
        for _, name in artifact_paths:
            print(f'  {name}')
        return 0
    except (OSError, ValueError, KeyError, TypeError, subprocess.SubprocessError) as exc:
        print(f'error: {exc}', file=sys.stderr)
        return 2


if __name__ == '__main__':
    raise SystemExit(main())
