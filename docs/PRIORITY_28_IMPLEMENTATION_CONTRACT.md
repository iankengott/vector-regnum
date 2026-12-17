# Priority 28 implementation contract

This file fixes the acceptance boundary for roadmap priority 28. It is the
shared contract for delegated work and the parent integration pass. Delegates
may not edit it.

## Required candidate

- Keep hard VM, world, payload, lifetime, and ownership ceilings compiled and
  fail-closed. Server configuration may preserve or tighten a hard ceiling,
  never remove it.
- Make the live casting defaults and loader-neutral defaults identical. The
  accepted reagent potency is 5 mana, 4 casting ticks, 1 upkeep, and 0.15
  instability per unit. Final floors remain 1 mana, 5 casting ticks, 0.25
  upkeep, and 0.25 instability.
- Preserve the canonical 100/75/50/25 elemental matrix. Report all four bands
  against source income, spell cost, upkeep, and reagent floors.
- Preserve the established mana economy unless measured evidence finds a
  broken path: zero start, 100 capacity per shard, 5,000 maximum capacity,
  100 mana per source charge, eight mature charges, 200/1,000/8,000 storage,
  and the current three conduit envelopes.
- Add a server-global cast admission ceiling alongside the existing per-player
  ceiling. The alpha bounds are 32 active casts and 128 starts per 20 ticks.
- Rate-limit serverbound editor and Ponder requests per authenticated player,
  clear retained state on disconnect, and keep the limiter itself bounded.
- Reconcile the natural-crystal configured-feature height data with the height
  range actually used by the custom feature.

## Rerunnable proof

- A focused verifier must check source boundaries, JSON, shell syntax, the
  priority-28 GameTest count, and focused JUnit classes.
- A Hermes-only balance/profile command must write deterministic TSV reports
  for all 20 spells, casting policy, four affinity bands, source/storage/
  transport economics, VM work, automation admission, effect-ledger bounds,
  and cast admission. Wall-clock measurements are observations, not pass/fail
  thresholds.
- Production GameTests must add a survival-mode first-mana-to-first-cast path,
  a two-player contention/isolation path, live configuration assertions, and
  rejection-without-resource-loss abuse coverage. Existing priority-25 and
  priority-27 multiplayer tests remain part of the complete matrix.
- A clean start followed by a preserve-world stop/start must prove player and
  world persistence through a real process restart.
- Compatibility must run only in isolated Hermes development directories on
  loopback port 25575. It must hash every copied target-pack artifact, exercise
  a dedicated server and client, and name the exact tested snapshot. The live
  Prism checkout and production Regnum server are read-only.
- The ordinary guarded Veil client must reach a priority-28 checkpoint. Direct
  inspection must confirm the checkpoint text and staged scene. A one-client
  image is not multiplayer evidence.

## Closeout boundary

Priority 28 may be checked only after the complete Hermes build, all JUnit
tests, every production GameTest, the focused verifier, profile/balance
reports, public-clone overlay diff, lifecycle restart, compatibility run, and
guarded client inspection pass. Both development units must stop and port
25575 must be free.

Priority 29 remains unfinished. Release packaging, localization, final art,
published screenshots/video, migration/install documentation, distributable
artifacts, and the Regnum Hub image update do not belong in this change.
