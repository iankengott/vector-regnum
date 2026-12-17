# Priority 29 release validation

Candidate: Vector-Regnum 0.1.0-alpha.1, Minecraft 1.21.1, NeoForge 21.1.248,
Java 21. All execution and visual inspection described here took place on
Hermes. No Main-PC Minecraft or visual gate was used.

## Automated checks

The current gameplay candidate passed a clean Hermes build with 353 JUnit tests,
zero failures/errors/skips, and all 62 production NeoForge GameTests on
2026-09-26. The focused priority-29 verifier checked 101 English/Spanish keys,
20 manual pages and version 15, resource/script syntax and focused tests.
The fresh-public-clone overlay check passed.

Evidence under `.audit/priority29/`: `resume10-build.log`,
`resume10-gametests.log`, `resume10-focused-overlay.log`. The later archive-only
change excludes empty directories; its source rebuild and tests passed in
`resume11-source-reproducible.log` without changing gameplay code. A later
read of that extracted build's 87 test XML files confirmed 353 tests, zero
failures/errors/skips (`resume12-source-junit-summary.json`).

Binary SHA-256 for this tested candidate:
`d419ae45568ff1871c2b30838c53f414b4dda649961ee5f4fa559bb336d5a715`.
Final source/documentation bundle hashes belong in `release-manifest.json`
and `SHA256SUMS`, not in their own hashed source files.

## Directly inspected client evidence

Recordings are kept in the ignored `visual-evidence/` directory. Source seconds
refer to the original recording timeline. Contact sheets sample at 1 fps;
they cannot exclude every subsecond rendering defect.

| Recording | Inspection and scope |
|---|---|
| `hermes-window-20260915T220825Z.mp4` | English survival manual readable at 1280x720; earlier resume, unchanged manual content |
| `hermes-window-20260915T220855Z.mp4` | Source/shard recipe link; earlier resume |
| `hermes-window-20260915T220527Z.mp4` | Server-loaded Typed Vector Step editor; earlier resume |
| `hermes-window-20260916T030323Z.mp4` | Spanish survival manual, source second 1, builtin renderer |
| `hermes-window-20260916T045255Z.mp4` | Spanish minimal-quality label fits at 854x480; reduced motion and photosensitive enabled |
| `hermes-window-20260916T045356Z.mp4` | Successful accessible builtin cast; 1 fps sheet and full-size seconds 0, 2, 4 show sparse truth cues and readable world/HUD after WITCH/TOTEM fix |
| `hermes-window-20260919T235046Z.mp4` | Final-candidate Spanish advancement chain and first-draw tooltip readable at source second 1 |
| `hermes-window-20260919T235412Z.mp4` | Accessible builtin compiler-fault preview; 1 fps sheet retains readable scene and diagnostic. This does not prove the runtime-fault branch |
| `hermes-window-20260919T235440Z.mp4` | Successful Excavate material change with accessible builtin truth particles; 1 fps sheet shows unobstructed world/HUD and success message |
| `hermes-window-20260919T235640Z.mp4` | Final-candidate Veil 4.4.1 ordinary client checkpoint and block/item art; 1 fps sheet remains readable despite vanilla tutorial toast |
| `hermes-window-20260926T232723Z.mp4` | Accessible builtin runtime fault after the eye-origin anchor correction; 1 fps contact sheet and full source seconds 2, 4, 5, 7 retain readable world, center and HUD before/after DIVIDE_BY_ZERO, with sparse foreground glyphs |
| `hermes-window-20260927T021836Z.mp4` | Matching-JAR production pack after update-dialog dismissal; 1 fps inspection at source seconds 0–7 shows readable exposed mod blocks, held book and HUD |
| `hermes-window-20260927T022022Z.mp4` | Current production-pack English survival chapter, full-resolution source second 1 inspected; full-size F2 screenshot separately confirms readable text and recipe/element links |

The September 19 recordings precede the later near-camera scaling and preview
anchor changes. September 26 fault evidence verifies those changes within the
sampled view. `resume11-fault-clean-setup.log` confirms five compiled instructions.
The preserved client-log excerpt `resume12-prior-fault-events.log` records the
delayed DIVIDE_BY_ZERO at sigil 3 and genuine-fault escrow consumption. This is
not a claim about every subsecond frame or every possible camera position.

The source action that unlocked the advancement tree occurred during the prior
resume. Its later tree inspection is visual evidence; the three priority-29
production GameTests separately verify successful-action awards, failed-action
non-awards and idempotent guide upgrades.

## Restart and target pack

The earlier ordinary-client process restart restored the saved claim, schema 3
and zero duplicate unlocks (`.audit/priority29/restart-checkpoints.log`).
Subsequent Java changes affect client presentation only.

The September 27 UTC production-pack run loaded the current binary on its
client and dedicated server and reached both priority-28 and priority-29
markers. Artifact, snapshot and connection checks passed
(`resume12-pack-check.log`, `resume12-pack-hashes.log`,
`resume12-pack-checkpoints.log`). Both installed candidates match the binary
SHA-256 above. The earlier September 19 gate tested an older binary.

Current snapshot: 278 third-party JARs plus this mod on the client;
228 third-party server JARs plus this mod on the dedicated server. Pack commit
`fb31be6fdc6d33f701dd0eb59eed0a8b468bba1f`, snapshot SHA-256
`2020615926c6fe06284f6a1afdc190989f0cf09d9c599af9120804b5621a43e9`.
The manifest's absent `subphysicsstaff-0.1.1b.jar` is not covered by the
compatibility claim. AutoModpack distribution is disabled only in this
isolated development server and recorded in `runtime-overrides.tsv`.

Direct inspection of `hermes-window-20260927T021727Z.mp4` found an Enhanced
Celestials update dialog across the entire 1 fps sample. That recording is
rejected as visual acceptance. After clicking Dismiss, the new recording
`hermes-window-20260927T021836Z.mp4` (7.9 seconds, approximately 25.1 fps,
1280x720) passed direct 1 fps inspection: exposed mod block faces, held book,
hotbar and HUD remain readable. The full-resolution game screenshot
`2026-09-26_22.19.39.png` was separately inspected. Logs identify Veil 4.4.1
with Iris compatibility mode, deferred lights/bloom disabled, and shaders off.
This is a staged development world and a boot/visual compatibility check,
not a full gameplay or performance benchmark of the third-party pack.

## Packaging and limits

Provisional package/check and negative probes passed in
`resume3-package.log` and `resume3-package-negative.log`. These proved rejection
of unexpected release files, altered manifest Java/channel/source hashes,
mutated sources-JAR metadata and changed binary license contents. Sources JARs
are checked against raw source resources; binary resources against processed
outputs and their source. Release packages are regenerated after closeout
documentation edits and checked against the final source tree.

An extracted source ZIP built and tested successfully and reproduced the binary
byte-for-byte (`resume11-source-reproducible.log`). Excluding empty archive
directories removes a working-tree-only difference found in the first rebuild.
Package/check and handoff checks passed in `resume11-repackage.log`. The final
bundles are under `build/releases/0.1.0-alpha.1/`; their manifest and checksums
identify the source/documents actually included. Final evidence is recorded in
`resume12-final-checks.log`, `resume12-final-source-build.log` and
`resume12-final-package.log`. Documentation-only closeout edits after the
source build are repackaged; every build input in the final ZIP is compared
byte-for-byte against that tested extracted tree before delivery.

## Hub media and cleanup

The Hub uses unmodified, directly inspected F2 screenshots
`2026-09-26_22.19.39.png` and `2026-09-26_22.21.10.png`. Its
`assets/README.md` records image provenance, runtime and candidate hash. Captions
identify the isolated target-pack showcase, Veil/Iris mode with shaders off,
and the English survival chapter. Images link to full-size originals. The
website diagram is explicitly illustrative and links to pinned NeoForge source.
Desktop/mobile browser checks cover loaded images, carousel controls, overflow
and runtime errors; direct inspection covers both layouts and the social card.
A first-frame timestamp bug in the web diagram was reproduced, fixed by
clamping negative elapsed time and checked with a regression test.

Hub commit `45b84e0c9a97a159fbc7214451e92fedc35d9b07` deployed successfully in
GitHub Pages run `36301829623`. `resume12-hub-public.log` verifies HTTP 200 and
byte identity for the public HTML, scripts, CSS, social card and two gameplay
images against the reviewed files. Browser evidence is in
`resume12-hub-final.log`; the fresh-clone Hub overlay passed separately.

`resume12-cleanup.log` confirms both owned development units absent/inactive,
loopback port 25575 free and the isolated pack options restored byte-for-byte.
No production server, normal launcher or NixOS GUI was used.

Priority 29 packages a verified alpha. Priority 30's public progression showcase
and priority 30a's Modrinth publication are separate work. This alpha has scripted
survival/multiplayer coverage, not a complete human multiplayer progression
playthrough. Spanish covers the manual, names, advancement and selected UI;
the editor, Ponder and some gameplay chat remain English.
