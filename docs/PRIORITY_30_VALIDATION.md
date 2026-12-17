# Priority 30 showcase validation

Eight labeled gameplay images and a 65.17-second progression montage were
assembled and directly inspected on Hermes on September 29, 2026. The Regnum
Hub source is commit `ab8e0d6`. Public deployment verification is recorded below.

## Scope and disclosure

The unchanged priority-29 `0.1.0-alpha.1` binary has SHA256
`d419ae45568ff1871c2b30838c53f414b4dda649961ee5f4fa559bb336d5a715`.
The isolated production-pack snapshot uses Minecraft 1.21.1, NeoForge
21.1.248, Veil and Iris compatibility mode, with shaders off. The existing
release baseline is 353 passing JUnit tests and 62 production GameTests;
no gameplay source changed or gameplay test suite was rerun for this media pass.

These are real interactions in a prepared creative demonstration world with
development mana and unlocked research. The website and both video cards
state that staging. This explains progression; it does not prove an
uninterrupted survival or human multiplayer playthrough. Storage footage
shows vial contents, not a complete transport network.

## Inspected scenes

Source clips live under ignored `visual-evidence/`. The final manifest is
`visual-evidence/priority30/showcase-manifest.json`. Source timestamps below
refer to the original clip, not the montage.

| Scene | Clip timestamp suffix | Video cut | Selected still | Observed |
|---|---|---|---|---|
| Manual | 20260927T233406Z | 1–11s | 8s | Source and capacity recipes |
| Capacity | 20260927T222837Z | 1–7s | 6s | 100 capacity awarded |
| Firebolt | 20260927T233454Z | 3–9s | 6s | Cast effect and committed mana |
| Editor | 20260927T235043Z | 1–7s | 5s | Compiled/bindable circle, Expand 2.5 |
| Book | 20260927T235113Z | 1–7s | 5s | Bound book/bindable |
| Storage | 20260927T235431Z | 3–8.5s | 6s | Vial 160/200, Arcane, source distance 1 |
| Stone Aegis | 20260929T055150Z | 6–10.5s | 7s | Visible effect, success, 5.33 prepaid upkeep, 160t endpoint |
| Ponder | 20260929T055333Z | 3–18s | 17s | Compilation, mana costs, completed authoritative VM trace |

The final two clips were inspected using timestamped contact sheets, with
full-size frames checked for effect and trace text. The montage was sampled
at 1, 8, 18, 24, 30, 36, 42, 47, 57 and 64 seconds. This verifies scene
order, labels, complete frames and disclosure cards; it is sampled inspection,
not a claim that every video frame was individually reviewed. No local video
inference server responded on Hermes ports 50051/50123, so the review used
direct frame inspection rather than model-generated temporal findings.

## Render and site verification

`scripts/build-showcase-media.py` generated eight 1280×800 JPEGs, paired raw
PNGs and a silent H.264/yuv420p 30fps montage. It verified dimensions, duration,
codec and no audio. `showcase-media/provenance.json` records sources, cuts,
SHA256 hashes and tool versions. Montage SHA256:
`0bc39594765a7b4d28e2e76df39c1b7fc8477b3816a3f8d21651945ed67a682b`.

All nine Hub media assets matched the generated hashes on Hermes.
`assets/showcase-provenance.json` and `assets/README.md` publish the provenance
and the montage filename mapping. Hermes browser checks passed at 1440×1000
and 390×844: ten gallery images decoded, no horizontal overflow or JavaScript
exceptions, carousel reached 06, and video playback advanced after an explicit
user gesture. Controls are present and autoplay is off. Initial autoplay-policy
rejection was corrected in the checker by supplying the user gesture, not by
weakening the website policy. The one site animation regression test passed,
and the Hermes Hub diff whitespace check passed.

Directly inspected browser evidence is under
`visual-evidence/priority30/browser-final/`; montage frames are under
`visual-evidence/priority30/final-review/`. T3 preview status/open explicitly
reported unavailable, so the existing Hermes headless-browser checker was used.
No NixOS GUI, visual artifact or Minecraft execution was opened.

## Cleanup and review

Both owned Hermes development units stopped; port 25575 was free. The isolated
pack client's options were restored byte-for-byte from
`.audit/priority30/options-original.txt`. Cleanup log:
`.audit/priority30/resume4-stop.log`.

GPT-6 Luna max reviewed the builder and publication claims read-only. Its flags
about missing assets and stale unfinished-capture wording were resolved by
copying/hash-checking the media and replacing the old checkpoint with this
record. Priority 30a, the actual Modrinth listing and download check, remains
separate. The mod checkout retains its pre-existing uncommitted work.

## Public delivery

[Regnum Hub showcase](https://iankengott.github.io/regnum-hub/#progression-showcase)
is deployed from `ab8e0d6`. GitHub Pages run `36528974253` succeeded. A Hermes
HTTP check downloaded thirteen public files and matched each byte-for-byte
against the reviewed site, including all eight photos, the full MP4, provenance,
index, styles and asset README. Evidence: `visual-evidence/priority30/public-check.json`.

The public-site Hermes browser pass also passed at both viewport sizes, with
video time advancing to 1.79 seconds after the user gesture. Its report and
screenshots are in `visual-evidence/priority30/browser-public/`.

Final Hermes handoff check passed with `priority30=complete priority30a=next`.
The checker's old expectation that 30 remain unchecked was updated with the
canonical queue. A fresh search found no current claim that priority 30 is
still next or unfinished. Final unit checks again reported both inactive and
no listener on 25575.
