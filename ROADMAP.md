# Vector-Regnum roadmap

See [AGENTS.md](AGENTS.md) for contributor guidance and [development checks](docs/DEVELOPMENT_CHECKS.md) for verification and regression rules.

**Resuming development?** Start with the unchecked items in [Elements and forces as physics](#elements-and-forces-as-physics-started-2026-12-25), the current work. Healing and lures come next.
For background, read [Ian's December 22 decisions](#ians-decisions-2026-12-22), the [December 22 verification](#december-22-verification) and the [December 20 handoff](#december-20-handoff) first, then the [numbered queue](#next-priorities-canonical-order). The [active-effect](#priority-31-active-effect-restart-2026-12-20), [relay](#priority-31-relay-restart-2026-12-20) and [tablet](#priority-31-tablet-restart-2026-12-20) restarts pass. Remaining priority 31 work is a genuine multiplayer save and human players. [Mana thread](#mana-thread) now repairs tablets. The Admin House beacon and operator checks passed on Hermes. Opus integration and live placement remain open alongside priority 32.

> **Platform transition:** priorities 1–19 describe the verified but deprecated
> Fabric 1.21.1 alpha. NeoForge 1.21.1 is now the active target. Priority 20
> freezes the Fabric line in its own legacy repository and establishes the
> separate NeoForge repository before any new gameplay work.

The priorities 1–10 milestone is implemented as a playable alpha. A checked item
means its first coherent end-to-end pass exists; it does not mean final balance,
art, UX, or production hardening is complete.

## Beta 2 package

Beta 2 is beta 1 plus [effects that share a circle, held openings and driven landings](#toward-beta-2),
[elements and forces as physics](#elements-and-forces-as-physics-started-2026-12-25), and the Jet sigil with
[great carvings](docs/BETA_PHYSICS.md#dense-and-flowing-mana) from the arena film. Ian asked on December 26 for the upload to
Modrinth and the push to GitHub. The project stays unlisted.

- Use `build/releases/0.1.0-beta.2/vector-regnum-0.1.0-beta.2.jar` only. SHA-256
  `60d178073f31955c0c3cf04d82c6ff1f13b8116f5759abebc1a3fed8d9929d5f`, 7,138,767 bytes. Builds on Hermes and on NixOS gave the
  same bytes, and the archive audit found nothing.
- Its source passed 1,180 Java tests and all 722 GameTests on Hermes on December 26. All ten restart checks and the Regnum
  Progression trial passed there on the same source, except for how two effects are drawn without the shaders.
- [x] **Great carvings and Jet.** Moved from the film copy into the main mod on December 26. The first joint run failed one
  GameTest. The bent space of the column had hurled a body back down, and its landing broke the ground under the grooves. That
  is the law of driven landings, so the test now allows for it.
- Scene `dev/scenes/priority33-great-carving` shows the column, a carving and a held opening on NixOS with Veil at full
  effects, with reduced motion and photosensitive mode, at the least quality, and without Veil. Before that check the column
  could hardly be seen at the least quality or without Veil. It is now a plain beam with bolts there, and an idle carving
  shows some motes on its rings.
- Worlds made with each packaged alpha from 2 to 8 and with beta 1 opened in this JAR with a real client on Hermes. Player data,
  circles, crystals, stored mana and items came through, and the old circle still cast. The step back to beta 1 and forward
  again kept them too. Logs: `visual-evidence/hermes-alpha-chain/`.
- The Regnum pack's server started with this JAR on Hermes. The run stopped while the client was loading, because less than 3 GB
  of memory was left there. So the look inside the pack, with a cast and a restart, is still open for beta 2.
- Not run: a real multiplayer save.

## Toward beta 2

**Carving check, December 26, 04:51 EST.** On Hermes all 722 required GameTests passed, including the four carving tests.
The ground broke at tick 57. The tablet recorded 13 gaps and 1,603.10 mana escaped. All 40 sand-covered positions cleared.
The conservation check samples the running flow at tick 80. It does not check settlement of fractional heat at shutdown.
Log extract and source hashes are in `visual-evidence/hermes-carving-20261226-0451/results.txt`. The scene was
checked in a client the same day, see [Beta 2 package](#beta-2-package).

On December 26 the main PC moved footage, arena edits, visual evidence and large caches to the [second NVMe](scripts/README.md#main-pc-storage). The original paths still work. Use the storage guide for new recordings and recovery.

The work that led to [beta 2](#beta-2-package). Ian asked for a second video on December 25: a wizard alone in an arena, one
huge spell against a giant, then a ring of casters who open a way to somewhere far off.

- **Effects share a circle.** The rule against it is gone. See [several effects in one circle](docs/EMERGENT_MAGIC.md#rebuilding-a-library-design).
- **Held openings.** Teleport over an area, held for a time, is a portal. See [the law](docs/EMERGENT_MAGIC.md#a-held-opening).
  A person can now give up to 1,000,000 mana to a ritual. It was 5,000, too little for any far opening.
- **Driven landings.** A body that a spell hurls down [dents the ground](docs/BETA_PHYSICS.md#stress). Ordinary falls do not.
- **Visible pour.** While a cooperative cast winds up, each caster's reserved mana streams from the staff to the circle.
  Width, brightness and speed come from the real flow.
- **Jumps without a slide.** Other players see a jumper stand at the far end at once. `ClientJumps` came in the second local commit.
- On Hermes the unit tests and all 683 GameTests pass on a copy of this source without the element work below, jumps
  included. The ten restart checks passed on NixOS before the streams and the jumps. The opening was looked at without
  Veil and with reduced effects on December 26.
- The previous arena cut is saved at `out/arena/arena.mp4`, 99 seconds, no words, filmed on NixOS on December 25 after Astra's
  review of the first (`out/arena/v1/`). Every cast, price, crash and crossing in it is real. The arena, the 500-health
  giant and the mana supply are set up by commands, and the wizard cannot be hurt in the fight.
- **Arena cut 3, December 25.** The NixOS shader footage in `out/arena/rise/arena-rise.mp4` shows Fay using a prepared
  teleport scroll, then opening a 31-block carving fed by 112 light vaults. The spell only sends mana upward.
  In the wide take Fay moved 23 blocks and one vault fell from 8,000 to 2,864 mana. Commands stocked the vaults,
  protected Fay and slowed the Warden for five seconds after the jump. The original portal sequence follows.
  The isolated film build passed 714 GameTests on Hermes. Its source is in `out/arena/rise/film-source.tar.gz`,
  separate from the shared checkout. It was integrated on December 26.
- **Arena cut 4, December 25.** `out/arena/chains/arena-chains.mp4` replaces the temporary slowing effect with
  four chains. In the NixOS wide shot the Warden settled within 0.13 blocks of the center, about 16 blocks from Fay.
  Film commands move the Warden and draw the links. The carving still sends mana upward. The isolated build is unchanged.
  OpenCV stabilization reduced measured background jitter in all 24 shots. The remix softens the surge and walk-out,
  applies peak repair and keeps the chains audible. Listening review remains open. Source, cut list, server logs,
  `remix.py`, `stabilize.py` and the shot comparison are in `out/arena/chains/`.
- **Arena cut 5, December 25.** `out/arena/scrolls/arena-scrolls.mp4` runs 123 seconds. Fay builds the spell
  outside the gate. First-person and exterior shots alternate in the slower fight. A second prepared scroll carries
  Fay across the column. In three NixOS takes the server recorded Z moving from −158.5 to −135.5.
  The film setup clears staff mode and refills mana before the second cast. The group crossing is unchanged.
  The new mix measured −14.6 LUFS, with a −2.0 dB true peak. Listening review remains open. The film source,
  cue sheet, edit and capture logs are alongside the export. The shared mod code did not change.
- **Arena cut 6, December 26.** `out/arena/sigils/arena-sigils.mp4` runs 128 seconds, filmed on NixOS. Both opening pages are
  now packed with sigils, 107 for the carving and 101 for the scroll, and the carved floor is the same page. The second scroll
  leads to a named place 30 blocks from the column, outside its lightning (20) and heat (24). Fay is in creative mode
  while the column burns, and the refills and chains are commands. Source: `film-source.tar.gz` beside the video.
  The overview thread reports it public on Ian's YouTube since December 26, at Ian's request: https://youtu.be/31M8GW9gy5g.

## Elements and forces as physics (started 2026-12-25)

Started in the same local commit as the beta 2 work. `out/snapshots/beta2-source-20261225.tar.gz` holds the beta 2 source from before it.
Ian's words are in [the design](docs/EMERGENT_MAGIC.md#elements-as-physics).

The first part is `ee3df07`. The rest, from time carried by a strike to affinity from bands, is in the local commit after it.
Both went to GitHub with beta 2. On NixOS the source of the second passed all 1,171 Java tests, all 718
GameTests, all ten restart checks and the wells scene, and all 718 GameTests on Hermes as well.

- [x] **Real forces for Slow, Featherfall and Lift.** `BodyForce` is the law, `SpellForces` applies it on the server and on
  a player's own client. An independent review found ridden mounts, time fields and stale movement handled wrongly. All fixed.
  Scene `dev/scenes/priority33-body-forces`, pictures in `visual-evidence/nixos-body-forces-20261225/`.
- [x] **Void, space and dark as places.** `SpellWell` holds them, see [the design](docs/EMERGENT_MAGIC.md#places-that-a-spell-changes).
  In the scene void took 14 health from a golem, space drew items, a pig and the player in, and dark put out a burning pig
  and dimmed the player inside. Scene `dev/scenes/priority33-wells`, pictures in `visual-evidence/nixos-wells-20261225/`.
  Ian has not tried the numbers.
- [x] **Time resisted by mana.** `TimeGrip` and `CarriedMana` make people harder to slow the more mana they carry. A strike of
  time slows the place where it lands and fades. In the scene a block fell 0.6 blocks inside while one outside fell 2.9, and a
  player walked at about 70 percent of their speed. Measuring that walk found that leaving any field of time threw a walking
  player forward at nearly twice their speed. Fixed. Scene `dev/scenes/priority33-time`, pictures in `visual-evidence/nixos-time-20261225/`.
- [x] **What was left of the odd elements.** Gravity wells bend thrown spells (scene `priority33-bent-stone`, pictures in
  `visual-evidence/nixos-bent-stone-20261225/`), dark takes energy from lamps and beams of mana, and void's ring shows by day.
- [x] **Two independent reviews.** They found endless mana from lava in a patch of dark and from anything falling past a
  gravity well, lost mana in spells broken off on their way, boats without a pull, and mounts slowed twice. All fixed.
- [x] **Affinity from bands.** `ManaBand` replaces the four steps. Operators change a natural element with
  `/vectorregnum mana nature`.
- [ ] **Boats in slow time.** A boat that a player rows ignores fields of time.
- [ ] **Healing and lures.** Ian agreed to both, not started. This comes next. See [the design](docs/EMERGENT_MAGIC.md#elements-as-physics).
- [ ] **Look at it in a client.** Nobody has watched a gravity well pull a rowed boat, or dark take energy from lamps and
  beams. Automated tests cover the dark part. The forces scene passed before the last review fixes, and the time scene
  before the second review's. Neither was repeated after.
- [ ] **Ian's trial.** The strengths, fade times and new element matchups are provisional.

Ideas for later, not agreed in detail: counterfields that work by energy, vessel size and leak from the material, sensing as a
travelling pulse, sound as a force, gases and fluids, chemistry, and hammer and maul damage from mass and speed. Show Ian the
new hammer and maul numbers before changing them.

## Beta 1 package

Beta 1 is alpha 8 plus [cracking blocks, electric current and fields of time](docs/BETA_PHYSICS.md), the Iron Shard,
[shapes for the casting gear](docs/ITEM_BLOCK_ART.md#coverage-ledger), every sigil in English and Spanish, and the fixes of
[Phase 08](#phase-08-readiness-2026-12-24). Ian saw the new trailer on December 25 and said to ship it. Modrinth
lists [Beta 1](https://modrinth.com/mod/vector-regnum/version/0.1.0-beta.1) as version `h7ij6sDs` on unlisted project
`P3Kp0yo9`, with a new [page text](docs/MODRINTH_BETA_DRAFT.md), gallery and icon. The hosted JAR is identical to the
package. The source is commit `5dd8eb0`. Project review is pending.

- Use `build/releases/0.1.0-beta.1/vector-regnum-0.1.0-beta.1.jar` only. SHA-256
  `801a42ae258275b7c01a3a73c92839284519611440a2d69e6a5efa2644d0741b`, 6,764,041 bytes. Two separate builds gave the
  same bytes, and the archive audit found nothing.
- Filming the trailer led to three changes, so the package was built again. Veil's bloom doubled the brightness of the
  whole screen while a spell was near and Iris was absent, and is gone. A ritual quote without an offering says so. The
  hand turns while it snaps, so that its caster sees the fingers.
- Built on Hermes. That source passed 1,094 Java tests, all 669 GameTests three times in a row, all ten restart checks
  and the Regnum Progression trial.
- On Hermes, worlds and players of all eight alphas opened in this exact JAR with their circle, items, crystal and vessel,
  and cast again. The alpha 8 world also went back to alpha 8 and forward again.
- On Hermes the current Regnum pack started with this JAR on a server and a full client. A player cast, the server
  restarted, and the player joined and cast again. That server ran without WorldEdit, which alone takes 4 GB. The
  pictures of that run show the pause menu, so the look in the pack was only seen with the build before.
- A spell in view no longer turns the screen white when a lagging server sets the client's clock back. The `lag` reel
  stalls the server for 3.5 seconds: the build before the fix flashed, beta 1 did not. The alphas still have this bug.
- [The trailer and gallery](docs/MODRINTH_BETA_DRAFT.md#new-media) were filmed with builds of beta 1. The trailer has at
  most two brightness jumps in any second, and no picture is brighter than 40 percent of white on average.
- `out/modrinth/0.1.0-beta.1/` holds a second copy and the listing text.
- Not run: a real multiplayer save.

## Alpha 8 package

Alpha 8 is alpha 7 plus [real fingers and two rings](#fingers-and-rings-2026-12-24), spilled mana where a push, a
barrier or a counterfield has some left, loudness that follows energy, tethers that tighten with their force,
[melting heat that comes back](#melting-heat-comes-back-2026-12-24), clearer effects without Veil, and
[lighter drawing of crowds](#what-a-crowd-costs-to-draw-2026-12-24).
Ian asked for it on December 24 and approved the upload. Modrinth lists
[Alpha 8](https://modrinth.com/mod/vector-regnum/version/0.1.0-alpha.8) as version `mkPpCtlb` on
unlisted project `P3Kp0yo9`. The hosted JAR is identical to the package, and the page has a new
description that matches it. Project review is pending.

- Use `build/releases/0.1.0-alpha.8/vector-regnum-0.1.0-alpha.8.jar` only.
  SHA-256 `0b402b7c20b5f2dd7b0377c1a0fee894e4ca93d09df9c2ae8835af7e20abc30f`,
  6,422,596 bytes. Source, docs, manifest and checksums are beside it.
- Built on NixOS from a frozen copy. That source passed 1,020 Java tests, all 616 GameTests, all
  ten restart checks and the Regnum Progression trial. The JAR passed the archive audit.
- In a real NeoForge server, a world made by the alpha 7 JAR opened in the alpha 8 JAR and again
  after a restart, with its alloy, its casting ring, its crystal and its blocks intact.
- Not run: the September pack upgrade, a real multiplayer save, and a game window with this exact JAR.
- `out/modrinth/0.1.0-alpha.8/` holds a second copy and the listing text.

## Alpha 7 package

Alpha 7 is alpha 6 plus [warm ground over a ley](#ground-over-a-ley), the
[enchanted shapes](#priority-36-enchanted-shapes-2026-12-23), the Veil looks from the
[circle](#a-circle-drawn-in-lines-2026-12-23) to the [quiet signs](#quiet-signs-drawn-in-shapes-2026-12-24),
the [energy law](#energy-pays-for-everything-2026-12-24), [one physics for the rest](#one-physics-for-light-heat-matter-and-faults-2026-12-24),
[four ways to cast](#four-ways-to-cast-2026-12-24) and [mana in a body](#mana-in-a-body-2026-12-24).
Ian asked for it on December 24 and approved the upload. Modrinth lists
[Alpha 7](https://modrinth.com/mod/vector-regnum/version/0.1.0-alpha.7) as version `q0mYQYpf` on
unlisted project `P3Kp0yo9`. The hosted JAR is identical to the package. Project review is pending.

- Use `build/releases/0.1.0-alpha.7/vector-regnum-0.1.0-alpha.7.jar` only.
  SHA-256 `1b2717639cc4064914b1a070653a00c4f02d41372ddb4d2fb2210941c9d68b66`,
  6,364,796 bytes. Source, docs, manifest and checksums are beside it.
- Built on NixOS from a frozen copy. That source passed 1,015 Java tests, all 602 GameTests, all
  ten restart checks and the Regnum Progression trial. The JAR passed the archive audit.
- In a real NeoForge server, a world made by the alpha 6 JAR opened in the alpha 7 JAR and again
  after a restart, with its alloy, its crystal and its blocks intact.
- Not run: the September pack upgrade, a real multiplayer save, and a game window with this exact JAR.
- `out/modrinth/0.1.0-alpha.7/` holds a second copy and the listing drafts.

## Alpha 6 package

Alpha 6 is alpha 5 plus [walls that give way](#walls-that-give-way),
[metal that takes in mana](#metal-that-takes-in-mana), pulls that are fair to everyone,
spells that work in shining air and spills that spread even in a full world. Ian approved packaging it on
December 23 and authorized the upload. Modrinth confirmed [Alpha 6](https://modrinth.com/mod/vector-regnum/version/0.1.0-alpha.6)
as version `qR6ZgYAq` on unlisted project `P3Kp0yo9`. The hosted JAR matched
the SHA-256 below. Project review and signed-out access checks are pending.

- Use `build/releases/0.1.0-alpha.6/vector-regnum-0.1.0-alpha.6.jar` only.
  SHA-256 `ea1b6932c9f9a81bc89dcc95615653bcb3f22c73e319c2e2610d30e500e9e9e0`,
  5,095,664 bytes. Source, docs, manifest and checksums are beside it.
- Built on NixOS from a copy frozen before any new art or ground warmth. That source
  passed 882 Java tests, all 494 GameTests, the device, tablet, multiplayer and carrier
  restarts, six effect restarts and the Regnum Progression trial.
- The shipped JAR passed the archive audit. In a real NeoForge server, a world made by the
  alpha 5 JAR opened in the alpha 6 JAR and again after a restart, with its alloy, its
  crystal and its blocks intact.
- Not run: the September pack upgrade, and a game window with this exact JAR. Hermes is in
  use for the Admin House.
- `out/modrinth/0.1.0-alpha.6/` holds a second copy and the listing drafts.

## Alpha 5 package

Alpha 5 is alpha 4 plus [warm conduits](#warm-conduits),
[cues that wait for the effect](#cues-wait-for-the-effect),
[thirty pages and fair relays](#more-pages) and
[your own spell in a crowd](#your-own-spell-in-a-crowd). Ian approved packaging it on
December 23 and authorized the upload. Modrinth confirmed [Alpha 5](https://modrinth.com/mod/vector-regnum/version/0.1.0-alpha.5)
as version `usAxK67D` on unlisted project `P3Kp0yo9`. The hosted JAR matched
the SHA-256 below. Project review and signed-out access checks are pending.

- Use `build/releases/0.1.0-alpha.5/vector-regnum-0.1.0-alpha.5.jar` only.
  SHA-256 `9643f2f235c94b0223fa9837675f36fb1e1b59800a6fbe1b858c184b58ed039a`,
  5,057,324 bytes. Source, docs, manifest and checksums are beside it.
- On Hermes this exact JAR passed 869 Java tests, 485 GameTests eight times, the
  device, tablet, multiplayer and carrier restarts, six effect restarts, the Regnum
  Progression trial and the archive audit.
- The September pack save kept all 18 checked fields through the upgrade and a
  restart. An earlier attempt never joined: the client's Java runtime crashed in
  its garbage collector while the pack loaded. The cause is not known. A third
  attempt was stopped because the trials used up Hermes' memory.
- `out/modrinth/0.1.0-alpha.5/` holds a second copy and the listing drafts.

## Alpha 4 package

Alpha 4 is alpha 3 plus
[circles and sensing marks you can see](#circles-and-sensing-marks-you-can-see-2026-12-22).
Ian approved the upload on December 23. Modrinth confirmed [Alpha 4](https://modrinth.com/mod/vector-regnum/version/0.1.0-alpha.4)
as version `A9JdPvgK` on unlisted project `P3Kp0yo9`. The hosted JAR matched
the SHA-256 below. Project review and signed-out access checks are pending.

- Use `build/releases/0.1.0-alpha.4/vector-regnum-0.1.0-alpha.4.jar` only.
  SHA-256 `0580a74be16a9973b4009489fb9f6426a560f95528202a3d85d398761bbc2a35`,
  5,022,546 bytes. Source, docs, manifest and checksums are beside it.
- On Hermes this exact JAR passed 477 GameTests eight times, the device, tablet,
  multiplayer and carrier restarts, six effect restarts, the Regnum Progression
  trial and the archive audit. The September pack save kept all 18 checked fields
  through the upgrade and a restart.
- It does not contain [warm conduits](#warm-conduits). Later builds still carry
  this version number, so tell them apart by checksum.
- `out/modrinth/0.1.0-alpha.4/` holds a second copy and the listing drafts.

## Alpha 3 package

On December 22, Ian authorized publication. Modrinth confirmed [Alpha 3](https://modrinth.com/mod/vector-regnum/version/0.1.0-alpha.3)
as version `57KE4OtY` on project `P3Kp0yo9`. The hosted JAR matched the SHA-256
below. The unlisted project remains under review with AI disclosure. Check
signed-out version access after moderation.

Alpha 3 fixes the pushes that never moved a player
and carries everything built since alpha 2. See [CHANGELOG.md](CHANGELOG.md).

- Use `build/releases/0.1.0-alpha.3/vector-regnum-0.1.0-alpha.3.jar` only.
  SHA-256 `2d2a00a887643171eef19b7f3f7aa9cc0d819657ac1bafc8f9b093a75d704b7a`,
  4,998,670 bytes. Source, docs, manifest and checksums are beside it.
- `out/modrinth/0.1.0-alpha.3/` holds a second copy and the listing and version
  drafts. Upload only the binary JAR. The source and docs archives contain
  private build paths.
- `mod_version` in the shared checkout is now `0.1.0-alpha.3`, so later
  development builds share the number but not the hash.

This exact JAR passed 850 Java tests with zero skips and all 477 required
GameTests eight times in a row. The device, tablet, multiplayer and carrier
restarts, all six active-effect scenarios, the
[companion trial](#a-real-companion-mod), the release verifier, the archive audit
and the overlay check passed. The [September modpack save](#september-world-upgrade)
opened with a real client, twice, and kept all 18 compared fields. A copy of an
alpha 2 test world opened with no errors in the server log.

A real client cast [all 20 library spells](#library-spells-in-a-real-client-2026-12-22)
on the same code. Known issues, both [fixed since](#circles-and-sensing-marks-you-can-see-2026-12-22):
with Veil, the preview of a circle looks like bright blobs that hide what is
behind it, and the marks of Life Sense and Ore Resonance cannot be seen. Alpha 2
has both. Human multiplayer migration and a run in the current production modpack remain unverified.

## Unlisted alpha 2 candidate

On December 22 Ian chose an unlisted Modrinth alpha with AI disclosure.
[Alpha 2](https://modrinth.com/mod/vector-regnum/version/0.1.0-alpha.2)
was submitted for [moderation](https://modrinth.com/mod/vector-regnum/moderation)
under iankengott38 with Unlisted visibility. Modrinth confirmed submission.
Project `P3Kp0yo9`, version `G8ftIn5W`. The hosted JAR returned HTTP 200,
4,799,681 bytes and the SHA-256 below. The page discloses AI-generated
code, assets and text and warns about flashing effects. After approval,
check the unlisted link while signed out. Public release (30a) remains on hold.

The [Modrinth gallery](https://modrinth.com/mod/vector-regnum/gallery)
has eight captioned, unedited Hermes screenshots from December 22. The first
four show Alpha 3 development builds. Soft Lift in the grimoire (`230244Z`)
is the banner, followed by ice around a mana source (`183735Z`), the nested
Lamp circle (`220726Z`) and a lift field (`233943Z`). The remaining images
show the spell path (`143316Z`), opposing fields (`144603Z`), sensory controls
(`144305Z`) and the archived Alpha 2 editor (`162931Z`). On December 23 Ian replaced the
project icon (spell paths over ice, `183737Z`) with an AI-drawn emblem, two gold vectors and a crystal
in a casting ring: `out/modrinth/icon/a-vector-crown.png`, drawn by `make-icons.mjs` beside it.
Review it with the other AI media before any public listing. Originals are in
`visual-evidence/hermes-window-20261222T<time>.png`. The signed-in page
confirmed the banner and loaded all eight images after a refresh.
The cinematic shader shots in 30a remain open.

Use `build/releases/0.1.0-alpha.2/vector-regnum-0.1.0-alpha.2.jar` only.
SHA-256 `34bbc85fe5ba782076217ada29fe450054b412957ea4d31680c18b7e41ded29e`.
The matching source, docs, manifest and checksums are in that directory.
The listing and version drafts are in `build/modrinth/0.1.0-alpha.2/`.
Keep private build paths, logs, source bundles and the older gallery off
the listing. The shared development branch still has the older version
number. A second copy under `out/modrinth/0.1.0-alpha.2/` survives a Gradle clean.

Hermes built the isolated `vector-regnum-alpha2-BPpqzw7P` snapshot with
Java 21 and NeoForge 21.1.248. Correcting the iron reflection expectation
gave 798 Java tests with zero skips and 442 required GameTests passing.
The final build adds only the AI provenance JSON. Every earlier JAR entry
matched byte for byte and all 442 GameTests passed again. Tablet, device,
multiplayer, carrier and six effect restart trials passed in separate
copies of the same gameplay source. The release verifier, overlay diff,
archive audit and all five transferred checksums passed.

On the built-in renderer the Resonance Lens showed steady heat, reflected
light and mostly held mana on iron. The selected empty slot stayed hollow.
See `visual-evidence/hermes-window-20261222T162921Z.png` and
`hermes-window-20261222T162931Z.png`. The temporary test operator and
client settings were restored. Both units stopped and 25575 was free.
The mana thread sprite is provisional. Human multiplayer migration and
a fresh production modpack run remain unverified. Regnum Progression
prepared spells can miss their mana discount in this snapshot because
the integration compares different forms of the spell ID.

## Working foundations

- [x] NeoForge 1.21.1 build, dedicated server, guarded Hermes workflow, and
  one-click local launch; the Fabric alpha remains frozen separately.
- [x] Compatibility compiler/runtime with exact source faults and Wild Magic.
- [x] Persistent tutorial guide, Sigil Tome, Firebolt, Ice Nova, effects,
  collision, cooldowns, and finite server-authoritative mana.
- [x] 353 JUnit/contract tests, 62 production NeoForge GameTests, plus real
  Hermes server/client boots and direct visual/video inspection through
  priority 29.

## Priorities 1–10 milestone

1. [x] Typed, tick-driven spell VM: closed runtime values, stack memory,
   resumable delays/durations, and immutable loader-neutral bytecode.
2. [x] Player-authored spell format: geometric ring/slot circles, deterministic
   checksummed saving, persistent per-player draft, and typed parameters.
3. [x] Circle editor/compiler feedback: place/remove/parameterize/undo/show,
   exact physical diagnostics, cost preview, and animated execution order.
4. [x] Control flow/server safety: comparisons, boolean logic, jumps, bounded
   loops, termination budgets, duration caps, result/range limits, and visual
   deduplication.
5. [x] Selection/perception: stable entity snapshots, radius filters, hostile
   filtering, capped results, and block-occluded entity raycasts.
6. [x] Physics/movement: impulse, acceleration, damping, ordered paths,
   move-toward, keep-distance, and Fabric-side validation/application.
7. [x] Mana-cost model: named work/range/duration/rarity/memory/perception/
   control dimensions, inverse-square range cost, and repeated loop-body quote.
8. [x] Scrolls, spellbooks, and stone tablets: recipes, checksummed payloads,
   single-use/reusable/permanent lifecycles, persistent tablet block entity, and
   verified world-anchor casting.
9. [x] Mana-crystal progression: zero start, capacity shards, finite permanent
   source nodes, elemental tuning, inverse-square local/remote draw,
   same-dimension loaded-source validation, research, recipes, and advancements.
10. [x] Expanded spell library: 20 playable programs across combat, defense,
    movement, utility, detection, and automation, all quoted by vm2 cost
    dimensions.

## Next priorities (canonical order)

When choosing new work, take the first unfinished item in this list unless Ian
explicitly reprioritizes it. The detailed sections below describe the broader
acceptance scope.

- [ ] **Elements and forces as physics.** Current work, ahead of the rest of this list. The open items are in [their section](#elements-and-forces-as-physics-started-2026-12-25).
- [ ] **Admin House (on the live server, not yet visited).** Ian chose T3 Code with Opus and placement beside spawn
  at the next empty-server maintenance window after a copied-world trial.
  - [x] **Beacon and approvals.** The protected cyan beam and current-operator checks passed on Hermes.
  - [x] **Live placement.** Placed beside spawn on 2026-12-23 after a copied-world trial, with book search and no AI.
  - [ ] **Live player check.** Entry, refusal, client delivery, computer and beam with a real player.
  - [ ] **AI and trial worker.** Verify tool-free Opus answers and real change requests.
  Earlier isolated tests covered AutoModpack delivery, rejoin and rollback. See the companion
  [`ROADMAP.md`](https://github.com/iankengott/regnum-administration/blob/main/ROADMAP.md).
  Continue the numbered gameplay queue meanwhile. The scope was:
  - Place one attractive, simple house at world spawn using another builder’s
    published schematic. Verify reuse rights and credit the builder with a
    source link. Keep the player spawn point safely outside the walls.
  - Only server operators may enter or use the house. Enforce the boundary
    server-side, including teleports, vehicles, login and respawn. Move anyone
    who loses OP inside to a safe spot outside and end their terminal session.
  - Make the house and its contents indestructible, even for operators in
    creative mode. Protect against edits, explosions, fire, fluids, pistons,
    mobs and modded effects. Verify protection with OP and non-OP players
    across a restart while keeping the books and computer usable.
  - Stock labeled books with current server and modpack documentation.
    Right-click the computer for a microphone button and text input. Let
    operators ask the shared Regnum agent for a book, a direct answer or
    help diagnosing unexpected behavior using live game context.
  - Let operators request fixes, features and mods. Track each request by
    player, test changes on Hermes in isolation and show results in-game.
    Keep deployment approval separate from entry rights. Back up before
    deployment, announce restarts and verify rollback on a failed update.
  - Test AutoModpack delivery and automatic rejoin with a new client mod.
    If Minecraft needs a relaunch, show players how to return.

11. [x] Create-style spell/scroll **Ponders**: an in-world warded-scribe
    workshop animates authoritative compilation order, execution, mana flow,
    effects, exact faults, and every Wild Magic category. Bounded live VM
    snapshots, explicit subscriptions, long-trace compaction, replay/scrubbing,
    Primer/Trace views, and authored success/failure scenes are complete.
12. [x] Replace the vanilla Field Manual with a Vector-Regnum-themed visual
    guidebook: illustrated diagrams, recipes and examples; searchable chapter
    navigation; contextual item/block links; progression-aware entries; and
    readable, accessible scaling. Prototype a native screen against maintained
    Fabric 1.21.1 guidebook libraries before choosing the implementation.
    The selected native backend is data-driven; its current v7 content adds three original
    illustrated plates, scrolling and scrollbars, search/history/bookmarks,
    scaling and compact layouts, tooltips/alt text, contextual links, unlock
    gating, live recipes with bounded tag/alternative cycling, item icons, and
    client book interception. The documented comparison retains Patchouli and
    GuideME as authoring/interaction inspiration without adding a dependency.
13. [x] Graphical in-world circle editor with a discoverable sigil palette,
    parameter editing, diagnostics, and media binding without command fluency.
    Its responsive native UI provides searchable typed sigils, drag placement
    and movement with parameter preservation, safe removal and one-step undo,
    quoted parameter editing, diagnostics, compilation/media binding, and a
    server-only raycast that captures a validated fixed dimension/block/face
    anchor without trusting client coordinates.
14. [x] Natural mana-crystal world generation plus balanced geology, source
    growth/recharge, transport, and storage progression. Three persistent
    storage tiers and matching conduit tiers provide bounded loaded-chunk
    routing, atomic restart-safe transfer, player draw/tuning interactions,
    comparator output, recipes, upgrades, loot, and balance envelopes.
15. [x] Fabric GameTests for commands, attachments, media/block-entity round
    trips, crystals, scheduled effects, restart behavior, and multiplayer.
    Sixteen production tests cover the real command parser, two-player
    isolation, attachment/item/block-entity codecs, verified tablet anchors,
    crystals, actual scheduled expiry, persisted tick-queue reload contracts,
    multiplayer claims/death migration, and programmable-relay behavior.
16. [x] Complete the spell language: static stack-type analysis,
    creation/form opcodes, and generic lowering/execution for every curated
    semantic opcode. All 30 library opcodes map losslessly to the 32-opcode
    semantic vocabulary and one authoritative opcode-driven server backend;
    authored `VM_CREATE_FORM` programs execute bounded permission-checked forms
    with persisted cleanup, exact diagnostics, complete mana quotes, and VM
    presentation events.
17. [x] Formal multiplayer lifecycle and security: active spells now fail
    closed on disconnect, death/copy, dimension changes, and owner-chunk
    unload; private/team chunk claims compose with vanilla/Fabric protection
    and PvP/friendly-fire policy; bounded start/concurrency admission resists
    abuse; and versioned player/claim data migrates corrupt or older state.
18. [x] Expand programmable automation with a persistent Automation Relay:
    rising/falling/change/while-high redstone rules, owner-only remote
    activation, bounded read-only data bridges and comparator output, a
    1,024-global/32-owner/16-per-tick queue, immutable messages, isolated VMs,
    and explicit many-producer/single-server-thread ownership rules.
19. [x] Replace placeholder presentation with the compiler-driven, deeply
    layered sensory system specified in `SPELL_PRESENTATION.md`: original
    deterministic procedural geometry, particles, glow/contrast/haze and
    compatible screen treatment, spatial audio, material response, aftermath,
    near/mid/far/telegraph-only LODs, localized UI, and independent accessible
    sensory controls. Essential telegraphs do not depend on shaderpacks;
    signature depth-aware shaders, including the planned Veil-backed
    compositor, and final bespoke art remain optional release-quality
    enhancement rather than a gameplay dependency.
20. [x] **NeoForge 1.21.1 migration and repository split.** The archived Fabric
    alpha is fixed at `c7371ca`; the active repository now uses NeoForge
    21.1.248 and ModDevGradle with Mojang/Parchment mappings. Registrations,
    attachments and claim SavedData, seven payloads, lifecycle/events,
    custom-feature worldgen, client rendering/guide, commands, guarded NixOS
    and Hermes launchers, the 172-test migration checkpoint, and 18 live
    NeoForge GameTests passed their gates. The manifest-driven parity test
    queries the running
    registries, payload directions, attachments, creative tab, and command
    dispatcher and was proved by an intentional negative control. Behavioral
    parity, hard safety limits, the loader-neutral presentation IR, and the
    built-in client renderer remain intact, so dedicated-server startup and
    baseline telegraphs do not depend on Veil.
    The final human-controlled Main-PC desktop-launch gate passed on
    2026-08-20: the client joined `127.0.0.1:25575`, rendered Vector-Regnum
    content and items in-world, closed normally, and left the owned server
    inactive with the development port free.
20a. [x] **Veil-backed modular presentation overhaul and compatibility gate.**
    After priority 20 establishes the NeoForge baseline—and before priority 21
    gameplay work—add [FoundryMC Veil](https://github.com/FoundryMC/Veil) as an
    optional client rendering backend beneath the existing bounded
    `PresentationProgram`. Map semantic parameters such as origin, target,
    normal, radius, element, magnitude, duration, and deterministic seed into a
    curated reusable vocabulary of particles, beams, ribbons, trails, runes,
    animated meshes, surfaces, volumes, deferred lights, framebuffers, and
    optional post-processing. Player-authored spells may select only bounded
    modules and parameters; they cannot upload arbitrary GLSL, Veil JSON,
    assets, packets, or executable code. The built-in renderer remains the
    mandatory fallback and must preserve mechanics-derived truth telegraphs
    when Veil is absent, fails to initialize, post-processing is disabled, a
    shaderpack is incompatible, or accessibility/LOD settings remove expressive
    layers. Pin an exact tested Minecraft 1.21.1 Veil version during
    implementation, then verify Veil present/absent, dedicated-server
    classloading, resource reload, low LOD, reduced-motion/photosensitivity,
    representative library and player-authored spells, and the target SMP
    renderer/Create compatibility matrix. Veil 4.4.1 is pinned as an optional
    client dependency and isolated behind one reflectively loaded adapter. The
    semantic mapper exposes the complete curated bounded module vocabulary.
    Every mapped visual geometry family receives a capped Quasar motif; capped
    deferred lights and optional bloom add more depth when the renderer supports
    them without replacing the built-in truth renderer. The default runtime
    and dedicated GameTest server load without Veil; backend faults fail closed.
    The initial adapter passed its then-current 197-test JUnit suite, 18
    GameTests, resource reload, minimal LOD,
    reduced-motion/photosensitive controls, authored and library casts, guarded
    Veil-present/absent Hermes clients, and the exact Veil/Create/Sodium/Iris/
    Bliss target-pack matrix passed. That matrix stages and visibly renders a
    Create mechanical press and cogwheel. Iris compatibility mode disables
    Veil deferred lights and bloom while retaining Quasar and mandatory truth
    cues; this removed repeated invalid instanced draws. Ian repeated the
    Main-PC desktop gate after those fixes on 2026-08-20. The client exercised
    authored and library spells, F3+T reload, and accessibility fallbacks, then
    closed normally with the owned unit absent and port 25575 free.
    This initial adapter and its gates were not enough to complete the priority.
    The 2026-08-21 migration finished that work: every Vector-Regnum
    particle-emission path was inventoried and migrated so servers emit only
    compact `presentation_trace`/`circle_preview` payloads through the budgeted
    `ServerTraces` choke point, and each client renders them through its active
    backend. With Veil active, Quasar motifs (19 authored emitters: element
    motes, torus rings, cylinder beams, bursts, sparks, smoke, light) own every
    Vector-Regnum particle-based animation; built-in vanilla particles are
    emitted only through one guarded choke point whose runtime allowlist admits
    exactly `ParticleTypes.ENCHANT`, and remain fully available for the
    Veil-absent or failed fallback. Enforcement is automated:
    `ParticleAllowlistSourceScanTest` proves no ungated emission or stray
    `ParticleTypes` reference exists, `VanillaParticleAllowlistTest` proves the
    active-backend allowlist behavior, `PresentationTracePayloadTest` covers
    wire bounds and cue synthesis, and `QuasarEmitterVocabularyTest` proves
    every requestable motif exists and stays capped. The full ladder passed:
    212 JUnit tests, all 18 GameTests on the real server, JSON/script checks,
    `verify-priority20a.sh`, guarded Hermes clients with Veil present (all 19
    motifs loaded, checkpoint staged, live capture inspected) and absent
    (built-in backend, checkpoint staged), and both dev units stopped with port
    25575 free. Ian then passed the human-controlled Main-PC desktop attestation
    through `scripts/priority20-local-visual-wizard.sh` on the final artifact:
    authored and library casts, F3+T reload, minimal LOD, reduced motion,
    photosensitive mode, mandatory truth cues, normal shutdown, unloaded owned
    unit, and free port 25575 all passed.
21. [x] **Elemental identity and affinity expansion.** Replace Frost with Ice;
    add Water, Air, Earth, Lightning, Time, Space, Light, Dark, Nature, Sound,
    and rare Void around the ordinary twelve; retain Arcane only as neutral raw
    mana. Every character receives exactly one permanent natural element while
    channel attunement remains mutable. Use a data-driven symmetric affinity
    matrix with 100/75/50/25% efficiency bands and a 25% opposed floor. The
    schema-3 implementation gives each player one server-authored permanent
    natural element and a separate mutable channel, migrates legacy Frost data
    and block states to Ice, and drives source conversion, spell quotes,
    instability, all 14 tuning items, the then-current Field Manual v7 (now
    v10), and the complete
    59-emitter Quasar palette from the canonical data. Remote source draws are
    atomic even when insufficient. The final ladder passed 235 JUnit tests,
    all 19 production GameTests, the focused verifier, JSON/shell/diff checks,
    guarded Hermes build/client/checkpoint inspection, and the real Main-PC
    desktop launcher. The guide audit removed dark-text shadows, corrected
    full-source image scaling, and proportionally fitted compact illustrations;
    before/after screenshots were directly inspected. Both development stacks
    stopped normally with port 25575 free.
22. [x] **Casting media, reagents, and resource escrow.** Distinguish bare
    casting, rituals, engravings, spellbooks, scrolls, and installed circles.
    Optional reagents may reduce mana, casting time, upkeep, and instability
    within server-configured floors. Genuine miscasts consume committed
    resources; policy/unloaded/rate/shutdown/internal failures refund or never
    withdraw them. The schema-2 checksummed staging contract separates four
    discount-bearing vanilla reagents from quartz ritual offerings; all six
    methods use one server-owned quote and escrow boundary. Quotes show
    requested versus applied clipping. Exact mana, reagent, offering, and
    scroll settlement survives owner lifecycle loss and shutdown, with missing
    execution targets classified as refundable rather than genuine faults.
    The final Hermes-only ladder (per Ian's machine instruction) passed 254
    JUnit tests, all 23 production GameTests, focused/JSON/shell/diff checks,
    guarded build/client launch, a Veil 59-emitter checkpoint, live ritual
    quote inspection, and direct screenshot inspection. Both Hermes units were
    stopped and port 25575 was free.
23. [x] **Persistent upkeep and natural conclusions.** Give every continuing
    effect a versioned owner, endpoint/deadline or termination predicate,
    upkeep payer/escrow, offline and unloaded-chunk policy, restart recovery,
    and idempotent atomic cleanup. Unpaid or non-concluding magic transitions
    into bounded deterministic Wild Magic rather than becoming free or orphaned.
    Successful continuing casts now atomically transfer their quoted prepaid
    upkeep into one schema-1 per-dimension SavedData contract that records the
    owner, program hash, dimension, natural and hard deadlines, upkeep cadence
    and balance, deterministic collapse seed, and bounded opaque cleanup
    handles with independent deadlines. Casts without continuing handles refund the unused upkeep claim.
    Continuing VM forces remain active through pre-halt delays and transfer
    only their unexpired remainder. A failed synchronous registration save
    restores and re-saves the prior ledger before escrow can refund.
    Loaded contracts debit exact elapsed cadence; unloaded chunks pause their
    reconciliation, while offline or invalid owners cannot drive world
    mutations. Natural expiry cleans exactly once. Unpaid and hard-cap paths
    persist deterministic collapsed and emitted states around bounded Wild
    Magic, then clean and remove idempotently across ticks and restarts. Status,
    force, mage-light, redstone-oracle, and temporary-form handles all use the
    same durable ledger. `/vectorregnum effect status`, Field Manual v10, and
    the Ponder primer expose the contract and conclusion rules. The final
    Hermes-only ladder passed 262 JUnit tests, all 30 production GameTests,
    focused/JSON/shell/overlay-diff checks, and a guarded client run with all 59
    Quasar emitters. Its inspected priority-23 frame showed three active
    contracts, their natural endpoints and prepaid balances, visible spell
    particles, and 12.15 mana remaining in escrow. Both Hermes units stopped
    and port 25575 was free.
24. [x] **Advanced shared-memory spell control.** Add bounded variables,
    iterators, collision, watcher/signal/output operations, and logical parallel
    branches while retaining a shared `Push`/`Pop` stack. Branches advance in a
    deterministic server-tick order; shared operations are atomic and traced;
    branch count, work, lifetime, messages, and stack depth remain hard-capped.
    The final candidate implements the append-only operation vocabulary, typed
    static analysis, structured iterator and branch validation, atomic
    same-tick message rollback, conservative costing, server-side collision and
    owner-only output, compiler/palette support, Field Manual v12, a Ponder,
    `/vectorregnum vm control_demo`, and a guarded Hermes showcase. It passed
    289 JUnit tests, all 39 production GameTests, the focused verifier, and the
    Hermes overlay diff. Video debugging reproduced camera-obscuring
    Featherfall clouds in both Veil and built-in renderers, traced them to an
    eye-centered sustained truth cue, and corrected the cue to a bounded
    feet-anchored volume while delaying the showcase until earlier preludes
    expire. The directly inspected eight-second final recording
    `visual-evidence/hermes-window-20260829T214514Z.mp4` retained readable
    world geometry, HUD, staged blocks, and checkpoint text throughout. Every
    Hermes test start now resets generated world state while preserving player
    data, advancements, and statistics.
25. [x] **Cooperative rituals and multicasting.** Split/replicate circles and
    combine mana without implicit consent. Every contributor must approve each
    ritual's exact maximum mana, reagent, and upkeep commitment; reservations
    are atomic, auditable, restart-safe, and refunded if pre-start approval or
    funding fails. The completed alpha freezes the exact compiled circle and
    per-contributor terms in a bounded versioned ledger, stores each exact
    mana/upkeep/reagent reservation in a checksummed player attachment, and
    reconciles or refunds idempotently across retries, disconnects, expiry,
    invalid launch, shutdown, and restart. Split allocates the combined pool to
    one execution; replicate starts one copy per contributor in stable order on
    the server tick thread. Only upkeep actually transferred into durable
    continuing effects is consumed; unused upkeep refunds, and a refundable
    batch failure durably concludes any earlier successful persistent copies
    before releasing contributor escrows. Stable ritual/contributor effect IDs
    make that cleanup recoverable across a crash before the copy callback, and
    failed finalization remains registered for bounded server-tick retry.
    `/vectorregnum ritual` exposes
    create, invite, approve, decline, cancel, start, and status. Field Manual
    v13 and the cooperative Ponder teach the consent boundary. The final Hermes ladder
    passed 296 JUnit tests, all 44 production GameTests, the focused verifier,
    overlay diff, and a guarded 59-emitter client run. Direct inspection of
    `visual-evidence/hermes-window-20260830T042821Z.mp4` confirmed that the
    authored single-client contract checkpoint clearly labels both modes,
    exact approval, atomic escrow, and the five-GameTest multiplayer evidence;
    live two-player split and replicate execution are covered by the
    production GameTests rather than misrepresented by the one-client visual.
26. [x] **Recovered-mechanic security and accessibility hardening.** Preserve
    dangerous magic, render-only constructs, spell disruption, forced-attention
    effects, and Wild Magic through curated bounded capabilities, claim/team/PvP
    checks, deterministic randomness, rate/range/lifetime limits, mandatory
    telegraphs, client sensory controls, and atomic cleanup. The completed pass
    adds a curated loader-neutral capability policy, bounded render-only and
    forced-attention semantic operations, stance/weapon/window disruption with
    authoritative tick cancellation, deterministic Wild Magic envelopes,
    claim/team/PvP/range/lifecycle checks, capped visual state, and versioned
    local sensory preferences. It adds three production GameTests, 305 JUnit
    tests, Field Manual v14, the recovered-mechanic Ponder, and a guarded Hermes
    Veil recording whose checkpoint and truth telegraph remained readable. The
    screenshot portal's Share control was unavailable, so the recording is the
    visual artifact; both Hermes development units were stopped and loopback
    port 25575 was free.
27. [x] **Versioned SMP integration API.** Expose narrow optional hooks for the
    separate Origins, Combat, Progression, World/Story, Administration, and
    modpack repositories without absorbing those systems or making them hard
    dependencies. Repository ownership is defined in
    `docs/REPOSITORY_MAP.md`. The completed v1 surface separates immutable,
    loader-neutral records and bounded source-ordered registries from the thin
    server-thread NeoForge facade. It gives Origins first assignment of a
    missing permanent element, exposes structured progression grants and
    player snapshots, composes bounded reputation/patron cast modifiers before
    reagent escrow, revalidates Combat disruption through existing security,
    scans only loaded chunk block entities for bounded mana-region summaries,
    and publishes immutable revisioned story observations. The registration
    parity manifest advertises the exact six optional domains and public
    bounds; Vector-Regnum has no companion dependency. The Hermes candidate
    passed 320 JUnit tests, all 53 production GameTests, the focused priority-27
    verifier, the public-clone overlay diff, and the guarded client checkpoint.
    Direct timestamped inspection of
    `visual-evidence/hermes-window-20260901T053159Z.mp4` found the API-v1 title,
    all six domains, no-dependency statement, and bounded hook summary readable
    from source seconds 4–10 over the staged scene. Both guarded units stopped
    and loopback port 25575 was free.
28. [x] **Configuration, balance, profiling, abuse, and compatibility.**
    NeoForge server config now owns the shared casting floors, reagent
    potency/caps, and per-player/server admission limits. The 20-spell and
    196-affinity-pair balance report, deterministic logical-work profile, and
    warmed 501-sample compile timings make the current economy and bounded
    work reviewable without turning host timing into a correctness threshold.
    Six live GameTests cover scripted survival progression, two-player finite
    source contention and isolation, live config, burst rejection, lifecycle
    refund/migration, and crowded-query rejection without resource loss.
    Minecraft entity collection is capped before filtering or sorting, and
    editor/Ponder ingress has bounded authenticated admission. The final
    Hermes candidate passed 341 JUnit tests, all 59 production GameTests, the
    focused verifier, balance/profile reports, and the public-clone overlay
    diff. Separate Java processes proved saved-state creation and restoration
    with schema 3 and no duplicate unlocks. A production NeoForge client and
    server loaded the installed target-pack snapshot in isolated directories:
    277 effective pack JARs plus the candidate on the client, and 227 filtered
    server JARs plus the candidate. One manifest artifact absent from the
    installed snapshot is recorded rather than claimed as tested. Direct
    inspection of `visual-evidence/hermes-window-20260907T081202Z.mp4` and
    `visual-evidence/hermes-window-20260907T082239Z.mp4` found the priority-28
    title, 20 spells, four affinity bands, server config, bounded load, and
    isolated pack gate readable over the staged world. These are scripted
    survival/multiplayer checks, not a human full-progression playthrough.
    Both guarded units stopped and loopback port 25575 was free.
29. [x] Release packaging: installation guide, changelog, localization,
    screenshots/video, versioning, migration notes, and distributable artifacts.
    The 0.1.0-alpha.1 package is release-ready as an alpha: original block/item
    art, v15 survival manual, partial Spanish localization, installation and
    migration notes, binary/source archives, manifest and SHA-256 checksums.
    The extracted source build reproduces the binary byte-for-byte. Hermes
    verified 353 JUnit tests, 62 GameTests, restart restoration, ordinary Veil,
    accessible builtin faults and the matching production-pack candidate.
    The isolated pack contains 278 third-party client and 228 server JARs;
    one absent manifest artifact remains explicitly outside the claim.
    Directly inspected world/manual images and accurate captions update the
    [Regnum Hub](https://iankengott.github.io/regnum-hub/#screenshots).
    See `docs/PRIORITY_29_VALIDATION.md` for evidence and sampling limits.
    This is not a complete human multiplayer progression playthrough.
30. [x] **Showcase complete.** The Regnum Hub has eight captioned images and a 65-second video.

    Create a public showcase for Modrinth and sharing with others: several
    directly inspected in-game photos with labels explaining what each shows,
    plus a video that follows the mod's gameplay progression from early
    discovery through advanced spellcraft. Present the real playable experience
    clearly and keep the images, captions, and video consistent with the
    release build. Eight labeled images and a 65-second staged gameplay video
    are published on the Regnum Hub; see `docs/PRIORITY_30_VALIDATION.md`.
30a. [ ] **Modrinth release open.** Beta 1 is uploaded unlisted. Moderation and Ian's approval of a public release are still pending.

     Release Vector-Regnum on Modrinth with the verified NeoForge build,
     installation details, description, labeled showcase images, and progression
     video. Check the public listing and download after publication.
     - [x] **Next alpha on Modrinth (alpha 7).** Ian asked for this on December 24.
       [Packaged, verified and uploaded](#alpha-7-package) the same day with Ian's approval.
     - [x] **Alpha 8 on Modrinth.** Ian asked for this on December 24.
       [Packaged, verified and uploaded](#alpha-8-package) the same day, with a new page description.
     - [x] **Beta 1 on Modrinth.** [Packaged, verified and uploaded](#beta-1-package) on December 25 with Ian's approval.
       The hosted JAR downloads signed out and matches.
     - [x] **Cinematic wizard screenshots.** Done with the [beta gallery](docs/MODRINTH_BETA_DRAFT.md#new-media).
       The preset inside the release pack is still unchecked. Use the same shaders for the
       Regnum modpack and the Modrinth gallery as on Evo Era. Ian’s Create
       Evo Era client has `LOW-ComplementaryUnbound + Euphoria` enabled in
       Iris. Match its shader settings and verify them in the release pack.
       Capture several HUD-free, third-person shots of a character in
       wizard robes and a hat casting real spells. Try a wide dusk ritual,
       a close view of a glowing circle and a spell lighting up a ruin.
       Keep the caster and spell readable together. Caption the build,
       shaders and any gear supplied by other mods.

31. [ ] **Multiplayer migration and playtesting open.** Automated restarts passed, but we still need a genuine older multiplayer save and unaided human playtests.

    Upgrade a copy and check players, claims and devices after restarting.
    Test first-join guidance and survival balance with real players. See
    [remaining checks and decisions](#remaining-priority-31-work).

    Remove research purchases and discovery gates from casting, guides and
    integrations. Migrate saves and replace first-join spoilers with sparse
    guidance. Start the admin-only Master Book with the complete existing
    system and maintain it with every change. Enforce the exceptional minimum
    cost for all spatial operations after modifiers.
32. [ ] **Shared physics in progress.** All five devices work in controlled tests. We still need to see players invent devices on their own.

    - [x] **Mana containment and pressure leakage.** [Obsidian walls](#walls-that-give-way)
      seep under extreme pressure and reseal as pressure falls. Netherite lining
      held in the same trial.

    The [seven mana checks](#priority-32-unified-mana-simulation-open)
    cover one part of this milestone. The wider work includes material and
    containment laws and a trial where players invent devices without a recipe.
    See the [acceptance ledger](docs/NEXT_ROADMAP_GATES.md).

    Build shared energy, heat, motion, light, containment and material laws.
    Make mana one conserved, coupled simulation in ordinary play and in the
    world when nobody casts. Cover ambient and ley flow, carried and placed
    stores, node and conduit supply, authorized caster reserves and spell
    routes, and measured feedback with heat, force and light. Pass the
    five-device experiment without bespoke device code. The paid copper
    route is evidence for one slice only. See the
    [open unified simulation requirements](#priority-32-unified-mana-simulation-open)
    and [design and acceptance tests](docs/UNIFIED_MANA_SIMULATION.md).
    The thermal portion passed the [automated device tests](#priority-32-thermal-verification-2026-12-16).
    [Motion and force](#priority-32-motion-and-force-2026-12-16) passed the powered lift test.
    Keep the full milestone open for the other disciplines and player trials.
    Treat mana as one field among others: current density is J = ρv and flux is
    ∫ J·n dA across a surface, not power. Coupling to sound is weak; static mana stays
    silent. A very dense slower flow or a broad fast ley stream at moderate density
    can make a faint local grumble if its measured current warrants it. Ordinary
    flows stay quiet; separately adjustable cast/impact cues are not this coupling.
    Verify one opt-in authored heat route end to end: measured ambient current changes
    paid conversion efficiency, never supplies free mana, and the settled route drives
    the real heat and cues. See the [causal trial](docs/EMERGENT_MAGIC.md#causal-coupling-trial).
    Magic is a [branch of physics](docs/EMERGENT_MAGIC.md#magic-is-a-branch-of-physics):
    a weak human input gates a high-potential source, like a transistor, and the
    source pays for the output. Lasting world phenomena need lasting physical
    causes: a warm, humming ley crossing, poor capture from a fast current, and
    altered plant growth where a spell left mana unable to flow. See
    [reading an invisible current](docs/UNIFIED_MANA_SIMULATION.md#reading-an-invisible-current).
33. [ ] Give geometry physical effects and subtle visual feedback. Support
    overlapping fields, counterspelling and toggleable innate field sight
    earned through skill. Verify legibility and bounded multiplayer performance.
    A whole circle can act as one component inside another, nested as deeply as
    space, energy and simulation budgets allow. Players may invent links between
    inscriptions from ordinary operations, so a mountainside spell can be split
    across about 30 scrolls whose final sigils feed marks in the parent. Signals,
    energy transport, delay, loss and capacity follow the chosen mechanism. See
    [one mountainside or thirty scrolls](docs/EMERGENT_MAGIC.md#one-mountainside-or-thirty-scrolls).
    - [x] **High-detail Veil spell circles.** Ian approved the look on December 23.
      See [a circle drawn in lines](#a-circle-drawn-in-lines-2026-12-23). A second
      test client sees them too. Two people have not looked at one together yet.
    - [x] **Veil casts, beams and other effects.** The same standard, in the order Ian
      agreed to on December 23. Elements differ in shape and motion, not only in color,
      and each effect stays true to what the spell does. Ian sees captures, a clip and
      the frame cost after each step.
      1. Casting: wind-up, release, trails and impacts. Built and
         [sent to Ian](#casts-drawn-in-shapes-2026-12-23).
      2. Beams and links (tether, chain, teleport), with the plain solid beams, arcs
         and trails that belong to them. Built and
         [sent to Ian](#links-and-beams-drawn-in-shapes-2026-12-23).
      3. Rings around players and targets. Built and
         [sent to Ian](#rings-drawn-in-shapes-2026-12-23).
      4. Bursts: explosions, impacts, failed casts, mana detonation. Built and
         [sent to Ian](#bursts-drawn-in-shapes-2026-12-23).
      5. Drifting motes: loose mana, steam, melting, ley warmth. Built and
         [sent to Ian](#quiet-signs-drawn-in-shapes-2026-12-24).
    - [x] **Looks follow the physics.** Ian's rule for every effect, December 23:
      ["the looks of a spell should be somewhat physics based"](docs/EMERGENT_MAGIC.md#looks-follow-the-physics).
      Before step 5:
      - [x] **Ice nova redone** from what cold does, and a lighter pass on the barrier.
      - [x] **True ball reach** for "within a radius" and explosions.
      - [x] **A worn barrier looks worn** to anyone who sees it, if its physics shows it.
      - [x] **Thrown matter takes time to arrive** and hurts when it does.
      - [x] **Earth hits with real stone**: mana pays for lifting and throwing it.
      - [x] **One energy law for every attack.** Ian, December 23: "yes, for all attack
        spells, let the physics decide". [Mana in, energy out](docs/EMERGENT_MAGIC.md#what-a-strike-does),
        shared by all it reaches, no fixed damage per element. Built and tested.
        561 GameTests pass.
      - [x] **300 mana per shard.** Ian's decision, December 23: a shard adds 300
        capacity instead of 100, so new players can afford energy-priced attacks.
        The damage rate stays. The 5,000 maximum went a day later.
      - [x] **One-time shard capacity upgrade for existing saves.** Ian's decision,
        December 23: "yes your idea is good". See [what was built](#energy-pays-for-everything-2026-12-24).
      - [x] **Movement pays for its energy.** Ian's decision, December 23: movement
        spells follow the physics too (Vector Step 5 → 33 mana; braking, teleport,
        lift and existing force laws unchanged).
      - [x] **Barriers pay for absorbed energy.** Ian's decision, December 23: "it should
        all be physics based all the way down and up". A barrier is a pool of paid energy
        that sets its strength, wear and glow. Aegis Shell 4.88 → 28.75 mana.
      - [x] **Whole-mod physics check.** The same sentence covers every spell and device.
        [Audited](docs/ENERGY_AUDIT.md) December 24. Plain cases are [fixed](#energy-pays-for-everything-2026-12-24), and
        [Ian's fourteen decisions](docs/ENERGY_AUDIT.md#ians-decisions) are [built](#one-physics-for-light-heat-matter-and-faults-2026-12-24).
      - [x] **Physical limit on personal mana.** Ian's decision, December 24: replace
        the 5,000 / 17-shard hard cap with radiation and heat burn-off
        (`m / 40,000 × (1 + (m / 2,000)²)` per second, half light and half body heat,
        faster cooling in water, no offline leak). Shards keep adding 300 each.
        [Built and tested](#mana-in-a-body-2026-12-24).
      - [x] **Off-element penalty conserved (spill and heat mix).** Ian's decision,
        December 24: split extra off-element casting mana between loose mana spill
        and caster heat instead of letting it vanish. [Built and tested](#mana-in-a-body-2026-12-24).
      - [x] **Audit of steps 1 to 4** for numbers that should come from the simulation.
        [What drives each look](docs/SETTLED_PRESENTATION.md#what-drives-each-look) lists the
        result and what was left, with reasons.
      - [x] **Unused energy comes out.** What a push, force, barrier or counterfield does not use
        [spills as loose mana](#nothing-vanishes-and-sound-follows-energy-2026-12-24).
      - [x] **Sounds and plain looks.** Loudness, tethers, gazes, counterfields and the looks
        without Veil [follow the energy](#nothing-vanishes-and-sound-follows-energy-2026-12-24).
    - [x] **Drawing cost of a crowd.** 64 casters, and 24 around the camera,
      [stay within the limits](#what-a-crowd-costs-to-draw-2026-12-24) at about 60 fps on Hermes.
34. [ ] Extend conversions and material interactions. Reproduce all library
    designs through player-accessible operations. Apply the same rules to
    artifacts, rituals, automation and companion integrations.
    Hardcode only primitive quantum sigils, physical laws and simulation limits.
    Sigils are inspectable arrangements of [quantum sigils](#quantum-sigils),
    and the summed form matches the expanded one.
    - [x] **Mana-enhanced smithing.** Warming an alloy in dense mana
      [strengthens its grain](#metal-that-takes-in-mana) and improves mana storage and conduction.
    - [x] **Personal magical binding.** A wizard can fill an alloy with personal
      mana and [heat it to establish a bond](#metal-that-takes-in-mana).
      The metal admits more of the owner's mana and less of another player's.
    - [ ] **Custom alloy smithing.** Players now
      [melt and heat-treat alloys](#alloys) for strength, mana conduction and
      charge retention. Ian's decision, December 23: smiths craft unique,
      stronger materials, and wizards cast spells to enhance them or bind them
      to themselves. The [first version of both](#metal-that-takes-in-mana)
      works on the metal itself. The Smith's Hammer, Goliath Maul and Alloy Staff
      are now [made from a lump and act as it does](#what-the-gear-does). A smith
      of 3.6 blocks and an ordinary one [make the same gear](#a-giant-and-a-small-smith-2026-12-24)
      in an automated trial. Still open: the Origins and Progression side, and
      two people doing it. See the [integration trial](docs/NEXT_ROADMAP_GATES.md#goliath-smith-and-wizard-gear).
    - [x] **Melting heat is conserved.** [Freezing metal returns it](#melting-heat-comes-back-2026-12-24),
      and hot ingots keep their heat when picked up.
    - [x] **Casting types (hand, finger-snap, staff, orb).** Ian's design, December 24:
      when spawning with a magic-specialized class or origin, players also choose a
      casting type—**finger snapping**, **staff-based**, **orb-based**, or
      **hand-based**—and channel mana through it. Hand-based and finger-snapping
      work bare-handed at first and can use **gloves** or **finger rings** as
      conduit upgrades; staff-based and orb-based start **empty-handed** and must
      craft a **staff** or **orb** to channel. The choice is **permanent** (like
      natural element). Each type gets physics-driven pros and cons plus distinct first- and
      third-person animations and visuals: extending the arm forward (hand),
      holding up an orb (orb), shifting the staff slightly (staff), and snapping
      then pointing (finger-snapping). Vector-Regnum owns the conduit physics,
      items, animations and API hook; Origins/Progression prompt the choice on spawn.
      Built in Vector-Regnum, see [four ways to cast](#four-ways-to-cast-2026-12-24). The prompt
      in Origins or Progression is their own work.
    - [x] **Articulated fingers and wearable casting rings.** [Built](#fingers-and-rings-2026-12-24). Ian's note, December 24:
      use the [Fingers](https://modrinth.com/resourcepack/fingers) resource pack as
      a visual base/reference (All Rights Reserved, so build an original skin-mapped
      rig in the same style) so finger-snapping casts show actual animated fingers
      (real snap-then-point finger articulation in first and third person, clearly
      distinct from open-hand casts). Include **two visible ring styles** worn on
      the fingers for now: (1) a clean, normal wedding-band style ring, and (2) an
      ornate fantasy chained-finger ring / hand-harness inspired by **Enver Gortash
      in Baldur's Gate 3** (rings linked across the fingers/hand with fine chains).

35. [ ] Complete instruments, editable copies, journals and teaching through
    world clues, NPCs, quests and players. Verify independent invention,
    knowledge transfer and full Master Book coverage in survival tests.
    A new player can grab a spell and use it without learning sigils. Deeper
    study stays optional: modifying spells, designing circles, then learning what
    sigils are made of. Keep the divine origin and machinery out of onboarding and
    explain it fully in the Master Book.

- [ ] **Nox the Uncarnate — required survival playtest for priority 35.**
  With Regnum Origins and Progression installed, have a player build and
  repair a vessel, walk by moving its joints with Void telekinesis, then
  hold a lens steady while turning a distant gear. Verify that movement
  and device control draw from the same finite mana supply and both fail
  under anti-magic. Use ordinary player-authored magic throughout.
  Test leaving a damaged body and escaping a destroyed one. Interrupt an
  anchoring attempt, then transfer to a compatible spare before cohesion
  runs out. Verify identity, affinity and skills follow the player while
  parts and damage stay with each body. Return and repair the broken joint.
  Record a live run and automated checks across the three mods.

36. [ ] **Rework item and block models around fantasy magic.** Replace
    industrial silhouettes, control panels and exposed wiring with shapes
    that suggest enchanted tools and ritual objects. Try carved stone,
    bound wood, suspended crystals and engraved sigils. Keep each object's
    purpose, orientation and active state readable in play. See the
    [art direction](docs/ITEM_BLOCK_ART.md#fantasy-model-rework).
    - [x] **Enchanted blocks and tools.** The ten player blocks, ten handheld
      items, Mage Light and Oracle Signal have new models. See
      [what was built](#priority-36-enchanted-shapes-2026-12-23).
    - [ ] **Original Regnum 3D wizard collection.** Three sets are
      in the game and only change looks. Open: the
      [remaining checks](#priority-36-enchanted-shapes-2026-12-23). Design matching sets of
      layered robes, sculpted pointed hats and detailed staffs with original
      models and textures. See the [visual references](docs/ITEM_BLOCK_ART.md#regnum-wizard-collection).
      Check silhouettes and casting poses on standard players and 3–4 block
      Goliaths with Evo Era shaders.
    - [x] **Smith's gear.** The Smith's Hammer, Runecarver's Hammer, Goliath Maul
      and Alloy Staff can be crafted. [Their physics comes from the metal](#what-the-gear-does).
      Ian approved the numbers on December 23. The hammers
      [work metal](#hammers-at-work) and the maul slows anyone who isn't a giant.

37. [x] **Build a new spell maker and editor screen from scratch.** Spells are
    now drawn in [an open grimoire](#priority-37-the-grimoire-2026-12-22).

38. [ ] **Phase 08: beta and full release.** Started December 24. Ian: "well tell opus to get to PHASE 08".
    The first group is work we can build and check ourselves. The second needs Ian or other
    people, and nothing in the first group can stand in for it. See the
    [readiness report](#phase-08-readiness-2026-12-24) for results.

    Engineering gates:
    - [x] **Feature-complete audit.** Compare priorities 31–37, the [acceptance ledger](docs/NEXT_ROADMAP_GATES.md)
      and the [energy audit](docs/ENERGY_AUDIT.md) with the code. Close each gap or give a reason to leave it.
    - [x] **Guides match the game.** Check the Field Manual, Master Book, lessons, and English and Spanish text
      against the code.
    - [x] **Current Regnum pack.** Run a copy of today's pack with this build: server start, client join, casting,
      restart, and no Vector-Regnum errors. Include Create, Veil, Iris, Sodium and the player-model mods.
    - [x] **September world upgrade.** Passed with the published alpha 8 JAR on Hermes, on a disposable copy.
    - [x] **Several players at once.** Four real clients on one dedicated server cast, disconnect and return.
      Shared rituals between people remain in the two-player playtest.
    - [x] **Sustained server cost.** Ten minutes of each load stayed [inside the limits](#phase-08-readiness-2026-12-24).
    - [x] **Sustained client cost.** Frame time and garbage collection over [a long busy scene](#phase-08-readiness-2026-12-24).
      Passed on this PC's graphics card and on its integrated graphics.
    - [x] **Player documents.** README, INSTALLING, MIGRATION and the scripts guide describe this build only.
    - [x] **Iron capacity.** A first capacity from [iron](docs/BETA_PHYSICS.md#iron-capacity), before glowstone:
      a quarter of the room, and it leaks four times as fast.
    - [x] **Electricity.** One [network law](docs/BETA_PHYSICS.md#electricity) for spells, lightning, wires and water.
    - [x] **Time.** Fields with [their own rate of time](docs/BETA_PHYSICS.md#time), paid by volume and rate.
    - [x] **Stress.** Heat, mana pressure and blows [strain and crack blocks](docs/BETA_PHYSICS.md#stress).
    - [x] **3D models.** [Models for casting gear](docs/ITEM_BLOCK_ART.md#still-needing-a-model) by Opus, as Ian asked: the orb,
      the gloves, both rings and gloves on the hand. Inspected in game on `nixos`.
    - [x] **Repeatable package.** Two separate builds of one source give the same JAR.
    - [x] **Upgrade and downgrade.** Every packaged alpha opens in the new build, and the documents say what
      happens if a player goes back.

    Human gates, open until the person named has done them:
    - [ ] **Unaided survival playtest.** A new player, priorities 31–35, with no help.
    - [ ] **Two-player playtest.** Shared casts, smithing with a giant, teaching and counterspells.
    - [ ] **Nox playtest.** The priority 35 trial with Origins and Progression.
    - [ ] **Loudness by ear.** Ian listens to quiet and strong casts.
    - [ ] **Dedicated graphics card.** A [hidden test scene](#phase-08-readiness-2026-12-24) runs well on a Radeon RX 7700S. Ian
      still has to play on one, with the pack and shaders.
    - [ ] **Narrator user.** Someone who relies on narration tries the grimoire.
    - [ ] **3D art approval.** Ian approves the wizard collection and the casting gear.
    - [ ] **Public Modrinth release (30a).** Ian approves AI provenance, media and publication.
    - [x] **New videos and gallery.** Ian: "Make it so the last thing it does before publishing beta is record new
      cinematic videos and remove the old images from the gallery and replace them with new ones." This is the last step,
      on the final beta build, after every engineering gate above. It also closes the cinematic wizard screenshots of 30a.
      Record with the Evo Era shaders (LOW-ComplementaryUnbound with Euphoria, in Iris) and without the HUD: robes, casting
      types, fingers and rings, circles, electricity, time, stress, a dusk ritual and light in a ruin. Ian reviews the
      videos and pictures first. Only then does the Modrinth gallery change. Ask Ian before Astra edits any video.
      [Recorded](docs/MODRINTH_BETA_DRAFT.md#new-media) on December 25 with builds of the beta. Ian approved them, and they are
      on Modrinth and YouTube.
    - [x] **Emergent things to discover.** Ian: "On the modrinth page, you should list some emergent. Cool things for
      players to look into." The beta listing gets a short section that hints and does not spoil. Candidates: a rod and a
      Dynamo in a storm, netherite behind a full pull, water against mana heat and as a conductor, glowstone behind a
      mana dam, warm ground over hidden ley lines, thermostats, lifts and light beams built from plain steps, alloys and
      their forging, and spells split over linked scrolls or nested circles. List only what was verified on the beta
      build. Ian sees [the draft](docs/MODRINTH_BETA_DRAFT.md) together with the new pictures before anything changes on
      Modrinth. Ian approved it, and it is live on the page.
    - [ ] **Arena video and beta 2.** [Two changes to the mod](#toward-beta-2) are built. The look of an opening in the
      game and the video itself are still to do.
    - [ ] **Beta, release candidate and 1.0.** Ian approves each version, commit and upload.
      [Beta 1](#beta-1-package) is out. The release candidate waits for the playtests above.
    - [ ] **Publish Regnum SMP modpack on Modrinth.** Export and upload the
      Regnum SMP modpack (including Vector-Regnum) on Modrinth from
      `regnum-smp-modpack` once Vector-Regnum 1.0 and third-party
      licensing/redistribution checks are approved by Ian.

Across all milestones, treat spectacular procedural visuals as a core requirement.
The renderer must compose effects for novel player designs from the simulation.
Illustrations for the admin Master Book are a separate, very low priority follow-up.

[Emergent magic](docs/EMERGENT_MAGIC.md) sets acceptance criteria for 31–35
and supersedes earlier gameplay plans wherever they conflict. Earlier checked
milestones describe the alpha as built. The [open acceptance ledger](docs/NEXT_ROADMAP_GATES.md)
separates current local code, human trials, and publication eligibility.

## Phase 08 readiness (2026-12-24)

Priority 38 holds the gates. Results go here as each one finishes.

**September world (Hermes, published alpha 8 JAR).** The September pack world opened, its player
joined, and both worked again after a restart. Capacity went from 2,000 to 6,000 once and the
player data schema from 3 to 4, as intended. Mana fell by 31 seconds of glow each time. The other
15 saved fields, including inventory and circles, were unchanged.

**Four clients (NixOS, software graphics, alpha 8 code).** Dev, Mate, Kin and Sage cast fire, ice,
earth and arcane bolts at each other on the same tick. Each paid, each was hurt and each saw the
others' circles. Kin lost connection in the middle of a cast and came back with the same element,
capacity, circle and casting choice. A minute of steady casting ran at 20 ticks a second and
1.5 ms a tick. Pictures are in `visual-evidence/nixos-four-players-20261224/final/`.
Run it again with `scripts/local-test.sh scene dev/scenes/phase08-four-players`.

**Two clients (NixOS, software graphics).** Force Attention turned the target's view to the caster. With reduced
motion on, the view stayed and only the ring showed. A barrier kept its 37.5 through a disconnect and ended on
time. Pictures are in `visual-evidence/nixos-two-players-20261224/final/`.

**Repeatable package (NixOS).** Two builds in separate folders gave the same JAR, SHA-256 `782dfd4c…3c3d`.
The current candidate is `~/.cache/vector-regnum-candidate/candidate-4.jar`, `42329ea7…c2fe`, built once. It adds the longer search
for the ground to candidate 3, which the upgrade and pack trials used.

**Full tests (NixOS, frozen copy).** 1,093 Java tests and all 669 GameTests passed on December 24, the GameTests four times in a row.
All ten restart checks, the trial with the Progression JAR and the package checks passed on the same source.

**Beta laws (NixOS, December 24).** `dev/scenes/phase08-beta-physics` was filmed on the graphics card and inspected.
Pictures and logs are in `visual-evidence/nixos-beta-physics-20261224/`.
- **Iron:** the shard gave 75 capacity, and a draw took only what fits.
- **Stress:** a press of 3 cracked a stone and one of 12 broke it.
- **Electricity:** current ran along copper to the ground and lit the lamp in the line. In a pond one block deep the husk
  that was struck lost 50 health and its neighbour 0.03. The rest went into the earth below.
- **Time:** in a field of four times the rate for 200 ticks a furnace made 7 ingots, and one outside made 4. The
  difference is the 600 ticks it should be. The rim and a wave at the rate of the time inside show where a field is.
- `dev/scenes/phase08-discoveries` shows a bolt from a storm running from a rod along copper through a lamp, a hot stone
  cracking and breaking in water, and a light beam turned by gold. `visual-evidence/nixos-discoveries-20261224/`.
- Pictures from the hidden graphics card could be old frames until this was fixed that evening. The log lines, saved data
  and frame times of earlier runs do not depend on pictures.

**Feature audit.** Gaps found and closed since alpha 8: spells that could only be had from an operator, recipes missing
from the recipe book, test spells open to everyone, seven elements and Force Attention without a sigil, and mana and
heat that vanished in jams, beams, braking and moving mana ([energy audit](docs/ENERGY_AUDIT.md#jams-beams-and-mana-that-carries-things)).
A crystal in a chunk with more than 16 chests or machines could go unseen by goggles and spells, now fixed.
This audit left out electricity, effects on time and new stress laws. Ian then put all three in the beta, with an early
iron capacity, so they have [gates of their own](docs/BETA_PHYSICS.md).

**Spanish (NixOS).** The editor, search, claims, recipe notice and manual were read in game. Two messages that were still
English and a player id shown in place of a name were fixed afterwards. Pictures are in `visual-evidence/nixos-spanish-20261224/`.
Names of damaged scrolls and the sigil ids in the command list of a circle are still English.

**Restarts (NixOS).** All ten restart checks and the trial with the real Progression JAR passed on the same day.

**Packaged trials (NixOS).** Hermes went offline that afternoon, and Ian said "tell opus to do testing on nixos till I get
home". The client load scene, the alpha chain and the pack trial therefore run here, on a hidden screen that uses the
graphics card. All three run again on the final beta build.

**Upgrade and downgrade (NixOS, December 24).** A production server and client made a world with each of alphas 2 to 8. The
candidate of that day, from before iron, electricity, time and stress, opened all seven. Element, circle, written scroll,
shards, crystal and stored mana came through unchanged. Capacity from alphas 2 to 6 went from 500 to 1,500, as the change to
300 a shard intends, and only leaks changed the mana held. The alpha 8 world then went back to alpha 8 and forward again
without a loss. Alpha 8 only noted that it does not know the new recipe advancements. The test spell had no target and was
refunded. Log and pictures: `visual-evidence/nixos-alpha-chain-20261224/`.

A second run used candidate 3, with iron, electricity, time and stress, and added alpha 1. All eight worlds opened with the
same results. After every upgrade a paid bolt cost about 105 mana and took 4.7 health from a husk. The way back from alpha 1
showed what MIGRATION warns of: alpha 6 and older clear the schema mark, so coming forward again tripled capacity to 4,500.
The worlds held none of the new blocks. Log and pictures: `visual-evidence/nixos-alpha-chain-beta-20261224/`.

**Current Regnum pack (NixOS, December 24, candidate 3).** The pack's server ran alone without the mod, with it, and after a
restart, at 20 ticks a second each time. Then a client with the pack joined, took five shards, cast a paid bolt at a husk,
dressed in the robe set, left, and did the same after a restart with the Bliss shaders on. The last picture shows 92 frames
a second on the Radeon RX 7700S. Neither side logged an error from this mod. The client notes a few shader inputs the
graphics driver found unused, which is harmless. Two limits of this trial:
- WorldEdit's block tables take 4.2 GB in this pack. Everything else on the server needs about 1.5 GB. WorldEdit ran in the
  trials of the server alone, and was left out of the one with a client so both fit in 12 GB.
- The server had only 2.5 GB there. Its full collections took 1.7 seconds each and show up in the first tick figures.

Log and pictures: `visual-evidence/nixos-pack-beta-20261224/`.

**Limits for the server load test,** written on December 24 before its first run. Each phase takes 600 ticks,
half a minute of game time, with view distance 7. A whole tick may take 50 ms before the server falls behind.
- One idle player: half of all ticks under 1 ms, 95 of 100 under 5 ms.
- 20 idle players: half under 5 ms, 95 of 100 under 15 ms.
- 100 stores, 100 lasting forces or 4,096 loose mana pockets with 20 players, one load at a time: 95 of 100 under 25 ms.
- Four strong pulls, and everything at once: 95 of 100 under 50 ms. A single slower tick is allowed, two in a row are not.
- No mana appears or is lost beyond rounding.

Result (NixOS, ten minutes of game time each, simulated players without clients). Every load stayed inside its limit.
A few single ticks went over 50 ms, never two in a row and at most two in ten minutes.

| Load | Half of ticks under | 95 of 100 under | Slowest |
| --- | --- | --- | --- |
| One idle player | 0.2 ms | 0.7 ms | 7 ms |
| 20 idle players | 2.4 ms | 3.8 ms | 77 ms |
| 100 stores | 2.3 ms | 3.6 ms | 42 ms |
| 100 lasting forces | 3.6 ms | 5.5 ms | 52 ms |
| 4,096 loose mana pockets | 2.3 ms | 4.0 ms | 48 ms |
| Four strong pulls | 10.9 ms | 14.6 ms | 58 ms |
| Everything at once | 12.8 ms | 18.1 ms | 67 ms |

Repeated that evening with the beta laws (NixOS, same length). Every load stayed inside its limit again: 95 of 100 ticks took under
18.2 ms with everything at once, 15.3 ms with four strong pulls and 4.4 ms with 20 idle players. The slowest single tick was 75 ms.
That load had no currents, time fields or strained blocks in it, so it gets a phase for them. Its limit was written before its
first run: 16 time fields at the highest rate with 128 mobs and 128 furnaces, a current through 256 copper blocks and a
pressed block from each of 20 players once a second, and 16 currents at once every five seconds. 95 of 100 ticks under 25 ms, and
never two ticks over 50 ms in a row.

The new phase stayed inside its limit: 95 of 100 ticks under 8.2 ms, none over 50 ms. With everything at once, now including
these laws, 95 of 100 took under 21 ms and two single ticks went over 50 ms. Its first run found a real fault. A discharge
followed the 256 easiest blocks, and on a large metal roof all of those were metal, so lightning found no ground and did
nothing. It now looks through 4,096 blocks for the way down before it picks the 256.

- The books balance. What 100 stores lost equals what they leaked, shone and lost in conduits, to the last fraction.
- Memory after a full collection rose by 63 to 77 MB with 20 players and not with one. A heap listing of a shorter
  run showed Minecraft's own chunks, which were still loading, and no Vector-Regnum objects.
- Saving the world for one lasting cast took 2.5 ms at most, so it stays as it is.
- The long run found two old mistakes, both fixed. One-block detail around strong pulls could leave more than 4,096
  pockets behind. A crystal's started charge changed its worth when another crystal was placed or broken beside it.

**Limits for the client load test,** written on December 24 before its first run. Hermes (Intel UHD 770) draws
1920 by 1080 with Veil. `dev/scenes/phase08-client-load` has 64 husks stand still for a minute, seem to cast for
five minutes, surround the camera for one more, and then stand still again.
- While they cast: 95 of 100 frames within 33 ms, 99 of 100 within 50 ms, and at most one frame a minute over 100 ms.
- Garbage collection takes under 1% of the time.
- After the last minute the client holds no more than 5% more memory than after the first, both measured after a full collection.

Result on the graphics card (NixOS, Radeon RX 7700S, hidden screen, 120 frames a second at most). Inside every limit. In
each ten seconds of casting, 95 of 100 frames took under 10.2 ms and 99 of 100 under 10.6 ms. No frame took 100 ms after the
load began. Collection took 0.06% of the time. Used memory went from 464 to 487 MB, 4.9% more. That is close to the limit,
but all of the rise is short-lived memory from just after the collection: what stays went from 374 to 372 MB. Pictures and
log are in `visual-evidence/nixos-client-load-20261224/`. This card is much faster than the graphics the limits were written for.

Result on integrated graphics (NixOS, Radeon 780M, the same scene with the beta laws). Inside every limit. 95 of 100 frames took
under 9.7 ms and 99 of 100 under 10.0 ms while they cast, and none took 100 ms after the load began. Collection took 0.06% of the time,
and used memory went from 449 to 463 MB, 3.2% more. The scene finished and reported no problem, but its process ended with
status 1 after that, for a reason not found. Files are in `visual-evidence/nixos-client-load-integrated-20261224/`. Hermes has slower graphics, so
a run there is still worth having once it is back.

## Priority 36: enchanted shapes (2026-12-23)

An Opus subagent made the models. They are staged in `art/priority36/` with their
generators and are in the game since alpha 7.

**Blocks and tools.** Seven blocks no longer fill their whole cube, so the faces
behind them are now drawn. Light passes them. Magic still treats them as solid:
`CarvedShape.solid` answers for mana flow, heat, field sight and spell supports, and
`CarvedShapeGameTests` logged the same numbers in the tree from before the change.
The Crystal Vial copies glass and never counted as solid, so it still does not.

**Old art.** With Ian's approval, 74 unused textures of the foundry art were deleted on
December 23. Four more have no model but stay, because `Priority29ArtResourceTest` guards
them as original icons: `sigil_tome`, `spell_book`, `spell_scroll` and `mana_crystal_shard`.
Alpha 6 still contains all of them.

**Clothes and staffs.** Starfall, Rootbound and Emberglass each have a hat, robe,
skirts, boots and staff. All 15 only
change looks: no protection, damage, mana or durability. Their tooltip says so.
The staff is held up while its holder casts, from the first stroke of the circle until
a second after the end. Everyone nearby sees it. A relay does not raise its owner's staff.

One client that could not take a cast message used to stop it for the players after
it in the list. Each player is now asked separately.

Inspected on NixOS in a hidden client with software graphics, in
`visual-evidence/nixos-priority36-20261223/`: every block and state, item frames,
dropped staffs, first person, all three sets standing, walking, sneaking and casting,
slim arms, a cape, an elytra, and a body at twice the size. The cape, slim arms and side
views came from a turntable in a scratch copy, which is not in the mod. Raised staff heads
pass beside the hat without touching it, whether the wearer looks ahead, up, down or
towards the staff.

Inspected on Hermes, on its Intel UHD 770 with Veil, Sodium, Iris and the Evo Era preset
`LOW-ComplementaryUnbound + Euphoria`, in `visual-evidence/hermes-priority36-20261223/`:
the three sets while casting, a body at twice the size, and the blocks close by and from 25
blocks away, by day and in a night without night vision. All of it reads well. The
crystals give no light of their own. The shader files were removed again.

The smith's gear was inspected on NixOS too, in
`visual-evidence/nixos-priority36-20261223/smith/`: on a standard body and one twice the
size, swinging, in first person, in frames, dropped, and its tooltips. Its metal takes the
colour of each alloy. An iron hammer took 5 health from an iron golem. The same pictures
show the corrected legs of Starfall and Rootbound: no skin in a stride from five sides, and
nothing odd left of the Starfall boots while sneaking. On Hermes, with the shaders above, the
`gear-*.png` pictures show the tools in first person and in frames by day and night, a maul
on the double-size body, Rootbound standing and Starfall sneaking. They look right too.

Still open:

- Two people looking at each other. Two connected test clients were
  [filmed side by side](#a-giant-and-a-small-smith-2026-12-24), one of them a giant.

**The OpenGL error with shaders is not ours.** `glBindTextureUnit(non-gen name)` appears once
per start when a world is joined right after launch. In four runs on Hermes on December 23, with
Iris 1.8.14-beta.1 and Sodium 0.8.12, it came both times with NeoForge's early loading window on
and neither time with `earlyWindowControl = false` in `config/fml.toml`. By reading the code: the
loading window deletes a texture that the game still counts as bound, and Iris binds it once more
when it draws the horizon. Nothing looks wrong, so the setting stays at its default. The runs
don't show which of the two projects should fix it.

### What the gear does

Ian's decisions, December 23: Vector-Regnum owns the hammers and the maul, and whether
robes and staffs do anything, and how they are made, was left to the lead, within
[magic as a branch of physics](docs/EMERGENT_MAGIC.md#magic-is-a-branch-of-physics).

**Robes and the three set staffs stay cosmetic.** The source pays for output, so a
benefit has to come from a material doing something to mana. Cloth and wood do nothing
to mana in this simulation. A robe that saved mana or added power would be a flat bonus
with nobody paying. If cloth ever gets a law of its own, for all cloth, robes can follow it.
They are cheap to make, as they give nothing: wool in the shape of the garment around
one keepsake, which is lapis lazuli, a moss block or orange stained glass. The keepsake
on two sticks makes the staff.

**Metal already has such laws, so the metal gear follows them.** An Alloy Staff, a
Smith's Hammer and a Goliath Maul are a lump on a handle. Crafting moves the very same
lump over, with its mana, grain and bond. It then stores, leaks, resists, charges,
strengthens in dense mana and binds as before. A staff adds nothing to a spell. It is a
store in the hand, and drawing from it gives exactly what the bare lump gives.

- **Damage follows hardness and wear follows toughness.** A quenched iron head hits for
  7 and lasts 75 strikes. The same iron left to cool hits for 5 and lasts 250.
- **Nothing vanishes.** A head that cracks frees its mana where it breaks. Heat melts a
  head off its handle and gives the ingots back. An anvil, a grindstone or a crafting
  grid won't merge two heads, because the mana in one would be lost.
- **The Runecarver's Hammer** is ordinary iron and gold, so it has ordinary fixed numbers.

**Approved by Ian on December 23.** They stay at or below vanilla weapons. For
comparison, an iron sword does 6 damage 1.6 times a second.

| Tool | Damage | Strikes a second | Strikes it lasts | Made from |
|---|---|---|---|---|
| Smith's Hammer | 3 + hardness, at most 8 | 1.2 | 125 × toughness | a lump, 2 sticks |
| Goliath Maul | 5 + hardness, at most 10 | 0.8 | 125 × toughness | a lump of 8 ingots or more, 2 sticks, 2 leather |
| Runecarver's Hammer | 4 | 1.6 | 250 | iron, gold, amethyst shard, 2 sticks |
| Alloy Staff | as a bare hand | as a bare hand | no wear | a lump, 2 sticks |

**The maul is made for a giant.** Ian's decision: anyone can swing it, but whoever isn't
a giant is slowed while holding it. The lead chose the rest. A giant is a body at least 3
blocks tall by its scale attribute, so any mod's giants count and crouching changes
nothing. Smaller bodies get Slowness I, in either hand, until about a second after they
put it away. In the backpack it weighs nothing. A stronger Slowness stays as it is.

### Hammers at work

Ian's decision, December 23: the hammers are for smithing too. How was left to the lead.
There is no forging menu, no recipe and no quality score, only one more law of metal.

Drop a lump on a block and use a hammer on that block. **The blow knocks some atoms
loose, and the heat decides where they end up.**

- **Hot metal is forged.** A loose atom gets as far at once as it would by itself in 100
  seconds at that heat. The lump sorts itself, loses stress and takes in dense mana sooner
  than by waiting. Below about 80 short of melting each blow also undoes a little, so a
  lump struck too cool gets stuck halfway.
- **Cold metal is hardened.** The atoms stick where they land. The lump gets harder, more
  brittle and more resistive. Mana in its grain breaks loose, and so does its bond.
- **The smith pays.** The work comes out of the smith as hunger, 0.1 exhaustion for a
  hammer blow as for any vanilla attack, and stays in the metal as heat. It costs no mana.
  Someone with no food left can't strike.
- **Size and hardness count.** A blow spreads over the whole lump, and hard metal gives
  way less. A head softer than the lump bites less and wears up to four times as fast.
  Ground softer than stone swallows part of the blow.

| Tool | Work in a blow | Good for |
|---|---:|---|
| Runecarver's Hammer | 2 | small corrections, stopping at an exact reading |
| Smith's Hammer | 8 | ordinary lumps |
| Goliath Maul | 24 | big lumps |

Anyone who may build there can strike, so two people can work one lump, one holding the
heat with spells and one striking. It also means a stranger can spoil a lump left lying
about. Ian's decision, December 23: anyone can hit it, and protecting it is the owner's
job. So there is no owner check and no allow list. A land claim that stops others from
building or using items there is one way to protect it. A Resonance Lens in the other hand reads the metal
after each blow. Without one, listen: the better the heat, the duller the blow, and cold
metal rings. A head on its handle
can be worked too. The amounts are provisional.

Seen on NixOS, in `visual-evidence/nixos-priority36-20261223/hammering/`: hot iron throws sparks
when struck and cold iron does not, the lens line, the slowness icon while the maul is in hand and
gone two and a half seconds after changing to the Runecarver's Hammer, and the tooltips. In that
run cold iron went from hardness 2.1 to 2.3 and from toughness 1.9 to 1.8 under a maul. Nobody has listened to the blows yet.

`SmithGameTests` covers the recipes, equal output of staff and lump, damage and wear by
metal, a real strike, the freed mana, merging and melting. `WardrobeGameTests` checks that
the clothes change no attribute. It used to read the attributes before the game had
updated them, so it proved less than it said. Now a sword has to show up in the same reading.

## Priority 37: the grimoire (2026-12-22)

The spell maker is a new screen, an open book. The circle fills the right page.
The left page lists the sigils above the notes on the chosen one, chapters are
tabs on the left edge and tools are ribbons on the right.

- Every sigil has its own ink mark, drawn from pen strokes in `InkGlyphs`.
  A sigil and its semantic twin share one. Items and blocks can reuse them.
- Ink follows the path of the mana, with arrows. Breaks show as gaps with a drop.
  Nested circles are drawn in miniature and open with Shift+click.
- Each value has its own field. The wheel and the Up and Down keys change numbers.
  A suggestion is never written until Enter accepts it.
- A mark with an error is red and a slip beside it says why. A page that only
  lacks its Execute isn't red; the foot of the page says how to finish it.
- The foot shows what a bare cast would cost this player now. It comes from
  the same server quote that a cast pays.
- The page zooms up to eight times and moves. From 1.7 times, marks carry their
  names and values.
- A blank page and a new name are ordinary edits, so Undo reverses both.
- Search ranks names above descriptions. Sigils that can't stand on the present
  page are pale and come last.
- The whole spell can be written from the keyboard, and the narrator reads the
  chosen place, its values and its faults. English and Spanish are complete,
  except for sigil names and server messages, which are English as before.

The requests, the server checks, saved circles and undo are the ones from the
old editor, with `blank` and `rename` added. The Field Manual is version 19 and
the Master Book has two new pages on the grimoire.

Checked on Hermes at 427 × 240 and 854 × 480, in `visual-evidence/`:

- `hermes-window-20261222T215510Z.png` and `215645Z`: a missing value at its
  mark, then the price once it is given.
- `hermes-window-20261222T221331Z.png`, `221337Z` and `221344Z`: a spell written
  from a blank page, saved in a book, cast, and copied back.
- `hermes-window-20261222T223953Z.png`: a design that wasn't drawn in the book.
- `hermes-window-20261222T224023Z.png` and `224037Z`: the copied spell with
  another element, written into a second book and cast.
- `hermes-window-20261222T220726Z.png` and `220728Z`: nested circles, zoomed.
- `hermes-window-20261222T222000Z.png`, `222002Z` and `222143Z`: 384 sigils on
  16 rings of 64.
- `hermes-window-20261222T222127Z.png`: the wide size.
- `hermes-window-20261222T221047Z.png`: Spanish.

Narration was read from a temporary log of the text sent to the narrator, not
judged by ear. A person who depends on the narrator should still try it.

## Priority 35: the Master Book against the code (2026-12-22)

Every written page was compared with the code that decides what it claims. 13
statements were wrong and are corrected. The worst was a spell on the mana thread
page that had no `EXECUTE` and pulled the caster. Others left out what a natural
crystal has to touch, that gold keeps less passing heat, and how many ingots one
block can melt. New to the book: crystal growth, the library list, the Goggles
key, drawing from a reservoir, and the size and approval time of a group ritual.

A test now compiles every worked circle printed in the book and fails if one has
no end. The generated recipe and guide pages have their own coverage tests and
were not part of this comparison.

## Library spells in a real client (2026-12-22)

GameTests had passed for pushes that no player ever felt, so every library spell
was cast once by a connected client on Hermes, and the result was read back from
the world. All 20 cast, and 18 did what they say. The marks of Life Sense and Ore
Resonance turned out to be invisible, and are
[fixed](#circles-and-sensing-marks-you-can-see-2026-12-22) after alpha 3.

| Spell | Measured |
|---|---|
| Ember Lance, Chain Ice, Sentry Pulse | 8, 6 and 7 damage; Chain Ice also slows |
| Fireball, Storm Arc | 9.2 at the centre and 5.5 beside it; 10.6 on each of three |
| Gravity Slam | 9 on the two targets within 5 blocks, none on the one at 6 |
| Tidal Prison, Kinetic Ward | three slowed; two thrown about 9 blocks |
| Aegis Shell, Stone Aegis | resistance and absorption on the caster |
| Vector Step, Teleport, Featherfall | moved 5.5 blocks; moved 2 blocks; fell 16 blocks in 3.7 s without harm |
| Mage Light, Excavate, Stoneweave | a lit wall, a hole through it, dirt turned to stone |
| Life Sense, Ore Resonance | cast and settled; their marks were inside the bodies and blocks they marked |
| Harvest Cycle, Redstone Oracle | ripe wheat dropped; the lamp lit |

A Teleport of two blocks needs 2,799 mana, more than the 2,000 the test player
held. The refusal says so, and the spell worked after 16 capacity shards.

Seen in `visual-evidence/`: `hermes-window-20261223T022605Z.png` (Fireball),
`022028Z` (Excavate) and `022928Z` (Redstone Oracle).

## Circles and sensing marks you can see (2026-12-22)

These fixes first shipped in [Alpha 4](#alpha-4-package).

**Circle preview with Veil.** The preview was white blobs. Its rings were turned
out of the circle's plane, beams started half their length too early, every
particle was white until its first tick, and the glowing particles drifted and
piled up. A preview now uses small still marks at full brightness, in the color of
each sigil's element. A fault smokes. Rings and beams of ordinary spells use the
same corrected shapes. Marks have their own limit of 64, so a circle does not use
up the particles of the spell it casts.

**Without Veil** the same circle was a falling green column and a purple plume. It
now uses still dust in the same places and colors, also with reduced motion.

**Life Sense and Ore Resonance.** The server found the right things and told only
the caster, and the GameTests checked that. But the client drew a puff at the
center of each creature or ore block, hidden inside it, for about half a second.
Both now draw edges for five seconds. A creature's outline follows it and hides
behind walls with it. An ore's outline shows through stone. If there are more than
32 ores in reach, the nearest 32 show instead of whichever corner was read first.

Seen in `visual-evidence/`: `hermes-window-20261223T032232Z.png` (Fireball's circle
and blast), `034521Z` (four ores, three of them buried) and `034548Z` (Life
Sense). Without Veil: `043123Z` and `043254Z`. The old preview is `022442Z`.

## Priority 34: shared and mixed circuits (2026-12-22)

**A split ritual can pay for heat, light, motion or one jump.** The leader aims
and is the only one who moves. Creating the ritual names the price of one cast.

| What happens | Mana | Offering, reagents, upkeep |
|---|---|---|
| It works | Every share is spent | Offering and reagents spent, unused upkeep returned |
| The heat route is refused | Returned | Returned |
| The landing is blocked after the start | All of it is around the leader | Returned |
| No clear landing, or too far, at the start | Still set aside, the leader can try again | Still set aside |

- A contributor who leaves after the start still pays. Their share is taken from
  the saved escrow when they return.
- Replicated rituals refuse all of this, because heat from one copy could not be
  taken back when another copy fails. Pulse, Counterfield and Mana Coupling stay
  personal casts.
- What the breaks of a shared circle leak now includes the shares of absent
  contributors. It used to skip them.
- A full ritual ledger drops records of people who are online first. Without its
  record, an absent contributor would have got a spent share back.

**One circle can move heat and touch bodies.** Heat, light and motion sigils can
stand beside slow falling, a barrier or a slow. For example, Heat 64, Lift 20,
Set Duration 300, Apply Featherfall, Execute lifts the caster on the heat of the
wall and lands them softly. It costs what its parts cost. The route is planned
first, the effects on bodies follow, and the heat is written last, so a refused
route leaves no effect and refunds everything. Damage, blocks, placed light,
signals and jumps cannot be undone and are still refused beside heat.

**An effect on yourself goes with any other effect.** Slow falling and the
barrier pick no target and can be undone, so they no longer need a circle of
their own. One circle can throw you forward and land you softly, or guard you
while it slows and strikes. If the strike finds nobody, your own effects are
undone and everything is refunded. Two effects on others still need a safe
order, and a created form still stands alone.

**Older pushes never moved a player.** Seeing that leap on Hermes exposed it: the
cast succeeded and the caster stayed put. Impulse, Acceleration, Damping, Follow
Path, Move Toward, Keep Distance and the knockback of an impact changed only the
server's number, and a player moves on their own client. Mobs were fine, and so
were the newer Force and Thrust. This includes the library's Vector Step. All of
them now go through `BodyMotion`, and the tests read what the client is sent. The
`0.1.0-alpha.2` candidate has this bug; [alpha 3](#alpha-3-package) fixes it.

**Casters now hear their own spells.** The barrier, the teleport, the impact, and
the old projectile, aura and wild magic played for everybody except the caster.
The unused forced-attention effect has the same kind of fault: it turns a head
only on the server. No sigil or library spell offers it, so it stays as it is
until one does.

Seen on Hermes, in `visual-evidence/`: `hermes-window-20261222T230244Z.png` (the
page), `230254Z` (lifted, both effects), `230429Z` and `230446Z` (what the leader
reads), `230508Z` (a sigil that doesn't belong). The leap is in
`hermes-window-20261223T010433Z.png` (start), `010434Z` (in the air) and
`010436Z` (landed on the wall). The shared casts themselves ran
with two connected players in GameTests, not with two people.

## Priority 34: water, wool and copper (2026-12-22)

**Water and rain carry heat off a block.** Each face that touches water, and a
top that is rained on, passes heat by the same rule as two touching blocks. The
water stays at its own temperature. A cold block is warmed the same way.

| Block | Heat lost per wet face, every five seconds |
|---|---:|
| Copper or gold | 8 |
| Stone | 2 |
| Wool, packed snow or hay | 1 |
| Obsidian | 0 |

- A hot plate in a pond steams white with a quiet hiss. Water that boils away
  uses the same steam. It used to look like dark smoke.
- Water about to freeze or boil on top of a block still trades heat in that
  reaction only.
- Wool, snow blocks and hay pass 2 heat per cast, so they work as insulation.
- Cut, chiseled, weathered and waxed copper now conduct like plain copper.
- Block tags under `vector_regnum:made_of/` say what a block is made of, so a
  datapack or another mod can add its own blocks.

Seen on Hermes, in `visual-evidence/`: `hermes-window-20261223T004040Z.png` and
`004041Z`, steam rising from a hot copper plate in a pond.

## Priority 33: stopping someone else's push (2026-12-22)

**A counterspell no longer has to pick the body.** A shaped Thrust reaches its
body through the mana around it. Any shaped Thrust that drives that mana the
other way at the body's centre takes away that much of the push, whoever cast it
and whichever body it selected. `VM_BODY 4` selects nobody and leaves only the
mana, so a caster can hold a place without knowing who will be pushed there.

- It takes away at most the push that is there. It never moves a body it did not
  select.
- It pays from its prepaid work, at least what the push would have cost. A faster
  body wears it down sooner. A third field along the push can hold it off.
- Gravity, single impulses and unshaped Thrust are not carried by a field and pass.
- Permission for the support and for the body still applies. Without friendly fire,
  another player's own lift is left alone.
- Pull and repel fields are now drawn as pull and repel. They used to be drawn in
  one direction throughout.

Inspected on Hermes: a lift starting (`hermes-window-20261222T233943Z.png`), the
same lift stopped with the pig still on its block and no flow where the two
fields meet (`234000Z`), and the pig rising once the second field ran out
(`234003Z`). A pull and a repel are in `234523Z` and `234541Z`. Their direction
marks are too small to read in those stills, so tests cover the direction. One
player cast both fields in this scene. GameTests use two connected casters.

## Priority 32: unified mana simulation (open)

These seven checks cover mana only. One question remains here. Do players
notice warmth and hear currents in an ordinary world without being told? Mana
lost in a conduit now [warms it](#warm-conduits), and light and sound
[wait for the effect they show](#cues-wait-for-the-effect).

- [x] Simulate bounded passive ambient and ley evolution without casts.
  Each real transfer has a named source: [the ley or the loose mana for natural
  crystals](#where-a-crystals-mana-comes-from), and the actual stock of
  [placed and carried stores](#carried-mana), which leak where their holder walks.
  Charged, empty, level and sealed controls pass without a cast.
- [x] Join world nodes, reservoirs, conduits, carried stores, authorized
  caster reserves, and paid spell routes under the same accounting.
  Account for actual stock, cross-boundary transfer, conversion, and loss
  without duplicating a source or granting free mana. Define limits and
  failure behavior through unload, save, multiplayer, and claim changes.
  One supply is now [counted through every store in turn](#one-supply-through-every-store).
  Mana lost in a conduit [becomes heat in it](#warm-conduits), or loose mana
  where no conduit can take the heat.
- [x] Verify a costly large draw that depletes its surroundings and
  concentrates mana. The [full-region trial](#focusing-loose-mana) recorded
  peak density, residual stock, replenishment, cost, release and recovery. In
  the game a paid pull makes a [bright, hot ball](#light-and-heat-from-dense-mana)
  visible without Goggles and a [cold ring with stunted crops](#heat-as-a-band-of-mana),
  both from general laws. No rule names a sphere or a cold zone.
- [x] **Mana finer than blocks, with momentum.** Ian's decision of December 22:
  27 points per block at three depths along each axis, each with a velocity.
  Built and measured in [mana finer than blocks](#mana-finer-than-blocks). Points
  are used only around fields and dense mana. That part was the side chat's
  proposal, not Ian's decision.
- [x] Connect reciprocal heat, force and light through defined shared laws.
  [Heat](#heat-as-a-valve-for-mana) and [force](#light-things-carried-by-mana) now
  act both ways, and [dense mana gives off light and takes it up](#light-and-dense-mana).
  Cues follow real changes: heat, light and ring cues are sent after the cast
  settles, every other effect's cue [waits for the same moment](#cues-wait-for-the-effect),
  an impact's strength is measured on the bodies it hit, and only the
  caster gets [sensing marks](#circles-and-sensing-marks-you-can-see-2026-12-22).
  All of them share one unit and [fixed rates](#what-turns-into-what), and no chain
  gives back more than was paid. Ian sets the final numbers while playing.
- [x] Gate a high-potential source with the same weak control input across
  several source potentials and a disconnected battery. Track control cost,
  source depletion, delivered work and waste separately. The
  [pure trial](#december-22-verification) passes, and players can build a
  [redstone gate](#redstone-gate), where a fuller source now flows faster.
- [x] Verify emergent field phenomena without bespoke rules: warmth and faint
  sound from qualifying flow, lower capture efficiency in a fast current, and
  vegetation that diverges where an obstruction blocks normal flow and then
  recovers after removal, across save and reload. [Sound](#hearing-a-natural-current),
  [capture and crops](#drifting-mana-and-dams) are measured, crops also across
  save and reload. Warmth from flow comes from [lossy conduits](#warm-conduits).
  Strong natural currents [warm the ground](#ground-over-a-ley) as well.

[Unified mana simulation](docs/UNIFIED_MANA_SIMULATION.md) is the design
and test contract. [Emergent magic](docs/EMERGENT_MAGIC.md#laws-shared-by-every-spell)
retains the broader gameplay laws, and the
[reciprocal heat trial](docs/RECIPROCAL_MANA_VERTICAL_SLICE.md) records the
limited verified implementation separately.

## Item and block art pass

Track the separate local [item and block art overhaul](docs/ITEM_BLOCK_ART.md)
by registered IDs and Hermes screenshots. It does not change the priority order,
existing gameplay, vanilla media, or release status.

## Ian's decisions (2026-12-22)

Ian settled the open priority 31 policy questions. Development JAR
`135d186e20a448c13e1cfbc6db40d301e6d722b91296e3b0865f67ead9833a0b`
implements all of them except tablet repair, which [came later](#mana-thread). It passed 753 Java tests with
zero skips and all 378 required GameTests twice on Hermes.

| Topic | Decision | What the build does |
| --- | --- | --- |
| Claims | They only stop mob griefing. Players and their spells are not limited, and reservoirs, instruments and Goggles readings are not hidden. | Hostile mobs cannot change blocks in a claimed chunk. Spawn protection, PvP, teams, spectators and loaded chunks are still checked. |
| Relays | Anyone may break one. Protecting it is the owner's job. | Ordinary block breaking. Configuring one still needs its owner. |
| Tablets | Nobody owns one, and a carved tablet can be broken in survival. | It drops damaged. It keeps its spell but cannot be placed or cast until [mana thread](#mana-thread) repairs it. |
| Mana thread | It is made by focusing mana into string. Claude has creative control of its look. | See [mana thread](#mana-thread). |
| Heat and cold | Mana is one medium with many frequencies, like the electromagnetic field. Heat is one band of it, and how much is in that band makes a place hot or cold. | See [the heat band](#heat-as-a-band-of-mana). |
| Mana detail | Finer than blocks: 27 points per block, spread through its depth, each with a velocity. | See [mana finer than blocks](#mana-finer-than-blocks). |
| Quantum sigils | They explain what sigils are made of. They are cheap, a spell needs thousands and players hardly ever meet them. | See [quantum sigils](#quantum-sigils). |
| Balance numbers | Ian decides them while playing. | They stay provisional. |
| Short jump | No refund. The unused part joins the surrounding mana. | It spills where the caster lands. |
| Blocked jump | Nothing is lost before the spell initializes. Afterwards the mana spills. | Once the cast has reserved its mana, a blocked or farther landing spills it where the caster stands. Reagents and unused upkeep come back. |
| Remote draw | Keep inverse-square falloff and account for every unit. | Thinly spread mana stays loose along the path, a mismatched channel heats the source, and mana above capacity spills at the drawer. |
| Offline relays | The owner need not be online unless the spell pulls from them. A linked node or reservoir pays, never the offline player. The owner's permissions still apply. | See [linked relays](#linked-relays). |
| Spell storage | A relay can use a spell kept anywhere, such as an inventory or chest. | See [linked relays](#linked-relays). |
| Server failure | A crash, shutdown or unloaded area still refunds. | See [refund after a crash](#refund-after-a-crash). |
| Guide | Remove `/vectorregnum devkit`. | Field Manual version 18, which also explains mending (now 19). Existing players receive it again. |

"Initializes" is read as the moment the cast reserves its mana. Ian spoke
about jumps, so other casts keep their refunds.

**Loose mana.** Spilled mana is a finite stock in eight-block cubes. It
spreads through loaded chunks, survives a save and raises the local
ambient reading. Crouching gathers it into free capacity. Amounts are
whole 1/1024 units and no transfer creates or destroys any.

### Linked relays

Crouch and use an empty hand on your relay, then use a crystal, reservoir,
placed tablet, engraving, or a container holding a spellbook. Using a
spellbook on the relay links the copy you carry. The same links exist as
`/vectorregnum automation link` and `unlink`.

- With a linked source the relay casts through a stand-in with its owner's
  name, team and permission level. It never enters the world or player list.
- The relay acts upward from its own top, and the source must be within
  about ten blocks. An empty or missing source spends nothing.
- Mana drawn but not spent stays with the relay for its next pulse.
  Breaking the relay spills it.
- Scrolls cannot be linked because a cast consumes them. A spell that moves
  or wards its caster still needs the owner present.
- With no linked source the online owner pays as before, and a pulse is
  dropped while they are away. It still starts the cooldown.

`RelayLinkGameTests` has seven cases: an offline owner, a chest book, a
carried book, refusals, breakage, permissions and a reload.

### Refund after a crash

A player save now records what their unfinished casts hold. After a crash
the next login returns the mana, reagents and scroll exactly once. Relay
mana is saved the same way.

### Checks on Hermes

I linked a relay by hand to a crystal and to a book in a chest, then
changed its saved owner to a player who has never joined. All images are in
`visual-evidence/`.

- `hermes-window-20261222T070002Z.png`: a pulse lit the lamp above the
  relay, the chat reported one settled cast and the crystal had been drawn.
- `hermes-window-20261222T070210Z.png`: after the relay was removed,
  crouching there gathered 1 loose mana.
- `hermes-window-20261222T070238Z.png` and `070250Z`: a broken tablet
  came back as a damaged item that keeps its spell and refuses placement.
- `hermes-window-20261222T070303Z.png`: the version 17 manual opened.

On the same build the relay, tablet and multiplayer restarts, all six
active-effect scenarios and the overlay check passed.
Creeper damage in claims is covered by GameTests only.
Both units stopped, the scene datapack was removed and port 25575 was free.

### Carried mana

Mana stores now keep their contents when a player mines them, and leak
while placed or carried. Development JAR
`560efa6563a8b3d78dd9ef038103c7347d1edeb579b88be7a2ce7d03301f7a0d`
passed 756 Java tests with zero skips and all 385 GameTests twice.

The amount is stored in the item, so it follows the item through drops,
chests, trades and restarts. Once a minute a vessel exchanges mana with the
loose mana in its cube, in whichever direction the potential falls:

| Vessel | Share of the difference per minute | After ten minutes from full, nothing nearby |
| --- | ---: | ---: |
| Crystal Vial | 1% | about 181 of 200 |
| Runed Cell | 0.25% | not measured |
| Resonant Vault | sealed | 8,000 of 8,000 |

A leak now averages exactly its share. It used to move at least one whole
mana a minute whatever the difference, so nearly level vessels moved too fast
and full ones too slowly.

An empty vial stayed empty in empty surroundings, a vial level with its
surroundings moved nothing, and an empty vial beside 400 loose mana took
up 1. Every case conserved the total. Breaking a store any other way spills
it, as does losing the item to fire, the void or despawning. Upgrade recipes
need an empty store. The leak rates are provisional. Stores inside a chest
do not leak.

In the Hermes client a mined vial read 197 of 200 after about two and a half
minutes in the inventory, and 197 again once placed:
`hermes-window-20261222T072849Z.png` and `072905Z`.

This replaces the [three-record custody plan](docs/UNIFIED_MANA_SIMULATION.md#restart-and-custody-boundary).
That rule would have frozen carried mana after every crash, which conflicts
with Ian's decision that a crash refunds. The accepted risk is the ordinary
Minecraft one: a crash between two file saves can duplicate or lose an item,
and the mana inside it. `CarriedManaCustody` and `CarriedManaJournal` stay
unused in the tree.

With 64 full vials in the inventory, the Goggles' coarse reading in one spot
rose from 67% to 73% in two minutes (`hermes-window-20261222T073146Z.png`
and `073358Z`). At shutdown the vials had lost 272 mana and the cubes along
the walked path held 272. After a full server and client restart the
inventory vials had leaked one more minute's worth and two vials in a chest
still held 150 each.

**Two faults found on the way.** Relays, conduits, Runed Cells and vaults had
no mining-tool tag, so survival players never got them back, even with a
diamond pickaxe. They now drop with any pickaxe. Loose mana was limited to
4,096 cubes per dimension, and past that a spill joined the nearest existing
cube, however far away. The thinnest cube now folds into its neighbour
instead. Spills also settle at 64 mana per cube rather than 8.

### Drifting mana and dams

Loose mana now drifts with the regional ley current that Goggles show, with
no cast involved. Blocks between cube centres decide how much crosses: air is
open, a solid layer halves the flow and a sealed layer (obsidian and
similar, block tag `vector_regnum:mana_sealed`) stops it, up to
[a limit](#walls-that-give-way).

- A 2,500 mana spill moved 5 to 6 blocks downstream in ten minutes in typical
  currents and spread over about 70 cubes. No mana was gained or lost.
- In a pure trial, mana pooled against a full wall and none crossed it. In the
  open the same spill came to rest further downstream.
- Real blocks measured 1 for air, 0.5 for stone, 0 for obsidian and 1/64 for an
  obsidian wall with one hole.
- The worst step, 4,096 full cubes, took 4 to 9 milliseconds once a second.

**The current goes around.** What a wall stops now passes beside it. The
solver keeps every cube balanced, so nothing is created or lost, and Goggles,
natural hearing, ambient heat coupling and loose mana all read the same
result. A 24-block obsidian wall in the live GameTest world gave:

| Place | Open field | Walled |
| --- | ---: | ---: |
| Through the wall | 0.106 | 0 |
| One cube past its edge | 0.159 | 0.203 |
| Outward turn added in front of it | 0 | 0.066 |

Taking the wall down restored the first readings. New ground takes a second
or two to work out and changes show within about ten seconds. The slowest
measured step was 17 milliseconds, once a second, on Hermes; most took 6 to
10. Nothing extra is saved. Large buried structures and hills now bend the
visible current too.

In the Hermes client the Goggles lines changed when a wall was placed and
returned afterwards: `hermes-window-20261222T084607Z.png`, `084648Z` and
`084722Z`. A command placed that wall. The lines are faint at this distance.

**A dam a player builds.** A survival player placed a wall of 576 obsidian by
hand, one right click each, across a real ley current. Sixteen empty vials
stood in front while 4 mana a second was released there for half an hour:

| Current 0.24 | Stored in the vials | Loose mana beside them | Behind the wall |
| --- | ---: | ---: | ---: |
| Open | 202 | 127 | 109 |
| Dammed | 246 | 178 | 6 |
| Wall removed | 202 | 124 | 109 |

The gain grows with how squarely the wall faces the current. At a spot where
the current was only 0.06 it was 6%. In a strong current most of the spill
goes around a wall this small: at 0.44 it was 9%.

**Capture in a fast current.** No speed rule was needed. In a pure trial with
equal density, vials took 11.7% of what a slow stream brought past them and
3.1% of a fast one, but stored about the same amount (528 and 551), because
the fast stream brought more. Damming it raised that to 852, and three times
the contact time to 1,613.

**Crops use loose mana.** On a random tick a crop may take 1 loose mana and
grow a stage, more often where there is more. Without loose mana it keeps
its vanilla rate. In a matched trial with one 2,000 mana spill, the far plot
grew 71 stages with the way open, 16 behind a wall (the vanilla result) and
71 again once the wall was gone. Saving and reloading the plots every 300
seconds gave the same 16 and 71. The cost and rate are provisional.

### Focusing loose mana

A shaped **Thrust** field now pushes on loose mana as well as on bodies. Pull
draws it toward the anchor from everywhere in the field, repel clears the
place, and the other directions make a wind. There is no new sigil and no
rule about spheres. Gravity fields do nothing to it, because loose mana has no
weight. The work comes out of the field's own prepaid budget.

The cubes are too coarse for this, so while a field acts the cubes it reaches
keep one-block detail. It follows the same spreading and drift as the cubes
(within 4% over a minute) and is dropped once the mana has evened out.

**In the game world,** a survival player paid 756 mana for Anchor, Field Radius
8, Field Profile 3, Axis 8 and Thrust 100, standing on the anchor in 60 mana per
cube. The sphere is five blocks across:

| | Sphere | Whole reach | Densest block |
| --- | ---: | ---: | ---: |
| Before | 8.2 | 247 | 0.12 |
| End of the five-second pull | 285 | 466 | 35.5 |
| Shortly after | 52 | 458 | 0.96 |
| Thirty seconds later | about 10 | about 260 | 0.17 |

The same cast with Axis 9 left less than 0.001 mana in the sphere. The mana in
the surrounding cubes stayed the same throughout.

**The full-region trial** (pure) starts with 850 mana in the field's reach and
17,750 around it, and holds the pull for two minutes:

| Pull, blocks a second | In the sphere after 5 s | After 120 s | Share of the reach's mana | Densest block | Work |
| ---: | ---: | ---: | ---: | ---: | ---: |
| 0.25 | 48 | 100 | 7% | 6 times | 9 |
| 1 | 281 | 2,666 | 42% | 274 times | 317 |
| 2 (one Thrust) | 897 | 6,865 | 84% | 1,226 times | 907 |
| 3 (the limit) | 1,317 | 8,153 | 96% | 1,985 times | 1,095 |

- It never gets everything. Mana spreads back out as fast as the pull brings
  it in, so the pull's speed sets how tight the ball can be.
- The surroundings refill the reach, so the sphere ends with far more than the
  region held at first, and they run down as it does.
- Holding costs work for as long as it lasts, and more as the ball fills. A
  sealed shell around the ball holds the same mana for nothing.
- After release the sphere loses about half in one second and 90% in five.

At most 108 cubes keep detail, about four separate fields. Any further field
moves only bodies. See [the cost](#mana-finer-than-blocks) of four at once. The
speed and the price of the work are provisional.

### Light and heat from dense mana

The tables above are the push alone. Dense mana now also turns into light and
heat, half each, wherever it is and whatever gathered it. A block holding *m*
mana loses m³ / 65,536 a second, so a haze lasts and a tight ball burns. That
is what limits further compression. The same two-minute trial with burning:

| Pull, blocks a second | In the sphere | Densest block | Burned | Left outside the reach | Work |
| ---: | ---: | ---: | ---: | ---: | ---: |
| none | 22 | 0.4 | 5 | 17,745 | 0 |
| 0.25 | 100 | 2.2 | 6 | 17,148 | 9 |
| 1 | 1,503 | 59 | 2,751 | 12,092 | 250 |
| 2 (one Thrust) | 1,043 | 70 | 6,776 | 10,443 | 330 |
| 3 (the limit) | 768 | 70 | 7,584 | 10,123 | 335 |

The strongest pulls end with a smaller ball, because they have already burned
what the surroundings can supply.

**In the game world** a survival player's 756-mana cast over 200 mana per cube
raised the sphere from 27 to about 900 mana. It gave light level 15 at the
ball and 11 five blocks above it, and warmed the amethyst anchor from 256 to
between 281 and 287. About 50 mana burned. What burned and what was left add
up to the 25,000 at the start. The light faded within a few seconds of the end
and left no block behind.

On Hermes at night, with the Goggles overlay off, the ball lit the floor
around it, faded and went dark: `visual-evidence/mana-glow/` 1 to 4.

At the limit of 4,096 cubes a world used to stop spreading mana into empty
cubes, and a thin new spill could be moved elsewhere. The thinnest far cube
now makes room instead. The GameTest world is at that limit.

### Mana finer than blocks

Around a field, and wherever a block a field has touched holds 2 mana or more,
mana is followed at 27 points per block. They sit in three layers along each
axis, at 1/6, 1/2 and 5/6 of the way across, so none is on a face. Each has a
stock and a velocity (`core/physics/ManaPoints.java`).

**The law.** Mana gives up its motion over about a second and settles toward the
speed that a whole block takes at once. So all levels of detail agree about
where mana ends up, and only the way there differs. Solid blocks slow it sooner.

| | One value a block | 27 points with velocity |
| --- | ---: | ---: |
| Ball after 30 s of a full pull | 2,780 | 2,778 |
| Drift after a one-second shove ends | 0.04 blocks | 1.7 blocks |
| Swirl one second after the push ends | gone | about a third of its speed |
| Two-block sealed tank | evens out | swings past the middle and back |
| Through a half-open plug in 20 s | 18.3 | 18.6 |

**Momentum when detail ends.** The blocks keep the mana. The motion goes to the
surroundings and is added to a running total, as drag would do within seconds.
Mana stays exact down to the last part of a quantum while boxes appear, move,
end or lose a neighbour. Random tests cover this.

**Cost.** A box is seven blocks a side with 9,261 points, and a dimension has at
most four. Four players pulling at once raise a whole tick on Hermes from 0.1 to
about 9.7 milliseconds (median), against 4.9 before. The slowest ticks took 26
to 39, against about 30 before. A tick may take 50. Fast mana gets two shorter steps, and
no point can give more than it has.

**What changed in play.** A ball takes about a second longer to gather, then
overshoots and settles. Items near a strong pull are pushed about more. Holding
a ball costs more, 215 mana instead of 124 over 30 seconds at full pull, because
one value a block missed part of the work near the middle.

Dense mana that no field has touched still has no points. It keeps the
8×8×8 cubes.

### Heat as a band of mana

Ian's law: heat is one band of the same mana, so a stream of mana takes heat
along. A paid pull sweeps heat from the open faces of the ground it blows over:
30 heat a second at one block a second, less from ground that is already cold.
It pays 1 mana of its work for every 256 heat. The ball hands on at most 40 heat
a second to the blocks around it, for 1 mana per 4 heat, and the rest leaves
with the air. Only mana that streams on past a block takes heat. Where it arrives
and stays, the ground stays mild, so the cold forms a ring. Nothing names a cold
zone.

One ordinary survival pull over 200 mana per cube, five seconds long:

| Blocks from the anchor | 1 | 3 | 5 | 7 | 9 | Anchor |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Coldest, with loose mana | 203 | 156 | 148 | 166 | 256 | 305, warmed |
| The same pull without mana | 256 | 256 | 256 | 256 | 256 | 256 |

These are averages of five runs. A pond in the coldest part of the ring, off
the axes, freezes over and
wheat on soil at about 166 stopped growing. Soil at
192 or less does not feed crops. Cold ground also [lets less mana
through](#heat-as-a-valve-for-mana), so the law slows itself down. Ground
recovers one heat a second. The amounts are provisional.

Seen on Hermes: a ring of ice around the lit anchor
(`visual-evidence/hermes-window-20261222T183735Z.png`).

### Light things carried by mana

Moving mana takes items, experience, projectiles and mobs along, never players.
It pays for the motion it gives. In the same pull, weightless items 2, 4 and 6
blocks away came within about 0.5, 0.9 and 3.2 blocks of the anchor. Without loose
mana they did not move. Burned and remaining mana still add up to the start.

At most four fields can move mana at once. A fifth used to be shut out for up to
two minutes by detail that nobody used any more. Unused detail now makes room.

The drag works both ways where mana has points. What a body gains the mana
loses, and what it loses the mana gains, to the last bit. The energy that rubs
away becomes heat. Mana's mass follows from what a field already pays to keep it
moving, so there is no new number to tune: a player weighs about 82 mana.

So a ball held by a pull catches arrows. One shot at 1.5 blocks a tick just past
the anchor stopped within about five blocks and dragged the ball along. Without
loose mana it flew on at 1.36. Seen on Hermes, with arrows drifting beside the
ball: `hermes-window-20261222T191247Z.png`, `191248Z` and `191250Z`.

Where mana has no points it still pays from its stock, as before. Players are
neither moved by mana nor stir it.

### Where a crystal's mana comes from

A natural crystal now fills once a minute through its six sides, and every unit
has a source. The ley gives the usual 100 mana a day in ordinary rock. That is
the world's own supply, and each dimension counts what crystals took from it.
Loose mana beside a crystal seeps in as well, as it does into a vial, and leaves
the loose stock. Nothing seeps back out.

| A spent crystal after one day | Mana |
| --- | ---: |
| Buried in stone | 100 |
| The same with 1,000 loose mana beside it | about 190 |
| Obsidian on five sides | 16.7 |
| Sealed all round | 0 |

Frozen rock lets less in, by the [same law](#heat-as-a-valve-for-mana). A young
crystal that is already full no longer banks mana for the day it grows. The
seeping rate is provisional. How strong the ley current is at the crystal does
not count yet.

### Alloys

A player drops ingots of copper, gold, iron or netherite on one block, in any
mix, and heats it with an ordinary paid spell. They melt into one lump. What it
can do follows from its shares and how it cooled. There are no recipes and no
named alloys (`core/physics/Alloy.java`).

- **Unlike atoms get in the way.** A mix is harder than its metals, but holds
  mana and heat back.
- **Time sorts them.** Kept hot, but not molten, the atoms settle into a pattern
  of four places. Shares such as 3 to 1 fit it and conduct well again.
- **Rushed cooling freezes stress in.** Dropped in water, the lump stays hard,
  brittle and resistive. Warming it briefly tempers it.

The same 3 copper and 1 gold in the game world, melted by paid heat:

| | Mana gets through | Hardness | Toughness |
| --- | ---: | ---: | ---: |
| Quenched in water | 31% | 4.2 | 0.7 |
| About 70 seconds on the warm plate | about 60% | about 2.7 | about 1.8 |
| Fully settled (calculated) | 75% | 2.2 | 2.1 |

Too much heat melts the lump again and undoes the work. A plate at 640 or more
boils the water away first and quenches less.

An alloy also works as a mana core. It holds 25 mana an ingot, fills from a
crystal and gives its mana to whoever holds use. An open metal gives fast and
leaks fast. A resistive one is slow, keeps its mana and warms up. No mix in the
trial was best at everything. A Resonance Lens in the other hand reads the four
values: `hermes-window-20261222T201940Z.png` and `201943Z`.

All amounts are provisional. The bar is a flat picture tinted by its metals and
heat, like vanilla ingots. No new models were made.

### Metal that takes in mana

Ian wants smiths to craft unique, stronger materials and wizards to enhance them
or bind them to themselves. Both follow from one law: hot metal sorts its atoms,
and whatever mana is there while it does so stays in the pattern. There is no
enhancing spell and no list of special metals.

- **Enhancing.** Dense mana around the warm lump weaves into its grain. A full
  grain keeps 8 mana an ingot. The metal then conducts better, holds more, leaks
  less and is stronger, all at once. An ordinary paid pull makes the dense mana.
  The smith has to hold the heat just below melting meanwhile.
- **Binding.** Crouch and hold use to pour your own mana into a lump. Warm it with
  a paid spell while it is full, and it sets for you. At a full bond half of what
  it held back passes for you, and three quarters less for anybody else. Another
  person can undo that only with their own mana and heat.
- Kept hot without mana, or melted, the metal forgets both. Mana in the grain
  becomes loose mana again.
- The tooltip shows the grain, how much of your own mana is inside, and whether the
  metal has set for you or for someone else.

**The whole craft with paid spells.** In `AlloyGameTests` three survival players each melt
three copper and one gold, wait for the plate to cool below melting, then pull loose
mana together around the lump, up to six times. They read the heat as with a Resonance
Lens: no pull above 520, and a little Heat below 460. One purse is enough.

| Runs in random places | Result |
| --- | --- |
| All six pulls used, twelve runs | grain 0.07 to 0.27, mostly near 0.1 |
| Openness against the same lump without mana, same runs | 14 to 17% better |
| Taken off at a chosen grain of 0.06, six runs | 0.060 to 0.073 after three pulls each |
| Two smiths who stop there, in the same current | within 10% of each other |
| Mana for that | about 1,800 for fire, 3,000 for ice, since heat costs them more |

- **To repeat a batch, stop at a reading.** Smiths who only pull a fixed number of times
  differ by up to half, because small differences in heat change when they can pull.
  Copying another smith's casts blindly often melts the lump.

- A pull gathers mana and makes none. With no loose mana around, nothing weaves in. One
  short jump leaves enough.
- The place matters. A calm spot keeps the gathered mana, a strong natural current
  blows it away.
- A pull warms the plate at first and cools it later. Pulling without looking melts the
  lump again, and it forgets its mana.
- Keeping it hotter sorts the metal better but leaves less time to pull.

The trial found four faults, all fixed:

- With two pulls at once, the second got a box of points a few ticks later and took over
  mana already at full speed. Mana now gathers a new force's speed over about a second
  with or without points. The sweep rate of heat went from 25 to 30 to keep the cold ring
  around a pull as it was.
- Heat swept up by every pull in the dimension went to the one brightest ball. Each pull
  now keeps its own.
- The invisible block that makes dense mana shine counted as an obstacle. Metal did not
  melt there, and lights, pulses and creations were refused.
- A dimension follows at most 4,096 cubes of loose mana. Once they were all taken by old
  spills of about 45 mana or more, a new spill stayed where it fell as a dense ball. Room
  is now made when an old pocket holds less than half of what the spill does. About 70
  long jumps whose mana nobody gathers could fill a dimension that far.

Four pulls at once cost a median 7.5 ms a tick on NixOS while they gather speed and 7.0
once settled. The tick may take 50.

In a separate GameTest that keeps the mana dense, metal reached a grain of 0.30. The same
warmth without mana gave none. A bond of 0.68 raised openness from 0.53 to 0.69 for its owner
and lowered it to 0.26 for others.

All amounts are provisional.

### What turns into what

Heat, light and motion are counted in one unit, and one base mana buys at most one.
`ConversionLoopTest` runs 400 random chains of 60 conversions on one rig, and none ever
holds more than was paid for. The Master Book lists the rates under "Energy / rates of
exchange".

| From | To | Rate |
| --- | --- | --- |
| Mana | heat, light or motion | 1 for 1 |
| Heat above 256 | light | 1 for 1 |
| Heat above 256 | motion | 3 for 4 |
| Motion | heat | 3 for 4 |
| Light on a block | heat | all on black, none on white |
| Mana that shines away | half light, half heat | 1 for 1 |
| Mana lost in a conduit | heat | 1 for 1 |
| Heat, light or motion | mana | never |

- Heat turned into motion and back keeps at most 9 parts of 16.
- A Pump moves 4 heat for 1 mana. It only borrows: the place it came from is that much
  colder until its surroundings warm it by one heat a second.
- Mana moves freely through air. Through a block its [heat and material](#heat-as-a-valve-for-mana)
  decide, and a sealed wall gives way only [above its limit](#walls-that-give-way).

The rates are provisional until Ian has played with them.

### Heat as a valve for mana

Heat now changes how easily loose mana and the ley current cross a solid block.
Openness is the material's own value times heat over the natural 256, and at most
1. Air stays open and sealed blocks stay sealed. Ordinary ground behaves as
before.

Materials differ too. At natural heat gold is fully open, copper 0.75, stone and
wood 0.5, iron and diamond 0.25, netherite 0.125 and obsidian 0. The Resonance
Lens now reads out how a block treats mana beside heat and light.

The law runs both ways. Dense mana warms the wall that holds it, and the warm
wall then lets more of it go.

One copper block plugs a hole in an obsidian dam beside 2,000 loose mana. A
survival player changes the plug's heat with paid spells, chilling it with two
Pumps and warming it with two Heats. Since the [heat law](#one-physics-for-light-heat-matter-and-faults-2026-12-24)
two such Pumps only bring it to half the heat of its surroundings, which halves the leak. Each
further one does less. Mana that would cross in two minutes at each heat:

| Plug's heat | Openness | Mana across |
| ---: | ---: | ---: |
| 0 | 0 | 0 |
| 256 (natural) | 0.75 | 42.9 |
| 512 | 1 | 56.9 |

The plug drifts back to its natural heat by one a second, so a frozen dam needs
upkeep. Goggles show the current that these openings let through.

### Walls that give way

Ian approved a limit for sealed walls on December 23. A wall holds a difference in
mana a block between its two sides. Past that the excess seeps straight through.
Nothing breaks, nothing stays inside, and it shuts again at the same limit
(`core/physics/ManaSeam.java`).

| Block in the wall | Adds, in mana a block | Shuts by itself |
| --- | ---: | --- |
| Obsidian, crying obsidian | 16 | yes |
| Diamond | 64 | no, it lines a sealed wall |
| Netherite | 256 | no, it lines a sealed wall |
| Bedrock, reinforced deepslate, Resonant Vault | never gives way | yes |

- Every block in a straight line through the wall adds its own, so thickness
  counts. More than seven in a line never give way.
- Heat loosens a wall and cold tightens it, up to four times. A ball that warms
  its wall presses harder on a weaker one.
- The dam trials above used about 4 mana a block, so ordinary dams stay sealed.
  A paid ball reaches 35 to 70.
- Seepage shows as motes and a low hum where it comes out. The Resonance Lens
  reads a wall's limit and what presses on it.
- The regional ley current never crosses a sealed wall, however full it is.
- Packs can change the block tags `mana_sealed` and `mana_unyielding`.

A survival player's paid ball on one layer of obsidian, on NixOS:

| Floor | Limit | Highest pressure | Seeping, a second | Mana found below |
| --- | ---: | ---: | ---: | ---: |
| Obsidian | 14 | 113 | 82 | 234 |
| Obsidian over netherite | 268 | 186 | 0 | 0 |

No block broke and both shut again when the pull ended. A sealed room with 4,000
loose mana read 7.8 of 16 on the lens and held. With far more it seeped at about 40.

A new wall can take up to ten seconds to count for the natural current, because the
current's way around blocks is remembered that long. Until then a little can drift
through where the wall now stands. The lee of a dam also fills to about 64 a cube
from around its edges, since thinner mana does not even out.

All amounts are provisional.

### Five devices from one rig

Three copper plates, a relay on the middle one and a full crystal beside it
become five different devices by changing only the circle. Each ran on
redstone with its owner offline, and the crystal paid for every cast:

| Device | Circle | Casts | Mana spent | Result |
| --- | --- | ---: | ---: | --- |
| Refrigerator | Link 6, Above 156, Pump 80, Link 5, Conduct 48 | 4 | 396 | water froze |
| Thermostat | Below 290, Heat 22 | 4 | 98 | held 300 |
| Furnace | Heat 128, Link 6, Pump 128 | 4 | 653 | raw iron became an ingot |
| Lamp | Heat 64, Radiate 40 | 1 | 86.5 | a level 15 light |
| Lift | Heat 32, Body 3, Axis 2, Drive 16 | 1 | 36 | a pig rose |

Mana drawn equals mana spent, plus what the relay still holds. No game code
names any of these devices. A linked relay could not smelt its owner's items
before, because it only accepted items it had dropped itself. It now accepts
its owner's.

### One spell on two pages

The same iron was smelted by one circle, then by two circles on separate
relays with nothing between them but copper. Heat arriving in the second
page's plate is both its signal and its supply. No link feature was added.

| Arrangement | Smelted | Ticks | Casts | Mana |
| --- | --- | ---: | ---: | ---: |
| One page: Heat 128, Link 6, Span 2, Pump 128 | yes | 43 | 2 | 330 |
| Two pages: Heat 128, Link 6, Conduct 128, then Above 300, Link 6, Pump 96 | yes | 73 | 6 | 721 |
| Second page removed | no | 300 | 6 | 788 |
| First page removed | no | 300 | 7 | 763 |

The split spell pays for its link in mana and delay. A missing page stops only
its own part: without the second, heat piles up in the first plate. A page
that keeps checking a closed gate still pays for each check.

### Circles inside circles

The editor's Nested circle entry copies the design in a held spellbook or
scroll into one position of a larger circle. The copy runs as if its sigils
had been written there, so nothing about it is special to the engine. On
Hermes the same smelting spell was cast flat, nested once and nested twice.
All three took 43 ticks, 330 mana and 2 casts and left the plates at 256, 288
and 344 heat.

- Loops, jumps and branch labels stay inside their own copy. Variables and the
  stack are shared, which is how a component takes input and returns output.
- All levels share one lifetime (1,200 ticks) and one budget of 10,000
  instructions.
- Each level is drawn finer than the last. A position narrower than 1/256 of
  the page radius is refused, and a page holds at most 1,024 strokes. A 3 by 8
  page has room for two levels inside it. Both limits are provisional.
- Shift+click a nested circle, or run `/vectorregnum circle open <ring> <slot>`,
  to make it the draft.

Inspected: the editor and step list in `hermes-window-20261222T141514Z.png`, the
nested cast in `141810Z` and the opened component in `141833Z`.

### More pages

The page chain was extended to five relays. Each extra page pays for its own
link and adds delay:

| Pages | Ticks | Casts | Mana |
| ---: | ---: | ---: | ---: |
| 1 | 43 | 2 | 330 |
| 2 | 73 | 6 | 721 |
| 3 | 102 | 11 | 1,397 |
| 4 | 103 | 16 | 1,833 |
| 5 | 132 | 23 | 2,837 |
| 2, placed last page first | 102 | 8 | 961 |
| 5, placed last page first | 192 | 34 | 3,840 |

At first, three to five pages all finished together. Relays ran in the order
they were built, so heat could cross any number of pages in one tick. Heat that
arrives on a block now cannot leave it until the next tick, and a cast that
would send it on waits that one tick. Placement still changes the timing by a
pulse or two, but no longer removes the delay.

**Thirty pages.** `ThirtyPagesGameTests` splits one smelting spell over 30 relays.
Four branches make heat and pass it along copper, and a trunk gathers them at one
outlet. Each page has its own crystal.

| Pages | Smelted | Ticks | Casts |
| --- | --- | ---: | ---: |
| All 30 | yes | 144 | 150 |
| One page of the second branch removed | yes | 144 | 145 |

Without the page, only its branch goes cold (256, against 328 beside it). One
crystal cannot feed them all. Mana drawn from afar mostly spills, so most pages sat
idle until each had its own source.

**Relays share the server fairly.** Building this showed that one owner's relays
could take all 32 cast slots and lock out everyone casting by hand. Relays that
were turned away also asked again in the same order, so some never ran.

- Relays with their own source may use 24 of the 32 slots and 96 of the 128 starts a
  second. One owner's relays may use 16 slots.
- A relay without room keeps its place in the queue. One that has room goes ahead.
- During the trial a second player cast by hand throughout and was never refused.

### Heat routes

One spell, HEAT 128 then PUMP 128, over routes that differ in one thing. Every
cast in a series delivers the same share.

| Route | Heat arriving per cast | Mana for 4 casts |
| --- | ---: | ---: |
| Copper, length 1 | 160 | 656 |
| Copper, length 2 | 144 | 660 |
| Copper, length 3 | 130 | 664 |
| Copper, length 5 | 108 | 672 |
| Copper, length 3, channel width 1 | 17 | 671 |
| Copper, length 3, channel width 4 | 65 | 683 |
| Gold, length 3 | 153 | 664 |

A single route still crosses its whole span in one tick, whatever its length.

### Light that warms what it hits

A beam used to vanish at a wall except for its lamp. The solid block that stops
it now keeps part of the light as heat, by how dark the block is on a map, and
scatters the rest into the lamp. Beams and collimated waste heat follow the same
rule. One 100-unit beam, with 97 units arriving:

| Block | Kept as heat | Scattered |
| --- | ---: | ---: |
| Black concrete | 87 | 10 |
| Copper | 41 | 56 |
| Snow | 0 | 97 |

This gives pages a link other than touching metal. The first page collimates
its waste heat upward through four blocks of open air and the second pumps heat
only when its own plate is warm. No link feature was added.

| Block that receives the light | Smelted | Ticks | Beams | Pumps |
| --- | --- | ---: | ---: | ---: |
| Netherite | yes | 73 | 3 | 3 |
| Copper | no | 600 | 4 | 2 |
| Copper, with snow in the path | no | 600 | 4 | 0 |

Copper scatters more than half the light, so a full crystal runs out first.
Lamps on stone are now shorter: 35 arriving units give 160 ticks, not 350. The
Light Station's stops are quartz so its three lanes keep their old times. The
Resonance Lens says whether a block absorbs, partly keeps or scatters a beam.

### Light and dense mana

Mana shines when it is dense, and it now takes up light by the same measure.
Along one block holding *m* mana a beam keeps e<sup>−(m / 32)²</sup> of its light.

| Mana in the block | 2 | 16 | 32 | 64 |
| --- | ---: | ---: | ---: | ---: |
| Light that gets through | over 99% | 78% | 37% | 2% |

So an ordinary haze is clear, and a ball held by a pull is a shutter. A weak
field can cut a strong beam, or the light link between two pages. No rule for
either was added.

The light becomes heat, one per unit, and leaves with the mana's own heat. It
never becomes mana, because pumped heat costs a quarter of a mana per unit and
would then make mana from nothing.

A paid 200-unit beam at black concrete warmed it from 256 to 425. With 60 mana a
block in between, mana took 196 units and the target stayed cold. Seen on
Hermes, with the same tablet: the free beam in
`visual-evidence/hermes-window-20261222T213103Z.png` and the one that ends in
dense mana in `213129Z`.

Before this, the invisible block that carries the ball's glow stopped every beam
like a wall. It no longer does.

### Steps of the survival arc

The advancement tab now goes past the first spells. Each new step counts only the
finished act, and none of them unlocks anything:

| Step | Counts when |
| --- | --- |
| Stir the Air | a paid field has moved loose mana |
| Wind It In | the player holds mana thread |
| Good as Carved | the player has mended a broken tablet |
| Two Metals, One Ingot | the player holds an alloy |
| Many Hands | a ritual paid by two or more players has succeeded |

Every step hangs from the same first one, "Meet a Source". Seen on Hermes:
`visual-evidence/hermes-window-20261222T213203Z.png`. Nobody new to the mod has
followed them yet.

### The width of the rim

A page can now be redrawn from 1 to 16 rings and 1 to 64 slots, with the small
− and + buttons in the editor or `/vectorregnum circle size <rings> <slots>`.
It never shrinks over a written sigil.

The size has one physical effect. All of a spell's mana enters through its
outer ring, 8 mana per slot per tick. A cast that needs longer than its quoted
wind-up waits until the mana is through. The price and the result do not change.
One 575.5-mana beam, cast from three pages:

| Slots on the outer ring | Wind-up in ticks |
| ---: | ---: |
| 2 | 36 |
| 8 | 21 |
| 64 | 21 |

Only expensive spells notice. An eight-block jump takes about 49 ticks on an
ordinary eight-slot page and about 25 on sixteen. Curated library spells have no
page and no limit.

In the editor, written slots are now solid and empty ones are open frames. The
frame under the cursor marks the one slot a click takes, even on a crowded page.

### Breaks and balance

Two more properties of the drawn circle now matter. The amounts are provisional.

**Breaks.** An empty slot between two sigils of one ring is a break, and 1/32 of
the passing mana escapes there. The caster or source pays for it, and it stays
around the caster or device as loose mana. The spell gets its full amount. Empty
slots before the first sigil or after the last are not breaks, so every starter
page keeps its price. With three breaks, a 575.5-mana beam cost 633.0 and
57.5 loose mana appeared.

**Balance.** Sigils on opposite sides steady the page. A perfectly balanced one
halves its instability, which shortens the channel lock after a fault.

A ring that is exactly full has neither problem, so it pays to size the page to
the spell. The editor marks each break with a drop.

### Mana thread

Ian's decision: mana thread is made by focusing mana into string, from a real
store. The amounts below are provisional.

- Use string on a mana crystal or reservoir. The store gives 100 mana. The
  strand holds 75 and 25 escapes as loose mana beside the store.
- String lying where a paid field has focused loose mana also winds, one strand
  a second, taking 75 from what is there. A field that pushes mana away winds
  nothing.
- Hold a damaged tablet and a strand in your two hands and use. One strand is
  consumed. The tablet keeps its spell and its count of casts.
- A strand that burns, despawns or falls into the void frees its 75 mana.

The sprite is flat, like vanilla string: a skein wound in a figure eight, pale
string outside and violet mana inside, with a copper tie and one loose glowing
end. `scripts/art/mana-thread.js` draws it. Seen in a frame, in hand, dropped
and in the inventory (`hermes-window-20261222T172249Z.png` and `172252Z`).

### Quantum sigils

A quantum sigil is one gate, open or shut. An open gate passes one quantum,
1/1024 mana. A sigil that uses 16 mana is an arrangement of 16,384 gates, so
nobody lays them by hand. There is no item, editor mark or recipe for them.

All gates of a cast open on one signal, and only when each has its quantum. The
game adds them up in one step. A test compares that sum with opening every gate
in turn: same mana, same time, same failure. The Resonance Lens on a planted
tablet or engraving reads, for example, "Up close the lines are 4,313 tiny gates,
each open or shut" (`hermes-window-20261222T172912Z.png`). The Master Book
explains the layer.

### Loops over chosen creatures

A loop over an entity selection was always refused because its size is unknown
until the cast. It is now checked up to the declared limit, so a player's spell
can act on each selected creature in turn.

### A refund that no longer fits

Refilling a player's mana while their cast still held some stopped the server:
the refund did not fit and an error was thrown on every tick. A refund now
fills the channel and spills the rest where the player stands, with a message.
Rituals and crash refunds do the same. The scene that crashed the server now
ends with "5 returned mana spilled here". Refills are a development command, so
ordinary players are unlikely to have met this.

### Two opposing fields seen with field sight

Two paid fields of radius 6 push toward each other from anchors seven blocks
apart. Field sight shows both, with a clear gap between them where they cancel.
When one expires, the other's lines spread across the gap. With sight off
nothing is drawn.

| View | Inspected image |
| --- | --- |
| Day and night, Veil | `hermes-window-20261222T144103Z.png`, `144131Z` |
| Day and night, reduced motion and photosensitive mode | `144223Z`, `144247Z` |
| Day and night, without Veil | `144603Z`, `144629Z` |
| Sight off | `143020Z` |

Lines used to go to the nearest field first, so standing nearer one field could
leave the other with a single line. Overlapping fields now take turns. Reduced
effects draw eight lines that never move. They were nearly invisible, and since
alpha 3 they are wider and stronger: `hermes-window-20261223T041152Z.png` by day
and `041211Z` by night. The eight-field limit in a crowd is covered by a GameTest, not by a
crowded client. Turning photosensitive mode off does not bring back the
flash, colour and camera levels it lowered.

### Hearing a natural current

The mod can play one to a player without Goggles. On Hermes a test placed a survival
player in a natural current strong enough to hear. The ordinary timer sent one
cue after 75 seconds and the game's own recording holds it: 0.4 seconds at
-62 dBFS. That is about 30 dB quieter than the player landing on the ground,
and rain covers it completely. The clip is
`visual-evidence/natural-hearing/cue.wav`, with a landing after it in
`cue-then-landing.wav`. Nobody has listened for it unprompted yet.

A pure survey of 2,000 random places on open level ground finds 28% where a
current can be heard. A player who wanders gets a cue about every five
minutes on average.

### A lasting-effect limit that never freed itself

A world allows 1,024 lasting effects at once. An effect on a player who logged
off kept its place for up to an hour, and one in an unloaded chunk kept it for
good, so a long-running server could have stopped accepting lasting spells.
The GameTest world reached that point by itself. Effects now leave the list
when their time is up, without loading the chunk, and that full world cleared
itself on the next start.

### Redstone gate

A redstone signal closes a conduit and darkens it. The signal costs no mana.
One lever controlled every case, through two runed conduits:

| Source charge | Drawn when opened | Delivered | Lost |
| ---: | ---: | ---: | ---: |
| 0 | 0 | 0 | 0 |
| 100 | 100 | 95 | 5 |
| 400 | 400 | 380 | 20 |
| 800 | 800 | 760 | 40 |
| 800, disconnected | 0 | 0 | 0 |

On Hermes a hand-flipped lever took the cell from 0 to 760:
`hermes-window-20261222T075056Z.png` and `075111Z`. A fuller
source now pushes harder: a node with three of its eight charges sends
mana at three eighths of the conduit's rate. The same share arrives at every
rate, for every tier and element, so existing networks only fill more
slowly near the end of a node.
Existing networks that touch redstone will now close.

Development JAR `a99d054c672caaecd57e08679439bfa5eb31642ebaaa94dbec83cc38ad8717cf`
held the work up to this point, before the changes to flow and crops. It
passed 757 Java tests with zero skips and all 393 required GameTests twice.

### One supply through every store

A GameTest follows 200 mana from a crystal through a conduit into a vial, into
the vial as an item, through a save of that item, into the air when lava destroys
it, into a caster who gathers it, into a cast, and back to the air. It adds up
every store each tick, burned mana included.

| Where it went | Mana |
| --- | ---: |
| Heat in the conduit | 40 |
| Kept by the spell | 68 |
| Returned to the air as heat the current could not make | 12 |
| Still in the air or with the caster | 80 |

No tick made mana, and 40 was the only loss before the cast. Unloading, a cut
route and a claim that changes during a cast have their own tests in
`ConservedSupplyPaidSpellGameTests`. Restarts have theirs in the device, tablet
and multiplayer scripts.

### Warm conduits

On December 23, Ian approved lossy conduits warming in ordinary worlds at one
heat per mana lost. `ConduitHeat` replaces the opt-in trial.

- The loss is shared evenly between the conduits the charge crossed, in whole
  units. The odd units move along the route so they don't pile up in one place.
- A store beside its crystal has no conduit and warms itself.
- Heat that finds no loaded conduit with room stays at the store as loose mana.
- The heat has no owner, so it cools in place and never spreads or reacts.
  It takes no new places once 3,072 of a dimension's 4,096 hold heat, which
  leaves the rest for casts.
- The route is saved with the charge, so a reload keeps its heat.

A player reads the warmth by sneak-using an amethyst shard on a conduit.

On Hermes, three raw conduits took 40 heat from 200 mana, runed ones took 10
and resonant ones none. After more flow a raw conduit read well above normal on
the shard's dial while a resonant one stayed at normal:
`visual-evidence/warm-conduits.png`, from `hermes-window-20261223T061854Z.png`
and `061911Z`. `ConduitHeatGameTests` covers the even split, a save in the middle
of a charge, a store beside its crystal and a full conduit.

### Ground over a ley

On December 23, Ian approved strong natural currents warming the ground, so that a
ley can be found without Goggles. `GroundHeat` holds the law and `LeyWarmth` applies
it to open ground within six blocks of a player.

- **Law.** A block turns 25 × current² × open × (1 − open) into heat each second and
  loses 1. A sealed or frozen block carries nothing and gold resists nothing, so
  both stay cool. Warm ground opens up, so it settles by itself.
- **Where.** Warming starts at a current of 0.40. About a quarter of the land gets
  there, in stretches some 70 blocks wide and 290 apart. Dirt and stone settle at
  about 330 to 380 heat, against 256 elsewhere. Contact burns start at 512.
- **How a player notices.** Sneak-use an amethyst shard on the ground. About once a
  second a faint wisp of steam rises from a warm block nearby.
- **Who pays.** The ley pays one mana for each heat, and the saved ledger counts it.
  The heat in the test floor matched the ledger exactly.
- **Limits.** Cooled ground gets at most 1.3 heat a second from the ley. Warm ground
  uses at most 1,536 of a dimension's 4,096 warm places. Ground nobody has seen
  before starts at its settled warmth.
- **Off switch.** `world.ley_warms_ground` in the server config. `LeyWarmthGameTests.theSwitchStopsTheWarming`
  turns it off and on again.

Tests found two faults before this was finished:

- The first version used the current that is left after the ground has slowed it.
  On real land that is 0.22 to 0.37 even over a strong ley, so nothing would have
  warmed. It now uses what drives the current, which still falls to zero behind a dam.
- Cast heat spreads until it fades. The ley kept feeding it, so chilling one block
  slowly drained the whole patch. Heat that a ley sustains now counts as nobody's
  and stays in place.

Checked on NixOS: `LeyWarmthGameTests` passed in seven random worlds in a row. It covers
strong against weak ground, gold, obsidian, covered ground, saving, a chilled block,
rain against a roof, and an obsidian box that lets the ground inside go cool. In a
generated world the strong places on land warmed, the weak ones and open water did
not, and one player cost under 0.05 ms a second. Newly reached ground takes six to
eight seconds to be worked out, so the blocks 24 ahead are asked for early. With warmth
switched on in every GameTest, two older tests that expect exactly 256 heat failed
where they happened to stand on a ley. It is off in the other tests for that reason.

A hidden client shows the shard's dial at rest on weak ground and warm over a ley:
`visual-evidence/ley-warmth.png`. The wisp is in
`visual-evidence/nixos-ley-warmth-20261223/3-wisp.png`, partly behind grass. Nobody
has yet found a ley this way unprompted.

### Cues wait for the effect

A spell's wind-up, aiming and waiting are shown as they happen. The cues that say
something was done used to go out when the spell reached that step, before the
server carried it out. A jump blocked at the last moment still showed a jump.

`CueHold` now keeps those cues until the cast has settled. A refused cast shows
none of them. A finished jump shows its arrival at the landing instead of where
the caster stood. Pushes from low-level programs wait for the server to check the
tick they belong to.

`SettledCueGameTests` reads the packets a client gets for a clear jump and for one
blocked during the wind-up. The same two jumps are in
`visual-evidence/settled-jump-cues.png`, from `hermes-window-20261223T065229Z.png`
and `065252Z`.

### Your own spell in a crowd

The server sent at most 256 cues a tick for all worlds together, first come, first
served. In a trial with 20 people casting long heat routes in the same tick, the
last four saw nothing of their own spells. Clients had the same fault: a full list
dropped its oldest cue, however close it was.

- Each player now has their own limit of 256 cues a tick and gets the nearest. What
  one busy place shows no longer uses up another's share.
- Every list on the client keeps the nearest cues and drops the farthest: heat
  links, motion trails, beams, impacts, spell cues, and Veil's lights and particles.
- What a mage senses, and a preview they ask for, are always sent.

`CrowdGameTests` has 20 people side by side and one 600 blocks away. All 21 now get
every link of their own route, and no server tick took longer than 7 ms. On Hermes, a
player's route stayed whole while 12 relays fired beside it:
`visual-evidence/crowd-own-spell.png`, from `hermes-window-20261223T082118Z.png` and
`082130Z`. No crowd of real people has tried it.

### Conversion waste

A mana-coupled heat cast charges for all of its heat, but the current decides
how much of it is made. The rest used to vanish. It now stays at the focus as
loose mana, one per heat and never more than that share of the mana paid. Four
coupled casts left 30, 34, 22 and 38; uncoupled casts left nothing.

### A real companion mod

The released `regnum-progression-0.1.0.jar` now runs against this build in its
own trial, `scripts/hermes-companion-trial.sh`. A survival Mage casts a paid
beam, earns XP, prepares that spell and casts it again.

| | Mana | Wind-up in ticks | Instability |
|---|---|---|---|
| Before preparing | 575.5 | 21.0 | 1.92 |
| Prepared | 489.2 | 16.8 | 1.64 |

The smaller cost is what the second cast really paid. An unprepared spell keeps
its full cost, a faith discounts only its own element, and a summoner reads the
player's real mana capacity.

The trial exposed a bug. Events named the spell `lamp_beam`, but cost providers
received `vector_regnum:lamp_beam`, so prepared spells never got their discount.
Both now use one ID. The `0.1.0-alpha.2` candidate was built before this fix.
Combat, Origins and World Story contain no code to test against yet.

### Tablet trial fault

`hermes-tablet-restart.sh` failed on three of about 20 runs. One player left
the tablet and another arrived two ticks later, and the chunk sometimes
reloaded in between. The cast was refunded, which is right, but the trial
expected it to finish. It now waits until the tablet has stayed loaded for 20
checks, and the 22 runs since have passed. The server log now names the
outcome and reason of every cast that does not succeed.

### A circle drawn in lines (2026-12-23)

A drawn circle shows more of itself: circles inside it, cyan mana leaving where the
path crosses an empty position, and gold on the rim as the cast nears what the rim
can carry. Without Veil these are particles, and that look is finished: Ian only wants
it readable. With Veil, `ClientDrawnCircles` draws the page as exact curves in a shader:

- The grimoire's own sigil marks, written stroke by stroke in casting order. An edit
  writes only what is new. Mana runs along the path in the same order, dimmer after
  each break, and a seal lights up as it passes.
- 120 fine teeth around the rim, as many of them gold as the share of its limit the
  cast needs. The circle throws its light on flat ground up to five blocks away.
- The server sends the real page (sigil names, nested pages up to three deep, at most
  256 sigils), so nothing is made up. Drawing breaks off at eight circles, nearest first.
- It is drawn after the level, so shader packs neither hide nor recolor it. If the
  shader fails, or quality is Minimal, the particles draw the circle instead. Tried on NixOS on December 24 with a
  resource pack that breaks the circle's shader and one of the effects': the log names both, and circle, bolts and hits
  are drawn with particles (`visual-evidence/nixos-broken-shader-20261224/`).
- Reduced motion shows the finished circle, still and without motes. Photosensitive
  mode dims it and leaves out the bright pen.

| Hermes, Intel UHD 770, 1920x1080 | Graphics card | Processor |
| --- | ---: | ---: |
| One circle, Veil only, 60 fps cap | 2.3 to 4.6 ms | 0.07 ms |
| One circle, Evo Era shaders, about 31 ms a frame | 0.5 to 1.8 ms | 0.1 ms |
| Eight circles in view, Evo Era shaders | 4.6 ms | 0.3 to 0.4 ms |

The first row is higher because an idle graphics chip clocks down. Not measured on a
dedicated card. Development builds log these times while a circle is drawn.
Pictures from before and after and a clip are in
`visual-evidence/priority33-veil-circle-20261223/`; names with `evo` are from Hermes
with the Evo Era shaders, the rest from the hidden client on NixOS. The scene is
`dev/scenes/priority33-veil-circle`. A second test client saw a caster's circle while
step 4 was filmed. Two people have not looked at one together yet.

### Casts drawn in shapes (2026-12-23)

Step 1 of the [order Ian agreed to](#next-priorities-canonical-order). With Veil, a cast is drawn from
start to end by `ClientCasts` and `CastForms`, and two shaders paint it:

- **Wind-up.** Mana runs from the caster to the hand and gathers there for exactly as
  long as the cast takes. It grows with the mana that was reserved.
- **Release, flight, strike.** The bolt runs to the point the spell really hit. Lightning
  and light are there at once, the rest take the 4 to 7 ticks they took before. A cast
  that loses its target shows its mana running back, a failed one breaks apart.
- **Each element has a shape and a motion of its own.** Fire licks and trails smoke, ice
  grows needles that hang and drop, water runs in beads and bursts in a crown, stone is
  lifted in pieces, lightning forks, space folds a net around a hole into the stars.
- **Everybody near sees it.** Strikes used to be sent to the caster only. Players within
  64 blocks with a clear view get them now, and nothing about hidden targets.
- Bounded at 16 casts, 16 strikes, 4,096 quads and 8 lights in one pass, nearest first.

| Hermes, Intel UHD 770, 1920x1080, one caster | Graphics card | Processor |
| --- | ---: | ---: |
| Casts, Evo Era shaders, 28 to 30 fps | 0.6 to 1.4 ms | 0.3 to 0.6 ms |
| Casts, Veil only, steady 60 fps, chip clocked down | 3 to 4.7 ms | 0.3 to 0.4 ms |

NixOS passed 929 Java tests and all 518 GameTests. Two of the GameTests check who is told
about a cast, also behind a wall and with an older client. Pictures and two clips are in
`visual-evidence/priority33-veil-casts-20261223/`, taken on Hermes, and the scene is
`dev/scenes/priority33-veil-casts`. Reduced motion with photosensitive mode, and the
particles without Veil, were looked at there too.

Not covered: a second real player's view, a dedicated graphics card. Many casters at once
were [measured later](#what-a-crowd-costs-to-draw-2026-12-24). Void, air, time, light, dark, nature and sound
cannot be written into a damage circle, so their casts were only seen in an offline preview.

### Links and beams drawn in shapes (2026-12-23)

Step 2 of the same order. With Veil, whatever joins two places is drawn by `ClientLinks`
and `LinkForms`, from what the server says really happened:

- **Teleport.** A door closes where the caster stood, another opens where they arrive and
  a net spreads on the ground there. A folded thread shows which way they went.
- **One spell, many bodies.** Storm Arc and Chain Ice reach every body they hit from the
  hand, each on a way of its own. Nothing jumps from body to body, because the spells
  don't do that. Tidal Prison ends in a hold and has no strike, as it does no damage.
- **Tethers.** Move-toward, keep-distance and follow-path show a braided line between the
  body and what holds it, with an open ring on the body. It pulls inward or pushes outward,
  as the force does, and is gone about half a second after the force ends.
- **Pushes** are an arrow in the direction and strength of the real push.
- **Beams of light** have a core, dust in the air and a star at every mirror or glass
  surface that turns them. **Heat and cold** run along the path in beads or splinters.
- Bystanders are told only about bodies they can see, and nothing about a caster they
  can't see. Older clients keep the particles.
- With Veil, no spell cue uses the old cube particles or floating glyphs now, except in
  Ponder diagrams. Steam, drips, loose mana and warm ground have first shapes; step 5
  refines them. Cues that only told how the program went on, at the caster's eye, are gone.

| Hermes, 1920x1080, one caster | Graphics card | Processor |
| --- | ---: | ---: |
| Links and beams, Evo Era shaders, 24 to 28 fps | 1.1 to 2.8 ms | 0.6 to 1.2 ms |
| Links and beams, Veil only, steady 60 fps, chip clocked down | 2.4 to 5.3 ms | 0.3 to 0.6 ms |

NixOS passed 938 Java tests and all 523 GameTests. Five of those cover who is told about a
strike, a jump, a prison and the two holds. Pictures, sheets and three clips (Veil, Evo Era,
reduced motion with photosensitive mode) are in `visual-evidence/priority33-veil-links-20261223/`:
stills named `veil` from the hidden client on NixOS, clips and `evo` stills from Hermes. The
scene is `dev/scenes/priority33-veil-links`.

Not covered: a second real player's view, a dedicated graphics card. Many links at once were
[measured later](#what-a-crowd-costs-to-draw-2026-12-24). The restart checks have passed since.

### Rings drawn in shapes (2026-12-23)

Step 3 of the same order. Whatever a spell keeps up on a body or around a place is told by
`SpellAuras` and, with Veil, drawn by `ClientRings` and `RingForms`:

- **Slowed bodies** carry a band of the spell's element around their legs: a rope of water,
  a crown of ice. It wears thin as the time runs out and goes when the effect does.
- **A barrier** is a shell of plates close to the body, because it protects only its caster
  and not an area. A blow lights the side it came from. The owner sees plates break as it
  soaks up damage. Others see only whether it still holds. In first person the view stays
  free, with a faint hoop at the feet.
- **Featherfall** shows air streaming past while the caster sinks, and a few leaves on the ground.
- **An ice nova** marks its real edge on the ground at once, fills up while it waits and then
  goes off. The old ring grew for four seconds and never showed the moment it struck.
- **A counterfield** shows its owner, and nobody else, how far they can walk before it ends.
- **Forced attention** has an eye on the side the target is pulled toward. No sigil or
  library spell uses it now, so only the offline preview and a GameTest have shown it.
- The marks end with the effect itself: milk, death and refunds all count. Nobody hears of
  a body they can't see. Vanilla potion swirls of the same effect are left out on clients
  that draw the ring, and stay for everybody else.

| Hermes, 1920x1080, one caster | Graphics card | Processor |
| --- | ---: | ---: |
| Rings, Evo Era shaders, 26 to 30 fps | 1.1 to 2.3 ms | 0.5 to 1.2 ms |
| Counterfield edge across the whole screen, Evo Era shaders | 2.3 to 4.3 ms | 0.3 to 0.6 ms |
| Rings, Veil only, steady 60 fps, chip clocked down | 3.7 to 6.7 ms | 0.3 to 0.5 ms |

NixOS passed the Java tests and all 529 GameTests, six of them new: who is told of a
barrier, a slow, a reach and a gaze, and when it ends. Test scenes can now have a second
player, so the barrier, featherfall and the nova were also seen by somebody other than the
caster. Pictures, sheets and three clips are in
`visual-evidence/priority33-veil-rings-20261223/`; `veil` stills are from NixOS, clips and
`evo` stills from Hermes. The scene is `dev/scenes/priority33-veil-rings`.

Not covered: a dedicated graphics card. Many barriers at once were
[measured later](#what-a-crowd-costs-to-draw-2026-12-24), and the restart checks have passed since.

### Bursts drawn in shapes (2026-12-23)

Step 4 of the same order. `SpellBursts` tells clients what went off once it has happened,
and `ClientBursts`, `ClientCasts` and `BurstForms` draw it with Veil:

- **Explosions** differ by element: fire rolls and scorches, ice stands up in spears, water
  rises in a wall and falls, lightning forks through the ball, earth cracks and throws dust,
  space folds a grid, raw mana opens a turning sphere. The edge is the real reach.
- **Broken blocks** fall apart inside the outline of exactly the blocks that are gone.
  **Changed blocks** are marked one by one. A block that refused shows nothing.
- **Failed casts** are told apart: a fault breaks the circle in the hand, mana that goes off
  inside the caster stays inside, a loose element runs out in arms, a wild shape lashes out
  in the direction it really took.
- An effect that comes apart while its owner is away falls in on itself. Only the offline
  preview has shown that one.

| Hermes, 1920x1080, one caster | Graphics card | Processor |
| --- | ---: | ---: |
| Bursts, Evo Era shaders, 24 to 28 fps | 1.6 to 4.6 ms | 0.6 to 1.3 ms |
| Bursts, Veil only, steady 60 fps, chip clocked down | 4.6 to 6.5 ms | 0.3 to 0.8 ms |

NixOS passed the Java tests and all 535 GameTests, six of them new. Pictures, sheets and
three clips are in `visual-evidence/priority33-veil-bursts-20261223/`; `veil` stills are from
NixOS, clips and `evo` stills from Hermes. The scene is `dev/scenes/priority33-veil-bursts`.

Explosions now hurt within the same ball that is drawn. It was a box before.

### Nova, barrier and thrown matter from their physics (2026-12-24)

Drawn from what the server simulates, before step 5 of the same order:

| Seen | Comes from |
| --- | --- |
| How far the frost has got, and how thick it is | The share of the nova's cold given off so far, and how long a place has been cold |
| Size of the ice crystals | The water that so much cold can freeze, 64 heat a block |
| A barrier's brightness, thickness and holes | The energy in its pool, and the share that is left |
| Which side of a barrier lights up | Where the blow came from, and how much it took |
| Size of a thrown stone, its speed and arrival | Its mass, and the energy paid for the throw |

An effect used to be drawn by one shader that knew every look, which was slow even where it
drew nothing. `build.gradle` now makes nine smaller ones from the same source, and each
crystal has a small piece of its own. Everything drawn this way got cheaper:

| Hermes, 1920x1080, graphics card | Before | After |
| --- | ---: | ---: |
| Nova at its widest, Evo Era shaders | 17.1 ms | 7.1 ms |
| Nova at its widest, Veil only | 16.0 ms | 9.6 ms |
| Nova with reduced motion | 17 to 20 ms | 9.5 to 11.3 ms |
| Barrier, Veil only | 4.6 to 5.1 ms | 3.8 to 4.0 ms |
| Thrown stone and water, Veil only | 2.3 to 4.2 ms | 2.0 to 3.8 ms |

Pictures, sheets and clips are in `visual-evidence/priority33-physics-looks-20261224/`: stills
from NixOS, clips from Hermes. The scene is `dev/scenes/priority33-physics-looks`.

### Quiet signs drawn in shapes (2026-12-24)

Step 5 of the same order. `ClientSigns`, `ClientMotes` and `MoteForms` draw what happens to
single blocks without a spell's own picture:

- **Loose mana** pressed through a wall glows in the cracks and rises in wisps. More pressure
  makes more of it.
- **Water that boils away** leaves as steam. The puff holds one block of water, and a hiss on a
  wet side is smaller by the heat it carried off.
- **Ice that melts** cracks and drips. **Water that freezes** grows needles from its edge.
- **Cold and warm ground** shows rime or shimmering air, stronger the farther it is from its
  natural heat. Ground over a ley is seen the same way.

The game check found four things, all fixed:

- The frost on new ice was drawn half a block too high.
- Wide wisps folded over themselves and showed hard triangles. A ribbon no longer turns
  tighter than it is wide.
- Several strong beams close together burned the ground white. Light that piles up now grows
  more slowly.
- The star where a beam turns was drawn by the largest shader. With its own it costs a third less.

| Hermes, 1920x1080, one player | Graphics card | Processor |
| --- | ---: | ---: |
| Boiling, melting, freezing, hot copper, Veil only | 2.8 to 4.9 ms | 0.3 to 0.7 ms |
| Every sign side by side, Veil only | 3.0 to 4.6 ms | 0.3 to 0.6 ms |
| Mana through a wall, eight places, Veil only | 4.5 to 6.5 ms | 0.5 to 0.8 ms |
| Boiling to every sign, Evo Era shaders, 22 to 27 fps | 0.5 to 3.2 ms | 0.4 to 1.0 ms |

Pictures, a sheet and clips are in `visual-evidence/priority33-veil-signs-20261224/`: stills
from NixOS, clips from Hermes. The scene is `dev/scenes/priority33-veil-signs`. The Hermes
client plays its own demonstration for about a minute after joining. Wait for its end
before measuring anything.

### Energy pays for everything (2026-12-24)

Ian's rule for the whole mod is in [Emergent Magic](docs/EMERGENT_MAGIC.md#physics-all-the-way-down-and-up).

**Barriers.** Power P holds 6 P² mana, paid one for one, and stops one health of harm for
2.56 of it. The free 40% resistance is gone.

| Base price, before affinity | Before | After |
| --- | --- | --- |
| Aegis Shell | 4.88 mana for 8 health and 40% resistance | 28.75 mana for 9.4 health |
| Stone Aegis | 5.88 mana, the same | 29.75 mana for 9.4 health |
| Saved circle without a power | as above | holds 2.3 health and costs about 6 more |

**Older players.** Player schema 4 marks the one-time upgrade. At the first login stored
capacity is multiplied by three and mana stays. Tests cover an old save, a
second login, a death, players near the maximum, a new player and a real player file on a
disposable server. The 500 that `/vectorregnum mana refill` gives at least can't be told
apart and is raised too. An older JAR would clear the mark, so MIGRATION.md warns against going back.

**Plain cases fixed in the whole-mod check:**

- Reagents and companion modifiers no longer cut the heat, light, motion or pumping work a
  circuit puts out. Heat 256 with every discount cost about 89 mana.
- A push that has already moved a body is not refunded when the cast is then cut off.
- Drawing from a store by hand loses the same share to a wrong channel as every other draw.
- When a cooperative ritual fails, what its copies already pushed or finished stays paid,
  shared as the price was. Everyone's unspent rest comes back, also to someone who left. The
  spent part is saved with the ritual. Old saves have none and refund whole. So does a server
  crash halfway through a ritual.

### One physics for light, heat, matter and faults (2026-12-24)

Ian answered all fourteen questions of the [energy audit](docs/ENERGY_AUDIT.md#ians-decisions).
Everything he approved for building is built and tested. In short, one mana is one heat, 2.56
mana is one health or one point of a block's hardness, and a full lamp is 2 mana a second.

| | Before | Now |
| --- | --- | --- |
| Mage Light, library, 1 minute, before affinity | 82 at level 15 | 61 at level 13. A full lamp 134 |
| Redstone Oracle, 5 s | 8.5 | 14, the same rate as Pulse |
| Excavate | 20 for up to 27 blocks of anything | 112: 25 stone or 27 softer blocks, no obsidian |
| Stoneweave | 30 for any block | 29, nothing harder than 4.5 |
| Pump of 80 between even blocks | moved 80 | moves 62, and 7 at a gap of 650 |
| Launch from 48 units of caught fall | speed 1.5 | 0.5. Lukewarm heat holds little work |
| Smallest fridge that makes ice | 3 pulses of Pump 80 | about 7 of Pump 256, with a sink that sheds heat |
| Crafted crystal node | 800 mana | empty, the ley fills it |

- **Time is paid once**, at 0.025 mana a tick, and only where a spell holds something that
  gives nothing off. Light, signals, slowness, heat and lift are paid by their own energy.
- **Work with nothing to do is loose mana**: a pump at a small gap, a blast at a block that is
  too hard, a lamp with no room.
- **A spell that breaks off** keeps what it had finished and spills the rest. In the trial a
  452-mana circle gave its first push, worth 16, and spilled 436. The fixed 2 to 3 damage is gone.
- **Light needs mana.** Vessels and nodes shine from their store, conduits, relays and tablets
  from what flows through them. Glowstone draws eight times the current of plain ground and
  dims below a current of 0.2 or behind a dam. It needs a mixin. If that fails, glowstone is
  vanilla again. Other vanilla lights are unchanged.
- **Hot metal** has the heat capacity of its metal and cools into the block below, the blocks
  beside it, air and water. Four cold copper or gold ingots need 512 heat to melt, and cold
  netherite has to be warmed first.
  From about 798 K it also glows, in the colour and brightness of its real temperature
  (`core/physics/Incandescence.java`).
- **The glow of a cast** keeps growing with its mana, ever more slowly, because dense mana
  gives off more and more that no eye sees. There is no 200-mana stop any more.
- **Conduits** run by the difference in fullness, so nothing flows from an empty store to a
  full one.

Saved circles, books and tablets load and pay the new price. A saved circle that digs or
changes blocks without a power has 6 mana for it, enough for one stone.

Found on the way: a Lift or Pulse on a block colder than its surroundings stopped the cast
with an engine error in the first draft of this. A test covers it now. Two tests failed in
some places only, because the ley differs from place to place. They follow the law anywhere now.

Looked at in a hidden client on NixOS, scene `dev/scenes/priority33-one-physics`, pictures in
`visual-evidence/nixos-one-physics-20261224/`: lamps at three strengths, crystals and conduits,
glowstone in the open and behind a dam, casts of about 200, 1,000 and 4,800 mana, two hot lumps
and the same two 12 seconds later, and a broken spell with its message.

### Four ways to cast (2026-12-24)

Players choose once between fingers, a hand, a staff and an orb. [One law](docs/EMERGENT_MAGIC.md#what-a-cast-passes-through)
decides what each is good at. Shortest cast in seconds, from the law:

| Mana | Finger | Gold ring | Hand | Gloves | Copper staff | Full orb |
| ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 30 | 0.4 | 0.4 | 1.0 | 1.0 | 1.4 | 1.4 |
| 500 | 5.7 | 0.4 | 1.0 | 1.0 | 1.4 | 1.4 |
| 2,500 | 38 | 8 | 5.5 | 3.0 | 1.4 | 4.3 |

- The question opens at the first cast, with a key, or with `/vectorregnum casting ask`. Whoever
  has not chosen casts by hand. Operators can undo a choice with `casting forget`.
- Staff and orb casters get nothing for free and cannot cast by hand until they hold one. Scrolls and
  tablets work for them. The cosmetic wizard staffs serve as plain wooden ones.
- New items: Casting Ring, Threaded Gloves and Casting Orb, as flat textures. The worn rings have
  [shapes since](#fingers-and-rings-2026-12-24). All four have [models since](docs/ITEM_BLOCK_ART.md#coverage-ledger).
- Arm movements in first and third person, with and without Veil. The finger snaps, then points.
- Jumps by bare hand now take 5 to 11 seconds, because they cost 2,600 to 4,500 mana. That is
  the largest change to old habits and worth a look when Ian plays.
- For Origins and Progression: [the hook](docs/INTEGRATION_API_V1.md#hooks). They still have to use it.

The first films on a small window showed the choice with cut-off, overlapping text. The cards now
measure their text. Where it does not fit, they shrink to names and the text of one stands below.
It was inspected at interface sizes from 320×240 to 960×540 (`dev/scenes/priority34-casting-choice`).

`dev/scenes/priority34-casting-types` films all four from the caster's eyes and from beside them,
at a fifth of the speed. Inspected pictures are in `visual-evidence/nixos-casting-types-20261224/`.
On Hermes the same casts were filmed with Veil, with the Evo Era shader pack and with reduced motion, and
no shader fell back. The films are in `visual-evidence/hermes-casting-types-20261224/`.
Not checked: the sound of the snap by ear, two real people.

### Fingers and rings (2026-12-24)

Ian asked for real fingers in the style of the [Fingers](https://modrinth.com/resourcepack/fingers) pack and two
rings, one plain and one like Gortash's, made by Opus and with the pack's hand if possible.

- **With the pack** (and Entity Model Features) its own fingers are bent. Nothing of it is in this mod,
  because it is All Rights Reserved.
- **Without it** a hand of our own takes the place of the plain arm while somebody casts or wears a ring. It has
  the same proportions, a joint more, and the colours of the player's skin.
- The middle finger presses on the thumb, slaps into the palm at the snap, and then the index finger points.
  An open hand spreads, an orb is cupped and a staff is gripped.
- **Casting Ring:** a band with a lined channel that leads to its amethyst, on the index finger. 1 or 2 ingots.
- **Linked Rings:** four crowned rings, a jewel on the back of the hand and a bracelet, joined by chains. 3 or 4
  ingots, two chains and an amethyst shard. An original design. The chains keep their length and sag towards the ground.
- Both have the colour of their alloy and follow the law that the ring already had, so four ingots carry
  more than two and nothing else sets them apart. The stones shine with the mana that passes.
- The ring is on the hand that casts. With a sword in the main hand, that is the other one.
- An arm that another pack shapes without fingers keeps the painted stripe.

The films showed an older fault. Whatever bends light (warm air, water, bent space) repainted the world without the
effects behind it, so warm air cut a hole into a flame. Effects are now drawn from the farthest to the nearest, and
bending ones see what is already there. On Hermes, at 60 frames a second, the same casts now cost at most 2.3 instead of 1.9 ms
of the graphics card with Evo Era, and 5.8 instead of 5.2 ms with Veil and reduced motion.

`dev/scenes/priority34-fingers` films this close up. Inspected on NixOS: with and without the pack, slim and wide arms,
right- and left-handed, a full and an empty main hand (`visual-evidence/nixos-fingers-20261224/`). Inspected on Hermes
without the pack: Veil, Evo Era and reduced motion, no shader fell back (`visual-evidence/hermes-fingers-20261224/`).
The pack together with Iris and Evo Era was filmed on Hermes: its fingers snap and point, and both rings sit on them
(`visual-evidence/hermes-fingers-pack-iris-20261224/`). An iron chestplate ends above the wrist, so hand, chains and bracelet
stay in view (`visual-evidence/nixos-fingers-armor-20261224/`, without the pack). The sleeves of all three robes end at the
wrist too: one casting way was tried in each (snap, open hand, orb), on an ordinary and a double-size body
(`visual-evidence/nixos-robes-casting-20261224/`).
Not checked: other packs that change player models, armor from other mods that covers the hand.

### Mana in a body (2026-12-24)

Ian chose radiation and burn-off for the most mana, and a mix for casts outside the caster's nature.
[The laws](docs/EMERGENT_MAGIC.md#mana-in-a-body) are built.

| Mana held | Lost a minute | Light around the player | In air |
| ---: | ---: | ---: | --- |
| 1,000 | 1.9 | 4 | nothing |
| 2,000 | 6 | 7 | nothing |
| 5,000 | 54 | 12 | warm, no harm |
| 10,000 | 390 | 15 | burns after about 27 seconds |
| 20,000 | 3,000 | 15 | burns after about 3 seconds |

- Players who had reached 5,000 before shards were tripled now get all 15,000 their shards are worth.
- The most mana one spell can take through a relay stays 5,000, and so does one person's share in a ritual.
- Arcane spells suit nobody fully, so half of their price comes back at everyone. Large gathering
  spells feed their own ball with it.
- After a large cast outside their nature, finger and hand casters wait a little longer for the next
  one, up to a minute in air and six seconds in water. Look at that when Ian plays.
- Forcing every test player to one element at a time (void, time, fire, sound) found tests that
  depended on luck. They now wait for what they measure.

`dev/scenes/priority33-mana-in-a-body` films a player at night with 500, 5,100 and 14,100 mana, who
burns until they stand in water. Inspected pictures are in `visual-evidence/nixos-mana-in-a-body-20261224/`.

### Nothing vanishes, and sound follows energy (2026-12-24)

The last open lines of the [energy audit](docs/ENERGY_AUDIT.md) and of
[what drives each look](docs/SETTLED_PRESENTATION.md#what-drives-each-look) are closed.

| Paid | Used | Comes out as loose mana |
| --- | ---: | ---: |
| Force, 150 | 36 | 114 |
| Thrust, 60 | 40.96 | 19.04 |
| Gravity cut short, 180 | 3.69 | 176.31 |
| Counterfield nobody pushed against, 56 | 0 | 56 |
| Barrier hit once, 54 | 5.12 | 48.88 |

- A push spills where it was sent. A force, barrier or counterfield spills at the caster or
  device that feeds it, also after milk or death.
- `VM_CAPTURE` turns all the motion it takes into heat. It kept three quarters.
- A pump pays for every unit of heat at the middle of its move. The first one between even
  blocks was free. Long chains cost 1 mana more per pump.
- One law sets how loud a spell, boiling water, a quench or a hammer blow is:
  `√(energy / 96)`, at most 2. Weak spells are quieter than before, strong ones louder.
  Nobody has listened to it yet.
- A tether is as tight as the force it applies that tick. It goes slack once the body is where it should be.
- Without Veil, warm ground gives as much steam as its heat allows. It smoked like a boiling pool before. A counterfield
  now has a dotted edge, and a backlash no longer fills the caster's screen with white puffs.

Inspected in `visual-evidence/priority33-energy-looks-20261224/`: links, barriers, thrown matter and the nova with Veil on
NixOS, rings and bursts without Veil on NixOS, and links on Hermes with Veil, Evo Era and reduced motion. No shader fell
back. The pull was only seen on NixOS, because the Hermes scene stands elsewhere and its target point does not move along.

### A giant and a small smith (2026-12-24)

`GoliathSmithGameTests` runs the [smith trial](docs/NEXT_ROADMAP_GATES.md#goliath-smith-and-wizard-gear)
with two connected test players, 3.6 and 1.8 blocks tall. Each melts three copper and one gold with a paid
spell, strikes the lump six times on a cold anvil, quenches it, and makes a hammer and a staff. They
fill the staffs, save and load them, swap them and draw from them.

| | Giant | Small smith | Only quenched, for comparison |
| --- | ---: | ---: | ---: |
| Order of the metal, two batches | 0.80, 0.83 | 0.85, 0.79 | 0.001 |
| Mana for two batches | 1,078.5 | 1,078.5 | 1,078.5 |
| Hammer damage | 5.6 | 5.5 | 7.2 |
| Drawn from 100 stored mana | 91 | 90 | 83 |

- These numbers are from after [melting heat came back](#melting-heat-comes-back-2026-12-24), which gives the metal longer to sort itself.
- Size changes nothing about the metal. Forged metal carries mana better, quenched metal hits harder.
- Struck right below its melting point a lump melts again, because a blow warms it. It has to cool a little first.
- `dev/scenes/priority36-together` films a giant in Starfall and an ordinary player in Rootbound casting with
  staff, hand, orb and finger, each seen by the other. Pictures are in `visual-evidence/nixos-priority36-together-20261224/`.
  The same poses with Evo Era, one body after the other, are in `visual-evidence/hermes-priority36-together-20261224/`.

### Melting heat comes back (2026-12-24)

Three places where heat still vanished, found while going through the open gaps. Both follow the law the rest obeys.

- **Freezing metal gives back what melting took**, 16 heat an ingot, as water already did. A lump stays at its
  melting heat until all of it has melted or set, so it can be half liquid. Only the solid part sorts itself, and
  a blow that melts a part spoils only that part. Before, freezing returned nothing, and a lump that got hot
  enough from its surroundings melted without paying.
- **A block counts heat in whole units, and the metal on it now keeps the fraction.** It was dropped before.
- **Hot ingots that are picked up take their heat along.** It then leaves them as it leaves a lump in the pack.
  When a hopper, another heap or a fire takes them, or only some are taken, the heat stays where they lay.

Four ingots in still air take about 20 seconds longer to set, so slowly cooled metal turns out better than before.
Metal quenched in water comes out the same. Old saves load as they are.

NixOS passed 1,018 Java tests, all 616 GameTests in five runs in a row, all ten restart checks and the Progression trial.
Not covered: heat that no block nearby can hold still leaves with the air, and so does the heat of ingots
whose carrier dies far above any block.

### What a crowd costs to draw (2026-12-24)

`/vectorregnum showcase crowd <0|1|2>` makes every mob within 48 blocks look as if it gathers, casts and hits.
Nothing is cast or paid. The scene `dev/scenes/priority33-crowd` films 16 casters, 64 casters, and 24 in a
ring whose hits all land about three blocks from the camera. Half of them carry a barrier.

| Hermes, Intel UHD 770, 1920x1080 | Graphics, Evo Era: mean, worst frame | Graphics, Veil only, chip clocked down | Processor, mean |
| --- | ---: | ---: | ---: |
| 16 casters | 1.7 ms, 5.4 ms | 5.7 ms, 6.3 ms | 1.0 to 1.9 ms |
| 64 casters | 2.0 ms, 2.9 ms | 7.2 ms, 12.2 ms | 1.3 to 2.0 ms |
| 24 around the camera | 1.9 ms, 5.2 ms | 6.7 ms, 17.0 ms | 0.9 to 2.0 ms |

- Four times the casters cost about a fifth more, because one frame draws the nearest 80 effects and draws far ones
  with less detail. The game stayed near 60 fps, so no limit was changed.
- The chip ran at 300 to 400 of its 1,450 MHz during a plain Veil film. That is why the same shapes seem to cost
  more without shaders, here and in the tables above.
- The processor time now includes building the shapes. Earlier tables left that out and are too low.
- While the film was recorded on the same machine, single frames took up to 17 ms of processor time, and one took
  38 ms with reduced motion. Played three times with nothing recording, Veil only, the worst was 7.7 ms the first
  time, mostly building shapes while Java warmed up, and 4.7 ms after that. Evo Era and reduced motion were not
  played again without recording.

No shader fell back. Pictures, three clips and the full readings are in `visual-evidence/priority33-crowd-20261224/`.

**Many links and beams.** In `dev/scenes/priority33-link-crowd` every mob holds the next one, shines a beam and strikes
three others at once (`showcase crowd 3`, run every tick). At most 32 links and 32 beams are kept, the nearest first.

| Hermes, 1920x1080 | Graphics, Evo Era: mean, worst frame | Graphics, Veil only, chip clocked down |
| --- | ---: | ---: |
| 16 | 1.9 ms, 3.4 ms | 6.3 ms, 7.8 ms |
| 64 | 1.7 ms, 4.9 ms | 6.1 ms, 7.3 ms |
| 24 around the camera | 3.0 ms, 5.8 ms | 10.3 ms, 12.5 ms |

The game stayed near 60 fps, and the processor needed 1.4 to 2.6 ms a frame on average.

**Single slow frames.** While recording, a few frames seemed to take 10 to 43 ms to build their shapes. They were pauses
of Java's garbage collection that happened to fall into the drawing: in a frame of 29 ms the collection took 26 and
building 0.6. Recording on the same machine makes such pauses longer (up to 56 ms seen) and adds waiting for the
processor or the driver, 8 to 15 ms a frame. Building itself needed about 0.5 ms or less, apart from the first seconds
after a start, when Java is still warming up (up to 11 ms once).

In the crowds, drawing the effects left about 320 KB of garbage a frame, half of what the render thread made. Its parts are
now used again from frame to frame, and it leaves about 170 KB. The pauses should come less often, but they belong to the
whole game and don't go away. Three to four minutes of film are too short to count them. Readings from Hermes, Veil only,
are in `slow-frames` beside the pictures below.

**Beams that end at your eyes** filled the view with white in that ring. An end now dims from three blocks inward, and
ends that close share the glare. The beam and the patch it lights stay as bright as they were. Pictures from before and
after, clips and readings are in `visual-evidence/priority33-link-crowd-20261224/`.

Not covered: real players, a dedicated graphics card.

### Latest build

The latest package is [alpha 8](#alpha-8-package). On December 24 its source passed 1,020 Java tests, all 616 GameTests and all ten restart checks on NixOS. One of those restarts triples an old player's
capacity on disk, 200 to 600, and finds it still 600 afterwards.
The Regnum Progression trial passed on the same tree: its beam costs 515.5 mana, and 476.6
once prepared.

Checked on December 23, before alpha 6 was packaged:

- 881 Java tests and all 494 GameTests passed together on NixOS. Hermes passed 493
  of them. The newest one, added after that run, loads an alloy as alpha 5 saved it.
- The device, tablet, multiplayer and carrier restarts, all six effect restarts and
  the Regnum Progression trial passed on NixOS.
- A hidden client showed the seepage, the lens readings and the alloy tooltips.
  Pictures are in `visual-evidence/nixos-sealed-walls-20261223/`.
- On Hermes, with Veil on its graphics card, the same room seeps bright violet mana:
  `hermes-window-20261223T123134Z.png` from outside and `123148Z` close by.
- Not run: the September pack upgrade, the release verifier, the lens reading at the
  wall on Hermes and the sound of seepage by ear.

The published [alpha 3 package](#alpha-3-package) contains the rest of this section, the [grimoire](#priority-37-the-grimoire-2026-12-22),
[shared and mixed circuits](#priority-34-shared-and-mixed-circuits-2026-12-22),
[water, wool and copper](#priority-34-water-wool-and-copper-2026-12-22) and
[stopping someone else's push](#priority-33-stopping-someone-elses-push-2026-12-22).
Both units stopped and port 25575 was free. A copy is on Hermes in
`~/vr-verified/`.

Inspected on Hermes, in `visual-evidence/`:

- `hermes-window-20261222T213103Z.png` and `213129Z`: a beam in clear air, and
  the same beam ending in dense mana.
- `hermes-window-20261222T213203Z.png`: the advancement tree.
- `hermes-window-20261222T201940Z.png` and `201943Z`: alloys, with a slowly
  cooled and a quenched bar read by the lens.
- `hermes-window-20261222T191247Z.png`, `191248Z` and `191250Z`: arrows caught
  beside a held ball.
- `hermes-window-20261222T183735Z.png`: a full ring of ice around a lit anchor,
  with the finer mana.
- `hermes-window-20261222T172237Z.png`: ice around the anchor of a strong pull.
- `hermes-window-20261222T172249Z.png` and `172252Z`: the mana thread framed, in
  hand, dropped and in the inventory.
- `hermes-window-20261222T172912Z.png`: the lens counting a tablet's gates.
- `hermes-window-20261222T163835Z.png` and `163848Z`: the lens's mana reading.
- `hermes-window-20261222T161457Z.png` and `161511Z`: break marks and message.
- `hermes-window-20261222T154540Z.png`: string wound from a crystal.
- `hermes-window-20261222T155525Z.png` and `155527Z`: a damaged tablet, then
  mended with one of two threads.
- `hermes-window-20261222T154814Z.png` and `154827Z`: lamps on copper and snow.
- `hermes-window-20261222T155540Z.png` and `155552Z`: pages of 3 × 8 and 3 × 64.

### Still open for Ian

- Should jump reach depend on aim direction?
- Should a dropped offline pulse still start the cooldown?
- Should the natural sound be louder? At -62 dBFS it is easy to miss even in
  silence.

**To judge while playing.** Ian settles these in play, so nobody needs to ask again:
8 mana per rim slot per tick, the break and balance amounts, 100 mana drawn and
75 held per thread, the heat band's amounts, crops growing faster in loose mana,
shorter lamps on dark blocks, how much land a ley warms and how warm, hot blocks letting mana through, and dense spills
slowly burning away.

## December 22 verification

This records the build before [Ian's decisions](#ians-decisions-2026-12-22).
Development JAR `80b0743f29e6abde952fe4c3bbdb197ea90ac66ad8e8f9b3a5a7beeaeb0dff07`
passed 747 Java tests with zero skips, all 364 required GameTests twice
and the overlay check on Hermes.

**One supply into a paid spell.** `ConservedSupplyPaidSpellGameTests` reads
every store each tick: node charge, the receiver's in-flight buffer, its
cell, the caster's purse and open escrow. Each case issues 200 mana to a
survival player who starts with none. The spell costs 80 plus 0.25 returned
upkeep. Every row below adds up to 200.

| Case and moment | Node | Cell | Purse | Escrow | Route loss | Spent |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Paid: before reservation | 0 | 60 | 100 | 0 | 40 | 0 |
| Paid: reserved | 0 | 60 | 19.75 | 80.25 | 40 | 0 |
| Paid: permission withdrawn during wind-up | 0 | 60 | 100 | 0 | 40 | 0 |
| Paid: second cast settles | 0 | 60 | 20 | 0 | 40 | 80 |
| Cut route: link removed in flight | 100 | 80 | 0 | 0 | 20 | 0 |
| Cut route: 80 cannot cover the quote | 100 | 0 | 80 | 0 | 20 | 0 |
| Cut route: reconnected, then settled | 0 | 0 | 80 | 0 | 40 | 80 |
| Unloaded source: loaded again | 0 | 200 | 0 | 0 | 0 | 0 |
| Unloaded source: settled | 0 | 100 | 20 | 0 | 0 | 80 |

A cut link keeps the unsent charge in its node. A conduit of another tier
in the gap moves nothing. A resonant vault three chunks from its source
received nothing for 20 ticks while the source was unloaded, and neither
searching nor a refused cast loaded it. Both charges were there afterwards.
The 80 mana declared 75 heat; 60 or 61 arrived in the copper.

This uses ordinary placed stores. The private carried and ambient ledgers
are still separate. In ordinary play, route loss and conversion waste are
counted but leave the world.
The reservoir also no longer buffers a charge if its node refuses the debit.
No test reaches that branch.

On Hermes, a raw link read node 0 and vial 160 while a mismatched runed
link read node 2 and vial 0:
`visual-evidence/hermes-window-20261222T062542Z.png`. That
client ran build `7869d7ca7b14…`. Only the unused journal class and its
tests were added afterwards.

**Route loss as heat (trial, since replaced by [warm conduits](#warm-conduits)).**
The trial warmed the exact conduits a charge crossed, at one heat per mana.
Three conduits carried the same 200 mana in each case.

| Route | Delivered | Lost | Heat placed | Warmth left in the conduits |
| --- | ---: | ---: | ---: | --- |
| Raw | 160 | 40 | 40 | 8, 16, 16 before cooling |
| Runed | 190 | 10 | 10 | 2, 4, 4 before cooling |
| Resonant | 200 | 0 | 0 | none |
| Raw, trial off | 160 | 40 | 0 | none |

A lossless stream stays cool however much it carries. The heat has no owner,
so it cools in place and never spreads or triggers a reaction.

**Custody after a restart.** `CarriedManaCustody` is the
[resume rule](docs/UNIFIED_MANA_SIMULATION.md#restart-and-custody-boundary)
for carried balances. JUnit tries it on every simulated crash point across
three sessions and on every older ledger or player file. It resumed only the
latest cleanly closed stock. `CarriedManaJournal` stores the forward-only
mark in one synced, atomically replaced file. Truncating it anywhere or
damaging any byte reads as absent and blocks a reissue. Nothing calls either
class in play.

**Idle reservoirs.** On Hermes, a vault with no source spent about 2.5
microseconds per tick searching five conduits and 41 to 46 searching a solid
block of 179. A full reservoir now skips the search. One hundred vaults on
meshes that size would use roughly 4 of the 50 milliseconds in a tick.

**Weak signal, strong source.** `ManaGateTrial` holds one face open for a
fixed 16 quanta per step. The existing exchange law sets the flow.

| Source stock (quanta) | Signal spent | Drawn from source | Delivered | Waste |
| ---: | ---: | ---: | ---: | ---: |
| 0 | 16 | 0 | 0 | 0 |
| 120 | 16 | 10 | 8 | 2 |
| 1,200 | 16 | 100 | 80 | 20 |
| 12,000 | 16 | 1,000 | 800 | 200 |
| 120,000 | 16 | 10,000 | 8,000 | 2,000 |
| 1,020,000 | 16 | 85,000 | 68,000 | 17,000 |
| 120,000, disconnected | 16 | 0 | 0 | 0 |

A source level with its surroundings gives nothing however much it holds,
and a lower one draws mana back. The gate shuts when the caster runs out,
even with stock left behind it. This is pure Java. The signal price and
80% efficiency are placeholders, and no player can build the gate yet.

**Remote funding.** Every needed charge leaves the linked node in one
admission. One charge fewer refuses the cast and takes nothing.

| Natural element, blocks | Gap | Charges taken | Node mana removed | Credited | Lost |
| --- | ---: | ---: | ---: | ---: | ---: |
| Light, 1 | 16.88 | 2 | 200 | 18 | 182 |
| Lightning, 1 | 37.69 | 5 | 500 | 45 | 455 |
| Lightning, 3, node beside the caster | 87.69 | 2 | 200 | 100 | 100 |

In the last case 42 is lost to distance and 58 because the purse was full.
The lost mana now [stays in the world](#ians-decisions-2026-12-22).

**Longer jumps.** Space and Water settled jumps of 5, 8 and 26 billed
blocks from local supply. The spell ray is 24 blocks from the eye but
the price is measured from the feet. The longest layout tested covered
25.02 blocks and cost 4,481.47 for Space and 4,575.13 for Water. Moving
its target one block higher gave no quote and spent nothing.

Nothing was tuned. Two of these results still
[need a decision](#still-open-for-ian).

## December 21 verification

Ian has since [changed several policies](#ians-decisions-2026-12-22) described
here. See [remaining work](#remaining-priority-31-work) for the open gaps.

**Same-type replacement.** On the original implementation the new
`same_type` trial failed at tick 623. After a server restart the
expired spell removed the second identical lamp and left air. The
replacement test removes and reinstalls the lamp through the server
API before shutdown. With the fix the replacement survived the old
deadline. The first passing run was `build/effect-restart.MuA1aS5f`.

Temporary blocks now relinquish their cleanup ownership when removed.
An effect still finishes its original payment schedule, but cleanup
requires both the expected block and its current effect ID. The save
records a per-handle ownership flag. Older records without flags start
with their existing block handles. Replacements that happened before
upgrading cannot be reconstructed. The new trial checks the old endpoint,
not a fresh full lifetime for an unmanaged block with an existing scheduled
tick. It does not cover a machine crash between world and ledger writes.

**Orphaned cleanup leases.** A scheduled fallback tick re-armed for any
recorded lease until that lease's own deadline, even when no contract or
open cast still owned it. An abandoned batch could therefore keep a
temporary block for up to the lifetime cap. The fallback now re-arms only
for a live contract or a batch that can still commit, and releases any
other lease at once. Two new ordinary GameTests in `Priority23GameTests`
cover it: a record marked CLEANED but still holding its lamp is cleaned
on the next fallback tick, and a pending batch keeps its lamp until
rollback removes it. Development JAR
`b2bc4fadacd3a1f57590b41c49a19a9cc930060657c467e405b250cb935e01f8`
passed 732 Java tests with zero skips, all 328 required GameTests twice,
the paid, replaced, same-type and unpaid restart trials and the overlay
check. Both development units were stopped.

**Crash between collapse and emission.** Two new effect-restart
scenarios halt the first JVM instead of shutting it down. In
`crash_collapsed` the unpaid record collapsed at tick 244 and the server
saved, then halted with status 86 before emission. The restarted server
read COLLAPSED from disk, emitted one offline world trace and cleaned up.
In `crash_emitted` the first JVM emitted at tick 245 and halted before
that delivery was saved. The restarted server replayed exactly one
emission with the same seed, -4695505913750922740, and then cleaned up.
Neither run debited the record or left the lamp. The halted server left
the GameTest chunk forced, so both records finished before the read test
began; the runner confirms this from the log. Each scenario passed
twice. First-run logs: `build/effect-restart.Gx6MAQiw` and
`build/effect-restart.PuB94UXr`.

**Claim denial for placed devices (superseded).** Claims no longer stop
players. `ClaimedGroundPlayerGameTests` and `ClaimGriefingGameTests`
replaced this suite. At the time, `PlacedDeviceClaimDenialGameTests`
added four ordinary GameTests, separate from server-side replacement. A
visitor in reach of an owner-only claim cannot break, activate or click a
tablet. They also cannot break, program, configure, trigger or inspect
a relay. The block entity data and counters stay unchanged, and nobody
pays. A team member may activate a tablet under a team claim and pays
for it. A team member cannot reprogram or trigger the owner's relay.
The owner's own actions still succeeded.

**Master Book registry coverage.** A new JUnit test requires every block
and item in `registration_parity.json` to appear in the Master Book by
its full ID, with no exemptions. The book now lists all six created forms
with their live volume caps and allowed forms, and names the Oracle Signal
block for the Redstone Oracle and `VM_PULSE`. Development JAR
`119423821d37e6be2fb747f8a25e13f4958195c8b1189ffe0a60d992656d7a64`
passed 733 Java tests with zero skips, all 332 required GameTests twice
and both crash scenarios. On Hermes with Dev at temporary level 2,
`/vectorregnum master 0 created_stone` found one page. Page Down
scrolled while the search box had focus and showed the stone, ice, water,
fire, light and arcane force rows (64, 48, 64, 16, 128 and 32 blocks).
`oracle_signal` found two pages. See `hermes-window-20261221T061056Z.png`,
`061106Z`, `061116Z` and `061147Z` in `visual-evidence/`. Typing into the
open book's search box through `hermes-ui.py` did not register, so the
second query used the command. Both units stopped, `ops.json` matched
its backup and port 25575 was free.

**Live Master Book revocation.** On Hermes, Dev held temporary level 2.
For this run only, the mirror's `dev/hermes/server.properties` also set
`function-permission-level=3`, and a one-line world datapack function
ran `deop Dev`. Dev reloaded, scheduled that function 300 ticks ahead
and opened `/vectorregnum master 0 spatial`. At 20:19:57 the book showed
result 1 of 9 (`hermes-window-20261222T011957Z.png`). The function ran
at game tick 1762, and the server rewrote `ops.json` to an empty list.
By 20:20:16 the screen had closed by itself, with no input, leaving the
showcase view (`012016Z`). Running the command again failed with
"Incorrect argument for command" because the subcommand is hidden from
non-operators (`012038Z`). Afterwards the properties file and
`ops.json` matched their backups, the datapack was removed, both units
stopped and port 25575 was free.

**Archive search.** A filename-only search on the main PC and Hermes
found no Vector-Regnum world data except this project's own. The only
archive is the single-player September world in
`run/priority28-pack-server`, plus its disposable upgrade copies.
Another project, `kin-staff`, bundles the JAR but has no Vector-Regnum
world files; it was not opened. No genuine multiplayer archive exists to
test, so this gap stays open until a real server save is available.
Synthetic GameTest worlds and reset development worlds do not count.

**Longer jumps and remote supply by element.** Twelve new GameTests in
batch `survival_spatial_elements_longer` use the existing four-node
survival layout. Space (100% band), Light (75%), Lightning (50%) and
Water (25%) were chosen as one element from each band. All four settled
three-block jumps from finite supply, spending exactly the quote less
0.25 refunded upkeep. A last-charge survey then drew all but one charge
directly. The fourth node, linked, kept exactly one charge, which
delivers 9 mana remotely.

| Element | Blocks | Local spend | Shortfall before the last charge | Last-charge result |
| --- | ---: | ---: | ---: | --- |
| Space | 1 | 2,606.22 | 6.47 | jumped, 2.78 left |
| Space | 3 | 2,756.22 | 56.47 | refused |
| Light | 1 | 2,616.63 | 16.88 | refused |
| Light | 3 | 2,766.63 | 66.88 | refused |
| Lightning | 1 | 2,637.44 | 37.69 | refused |
| Lightning | 3 | 2,787.44 | 87.69 | refused |
| Water | 1 | 2,699.88 | 0.13 | jumped, 9.12 left |
| Water | 3 | 2,849.88 | 50.13 | refused |

Each refusal left the player in place, reserved nothing and kept the
balance and linked charge unchanged. One linked charge closes a gap of
at most 9 mana, so Fire's earlier one-block success depended on a
0.13 shortfall. Nothing was tuned.
Each case logs one `SURVIVAL_SPATIAL` line. Development JAR
`381c3e404db1654772e888074897ba0c21994b30ff3e046ba3fd6cab80bf3f0b`
passed 733 Java tests with zero skips and all 344 required GameTests twice.

**Relay replacement.** Both phases passed in each of
`build/device-restart.GIbrrHdR` and `build/device-restart.TvXHiLUI`.
A second player could not reconfigure a live relay belonging to the
first player. The test then replaced one block before shutdown and a
second after restart through the server API. In the first run the
original 16-heat program cost 89 mana. Both replacement pulses delivered
32 heat for 153 each. After 20 quiet ticks the original owner's disk
balance remained 4,822. The second owner had 4,541 after three pulses
across both processes. These were funded test accounts.

**Oracle Signal.** Development JAR
`985a586fde06e1c9b427c9868d55d581016ad8376f07cfaae8d99828b774cab7`
passed 729 Java tests, 324 GameTests, the overlay check and art
validation (46 textures). The generator reproduced the files exactly.
At the Veil showcase checkpoint I staged an Oracle Signal on a
redstone lamp. Both visible faces showed the red iris inside the copper
bezel. The lamp lit and then went dark when the signal expired. See
`visual-evidence/hermes-window-20261221T053805Z.png` and
`visual-evidence/hermes-window-20261221T053811Z.png`. Veil logged
a point-light sampler validation warning. No missing mod textures or
models appeared. This trial used a block command and did not test casting.

**Tablet replacement and permission checks.** Development build
`5284ebba3bcd16c72aa86dade122330834e96384e9545f423033f4a4adcd8677`
passed all 324 ordinary GameTests and the overlay check. Revoking a
reader's operator status stopped new pages even when a saved command
source retained level 2 or was elevated to 4. Client closure during
revocation remains unobserved.

The isolated tablet trial passed twice on Hermes, one required test
per JVM in `build/tablet-restart.3nnh9KXP` and `build/tablet-restart.APqyaHkX`.
At one site the installer replaced a 32-heat tablet with a 16-heat carving
before shutdown. At another site a third player replaced the reloaded
original after restart. In the first run that player paid 17.75 per
replacement activation, compared with 33.75 for the old program. Heat
rose 304 to 320 and 352 to 368. Twenty ticks later the offline installer's
saved balance was still 4,881 and the activator had 4,964.5. The sites
were unclaimed. Removal used the server API because survival mining
cannot break the tablet. Placement and activation used survival item
and block interactions. Funding and Fire identity were fixtures.

**Mage Light.** Hermes Veil reached the priority 29 showcase on development
build `ee9eaf2c795e1c58601c8b360b28447f52c1d52d34e3c473990431d0b8941ea3`.
The art checker resolved 20 items, 10 placeable blocks, eight effect forms
and 45 textures. The generator reproduced all four lamp files byte for byte.
At 854 × 480 I inspected a command-placed lamp above an engraved circle.
The turquoise lens and separated copper brackets were clear at midnight
and in daylight. The grass lit up at night. The lamp was gone after its
scheduled lifetime and the circle stayed in place. This checks the orphan
fallback, not a paid cast. See the ignored captures in `visual-evidence/`:
`hermes-window-20261221T053041Z.png`, `hermes-window-20261221T053050Z.png`
and `hermes-window-20261221T053112Z.png`. Dev's temporary level 2 and
tutorial override were restored from backups. Both units stopped.

**One-block survival comparison.** All 13 natural elements logged in with
the Arcane channel, crafted their capacity, drew from the same four-node
layout and authored the same six-sigil jump. One direct charge short with
an empty link, all refused without moving or reserving funds. All then
succeeded with the final charge. The 2,575 spatial surcharge was common
to all. Admission also held 0.25 upkeep and returned it at settlement.

| Natural element | Capacity shards and direct draws | Mana spent | Mana left |
| --- | ---: | ---: | ---: |
| Space | 27 | 2,606.22 | 93.78 |
| Light, Time | 27 | 2,616.63 | 83.37 |
| Lightning, Dark, Sound | 27 | 2,637.44 | 62.56 |
| Air, Earth, Fire, Ice, Nature, Void, Water | 28 | 2,699.88 | 100.12 |

These figures are rounded after settlement. All 13 also passed server quotes at two and three
blocks. Each extra block raised the price by exactly 75. At the time only Fire had
settled longer jumps and remote-supply comparisons; the
longer-jump survey above now adds one element per band. The test does not measure gathering time,
other channel attunements or player economies.

**December 21 morning baseline.** After adding only GameTests to the client-checked
source below, Hermes passed 729 Java tests with zero skips, all 312
required ordinary GameTests and the overlay check. Development JAR SHA-256
`06f2a93429ea02112170a4374b4d8d43b9e161098c456be7ac877ad6b1d9955b`.

**Last linked charge.** The new one-block survival cases start with
2,700 mana. The final node charge delivers 9 after attenuation. Admission
reserves 2,699.88 plus 0.25 upkeep. A clear jump succeeds with the link
empty and leaves 9.12. A low slab placed during wind-up blocks the
landing. The player stays put and recovers the full 2,709 in their
purse. Both cases close escrow and leave all four nodes empty.
A head-height cube intercepted the steep ray in the first experiment
and redirected the jump upward. The slab test checks that the ray
still reaches the copper plate's west face.

**Master Book and screenshot checks.** Hermes built development JAR
`0d6d8423bfe76d9813f14d38e7480c99a8a3432e0e7ac7ad1b691808e6618310`.
All 729 Java tests passed with zero skips, as did all 310 required
ordinary GameTests in one run and the overlay check. The new reference
tests cover installed circles, upkeep timing, counterfield and coupling
prices. The isolated restart evidence below belongs to earlier builds.

The Veil client reached `VISUAL_CHECKPOINT_READY`. At 854 × 480 the
nonoperator command failed. With level 2, `migration frost` returned
one result. Home, Page Down and End showed schema 3, both Frost aliases,
the starter receipt, manual v16 and the final recovery advice. Searching
for `spatial` returned nine entries. The live policy showed an installed
anchor with 11 wind-up ticks and 46 mana reserved. Next opened Spatial
distortion with the 3,100 mana eight-block example and the shorter-jump
rule. Permission revocation while reading and exhaustive coverage remain open.

Inspected labwc captures in ignored `visual-evidence/` share the prefix
`hermes-window-20261221T` and suffix `Z.png`. Times are UTC. See 051155,
051200 and 051206 for migration, 051216 for the installed anchor, 051219
for spatial pricing and 051305 for the staged block lineup. The operator
run temporarily hid the movement hint. Dev returned from spectator to
creative. Both development units stopped, the operator list and client
options matched their backups byte for byte and port 25575 was free.

## December 20 handoff

**Resume on priority 31.** A paid effect now crosses a graceful
two-process restart with correct upkeep and cleanup. See the
[active-effect restart](#priority-31-active-effect-restart-2026-12-20).
A programmed [automation relay](#priority-31-relay-restart-2026-12-20)
and an installed [tablet](#priority-31-tablet-restart-2026-12-20) also
pass. Next, finish the spatial balance row and look for a genuine
archived multiplayer world.

The numbered queue above decides priority. The steps below are a proposed
implementation order within those rows. Keep 31–35 unchecked until their
[acceptance evidence](docs/NEXT_ROADMAP_GATES.md) is complete. Only Ian
may approve or submit 30a. Its provenance and media review is still on hold.
Keep the separate art project, companion repositories and Fabric archive
out of this work.

### Recover the working tree before editing

1. Run `hostname; whoami`. The canonical checkout is on `nixos` as `iank`.
   Read [AGENTS.md](AGENTS.md), [README.md](README.md) and
   [scripts/README.md](scripts/README.md). Check `git status --short`,
   `git log -1 --oneline` and `git diff --stat`. At handoff HEAD was
   `597ef27` on main, with this work uncommitted. It was pushed with
   [alpha 8](#alpha-8-package) on December 24, so check out main from then on.
   Preserve edits and untracked files. Ask Ian before committing or pushing.
2. Check for the new runners `scripts/hermes-multiplayer-restart.sh`,
   `scripts/hermes-carrier-restart.sh`, `scripts/hermes-alpha-upgrade.sh`
   and `scripts/check-alpha-upgrade.py`. Also check for
   `src/main/java/vectorregnum/neoforge/MultiplayerRestartGameTests.java`
   and `src/main/resources/data/vector_regnum_multiplayer_restart_trial/structure/empty.nbt`.
   The active-effect work added `scripts/hermes-effect-restart.sh`,
   `src/main/java/vectorregnum/neoforge/EffectRestartGameTests.java`,
   `src/main/resources/data/vector_regnum_effect_restart_trial/structure/empty.nbt`
   and `src/test/java/vectorregnum/neoforge/effect/PersistentEffectSavedDataFailureTest.java`.
   The relay trial added `scripts/hermes-device-restart.sh`,
   `src/main/java/vectorregnum/neoforge/DeviceRestartGameTests.java` and
   `src/main/resources/data/vector_regnum_device_restart_trial/structure/empty.nbt`.
   The tablet trial added `scripts/hermes-tablet-restart.sh`,
   `src/main/java/vectorregnum/neoforge/TabletRestartGameTests.java` and
   `src/main/resources/data/vector_regnum_tablet_restart_trial/structure/empty.nbt`.
   The spatial work added `src/main/java/vectorregnum/neoforge/gametest/SpatialWindupGameTests.java`
   and two methods in `SpatialCostTest`.
   They were untracked at handoff. Missing files mean the baseline differs.
3. Use the guarded mirror on Hermes. Preview every sync with
   `scripts/hermes-sync.sh -n`. Inspect unexpected deletions before a real
   sync. The mirror now saves displaced files in excluded `.audit/sync-*`
   directories. Before backups existed, a sync removed mirror-only
   FrozenIrrigationGameTests and VariableRadiantOutletGameTests and their
   structures. No recovery was confirmed. Do not count them as coverage.
4. Prefer Claude Opus 5.6 for audio design, GPT-6.3 Astra for 3D, and both Opus 5.6 and Astra for video editing. For general work, Sonnet 5.6 or Gemini 4 Neon is a flexible default. Wait for Ian’s request before using Astra or delegating 3D. Keep the
   restart runners, editor and Master Book files together
   with their tests. See the [current checks](#december-21-verification).
5. The [December 20 restart build](#priority-31-tablet-restart-2026-12-20)
   (`0ea6b015…`, see the [tablet restart](#priority-31-tablet-restart-2026-12-20))
   passed **711 Java tests, 310 ordinary GameTests twice, the three
   active-effect scenarios and the relay, tablet and multiplayer
   restarts**, one GameTest per JVM in each restart trial.
   The earlier multiplayer restart trial passed on the previous build.
   These counts are separate. The release
   baseline of 62 is historical. The isolated carrier experiments have
   their own dated evidence in [the simulation notes](docs/UNIFIED_MANA_SIMULATION.md).
   Recheck every changed path on the exact candidate.

### Priority 31 original test plan — restart with one active effect

The graceful restart trial is implemented. See the [results and limitations](#priority-31-active-effect-restart-2026-12-20) before reusing this plan.

**Question to answer.** Can a paid effect cross a graceful server stop,
preserve the original owner's commitment, and finish without minting mana,
repeating charges or removing another player's replacement block?

**Start with these files.** Paths in this table are relative to
`src/main/java/vectorregnum/` unless otherwise marked.

| File | What to inspect |
| --- | --- |
| `neoforge/MultiplayerRestartGameTests.java` | Dedicated namespace registration, write/read phases, deterministic profiles, file checks before login, cleanup and success markers. |
| `neoforge/FreshSurvivalFieldworkGameTests.java` | Fieldwork creates a connected nonoperator, runs commands at permission zero and saves through player-list removal. Reuse the lifecycle. |
| `neoforge/gametest/LightStationGameTests.java` and `neoforge/gametest/SemanticCreationGameTests.java` | Find an existing paid, temporary block effect. Pick one with an observable handle and enough lifetime for the test. |
| `neoforge/effect/PersistentEffectService.java` | Follow begin, registration, server Post, tickLevel, tickHandles, cleanup, scheduled ticks and collapse emission. |
| `neoforge/effect/PersistentEffectSavedData.java` | Inspect the dimension-owned file ID, schema, encoder, decoder and dirty flag. |
| `core/effect/PersistentEffectContract.java` and `core/effect/PersistentEffectLedger.java` | Derive expected deadlines, revision changes, upkeep and terminal decisions from the implementation. |
| `src/test/java/vectorregnum/neoforge/effect/PersistentEffectSavedDataTest.java` from repo root | Add focused regressions here for any codec failure before changing production behavior. |

**Suggested first patch.** Keep the existing two-profile test as a control.
Add a separate opt-in GameTest and runner using its registration and
Java 21 guards. Give the test a matching namespace and template resource.
Use a fresh ID supplied by the runner to correlate both processes. Avoid
new commands, public items, automatic provisioning or global event listeners.

- [x] **Write phase.** Log in a disposable nonoperator and record UUID,
  dimension, absolute position, wallet, capacity and outstanding holds.
  Use a real paid cast. If fixture funding is necessary, report it and
  exclude it from survival balance evidence. Wait for settlement and assert
  one owned contract exists. Capture its ID, revision, state, start tick,
  deadlines, next due tick, remaining prepaid upkeep and affected handles.
  Record the settled wallet and block state. Keep test receipts outside the
  saved world so the second process can compare against independent values.
- [x] **Graceful shutdown.** Verify the effect is still live after the
  fixture's logout path. Confirm the relevant player, effect and chunk data
  actually reach disk. If logout or template cleanup ends the effect,
  diagnose that path first. A run that saved no live contract cannot pass
  this test. Never edit the save to manufacture a passing result.
- [x] **Read phase.** Before player login, check the saved record by ID.
  A new GameTest server can choose a different template origin. Use the
  original dimension and coordinates. Check loaded state with nonloading
  lookups. Do not force chunks to make assertions pass. If the site is
  absent, test the waiting behavior and arrange a normal player return.
  Account for server ticks before the first test callback. Use the saved
  clock and actual due ticks to explain any legitimate change.
- [x] **Reconcile.** Observe real server ticks and record the first loaded
  decision, payment count and remaining balance. Compare with the ledger's
  actual rules. Reject repeated deductions for the same interval, free
  refills, a second effect ID, unauthorized owner changes or renewed
  deadlines. An offline player must never execute a new spell.
- [x] **Conclude.** Verify one natural endpoint and idempotent cleanup.
  Check the block, ledger, wallet and holds again after further scheduled
  ticks. Repeat with a replacement block at the old position and confirm
  cleanup preserves the replacement. Scope all cleanup to the test's own
  IDs and positions. Bound every wait and print the last observed decision
  on failure.
- [x] **Failure trials.** *A synthetic underfunded record collapsed
  after restart, JUnit pins the file-level failures, and two
  [halted-JVM trials](#december-21-verification) cover a crash before
  and after emission.*
  Test insufficient prepaid upkeep separately.
  Trace persisted collapse, pending emission, pending cleanup and removal.
  The current implementation permits replay of a bounded deterministic
  emission after a crash. Do not claim exactly-once crash delivery. Use
  disposable snapshots for interrupted-write or malformed-record tests.
  Never interrupt an unrelated server or corrupt the original world.
- [x] **Report.** Record the exact build hash, trial ID, both log paths,
  observed balances and transitions, and limitations. Keep graceful restart,
  interrupted save and actual archived-world upgrade as distinct results.

**Worked control for the next test.** Read `PersistentEffectLedger.reconcile`
before choosing expected numbers. For an active, loaded contract with
deadlines after tick 160, suppose the next payment is due at tick 100,
the interval is 20 ticks, each payment costs 2 and prepaid upkeep is 10.
At tick 145, payments for 100, 120 and 140 are due. A successful settlement
debits 6 from prepaid upkeep, leaves 4 and advances the next due tick to
160. Rechecking at 145 must debit zero. With only 5 prepaid, the same
first check yields `COLLAPSE_UNPAID` with zero partial debit. Check the
deadline branches before assuming any payment is due. This example is
derived from the ledger code and is a proposed control, not a measured
restart result. The private idle mana experiment in 32 has different
rules and never replays missed transport ticks.

### Remaining priority 31 work

| Order | Work | Evidence needed before closing the gap |
| --- | --- | --- |
| 1 | Active effects | The [restart trial](#priority-31-active-effect-restart-2026-12-20) passes for natural endpoint, replacement and unpaid collapse. The [same-type lamp](#december-21-verification) survived the old deadline. Halting between collapse and emission replays at most one deterministic emission. Orphaned leases no longer keep temporary blocks. Per-entry quarantine replaced the whole-file reset. Keep human usability work separate. |
| 2 | Placed devices | Both [replacement trials](#december-21-verification) pass. [Linked relays](#linked-relays) run without their owner, and carved tablets break into damaged items. [Mana thread](#mana-thread) repairs them. Keep the offline pulse cooldown until Ian decides otherwise. |
| 3 | Archived worlds | The [archive search](#december-21-verification) found only the single-player September archive. A genuine older multiplayer save with known player IDs, claims and devices is needed; record the gap until one exists. Use the [September procedure](scripts/README.md#september-alpha-world-upgrade) only on disposable copies. |
| 4 | Spatial balance | Boundary JUnit and [wind-up changes](#priority-31-spatial-wind-up-2026-12-20) pass. Unused and blocked jump mana now [spills as loose mana](#ians-decisions-2026-12-22). For any further comparison start with FreshSurvivalFieldworkGameTests and core/casting/SpatialCost.java. Compare just below, exactly at and just above a whole-block boundary. Record ordinary cost, post-modifier surcharge, prepaid upkeep, actual spend and refund. The [one-block comparison](#december-21-verification) covers every natural element. Compare remote supply and distance with the same controls. Do not tune from one scripted character. Three-block jumps and the [last-linked-charge survey](#december-21-verification) cover one element per affinity band. [Multi-charge funding and jumps up to 26 billed blocks](#december-22-verification) are measured. Remote draws keep inverse-square falloff and account for every unit. Aim-dependent reach is Ian's decision. |
| 5 | Admin reference | Compare MasterBook.java, MasterBookTest.java and EmergentMasterBookCoverageTest.java with actual registries, settings and paid examples. Check operator revocation, narrow screens, query results and long entries. Keep hidden mechanics out of join messages and the public guide. Registry coverage is tested and live client revocation closed an open book on Hermes. The Field Manual does not mention `/vectorregnum devkit`. |
| 6 | Unaided play | Give players only the [player sheet](docs/SURVIVAL_TRIAL_PLAYER.md). Use the [moderator protocol](docs/SURVIVAL_TRIAL_MODERATOR.md) privately. Record which clues led to the first successful cast, revision and transfer. Do not count scripted logins as human discovery. |

### Priorities 32–35 after the first open work

**32 · Shared mana simulation.** Read [the physical laws](docs/EMERGENT_MAGIC.md#magic-is-a-branch-of-physics)
and [custody boundary](docs/UNIFIED_MANA_SIMULATION.md#restart-and-custody-boundary).
The private air-pair trial conserved 4,608 quanta. Explicit renewal by
the same connection after a chunk replacement moved 320 quanta on tick
four. A replacement connection with the same UUID lost authority.
The separate token restart recovered 382, 3,872 and 354 quanta in suspended
state. Do not combine these results into a claim of playable item recovery.

1. [Carried stores](#carried-mana) keep and leak their mana in ordinary play.
   The leak shows in Goggles and survives a restart. Loose mana
   [drifts, can be dammed and feeds crops](#drifting-mana-and-dams), and
   Goggles show the current going around. A hand-built dam and capture in a
   fast current are measured, and a paid field can
   [focus loose mana](#focusing-loose-mana), which then
   [shines and warms](#light-and-heat-from-dense-mana) and leaves a
   [cold ring with stunted crops](#heat-as-a-band-of-mana).
2. One ordinary placed supply now [funds a paid spell](#december-22-verification)
   with every unit accounted for. Route loss [warms its conduits](#warm-conduits). Remote draws, jumps, relays and
   carried stores now share the loose-mana account, and so does
   [conversion waste](#conversion-waste).
3. Conduit flow now follows the source's potential at the
   [redstone gate](#redstone-gate). The same laws now cover
   thermal feedback, force and light. [Cost under load](#focusing-loose-mana)
   and the [five devices](#five-devices-from-one-rig) are measured, heat
   [opens and shuts the way for mana](#heat-as-a-valve-for-mana), and a
   [natural current was recorded](#hearing-a-natural-current).

**33 · Geometry and perception.** Circles [nest](#circles-inside-circles), one
spell runs on [up to thirty pages](#more-pages), [heat routes](#heat-routes) are
measured and [opposing fields](#two-opposing-fields-seen-with-field-sight) read
by day, by night, with reduced effects and without Veil. Two pages also link by
[light](#light-that-warms-what-it-hits), and the
[width of the rim](#the-width-of-the-rim) limits how fast a cast fills.
[Breaks leak and balance steadies](#breaks-and-balance). A field can now
[stop someone else's push](#priority-33-stopping-someone-elses-push-2026-12-22).
Everyone sees [their own spell in a crowd](#your-own-spell-in-a-crowd).
Still open: a real crowd of players diagnosing fields.

**34 · Composition and integrations.** The
[real Progression build](#a-real-companion-mod) passes; the other companions have
no code yet. [Expanded sigils](#quantum-sigils) match their summed form.
[Split rituals pay for heat and jumps, and heat mixes with effects on
bodies](#priority-34-shared-and-mixed-circuits-2026-12-22).
[Alloys](#alloys) can be melted, treated and used as mana cores.
[Water, rain and wool](#priority-34-water-wool-and-copper-2026-12-22) follow the
shared heat rule, and an effect on the caster goes with any other effect.
Keep energy and jumps out of replicated rituals.
Verify individual consent and maximum commitment before each ritual.

**35 · Discovery and teaching.** Run the blind two-player trial. Record
whether a learner can use a found design, explain a measured change, edit
the copy and teach another player without modifying the original. Verify
private observations stay private and no knowledge transfer grants mana.
The Master Book is [reconciled with the code](#priority-35-the-master-book-against-the-code-2026-12-22);
keep it so with every newly proved mechanic.

### Exact verification and troubleshooting

Run these from the main checkout. Only the guarded scripts and SSH start
work on Hermes. Run Gradle tasks sequentially. Inspect the dry run before
continuing. The clean build removes the previous build directory, so
preserve any logs needed for comparison before rebuilding.

```bash
hostname; whoami
git status --short
scripts/hermes-sync.sh -n
```

```bash
scripts/hermes-sync.sh
scripts/hermes-build.sh
ssh ian-kengott@100.88.229.63 'cd /home/ian-kengott/projects/vector-regnum && env JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 PATH=/usr/lib/jvm/java-21-openjdk-amd64/bin:/usr/bin:/bin ./gradlew --no-daemon runGameTestServer'
ssh ian-kengott@100.88.229.63 'cd /home/ian-kengott/projects/vector-regnum && scripts/hermes-multiplayer-restart.sh'
ssh ian-kengott@100.88.229.63 'cd /home/ian-kengott/projects/vector-regnum && for s in paid replaced unpaid; do scripts/hermes-effect-restart.sh $s || exit 1; done'
ssh ian-kengott@100.88.229.63 'cd /home/ian-kengott/projects/vector-regnum && scripts/hermes-device-restart.sh'
ssh ian-kengott@100.88.229.63 'cd /home/ian-kengott/projects/vector-regnum && scripts/hermes-tablet-restart.sh'
ssh ian-kengott@100.88.229.63 'cd /home/ian-kengott/projects/vector-regnum && scripts/hermes-diff-check.sh'
```

- Read the JUnit XML counts, GameTest required count, failure names and
  markers in both restart logs. An ordinary run should exclude opt-in
  namespaces. A missing marker, zero tests or mismatched ID is a failure.
  If counts change, identify the added or removed tests. Repeat the full
  server suite at another origin when placement matters.
- Run the [idle](scripts/README.md#idle-mana-across-chunk-boundaries) and
  [carrier](scripts/README.md#carrier-restart) trials for related changes.
  For persistent effects run `scripts/hermes-effect-restart.sh` with
  `paid`, `replaced` and `unpaid`. The multiplayer runner cannot
  establish that result.
- For gameplay, persistence, rendering or integration work, follow the
  [Hermes visual ladder](docs/DEVELOPMENT_CHECKS.md#required-verification-ladder). Check
  `VISUAL_CHECKPOINT_READY`, inspect actual images and record what was
  visible. If the GNOME accessibility bus is missing, capture only the
  Minecraft window whose PID belongs to the owned client unit. Never
  substitute a desktop capture. Do not open anything on NixOS without
  Ian's explicit approval.
- Always stop both owned dev units with `scripts/hermes-client.sh stop`.
  Verify both are inactive and loopback 25575 is free. Leave 25565 and
  other servers alone. Keep logs, worlds and images out of Git. Update the
  README, acceptance ledger and both project notes. Give Ian the inspected
  photos and distinguish staged previews from actual paid behavior.

## Priority 31 spatial wind-up (2026-12-20)

The surcharge is `2500 + 75 × ceil(distance)`, added after every
discount and never applied to upkeep. `SpatialCostTest` now pins the
whole-block boundaries: 0.99 and 1.00 cost 2,575, while 1.01, 1.99 and
2.00 cost 2,650 and 2.01 costs 2,725. The next representable double
above 1.0 already pays for two blocks. It also checks that the surcharge
follows the discounted cost at each boundary. Distance runs from the
caster's feet to the bottom centre of the landing cell.

`SpatialWindupGameTests` changes the landing after admission:

The refunds below are the December 20 rules. Both cases now
[spill the mana](#ians-decisions-2026-12-22) instead.

- **Blocked.** Stone filled the head space of a clear landing during
  wind-up. The jump was rejected, the caster stayed put and the full
  reservation came back (2,991.88 and 3,012.69 in two runs; the mock
  caster's element changes the ordinary cost).
- **Nearer.** A block appeared in the gaze line, so the ray stopped at a
  face 2.24 blocks away instead of 5.10. The caster landed on the nearer
  face, but settlement kept the reserved far surcharge of 2,950. The
  near jump would have cost 2,725, so 225 was not refunded. Only 0.25 of
  unused upkeep came back.

`longerDestinationDuringWindupSpillsTheJump` covers a longer landing. The [survival jump tests](#finite-survival-supply-for-short-jumps)
cover one Fire character and a loaded remote source. All [natural elements](#december-21-verification) now have a one-block survival trial. The [last-charge checks](#december-21-verification) cover exhaustion and a remote refund.

## Priority 31 tablet restart (2026-12-20)

**Answer.** An installed tablet kept its artifact across a graceful
two-process restart and did not cast by itself after reload. Each later
activation charged only the player who used it, once.

`scripts/hermes-tablet-restart.sh` runs `TabletRestartGameTests` in the
opt-in `vector_regnum_tablet_restart_trial` namespace with the same
receipt and clock restore as the other restart trials.

- **Write.** A connected nonoperator with a 5,000 fixture balance placed
  a ready tablet carrying `VM_HEAT 32, EXECUTE` on amethyst through the
  normal item use. One empty-hand activation installed it and settled
  for 33.75, equal to the installed-circle quote. The amethyst warmed
  from 256 to 288 and the saved wallet was 4,966.25.
- **Read.** The site was unloaded until a visitor arrived. The artifact
  then matched the receipt: ID, medium, installed state, anchor, one
  successful activation and the program hash. Nothing changed for 20
  ticks. The tablet records no owner and the site had no claim, so the
  visitor could use it. The visitor paid 33.75 from their own fixture
  balance and the owner's saved wallet was untouched. When the owner
  returned, one activation charged 33.75 and left 4,932.5. Forty more
  ticks brought no further charge.

**Findings.** These are the December 20 rules. A carved tablet can now be
[broken in survival](#ians-decisions-2026-12-22). A tablet records no
installer. Any nonoperator in reach can use it and pays for it. Installation is saved
before payment is admitted, so a first click with no funds leaves an
installed tablet that cannot be broken in survival.
`TabletReplacementGameTests` already documents that order.

**Evidence.** Hermes, 20 December. Main JAR
`0ea6b0158106b253517a7f1d8e88a5526c59f4f26a6490c6812f6ef182d2a3a3`
passed 711 Java tests and all 310 ordinary GameTests twice, including
the two new spatial wind-up tests. On that JAR the tablet, relay,
multiplayer and all three active-effect restart trials passed again,
and the Hermes diff check passed. The tablet trial passed twice in
total. These are test-only changes, so no client screenshot applies.

## Priority 31 relay restart (2026-12-20)

**Answer.** A programmed automation relay kept its owner, program and
counters across a graceful two-process restart. It ran no frame while
its owner was offline, replayed nothing after reload and charged once
when the owner returned and pulsed it.

`scripts/hermes-device-restart.sh` runs `DeviceRestartGameTests` in the
opt-in `vector_regnum_device_restart_trial` namespace. It uses the same
receipt hand-off and `level.dat` clock restore as the effect trial.

- **Write.** A connected nonoperator with a 5,000 fixture balance
  programs a relay over copper with `VM_INSULATE 150, VM_HEAT 16,
  EXECUTE` on a rising edge. The test uses the same `configure` call as
  the existing relay tests. One redstone pulse settled with a debit of
  44.5, equal to the installed-circle quote, and warmed the copper from
  256 to 272. The owner logged out with 4,955.5 saved. Two further
  pulses were accepted, then dropped with `owner offline; request
  dropped`. They added no heat, held no escrow and left the saved wallet
  unchanged.
- **Read.** The relay chunk was unloaded until a visitor arrived. Its
  block entity then matched the receipt: owner, program hash, 3 accepted,
  1 successful and the last accepted tick. Nothing changed for 20 ticks.
  An offline pulse was dropped again. When the owner returned, one pulse
  settled for exactly 44.5, warmed the copper from 272 to 288 and left
  4,911.0. Forty more ticks brought no further debit or counter change.

**Findings.** This relay had no linked source. A [linked relay](#linked-relays)
now runs without its owner. An offline pulse counts as accepted and starts the
cooldown before dispatch drops it. A returning owner can therefore wait
up to one cooldown because of a frame that never ran. Dispatch also
drops frames silently, without a recorded outcome, when the relay is
unloaded or replaced. Local frames are queued and drained in the same
server tick, so the trial could not leave one queued at shutdown.
`AutomationService.onServerStopping` clears the queue in any case. The
cooldown compares absolute game ticks, so a rewound clock would block
the relay; the read phase restores the saved clock first.

**Evidence.** Hermes, 20 December. Main JAR
`9fcc6a129ef9d323dfb14c0209be8f70922d69e14cc7d45dd31ee2deb1b332d1`
passed 709 Java tests and all 308 ordinary GameTests twice, and the
active-effect scenarios passed again. The relay trial passed twice on
the same sources, with one required test in each of two processes. The
final run is `build/device-restart.XRex6gQV`. The first attempt failed
because the test checked the queue before the end-of-tick drain; the
test now waits for the drain. The change is test-only and alters no gameplay, so no
client screenshot applies. See the [newer tablet replacement checks](#december-21-verification).

## Priority 31 active-effect restart (2026-12-20)

**Answer.** Yes. A paid lamp crossed a graceful stop of the GameTest
server and finished on schedule in a second process. It did not
mint mana, repeat a charge or renew its deadlines. Cleanup left a
different replacement block in place.

**How it runs.** `scripts/hermes-effect-restart.sh <scenario>` starts
two GameTest JVMs in the opt-in `vector_regnum_effect_restart_trial`
namespace. `EffectRestartGameTests` holds the test. The first process
logs a receipt and the runner passes it to the second, so the read
phase compares the save with values recorded outside the world. The
runner keeps copies of the effect file after each phase.

- **Write.** A connected nonoperator receives a fixture balance of
  5,000 mana. That balance is not survival evidence. The player authors
  `VM_BEAM 60, EXECUTE` through the ordinary commands and casts at a
  stone backstop. The quote reserved 183.5 mana including 30 upkeep.
  After settlement there is one contract with one lamp handle, a
  560-tick lifetime and 28 installments of 1.0714. The owner logs out.
  The contract stays active, the effect file on disk holds it and the
  saved wallet is 4,816.5.
- **Read.** The second process reads the player file and effect file
  before anyone logs in. The site is unloaded, so the live record equals
  the file. The owner then logs in at the saved position, which loads the
  chunk normally. On the first loaded decision the lamp is present and
  the ledger has charged exactly the installments due. The wallet is
  unchanged.
- **Conclude.** The other 27 installments followed on the 20-tick
  cadence. At the natural deadline the record moved to cleaned and was
  removed one tick later. The lamp cell was air, the balance was zero
  and the wallet still read 4,816.5. Nothing changed during 40 further
  ticks.
- **Replacement.** After the first loaded decision a glowstone block
  replaced the lamp. The lamp cannot be broken in survival, so the test
  places it directly, as an operator would. The contract ended
  naturally and the glowstone stayed.
- **Unpaid.** A synthetic record with no prepaid balance and an
  installment due 200 ticks after the write crossed the restart. A
  real cast always prepays its whole schedule. The owner stayed offline
  and a visitor loaded the site. At the due tick the record collapsed
  with no partial debit. The collapse was delivered as an offline world
  trace, then the record was cleaned and removed and the lamp cleared.

**The GameTest clock restarts.** The first run failed. `GameTestServer`
builds fresh level data on every launch, so the second process began
at tick 38 after the first stopped at tick 68. Chunks, player files and
saved data persist, and template origins are random. A dedicated server
loads `level.dat` instead. The read phase now restores the saved clock
from `level.dat` before the site loads, only forward, and logs
`EFFECT_CLOCK`. In the failed run the contract simply waited, with no
charge before its next due tick. Effect deadlines and relay cooldowns
are absolute game ticks. A world whose `level.dat` is older than its
data files would extend leases and could stall relay cooldowns.

**Findings to fix or decide.**

- **Fixed the same day.** `PersistentEffectSavedData.load` used to reset
  the whole ledger when any entry was malformed, the schema was newer or
  the list was missing, and the next save overwrote the file. It now
  quarantines a bad entry, a duplicate ID or an entry past the world cap
  on its own and keeps valid neighbours. An unreadable root loads no
  contracts but is preserved in the file's `quarantine` list, so a mod
  downgrade no longer erases saved effects. The list holds at most 64
  records and quarantined records never act. A truncated file is still
  treated as absent by vanilla storage. Orphaned lamps are removed by
  their scheduled-tick fallback. `PersistentEffectSavedDataFailureTest`
  pins both the I/O failure and the quarantine.
- The December 20 trial covered only a different block. The
  [December 21 fix](#december-21-verification) adds ownership checks for
  same-type replacement.
- A crash between collapse and emission was tested on 21 December.
  An unrecorded emission replays once with the same seed. Delivery is
  at least once and bounded, not exactly once.

**Evidence.** Hermes, 20 December. Main JAR
`634f02ca7c63c19b3f8d083ba906af31da82a4475ec6900d95a4ebc4337a525b`.
709 Java tests passed, including nine new save-file failure tests.
All 308 ordinary GameTests passed twice. Each scenario passed twice,
with one required test in each of its two processes. The final runs are
`build/effect-restart.5PWB6Lsh` (paid), `4yIBQwpf` (replaced) and
`LEYHhBjh` (unpaid) on the Hermes mirror. The change is
test-only and alters no gameplay, so no client screenshot applies.

## Compact editor and restart verification (2026-12-20)

Build `c37489bde57f2c3b9cb79147094fdb582ff996cd4aa346c983ef749e1a45473c`
passed 700 Java tests, all 308 ordinary GameTests twice and the
[two-server trial](#multiplayer-restart-trial) on Hermes. The layout tests
check slot label clearance at 1,505 viewport sizes. At minimum height the
slot label takes priority over the reading-order legend.

At 854 × 480 the Veil showcase reached `VISUAL_CHECKPOINT_READY`. A search
for `link` returned three entries. With the movement hint visible, Link's
description appeared below it. Hovering the rightmost slot outlined it
and showed R0 S2 and VM_PUSH_SELF below the diagram. Anchor face and Clear
anchor were readable. The shorter button showed Anchor aimed face on hover.
The temporary unverified-chat notice can still obscure the toolbar at login.

GNOME accessibility was unavailable. I inspected the owned Hermes window
directly. See `visual-evidence/vr20-editor.png`, `vr20-tooltip.png`,
`vr20-stage.png` and `vr20-dial.png`. The latter two show the staged motion
and thermal previews. The earlier gallery photos used the development
client with the movement tutorial temporarily hidden. Its settings were
restored before the final inspection. Both units stopped and 25575 was free.

## Priority 31 multiplayer migration (2026-12-20)

Hermes passed 698 Java tests and all 308 ordinary GameTests twice on
build `46386934fca7a65005518655153b05efbece694c1d82f7c74313e38aac93e755`.

Two nonoperator profiles saved same-named circles with heat settings 12
and 16. The schema-1 owner kept Fire and changed channel from Frost to
Ice. The schema-2 visitor kept the Water channel and changed natural
element from Frost to Ice. The visitor rejoined first and could neither
release the offline owner's private claim nor modify its blocks. After
the owner returned, the visitor could not take over the claim. Only the
owner's release restored access.

The visitor changed heat to 20. Both players rejoined again. Their live
editors matched the separate saved drafts and their balances remained
137.25 and 61.5 mana. The test uses synthetic records and one running
server. Upgrading an archived multiplayer world across a process restart
remains open.

The Veil showcase reached `VISUAL_CHECKPOINT_READY`. The GNOME
accessibility bus was unavailable, so I inspected the owned Hermes
window directly. I saw the hotbar, amethyst and machinery. Pressing V
loaded Typed Vector Step from the server with 138 palette entries.
The movement hint covered part of Diagnostics at 854 × 480. This visual
check used Dev. The two synthetic profiles ran separately in GameTest.
See `visual-evidence/mixed20-world.png` and `mixed20-editor.png` on
Hermes. Both development units stopped and port 25575 was free.

### Multiplayer restart trial

The [isolated runner](scripts/README.md#multiplayer-restart) starts two
GameTest servers in succession. The first saves schema-1 and schema-2
profiles, both named designs and a private claim. The second reads both
player files before login. It checks the claim while the owner is offline,
signs the visitor in first and verifies the returning owner's location.
The visitor cannot release the claim. The owner can. After both players
leave, their files must contain the current schema and the original drafts.
The trial passed on Hermes with matching write and read markers in
`build/multiplayer-restart.wDQ191wo/`. Both compressed files retained
the original balances, capacity and heat settings. The two Frost aliases
became Ice in their respective fields. This exercises a graceful process
restart with synthetic records. An
archived multiplayer world and an interrupted save remain separate tests.

## Priority 31 login check (2026-12-19)

On December 19 Hermes passed 698 Java tests and two runs of all 307
ordinary GameTests. The [separate carrier restart](docs/UNIFIED_MANA_SIMULATION.md#suspended-stock-across-a-graceful-restart-december-19)
recovered all 4,608 quanta as suspended stock. Four
[idle flow cases](docs/UNIFIED_MANA_SIMULATION.md#flow-across-a-loaded-chunk-boundary-december-19)
passed at four different origins. They covered one chunk, two ticking
chunks, an absent receiver and a real unload followed by a return.
A later [same-session test](docs/UNIFIED_MANA_SIMULATION.md#explicit-return-within-the-same-server-session)
kept the original ledger through an explicit renewal at the site. The
old session stayed closed. A fresh four-tick period moved 320 quanta.
Logging in again before the next server callback with the same UUID
retired the old session and preserved all 4,608 quanta. The renewal and
retirement changes affect private tests only. The final logout test build
(`db37508a6df150bd4add601619bd7b583589190e7a0e2d2646b15c337ed25f6d`)
passed all four idle cases at four different origins. The earlier
two-process carrier restart and visual checks used the build below.

The Hermes Veil client reached `VISUAL_CHECKPOINT_READY` on the development
build with SHA-256
`f9b5d39623f00ed5092c58923e08adda4796676a8a82c3988926ac0da980306f`.
The first frame showed a white background. The next two showed the
amethyst cluster, machinery, particles and populated hotbar. The movement
hint and showcase chat covered parts of the view. The GNOME accessibility
bus was unavailable. I inspected the owned window directly on Hermes
(`visual-evidence/master19-return-{check,world,settled}.png`). The private
transfer has no client display. Both development units stopped and port
25575 was free.

One nonoperator profile joined three times on the same server. The first
login gave one two-page note and one tome. After both were removed, the next login restored
the saved flint without replacing either gift. The player requested the manual
with `/vectorregnum guide`. The third login retained one v16 manual and zero
mana. Unaided player trials remain open.

### Schema-2 player migration

A separate GameTest wrote a synthetic schema-2 player file through normal
logout. It checked the compressed NBT before login and after each of two
reconnections. Both the permanent element and the current channel changed
from FROST to ICE and remained ICE on disk at schema 3. The player kept
173.125 mana out of 500, the linked position and dimension, seven amethyst
shards and the v15 receipt. Neither a replacement tome nor a new book
appeared. This covers a player record created by the test. The September
trial below covers an archived world.

### Master Book migration page

The admin page uses the current schema and public manual title. On the
December 19 development build (SHA-256
`b1ebdcf4b00fa5e2b299c77c72c7478a2b3e1ac6cbaa0b045e39e557ea7eab8e`),
the Hermes Veil client reached the showcase checkpoint. The level-2 Dev
operator searched for `migration frost` and got one result. Scrolling
showed the schema-3 conversion, source link checks, starter receipt and
the copy of Field Manual v16 given by `/vectorregnum guide`. At 854 × 480
the vanilla movement hint still obscured part of the upper right.

GNOME's accessibility bus was unavailable. Direct capture of the owned
Minecraft window produced the inspected Hermes images
`visual-evidence/master19-{showcase,top,migration,manual}.png`. Both units
stopped, port 25575 was free and the original operator list was restored
byte for byte.

### September world upgrade

On Hermes, the archived September 29 target-pack world ran with a replacement
client and server JAR (SHA-256
`8f211f4a6d4a07f23dcb069b1642135e5944fb0727a086caf30c948f51cdf4a0`).
The [upgrade script](scripts/README.md#september-alpha-world-upgrade) cloned
the pack and disabled the showcase. After a login, shutdown, process restart
and second login, both saves matched the original in all 18 comparisons.
These covered the UUID, complete 18-stack inventory, 14 magic attachments,
two owner-only claims and empty persistent-effect ledger. The player kept
the authored circle, seven old unlocks, Lightning identity, Arcane channel,
1,627.7933 mana out of 2,000 and the v15 guide receipt.

The original level and player files kept their hashes. The first process
stopped before the session was interrupted. After comparing the saved
player and world records with the first snapshot and checking both JARs,
the restart phase resumed on the same disposable copy. I dismissed the
update dialog and saw a held book, nine occupied hotbar slots and nine
occupied storage slots. Hermes evidence is under
`run/alpha-upgrade.bL344L3Z/` in restarted-hotbar.png and restarted-slots.png.
The profile uses E to drop items, which caused an earlier disposable run to
fail the inventory comparison. Both units stopped and port 25575 was free.

The archived-world run predates two additional idle GameTests, the
schema-2 GameTest and the Master Book migration text. A second comparison
of the snapshots preserved the NBT tag types and exact numeric bytes.
On disposable copies the checker caught both a changed guide version and
the same version stored as a long instead of an integer. This upgrade
covers one schema-3 save. Archived older worlds, active effects in an
upgraded world, placed devices and multiplayer upgrades need separate
evidence. A fresh trial world has since carried an active effect across
a restart.

### Finite survival supply for short jumps

A nonoperator with Fire identity and Arcane attunement authored a bare
teleport from zero capacity. The fixture supplied raw crafting ingredients
and four eight-charge nodes. The player crafted each shard, raised capacity
and drew from the nodes. The same six sigils produced these results.

| Distance | Capacity shards | Full draws | Mana spent | Mana left |
| --- | ---: | ---: | ---: | ---: |
| 1 block | 28 | 28 | 2,699.88 | 100.12 |
| 2 blocks | 28 | 28 | 2,774.88 | 25.12 |
| 3 blocks | 29 | 29 | 2,849.88 | 50.12 |

Each jump required a further 0.25 mana at admission, refunded on settlement.
One draw short with an exhausted link, each cast failed without moving the
player or reserving mana. For one block, 2,700 mana falls short by just
0.13. With a live link, the same jump took one more crystal charge remotely.
Distance reduced its yield to 9 mana and the player finished with 9.12.
This measures supply under controlled conditions. Gathering time, other
affinities and multiplayer economies still need balance trials.

## Development checkpoint for priorities 31–35 (2026-12-16)

This is the development source, not the published priority-29 alpha. The
guarded Hermes suite passed **513 JUnit tests and 240 Minecraft GameTests**.
All 118 JUnit suites ran without skips, errors or failures. Three full live
runs passed on the same clean mirror at different test origins. The binary
development artifact for this snapshot has SHA-256
`30fc7312b7be0b9b4e4b96a3a5b353382ba0367a4229fa65153332504f532e08`.
This is an integrity reference, not a release or a reproducibility claim.
Use matching client and server builds (field sight snapshot protocol 2).
For reproducible instructions see [the experiments](docs/EMERGENT_MAGIC.md#light-and-materials).
Use the [player sheet](docs/SURVIVAL_TRIAL_PLAYER.md) for the blind trial
and the [moderator sheet](docs/SURVIVAL_TRIAL_MODERATOR.md) for controls.

| Priority | Implemented and exercised | What the result does not establish |
|---|---|---|
| 31 | Paid authoring without unlock purchases, old attachment compatibility, v16 guide, second-edition admin reference and live revocation, post-discount jump pricing and proposal checks | Exhaustive help for every interaction and historical whole-world upgrade testing |
| 32 | Paid light through ice, water, glass and connected dry panes, stable expiry, route reversal, lift, full-sink refrigerator recovery, furnace and thermostat | Blind five-device invention by human players or balance across economies |
| 33 | Anchor-centered linear, quadratic and uniform profiles, shared transfer width, same-body opposing forces, stopping a push on a body the caster did not select, branch guards, revoked permissions, practice-gated sight and low-detail geometry | All geometry proposals or crowded-server readability |
| 34 | Typed editable library operations, temporary forms, heat-to-beam conversion, committed contours, batch impulses, material swaps, paid books, scrolls, engravings, tablets, relays and solo rituals, stale activation rejection, consented cooperative status compositions | Mixtures of heat with effects that cannot be undone, or companions other than Progression |
| 35 | Five crafted instruments, copper trials, journal inspection, comparison and lectern transfer, four optional lessons, villager and shelf clues, opt-in peer instruction, manually placed thermal and optical stations, a paid student revision | Authored story campaigns, human understanding or a complete multiplayer playthrough |

The Mana Meter now samples personal and reservoir balances separately.
A raw conduit delivered 160 μ to a vial in 20 ticks. An authorized draw
then reduced its balance by 100 μ over the next 20 ticks. The meter showed
both signed rates. A second draw within one tick showed only the change.
Additional cases checked replacement, a private claim and a revoked crystal
link. Passive conduit inputs and comparators retain their original rules.

A repeated live run initially exposed an intermittent Field Sight test.
The isolated fixture uses a stationary caster and a visible subject, then
checks paid settlement and visibility before, during and after invisibility
without recasting. The final three live runs include those assertions.

The final Veil capture `visual-evidence/hermes-window-20261217T032744Z.mp4`
starts at the end of the heat path. It shows both optical paths at
2.5 s, the intersecting fields at 8.5 s and a clear view at 15.8 s. It
does not show the heat junction. Only `FieldMotionGameTests.class` differs
between the two JARs. The client code and assets are identical.

For the complete sequence, the preceding 513/240 Veil recording
`visual-evidence/hermes-window-20261217T031821Z.mp4` shows a heat junction at
0.8 s. White chevrons point into the junction from below and out along both
upper branches. At 8.5 s the glass path bends and the mirror path returns.
At 15.8 s the overlapping fields have segmented rims and directional marks.
The fields are gone by 22.5 s. These are staged cues, not a player trial.
Separate paid GameTests check signed heat flow after publication, including
64 then 56 units through iron, one unit on each link and zero flow.

Previous visual proof: the 476/184 Veil recording
`visual-evidence/hermes-window-20261217T022413Z.mp4` shows marked bends on
the upper ray and a lower reflected V at 5.5 s. At 12.7 s, overlapping
segmented boundaries are visible even against sky after adding a dark
backing to the strokes. Both paths and fields have cleared at 18.5 s.
The preceding built-in recording showed the same geometry before the
contrast change. It is a staged rendering check:
the client receives known geometry. It does not prove human recognition,
real users earning or toggling sight, or crowded multiplayer behavior.

Each of the 20 curated designs has an individual live survival example:
a non-operator borrows a bound book, copies the design and casts their
own draft for its quoted price. The checks cover six combat designs,
six movement and defense designs, five utility and detection designs,
and three automation designs. The same suite rejects stale, absent or
wrong-dimension actors where relay or ritual authority is required.
It does not establish that a human could invent those designs from scratch.

The optional Light Station uses the same paid input on matched glass lanes.
Plain glass leaves 180 ticks of light and the blue stained glass lane 130.
An iron return behind the original eye, in the starting voxel, lasts 170
ticks. No station is automatically generated in a player world.

A separate migration exercise passes the same real bound spellbook between
a fresh survival player and a player loaded from mixed legacy attachments.
Both copy and edit it independently, fail cleanly without mana, and pay
equal charges under matched settings. Old permanent-stone programs remain
readable but cannot publish permanent matter, even as raw programs. A
temporary stone control still settles, tracks its cells and cleans up.

The teaching fixture transfers a physical Book and Quill between distinct
survival actors. Starting from identical ambient copper, the author pays for
a 24-unit heater and the learner changes the design to 48 units. The resulting
readings are 280 and 304. A missing reserve blocks each attempt. The original
draft and book remain independent. The claim test separately revokes one
caster's permission and observes the still-authorized field on the same body.

## Priority 32 motion and force (2026-12-16)

Ten more editor sigils cover body and axis selection, anchoring, impulse,
rotation of velocity, drag, timed thrust, gravity, kinetic capture and heat
drive. Heat and motion share the same paid transaction. The Master Book
and docs/EMERGENT_MAGIC.md describe the formulas, controls and examples.
The older stack operations keep their existing behavior.

- Hermes passed 382 JUnit tests and 101 required NeoForge GameTests. A mock
  player's supplied downward velocity charged amethyst. A second cast spent
  that heat on upward motion. A powered relay lifted a live pig. Tests also
  covered recoil, braking, rotation, blocked sight, loss of support, gravity
  expiry and an invalid sequence refund. Random trials checked work and
  momentum over 25,000 changes.
- The Veil client showed opposing cyan trails and a lower gold trail in
  visual-evidence/vr32-motion.png. The showcase used a simulated pair and
  a fixed conversion impulse. Other showcase motes overlap the trails.
  Searches in vr32-force.png and vr32-capture.png showed both entries.
  The vanilla tutorial covers part of the diagnostics area at 854 × 480.
- The verified jar is build/priority32/vector-regnum-motion-dev.jar.
  SHA-256 10c617adad53f05d5f9690cc5be7ff8300e8269e828eef8c99dc0732d585f292.
  Both Hermes development units stopped. Loopback port 25575 was free.
  No local game launch or modpack deployment. Human fall timing, latency
  and multiplayer balance still need playtesting. Keep priority 32 open
  for light, containment, further materials and the five-device player trial.

## Priority 32 thermal verification (2026-12-16)

The heat portion is implemented in the paired development build. The other
priority 32 disciplines and the full player-led device trial remain open.
The thermal results below supersede the earlier prototype notes.

- `VM_TURN` bends an eight-block route. Shared physical cells retain one
  capacity budget. Gold absorbs less than copper. Diamond and netherite
  extend containment. `VM_ABOVE` complements `VM_BELOW`.
- Passive heat spreads through permitted loaded solids and air. Warm air
  rises and cold sinks. Water freezes, melts as ice and evaporates over a
  charged surface. A crouching amethyst shard user can measure a block or air.
- The Master Book and docs/EMERGENT_MAGIC.md cover thresholds, reaction
  costs, persistence, relay setup, failure cases and limits. The survival
  relay tests froze water after three pulses and restarted a heater after
  cooling. Broken sinks, missing mana, power cuts, occupied water and
  offline owners were tested.
- Hermes passed 377 JUnit tests and 92 NeoForge GameTests. Schedule and
  ownership persistence passed a serialization round trip. Direct client
  inspection showed distinct cold and hot needles, a six-ray ice pattern
  and both editor entries. Evidence is in visual-evidence/vr32-dial.png,
  vr32-turn.png and vr32-above.png. The dial preview used fixed values.
  The vanilla movement tutorial still covers part of the diagnostics pane.
- Both development units stopped and port 25575 was free. The local jar
  is build/priority32/vector-regnum-thermal-dev.jar. No modpack deployment.

## Priority 32 surface reactions (2026-12-16)

A warmed surface reaching 512 can process the caster’s single plain drop
through the server smelting recipe. Each cooking tick costs one surplus heat.
Each obsidian face holds newly stored heat or cold for 100 ticks. See the
Master Book for the two-pulse gold experiment. The hold is sampled when the
charge settles. Passive diffusion was added in the thermal verification pass. General containment fields remain separate.

Hermes passed 370 JUnit tests and 77 GameTests. Raw iron, glass, remote gold,
stack handling, ownership and custom names passed. Three inspected frames
in `visual-evidence/vr32-plate.png` show four orange arcs at a preview point.
The preview does not include the item. Server GameTests verified conversion.
Both dev units stopped and port 25575 was free. The paired dev jar is
`build/priority32/vector-regnum-contact-dev.jar`. No pack deployment.

## Priority 32 straight heat paths (2026-12-16)

`VM_SPAN` selects a distance from one to eight blocks along `VM_LINK`.
Each intermediate block absorbs one eighth of the passing heat rounded down,
up to free space. Overlapping paths share capacity and invalid paths refund.
The Master Book includes the four-block copper experiment. Heat settles
together. Only the visual pulse takes four ticks per segment.

Hermes passed 368 unit tests and 71 GameTests. The four-frame preview shows
the pulse traveling through three arcs using temporary copper cells.
See `visual-evidence/vr32-span.png` and `visual-evidence/vr32-span-editor.png`.
Search found Span at 854 × 480. The tutorial still overlaps diagnostics.
The jar is `build/priority32/vector-regnum-span-dev.jar`. No pack deployment.
The subsequent surface and thermal passes cover smelting and thermal containment.

## Priority 32 directional heat (2026-12-16)

`VM_LINK` selects any adjacent face. Each block has one throughput limit per
cast, even if the circle returns to the same face. The client draws a curved
ribbon for each net transfer. The Master Book includes the iron and wood split.

Hermes passed 364 JUnit tests and 69 GameTests, including a relay split and
a refund covering both blocks. Direct inspection of the synthetic preview
showed a thicker, higher branch for the stronger flow. Search for Link worked
at 854 × 480. The vanilla tutorial still overlaps the diagnostics panel.
Local evidence is in `visual-evidence/vr32-ribbon.png` and
`visual-evidence/vr32-search-final.png`. Both development units stopped.
The jar at `build/priority32/vector-regnum-links-dev.jar` is for paired dev
clients and servers only. No pack deployment. Longer links, smelting,
containment and the full device trials remain open.

## Priority 32 thermal prototype (2026-12-16)

Seven energy sigils share heat between casters and across casts. Hand casts
target a surface. Installed casts use the block beneath the relay or tablet.
See README and docs/EMERGENT_MAGIC.md for the copper experiment and limits.
The Master Book includes two thermal chapters.

Hermes passed 362 JUnit tests and all 68 NeoForge GameTests, including
shared heat, serialization, installed light and lift, expiry and refund.
The dev jar is in `build/priority32/vector-regnum-priority32-dev.jar`.
No pack deployment. Another pack client occupied Hermes, so direct visual
inspection of the palette, motes and beam remains open. Next steps include
arbitrary links, device trials, smelting and broader motion and containment.

## Priority 31 progress (2026-12-16)

The development source removes the seven discovery requirements, paid research,
school commands, locked manual pages and research advancement. Existing saves
retain inert IDs. First join gives a short note and the starter tome.
The detailed player manual is available on request. At this early checkpoint
the 20 library commands were directly usable. The later priority 34 work now
requires the matching editable design; a spell name alone cannot create it.

Teleport charges 2,500 mana plus 75 per started block in addition to the
ordinary discounted cost. Recheck the target at execution and refund if it
exceeds the reservation. The first Master Book edition opens via
`/vectorregnum master` with per-page operator checks and no inventory item.
Routine casts no longer print detailed quotes or VM queue messages.

Hermes passed 357 unit tests and 65 GameTests. Coverage includes a fresh
survival cast, old save flags, attempted privilege elevation, insufficient
funds, a funded jump and a changed destination with full refund. The Dev
operator saw 161 entries. Search, paging, live command usage and scrolling
worked. See local evidence `visual-evidence/vr31-{index,commands,scroll,final}.png`.
The vanilla movement tutorial overlapped the upper right of the page at
854 × 480. The temporary operator was removed and both dev units stopped.

Keep 31 open for exhaustive reference coverage, live revocation and migration
checks, note layout inspection and survival cost tuning. Borrowed-book editing
remains part of 35. No release or pack replacement.

## Current conversation checkpoint (2026-09-30)

- [ ] Recover the old ChatGPT spell-editing website demo. Ian's current
  requested continuation is this search; resume T3 thread
  `63f126cc-6f52-4d47-bc86-df54540f84ad` ("Publish Progression Showcase").
  The reference recording is
  `/home/iank/Downloads/20260502-1817-36.5466658.mp4` on the main PC.
  Inspected frames are in `visual-evidence/spell-editor-reference/`;
  Hermes has the recording and contact sheet in
  `.audit/spell-editor-recovery/`. The demo shows nested sigil circles,
  animated dotted paths, and labels `loop_tick`, `signal`, `bind`,
  `execute(red)` and `execute(green)`. Around 14 seconds it switches to a
  simpler spell. The Regnum Hub landing-page circle was rejected as the
  wrong site. The demo's source and URL are still unfound. Searches checked
  local web files, older archives, T3/Claude references, browser-history
  matches, GitHub repositories and all 19 surviving Vector-Regnum branches.
  April 30, 2026 branches preserve sigil SVGs, circle JSON/image tools and
  a Windows batch spell manager, but no browser editor. Continue searching
  older ChatGPT conversations/exports and archived or deleted source history
  around April 30–May 2; the date is inferred from the recording filename.
  Completion requires locating the actual source or hosted demo and comparing
  it with the recording. Modrinth publication remains canonical priority 30a.

## Language/runtime follow-up

- [x] Direct clockwise circle-to-vm2 lowering for typed values, memory,
  arithmetic/logic, control/time, perception, and physics sigils.
- [x] Fabric tick scheduler and read-only perception/world-effect boundary.
- [x] Static stack-type analysis before execution (runtime faults are already
  precise and bounded).
- [x] Executable creation/form opcodes with concrete material/rarity,
  permanence, volume, duration, range, replacement, and permission constraints.
- [x] Generic lowering/execution for every semantic library opcode through one
  opcode-driven semantic adapter shared by all 20 curated spells.
- [x] Multithreaded automation ingress with immutable data and explicit
  many-producer/single-server-thread queue, VM, world, and mana ownership.

## Player authoring and teaching

- [x] Command-based server-authoritative editor and persistent draft.
- [x] Save, inspect, validate, copy into media, and recover via checksums.
- [x] Animated actual circle topology with compiler order/error highlighting.
- [x] Versioned Field Manual v14 with exact crystal/media/infrastructure/ritual recipes and commands,
  data-driven visual elements, search/history/bookmarks/scaling/scrolling,
  progression gating, live recipe/item rendering, and a native Ponder action.
- [x] Illustrated custom Field Manual inspired by Patchouli/Lexica Botania and
  GuideME: a distinctive but familiar visual layout, categories and search,
  history/bookmarks, contextual links from relevant content, annotated circle
  and mana diagrams, live recipe/item displays, progression-aware chapters,
  data-driven/localizable pages, and legible rendering across GUI scales.
- [x] Prototype native and maintained-library implementations on Fabric 1.21.1;
  select one using dependency stability, extensibility, visual identity,
  accessibility, authoring effort, and compatibility as explicit criteria.
- [x] Graphical/in-world placement editor with discoverable sigil palette.
- [x] **Create-style spell/scroll Ponders** showing compilation, execution,
  mana breakdown, and representative failure states step by step.
- [x] Advancements/tutorial sequence that guides the complete survival arc:
  [18 steps from one root](#steps-of-the-survival-arc).

## World, progression, and automation

- [x] Constructible finite crystal sources, capacity growth, extraction,
  elemental compatibility, attunement, and loaded-source remote draw.
- [x] First survival recipes, seven persistent research unlocks, and two
  advancement guidance entries.
- [x] Deterministic natural crystal world generation, geology/rarity balance,
  source recharge/growth, persistent progress, three storage/conduit tiers,
  loaded-chunk routing, restart-safe transfer, recipes, and upgrades.
- [x] Redstone logic expansion, remote activation, bounded data bridges, and
  multithreaded automation ingress with server-thread world ownership.
- [x] Formal chunk-unload, claim, team, PvP, and multiplayer permission policy.

## Content and release quality

- [x] Useful 20-spell library with concrete bounded world effects, including
  Fireball, Storm Arc, Tidal Prison, Stone Aegis, and safe loaded-destination
  Teleport programs.
- [x] Persisted scheduled expiry for temporary light/redstone spell blocks.
- [x] Stable bounded presentation IR, codec, S2C execution-event bridge, and
  budgeted client runtime shared by library and player-authored spells; see
  `SPELL_PRESENTATION.md`.
- [x] Richly layered compiler-generated spell presentation. Every production
  spell receives a readable primary gesture
  supported by restrained microeffects across form/motion, illumination and
  atmosphere, spatial audio, tactile response, impact, and aftermath. The list
  is intentionally non-exhaustive, and the system should generate additional
  context-appropriate layers from spell semantics.
- [x] Priority-20a Veil-backed modular renderer with full Veil ownership of
  particle animations except enchanting-table particles, plus a built-in
  truth-telegraph fallback. Migration, automated enforcement,
  Hermes-present/absent gates, and the human-controlled Main-PC desktop
  attestation passed 2026-08-21.
- [x] Original Vector-Regnum block/item texture pass for the packaged alpha.
  Further presentation polish remains iterative.
- [x] Sixteen production Fabric GameTests in the frozen legacy repository cover commands, attachments,
  media/block-entity round trips, crystal interactions, timers, serialized
  restart contracts, two-player isolation, claims/death migration, relay
  persistence, remote ownership, and redstone/data behavior.
- [x] Sixty-two production NeoForge GameTests replace and extend the legacy integration
  coverage and add live registration parity while preserving and expanding the
  loader-neutral JUnit suite.
- [x] Server configuration, elemental/reagent/upkeep balance reports,
  deterministic work and observed compile profiling, accessibility boundaries,
  scripted survival/multiplayer checks, lifecycle/restart coverage, broader
  abuse protection, and isolated target-pack compatibility.
- [x] Partial Spanish localization, alpha release packaging, changelog,
  inspected screenshots and validation clips, migration notes, distributable
  artifacts, and installation docs.
- [ ] Public Modrinth release, priority 30a. The progression video is done (priority 30).

## Recovered SMP design

The canonical decisions extracted from the recovered design—including the
NeoForge transition, elemental identity, reagents, upkeep, shared memory,
per-ritual consent, safety constraints, and project boundaries—live in
`docs/SMP_INTEGRATION_DECISIONS.md`. Broader SMP systems are deliberately
separate projects; see `docs/REPOSITORY_MAP.md`.
