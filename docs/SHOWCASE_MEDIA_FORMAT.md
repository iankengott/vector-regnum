# Showcase media builder

`scripts/build-showcase-media.py` assembles supplied gameplay footage into a
silent, labeled 30 fps MP4 and one labeled photo plus one raw PNG per scene. It
runs only as `ian-kengott` on `ian-kengott-GF63-Thin-11SC`, and requires the
guarded `.vector-regnum-hermes-worktree` marker. It uses the already-installed
Python Pillow package, `ffmpeg`, and `ffprobe`; it does not install packages or
create gameplay imagery.

The manifest must be inside Hermes's `visual-evidence/` directory. Relative
source paths are resolved from the manifest's directory. Absolute source paths
are accepted only under that same `visual-evidence/` directory. Source paths
and their parent directories cannot be symlinks. The default output directory
is `visual-evidence/priority30/showcase-media`; `--output-dir` may select a
different child directory of `visual-evidence/priority30`. The builder never
replaces existing output files or deletes source files.

Example invocation from the guarded mirror root:

```bash
python3 scripts/build-showcase-media.py \
  visual-evidence/priority30/showcase-manifest.json --cards
```

Use this JSON shape (one to ten scenes):

```json
{
  "title": "Vector-Regnum",
  "version": "0.1.0-alpha.1",
  "disclosure": "Staged demonstration · actual gameplay · 0.1.0-alpha.1",
  "scenes": [
    {
      "id": "first-cast",
      "title": "First cast",
      "caption": "The player completes the opening cast.",
      "video": "hermes-window-source.webm",
      "start": 2.0,
      "duration": 5.0,
      "image_time": 4.5
    }
  ]
}
```

Each scene needs an ID, title, caption, video, start time, and duration. An
optional `image` supplies the still image directly; otherwise `image_time`
selects a frame from the scene's video interval. If omitted, the still comes
from the midpoint of that interval. A scene may set `image` or `image_time`,
but not both. Videos and images must be non-empty regular files under
`visual-evidence/`; video inputs are limited to 1 GiB and still images to
256 MiB. Every source frame and still image must be exactly 1280×720. Clips
must be 1–20 seconds, and the combined gameplay footage may not exceed 90
seconds. Audio is omitted from the final montage.

Each labeled photo preserves the complete 1280×720 frame and places a dark,
80-pixel title-and-caption footer underneath it, producing a 1280×800 JPEG.
The paired PNG contains the full source frame without the footer. The MP4
uses H.264, yuv420p, 30 fps, CRF 20, and a fast-start header. Video decoding,
filter processing, and encoding each use one thread to bound memory use on
Hermes. `--cards` adds
simple typographic opening and closing cards that show the title, version, and
required disclosure; the cards contain no gameplay art.

The output `provenance.json` records the manifest hash, each source video and
image hash, ffprobe metadata, the selected video start/duration/end and still
timestamp, and hashes for every generated media file. Scene order in the
manifest is montage order. The builder validates source timing and dimensions
with `ffprobe`, then checks the finished montage's dimensions, codec, pixel
format, frame rate, and lack of audio before publishing it.
It also checks total duration against the requested timeline, allowing one
30-fps frame of rounding per scene or card plus one millisecond. Provenance
records the builder SHA256 and Python, Pillow, ffmpeg, and ffprobe versions.
This release-specific builder requires version `0.1.0-alpha.1` so the title
and mandatory disclosure cannot disagree.
