# Survival magic trial: moderator protocol

Give participants only the [player sheet](SURVIVAL_TRIAL_PLAYER.md). This
protocol contains control outcomes and is not part of the blind trial.

## Setup and scoring

1. Use an isolated, backed-up survival world on the candidate build, not a
   live SMP save. Record the build, settings, claim/PvP policy, resource
   allowance, and time limit. Prepare equivalent plots with stocked ordinary
   materials, mana, authoring tools, relays, redstone, and the normal
   instruments. Only the moderator uses the operator-only Master Book,
   separately from either player. Include a dark lane, a safe low lift bay
   with a clear landing, and a separate owner-controlled claim. Keep the
   invention plots loaded and free of prebuilt examples. Do not change mana
   or heat behind the scenes during a scored attempt.
2. Recruit two consenting players. The inventor works first; keep the second
   player out of sight and give them no solution. Use ordinary non-operator
   accounts. Give each device up to 15 minutes of unaided play by default;
   use the same announced limit across participants. Reset stocks, starting
   readings and mana between matched attempts. Record preconditions that
   cannot be matched and do not treat those runs as controlled comparisons.
3. Score each task **I** (meets all criteria independently), **A** (meets
   criteria after help), **P** (only some criteria met) or **N** (not shown).
   A self-found rule or instrument in normal in-game documentation is
   independent; copying a finished design or receiving directions is
   assisted. Record the source and exact first useful hint. If asked, start
   with a measurement prompt, then a Field Manual topic, then a specific
   suggestion. Do not overwrite the unaided result when a coached retry
   succeeds. Capture the authored circle and layout after the attempt.

## Device success criteria

| Device | Minimum demonstration |
| --- | --- |
| Flashlight | On a dark lane, the paid cast gives usable light where aimed, not just particles. An opaque obstacle prevents light beyond it in the matched cast. The light expires; record endpoint, light reading or comparable frame, mana, and time. |
| Refrigerator | Measured target temperature decreases while the sink warms and a nearby untreated sample does not cool by the same amount. Record paired temperatures and actual mana. Repeat with the sink removed; it must not provide the same cooling. |
| Furnace | One ordinary raw item becomes the expected output on the intended heated surface, and the raw item is consumed once. A matched unheated or unpowered control stays raw. Count input/output and measure mana and target heat. |
| Levitation platform | A willing rider rises from a marked start in a cheap, low test bay with a safe landing. Log height and powered duration. Cut supply; note the last powered pulse, any remaining paid effect, and actual descent. Stop if damage is possible; fall safety and timing are human observations, not inferred from particles. |
| Self regulating heater | From a cold start, it reheats without hand recasting; from a warm start it does not add unnecessary heat at a matched decision tick. After cooling it resumes, with no new paid pulse during a supply cut. Log target band, readings across cycles, and mana. |

Judge behavior, not whether the player used the reference circle. A declared
threshold, a source that is held but still hot, or an existing paid lease is not
evidence of a new pulse. Use the same observation horizon and distinguish a
quoted cost, reserved mana and settled mana where instrumentation permits.

## Matched controls (moderator only)

After the unaided trial, the optional [light station](LIGHT_STATION.md) in
a disposable map isolates transmission and reflection. A 24-unit beam
through plain and blue windows should produce lights in the same relative
cell for 180 and 130 server ticks respectively. Ask which changed first:
endpoint, duration, or both? Compare the separate return lane afterward.
Keep the reference notes away from players during the blind phase.

The numbers below are the **synthetic fixture assertions**, not targets for
blind attempts, new execution results, or evidence of human learning. For
player-facing A/B trials, hold layout, permissions, readiness, mana, timings and
starting heat constant, and record both observed outcomes even if the absolute
numbers differ. Let effects settle before resetting, not while a route is live.

| Control | Change only | Fixture expectation |
| --- | --- | --- |
| Reverse link | Flip the authored direction in a symmetric copper route. Reset source to 512 and four receiving plates to 256 before each redstone edge. | Selected middle/end reach 272/368, opposite leg stays 256/256 and source is 384 either way. Total heat and settled mana are unchanged by mirroring. See `InstalledReverseLinkGameTests.reversingThePaidLinkMirrorsItsRouteWithTheSameCostAndHeatBalance`. |
| Sink capacity and recovery | Keep the fridge route and pulse timing; hold initial sink at 1019, then let it fill and reopen room by resetting it to 900. | First paid pulse adds 5 sink heat and leaves cold plates at 254. At 1024 the paid pulse adds no cooling or spill. Restoring sink room gives 1000 at the sink and 214 on the cold plates after the next paid pulse. Missing sink is a separate matched control, not evidence of saturation. See `RefrigeratorSaturationGameTests.saturatedRedstoneRefrigeratorStallsAndResumesWhenHeatSinkHasRoom`. |
| Material swap | Change only the middle conductor, iron to copper, on the same paid installed path. | Iron run takes the sink from 256 to 326–328; replacing iron with copper results in a 142–144-unit gain on the following pulse measured from its own pre-pulse value. Inspect the conductor and sink, not just the cast effect. See `ThermalMaterialSwapGameTests.samePaidInstalledRouteResamplesTheSwappedConductor`. |

## Lesson transfer, readability and cleanup

- The inventor hands over an in-game handwritten book with a hypothesis,
  one variable to change and a measurable observation but no finished
  circle. Without live coaching, have the second player reproduce the
  baseline, predict a modification and make a new working application.
  Score those three separately. Ask each player what cue they trusted, what
  they expected next, and what reading or wording surprised them. First
  capture the exact language or cue. Then pass the recorded journal design
  to the learner and check whether they can study, revise and pay for an
  independent working copy without changing the original book or circle.
  Score this separately from the unaided attempt. Finally, the moderator
  checks whether the Master Book explains each result and notes any gap.
- With both players present, compare the caster's view and another player's
  view of a visible route and an overlapping or opposed field. Ask the
  second player to point out source, direction, affected area, cancellation
  or shutdown before showing readings. Repeat with a wall and a separately
  owned claim, explicit permission followed by revocation, and PvP denied.
  Check that forbidden targets remain unaffected and hidden body/source
  readings are not disclosed. Record any misleading cue, visible range and
  latency. Do not attack another player's character to test permissions.
- In the isolated copy only, check power removal, owner logout and return,
  and normal unload/reload or a planned restart. Observe whether new work
  stops, spent and reserved mana settle, effects expire without duplicates,
  and relays only resume with valid owner, power and permissions. Do not force
  load chunks or bypass claims to make a result pass. Stop all devices,
  restore claim settings and remove temporary plots or discard the copy.

## Blank run log

Build/settings/world: __________  Date: __________  Time limit: __________
Participants/roles (aliases): __________  Evidence location: __________

| Trial | Prediction / initial state | Only change / final readings, ticks and settled mana | Score / cue or first hint |
| --- | --- | --- | --- |
| Flashlight | | | |
| Refrigerator | | | |
| Furnace | | | |
| Levitation platform | | | |
| Self regulating heater | | | |
| Reverse link / sink capacity / material swap | | | |
| Lesson: reproduce / predict / new application | | | |
| Two views / claim / lifecycle | | | |

[ ] Synthetic fixture version/results recorded separately
[ ] Independent and assisted results recorded separately
[ ] Confusion and observed fall timing captured, or marked not observed
[ ] Cleanup and privacy checks recorded
