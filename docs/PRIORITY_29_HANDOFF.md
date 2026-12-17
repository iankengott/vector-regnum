# Priority 29 release closeout, 2026-09-27

Priority 29 packages Vector-Regnum 0.1.0-alpha.1. Priority 30 now publishes the
showcase; 30a Modrinth publication is next. The alpha remains subject to balance and hardening;
scripted checks do not establish a complete human multiplayer progression run.

## Current closeout, resume12

Resumed T3 thread `5a2b3c46-f17d-4204-a38e-4a2ab90c9f15`. The previous runtime
fault and reproducible-source passes were preserved, and the original fault
event/escrow lines are now saved in `resume12-prior-fault-events.log`.

- Current binary SHA-256:
  `d419ae45568ff1871c2b30838c53f414b4dda649961ee5f4fa559bb336d5a715`.
  353 JUnit tests and 62 GameTests; the extracted source build also reports
  353 tests with no failures/errors/skips.
- Fresh production target-pack stage/check passed with matching binary hashes
  on client and server: 278 third-party client and 228 server JARs plus the
  candidate. The absent `subphysicsstaff-0.1.1b.jar` remains outside coverage.
- Dismissed the Enhanced Celestials update dialog before accepting visual
  evidence. `hermes-window-20260927T021836Z.mp4` passed 1 fps inspection;
  `hermes-window-20260927T022022Z.mp4` source second 1 shows the English
  survival manual. Full-size game screenshots were separately inspected.
- Hub world/manual assets are actual unmodified game screenshots. Captions
  identify the isolated test world and Veil 4.4.1/Iris mode with shaders off.
  Browser review also exposed and fixed a first-frame animation timestamp bug.
- Both Hermes development units are absent, port 25575 is free, and pack
  options are restored. Evidence: `.audit/priority29/resume12-cleanup.log`.
- Final release files live in `build/releases/0.1.0-alpha.1/`. Consult
  `docs/PRIORITY_29_VALIDATION.md` and the manifest/checksums for provenance,
  validation scope and limits. Do not use earlier provisional packages.
- Regnum Hub commit `45b84e0c9a97a159fbc7214451e92fedc35d9b07` is published;
  GitHub Pages run `36301829623` succeeded. Public HTML, scripts, styles,
  social card and both game screenshots match the reviewed files byte-for-byte
  (`resume12-hub-public.log`). The mod checkout's existing priority-28/29
  staged and unstaged source changes remain uncommitted; no mod release or
  Modrinth listing was published. The verified packages are also copied to
  the Main-PC checkout for delivery.

All dated records below are historical, including their then-open gates.

## Historical user stop, September 26 resume11

Ian requested stop within 30 seconds for usage. Priority29 remains open.
Runtime-fault visual gate PASSED sampled inspection: recording
`visual-evidence/hermes-window-20260926T232723Z.mp4`, 14.6s at about25.75fps,
854x480. Parent directly inspected Hermes-decoded 1fps contact sheet and full
source seconds2,4,5,7. World, center and HUD remain readable before/after
DIVIDE_BY_ZERO; some sparse foreground glyphs remain. No claim about every
subsecond frame or universal camera positions. Client log confirmed five
instructions, delayed DIVIDE_BY_ZERO at sigil3, and genuine-fault escrow
consumption. Setup/capture evidence: resume11-fault-clean-setup.log and
resume11-fault-video.log. Runtime client-log lines were preserved on the next
resume in resume12-prior-fault-events.log, including the fault and consumption.

Input lesson: start `circle new <id>` after each showcase, which reloads starter.
Placement does not replace occupied slots. VM_D is accepted as a word then
rejected at compile. Current full VM_DELAY input was visually confirmed before
submission. One show command still truncated; the final compile and actual
runtime fault succeeded. Extra1s pauses between open/type/submit helped but do
not prove the helper reliable. No helper or gameplay Java edit this resume.

Packaging correction: a clean extracted source build initially differed only
by two empty JAR directories. Added `includeEmptyDirs = false` to archive tasks
in build.gradle. A fresh source ZIP then built with tests successfully and
reproduced the binary byte-for-byte: resume11-source-reproducible.log.
Binary SHA256: d419ae45568ff1871c2b30838c53f414b4dda649961ee5f4fa559bb336d5a715.
The353 JUnit/62GameTest full ladder from resume10 remains the gameplay baseline.
Package/check and handoff checker passed in resume11-repackage.log. Updated
AGENTS, README, scripts README/current checker counts and guide15; P29 remains
unchecked. Final doc edits require package regeneration again.

Hub agent changed ONLY index.html/styles.css/og-source.html in
`/home/iank/projects/regnum-hub`. Parent inspected diff, but no rendered review.
Two referenced assets/vector-regnum-release-{world,manual}.png are NOT supplied.
Do not publish until real inspected images are added and page reviewed.
Old og-image.png and circle-source fixture provenance/link remain to reconcile.
T3 preview status/open explicitly unavailable; Hermes has cached headless shell
at ~/.cache/ms-playwright/chromium_headless_shell-1217/chrome-headless-shell-linux64/chrome-headless-shell.

Cleanup logs: resume11-stop.log/resume11-cleanup.log; backup remote
.audit/priority29/resume11-options. Check cleanup result before any new launch.
Next: final production-pack boot/hash/visual gate with new JAR, curated inspected
Hub images and browser review, final validation/completion docs/packages and
trail review. No commits, pushes or publication this resume. All agents finished.

## Previous user stop, 2026-09-26 resume10

Ian requested immediate stop for usage limit. Priority 29 remains open.
Fresh Hermes clean build passed 353 JUnit tests with zero failures/errors/skips;
all 62 production GameTests passed. Focused priority29 and fresh-clone overlay
checks passed. Evidence: `.audit/priority29/resume10-build.log`,
`resume10-gametests.log`, `resume10-focused-overlay.log`.

Provisional package/check passed, as did corrupted-binary and unexpected-file
rejection probes. Logs: `resume10-package-preflight.log` and
`resume10-package-negative.log`. Final documentation changes invalidate those
source packages. Current binary SHA256 is
`f75f61ccb2e7e80a4ac4ef296bff93b30222309ab1c9adfac1438dcac880453d`.

The accessible builtin client started. Fault setup failed: typed VM_DELAY was
received as VM_D; compile reported UNKNOWN_VM_SIGIL. A single replacement
command was being typed when Ian stopped; no successful runtime fault was
recorded. Do not accept this as a visual gate. Baseline recording
`visual-evidence/hermes-window-20260926T153727Z.mp4`, source second1 decoded
on Hermes and inspected directly, shows block art/world/HUD unobstructed,
but does not prove casting. No mod source code changed in this resume.

Cleanup evidence is `resume10-stop.log` and `resume10-cleanup.log`: inspect
these before resuming. Original settings backup is on Hermes at
`.audit/priority29/resume10-options/`.

A Luna-max agent was interrupted during Hub copy/gallery preparation in
`/home/iank/projects/regnum-hub`. Inspect its uncommitted diff; any gallery
references to `assets/vector-regnum-release-world.png` and
`assets/vector-regnum-release-manual.png` lack final supplied media. No Hub
publication was performed. No commits/pushes occurred. Remaining work: reliable
fault input and direct visual acceptance; final production pack view; final
source archive proof/packages; update stale handoff checker/manual15 and
completion docs; inspected Hub media. Earlier successful visuals have their
limited scope recorded in PRIORITY_29_VALIDATION.md.

## Previous closeout, 2026-09-26

This was a cleanup and checkpoint pass recovering T3 thread e50da641-6bcf-44fc-9fe1-f76b984b5750. Priority 29 remains open.

Review correction: the September 26 request was to continue. The old September
22 wrap-up request was historical, not a new instruction to stop. The cleanup
pass did not fulfill the requested continuation. Resume at runtime-fault visual
validation; do not repeat the unsupported claim that the anchor edit had no build.

- The current candidate changes SpellVisualManager.authoredPreviewCenter.
  Eye-origin or missing-anchor previews move five blocks ahead. Fixed-face and
  other explicit anchors stay in place. CastPreviewAnchorTest covers eye-origin,
  missing-anchor, and fixed-face cases. Both files were synced to Hermes; hashes are recorded in the
  closeout summary without raw comparison output. Correction after review: resume9-sync.log records
  the helper and test being synced, and resume9-build.log records a successful
  clean test/build afterward on September 22. The exact test count is not
  established by that log. Post-edit GameTests and visual validation remain
  unverified. The prior 352 JUnit and 62 GameTests result predates the edit.
- The last runtime-fault recording failed visual review. Gray glyphs obscured
  the center before and after DIVIDE_BY_ZERO. Verify the five-block placement
  with the same fault recording, then continue the remaining release gates.
- The guarded Hermes cleanup is complete. Both development units are absent and
  inactive, port 25575 is free, run/client/options.txt matches its saved original
  byte-for-byte, and run/client/vector-regnum-accessibility.txt is absent as it
  was before testing. Evidence is in
  .audit/priority29/closeout-20260926.log.
- No code changes, builds, tests, captures, packages, commits, pushes, or Hub
  edits were made during this closeout. The existing uncommitted priority-28/29
  worktree and its AGENTS.md edit were left intact. HEAD remains
  219834c42957e83b3de8f6694944d04abacd9c2a.

## Previous active resume, 2026-09-22

The 2026-09-26 closeout above supersedes this section's running-unit and client-settings status.

This section supersedes the older stop notes. The requested T3 thread is
`4481cbe1-57dd-4809-bcdd-fdc540e12b13`. September 19 evidence in
`PRIORITY_29_VALIDATION.md` covers the advancement tree, material effect and
ordinary Veil view; those checks were missing from the older handoff.

- September 21 full verification confirmed 351 JUnit tests, 62 GameTests,
  focused and overlay checks. See `.audit/priority29/resume7-junit-summary.json`,
  `resume7-gametests.log` and `resume7-focused-overlay.log`.
- Pack clip `hermes-window-20260920T032706Z.mp4` failed direct inspection:
  an Enhanced Celestials update dialog obscured the scene throughout.
- Runtime-fault clip `hermes-window-20260921T054000Z.mp4` failed direct
  inspection at 1 fps: gray enchanting glyphs obstructed the center before
  and after the logged DIVIDE_BY_ZERO fault. The compiled circle used
  VM_DELAY 60, VM_PUSH_NUMBER 1, VM_PUSH_NUMBER 0, VM_DIVIDE and EXECUTE.
- September 22 candidate adds camera-distance scaling to accessible enchanting
  particles. It passed 352 JUnit tests and 62 GameTests, recorded in
  `resume8-build.log`, `resume8-junit-summary.json` and `resume8-gametests.log`.
  Direct visual acceptance remains pending; spawn-only scaling may not cover
  particle drift or camera movement. Do not claim this fix is complete.
- Hermes builtin units are currently running for that inspection. Original
  options and accessibility absence are backed up on Hermes under
  `.audit/priority29/resume7-options/`; restore them after stopping the units.
  Input has dropped characters under load; `hermes-ui.py text --clear` now
  selects the input before typing and uses a longer key-release interval.
  Verify commands in the client log. No release, push or Hub edits occurred.

## Earlier stop, 2026-09-16, resumed thread fd7bcf88

Ian requested an immediate stop. This section supersedes all older sections.
Both Hermes development units are inactive, port 25575 is free, and the exact
pre-resume options/accessibility file state is restored. Evidence:
`.audit/priority29/resume3-cleanup.log`. No commits, pushes, publication or Hub edits.

- Fixed the accessible builtin preview selection in `ClientPresentationRuntime`.
  Extracted the actual truth-particle selector, proved the WITCH/TOTEM regression
  red on Hermes, then selected ENCHANT for MINIMAL, reducedMotion or photosensitive.
  Logs: `accessible-red.log`, `accessible-green.log` under `.audit/priority29/`.
- Clean Hermes build passed 351 JUnit tests, zero failures/errors/skips; all 62
  GameTests passed. Logs: `resume3-full-build.log`, `resume3-gametests.log`.
  IMPORTANT: these passes precede the final smoke/cloud edits described below.
- Direct Hermes-decoded frame inspection accepted Spanish accessibility labels
  in `visual-evidence/hermes-window-20260916T045255Z.mp4` at source second 1.
  MINIMAL, reduced motion and photosensitive controls were visibly enabled.
  Window was 854x480, and the shortened quality label fit.
- Repeated builtin vm_starter/cast succeeded. `045356Z.mp4`, same filename prefix,
  was inspected at 1 fps plus full-size source frames 0, 2 and 4 seconds.
  Sparse gray truth particles remained; opaque purple/green obstruction was gone
  and world/HUD stayed visible. This is sampled evidence, not frame-by-frame proof.
- Luna-max fixed `scripts/package-release.py` to compare sources-JAR resources
  with raw `src/main/resources`. Parent inspected it and verified package/check,
  extra-file rejection in both package/check, changed manifest Java/channel/source
  hash rejection, and mutated sources metadata/binary license rejection. Logs:
  `resume3-package.log`, `resume3-package-negative.log`. These are provisional
  packages; later source/documentation edits make their manifests stale.
- Read-only Luna-max review found truth fault/material branches bypassing the
  selector. Parent routed LARGE_SMOKE and CLOUD truth particles through it and
  extended the existing test assertions. THESE LAST JAVA/TEST EDITS ARE LOCAL,
  UNSYNCED AND UNTESTED. Restart with guarded sync, full build and GameTests.
  LIGHT's extra END_ROD and Veil's expressive Quasar behavior were not changed;
  do not claim a universal accessibility redesign.
- `scripts/hermes-ui.py` now has bounded `move DX DY` with relative XTest motion,
  a first delta after focus, and a 400-pixel-per-axis limit. With rawMouseInput
  false this demonstrably changed camera pitch in `045528Z.mp4`, source second 1.
  It was synced and exercised; scripts/README.md documents it but the final
  script syntax/focused verifier is still pending. Original rawMouseInput restored.
- Advancement inspection remains open. First aimed click hit the automation
  relay. The next click and L produced `045651Z.mp4` and a log saying 21
  advancements loaded, but Ian stopped before inspection. This is NOT accepted
  tree evidence. `045628Z.mp4` likewise was not inspected.
- Next: final sync/build/GameTests and focused/overlay checks; inspect accessible
  builtin successful and fault/material cues, advancement tree, Veil and target
  pack; finish validation/handoff docs and packages, then approved-scope Hub media.
  Reuse prior process-restart evidence only with its exact scope disclosed.
  Priority 29 remains unchecked. Preserve all preexisting priority-28 changes.

## Earlier stop, 2026-09-16T03:11:04.668738+00:00

Ian requested another stop. This section supersedes older checkpoint sections.
Both Hermes units are inactive and25575 is free; original client options and
accessibility file state restored. Evidence: `.audit/priority29/resume2-cleanup.log`.

- Fresh full Hermes clean build passed349 JUnit tests, zero failures/errors/skips,
  and all62 production GameTests passed after shortening quality labels.
  Logs: `.audit/priority29/release-full-build.log`, `release-gametests.log`.
  No gameplay Java changed in this resume.
- Spanish/builtin client reached priority29. Direct source-second1 inspection of
  `visual-evidence/hermes-window-20260916T030323Z.mp4` confirmed the complete
  Spanish first-spell manual readable at1280x720. `030508Z.mp4` showed original
  blocks and hotbar art with builtin renderer. Filenames share the same prefix.
- English-only window guards blocked Spanish inspection. Parent fixed
  `scripts/hermes-ui.py` and `scripts/hermes-record-video.sh` to also accept the
  exact title `Multijugador (servidor de terceros)`, preserving other guards.
- Accessibility screen `030554Z.mp4` showed clipped quality labels. Parent
  shortened full/minimal labels in en_us/es_es to Full/Minimal and Completa/Mínima.
  These resource edits passed the new full automated ladder but final client
  inspection of shortened labels is still pending.
- Accessible builtin cast FAILED its visual gate: `030644Z.mp4`, a5-second clip
  inspected via1fps labeled contact sheet, shows huge opaque purple/green
  particles obscuring the camera. Cast itself compiled/executed successfully.
  Settings were MINIMAL, reducedMotion=true, photosensitive=true. Suspected
  preview WITCH beams/TOTEM sigils; no render fix applied. See
  ClientCirclePreviews.drawActiveSigil/styleFor and ClientPresentationRuntime.emit.
  Runtime currently substitutes ENCHANT truth particles only for active Veil;
  extending calm truth cues to accessible builtin mode is a candidate, not a
  verified solution. Preserve geometry/truth and rerun full ladder for any fix.
- Advancement recording220957Z from the prior resume was inspected and found
  EMPTY, not a passing tree view. Spanish030405Z/030449Z likewise are not accepted.
  Admin grant command failed because Dev is not operator. Actual source draw
  attempts missed the block because raw mouse motion was not changing view.
  Do not claim the tree was visually verified; successful action awards already
  have production GameTest coverage. Need a real successful action/tree view.
- Luna-max agent edited ONLY scripts/package-release.py: includes dev/, validates
  all manifest metadata/source hash, rejects extra release files before writing,
  checks exact JAR file entries and archive contents. Parent read it and ran it
  on Hermes. It FAILED on sources JAR META-INF/neoforge.mods.toml because the
  sources JAR carries unexpanded source metadata, whereas the new verifier uses
  build/resources/main. Evidence `.audit/priority29/package-fixed.log`.
  Next fix: compare sources-JAR resources with src/main/resources, then rerun
  package/check and negative probes for metadata, extras and changed JAR content.
  No negative probes on this new verifier have yet passed. Prior provisional
  package tests do not establish correctness of the new script.
- Packaging agent finished; visual reviewer was asked to stop. No commits,
  pushes, release publication or Regnum Hub edits. Priority29 remains unchecked.
  Still needed: rendering fix/proof, advancement tree, final Veil/builtin and
  pack gates, focused/overlay checks, final docs/packages/Hub and trail audit.

## Earlier stop, 2026-09-15 22:10 UTC

This section supersedes the earlier next-actions list where they differ.
No gameplay Java/resources changed during this resume; the prior 349 JUnit
and 62 GameTest results remain the last complete automated run.

- Ordinary Veil client reached priority29, manual15, 20 spells. Evidence:
  `.audit/priority29/veil-checkpoints.log`.
- Real process restart passed: `persistence_claim=restored`, schema3 and
  `unlocks_added=0` in `.audit/priority29/restart-checkpoints.log`.
- Direct model inspection of Hermes-decoded frames confirmed original exposed
  block faces and hotbar art, readable alpha title, English survival manual,
  working source/shard recipe link and server-loaded Typed Vector Step editor.
  Recordings: `hermes-window-20260915T220205Z.mp4` (world/title, initial flash
  and vanilla tutorial toast), `220449Z` (compact manual), `220527Z` (compact
  editor), `220825Z` (readable 1280x720 manual), `220855Z` (recipe link).
  All filenames share `visual-evidence/hermes-window-20260915T` prefix.
  Full-resolution frames at source second1 were inspected for UI clips;
  world clip had a 1fps contact sheet plus source second4 inspection.
  `220957Z` captured advancements but was NOT inspected before the stop.
  No Spanish, builtin fallback, accessibility or target-pack acceptance yet.
- `scripts/hermes-ui.py` now holds presses 80ms and uses XSetInputFocus on its
  uniquely verified game window. GNOME wmctrl activation alone left keyboard
  focus elsewhere; the fixed helper demonstrably opened the manual/editor.
  Python syntax/focused verifier should be rerun on Hermes after final edits.
- Saved width overrides were ignored by Minecraft. A guarded helper invocation
  verified the exact window, then wmctrl resized that window to1280x720.
  GUI scale2 and tutorialStep:none gave readable captures. Restore the original
  remote `.audit/priority29/options-original.txt` at cleanup. This was restored
  at this stop; `.audit/priority29/resume-cleanup.log` confirms both units
  inactive and port25575 free.
- Initial package/check and corrupt-JAR rejection passed:
  `.audit/priority29/package-preflight.log`, `package-negative.log`.
  These are provisional packages with stale validation docs, NOT distribution
  artifacts. Final source manifest must be regenerated after all doc edits.
- Luna-max packaging review completed read-only. User stopped before any agent
  fixes; `scripts/package-release.py` has NOT been changed during this resume.
  Fix before release: include `dev/` in source ZIP; validate manifest metadata
  and recompute source_sha256; reject unlisted release-directory files; compare
  exact binary/source archive contents to current build outputs/resources.
  Existing checks allow stale extras and do not validate all manifest fields.
- Parent changed INSTALLING.md to verify downloaded files with --ignore-missing
  and require a binary OK line; clarified Spanish scope in INSTALLING/CHANGELOG
  (editor, Ponder and some gameplay chat remain English); contract now excludes
  third-party game/runtime JARs and explicitly permits the Gradle Wrapper.
  Wrapper JAR contains META-INF/LICENSE (10174 bytes); verified via Hermes
  unzip listing. No separate wrapper license file added. Final docs still need
  current counts/version, validation and release status updates.
- No commits, pushes, publication or Regnum Hub modifications. Priority29 stays
  unchecked. Packaging agent stopped with zero edits. Resume with package fixes,
  remaining visual gates, target-pack gate, final docs/packages and trail review.

## Historical initial priority-29 source checkpoint

The sections below record the initial September 15 pass. Their counts and
next actions are historical; use the latest checkpoint at the top to resume.

Work remains uncommitted on top of priority 27, including the preserved
priority-28 staged/unstaged candidate. This session resumed T3 thread
`fae18cda-3871-4147-aef4-6e9c3366ba67` and retained its compile/test fixes.

- Version 0.1.0-alpha.1, stable archive ordering/timestamps, installation,
  migration, changelog and package/check scripts are present.
- Original art has 31 reproducible PNGs. The current solid-block models now
  match full-block collision; core textures are exposed on outer faces. Hidden
  opaque cores and the coplanar vault plate were removed. Mage Light keeps its
  non-colliding smaller model. Direct in-game art inspection is still pending.
- English/Spanish locale key parity: 101 keys. Both manuals are v15 with 20
  pages, including four complete survival teaching pages. The tutorial now
  opens first. Existing guide tests were adjusted deliberately for this UX.
- TutorialGuide delivery is v15 and gives the revision once. TutorialProgress
  awards source/capacity/draw/research milestones only after successful server
  actions; research completion is no longer inferred from crafting a book.
- Nine advancement resources decode in the real server. Crafting/placement
  milestones and ritual preparation are labeled honestly; they are not proof
  of a completed cooperative ritual or working network.
- Three new production GameTests cover real successful source/research actions,
  failed interactions without awards, and idempotent guide upgrade.
- Extracted third-party reference trees formerly at root data/ and net/ were
  preserved under .audit/priority29/extracted-reference/ and excluded from sync.

## Historical verification from the initial pass

- `scripts/hermes-sync.sh` and `scripts/hermes-build.sh` passed on Hermes.
- Final clean build: 349 JUnit tests, zero failures/errors/skips.
  `.audit/priority29/full-build-final.log` and `junit-summary-final.json`.
- All 62 production GameTests passed, including all three priority-29 tests.
  Final run is `.audit/priority29/final-gates.log`.
- `scripts/verify-priority29.sh` passed: 101 locale keys, 20 manual pages,
  matching v15 and resource/script checks.
- `scripts/hermes-diff-check.sh` passed in that same final-gates log.
- The recovered thread had already proved all 31 PNGs regenerate identically;
  this session changed model JSON only, not those PNGs.

## Historical next actions from the initial pass

1. Re-read AGENTS.md and scripts/README.md. Confirm Hermes identity and cleanup.
   No builds, game launches or visual artifacts on NixOS without Ian's approval.
2. Sync the final documentation/package-script edits. No gameplay source changed
   after the successful final build and GameTests. A later edit requires
   proportionate re-verification. The full test XML was summarized before the
   focused verifier narrowed the test output directory.
3. Finish the guarded Hermes Veil client gate. A client start was attempted but
   Ian requested the stop before direct inspection. Never reuse that as visual
   proof. Inspect original blocks/items, English survival manual, advancement
   tree, editor/cast and accessibility. Capture and inspect a short video.
4. Run a real preserve-world process restart, require restored claim/schema3 and
   zero duplicate unlocks. Run the built-in renderer and Spanish manual gate.
   Use scripts/hermes-ui.py on Hermes for bounded keyboard/mouse input; it
   validates owned units and the one Minecraft window.
5. Run scripts/priority28-pack-gate.sh start/check/stop with the candidate and
   inspect the actual target-pack client. Match candidate JAR hashes. This is
   still pending for priority29.
6. Replace PRIORITY_29_VALIDATION.md's provisional text with actual evidence.
   Run scripts/package-release.py and --check on Hermes, prove a corrupted
   artifact is rejected and restore it, then copy the final release directory.
   Source manifest includes docs, so regenerate after final documentation/log
   edits. Do not put a manifest/source hash into its own hashed source files.
7. Update README, ROADMAP, AGENTS, scripts/check-handoff-docs.sh, project memory
   and hub only after the gates. Current handoff still states the priority28
   baseline counts and that29 is next. The checker still expects guide14 and
   must be brought current. No Hub edits or publication have happened.
8. Curate only inspected in-game media for /home/iank/projects/regnum-hub.
   Preserve all existing user changes. Finish the decision trail review with
   an OpenAI GPT-6 Luna max agent, stop both units and confirm port25575 free.

The ordinary test-client options were temporarily set to English, GUI scale2,
1280x720 and60fps for readable capture. The original options are saved on
Hermes at `.audit/priority29/options-original.txt`; restore them after the
visual ladder or at this stop. The live pack and production servers were never
modified. Source files and generated evidence have not been committed/pushed.

Cleanup confirmed at this stop: both Hermes development units are inactive,
loopback port 25575 is free, and the original test-client options were restored.
Evidence: `.audit/priority29/cleanup.log` and `.audit/priority29/stop.log`.
The final audit-trail review is pending along with the remaining release gates.


Read-only Luna-max fallback review returned at the latest stop: the builtin
backend log and cast timing match the clip. Preview WITCH beams and TOTEM
execute bursts are all marked truthLayer by TraceCueFactory; minimal LOD and
reduced motion retain them. Active previews emit every tick with12-tick cues,
causing overlap. Reviewer recommends extending existing ENCHANT substitution
to minimal/reduced-motion/photosensitive builtin truth cues, preserving geometry
and timing. No evidence pointed to vanilla status effects. This diagnosis still
requires an implemented fix and direct runtime verification; no fix was made.
