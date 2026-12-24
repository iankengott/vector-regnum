# Ambient mana goggles

The goggles show a local sample of a modeled ambient field. **Density** is
one normalized value from 0 to 1. The HUD rounds the center sample to a
percentage. It is not a mana balance, a rate, or a reading for an arbitrary
point under the crosshair. **Flow** is a separate signed three-dimensional
vector with bounded magnitude. Static tapered strokes follow that vector;
the tip indicates its direction. Brightness and width are supplementary cues,
not the only way to read it.

## Equip and read

Craft a pair in a regular crafting grid using four leather, one amethyst shard,
two glass panes, and one copper ingot:

```text
Leather     Amethyst shard  Leather
Glass pane  Copper ingot    Glass pane
Leather     Empty           Leather
```

Right-click while holding them or move them into the head slot. They replace
the helmet and provide no armor. With no screen open, press **G** (the default
Mana Goggles binding) to turn the view on or off. New wearers start in Coarse. While the view is on,
hold **Shift** and press **G** to cycle Coarse → Middle → Fine → Coarse.
Shift alone or a shifted press while off does not turn it on. The last
accepted mode is remembered across wearing again and reconnecting.
The overlay itself never automatically turns back on.

Each view uses a different real sampling footprint, not a change of
opacity. Spans are measured between outermost sample centers. Missing
permission, visibility or loading can reduce the actual effective area.

| Scale | Lattice and spacing | Span | What is sampled |
|---|---|---|---|
| Coarse | 7 × 3 × 7; 8 horizontal, 4 vertical | 48 × 48 × 8 blocks | Regional averages all around you, with longer traces which stay relevant when you turn |
| Middle | 5 × 3 × 5; 3 horizontal, 2 vertical | 12 × 12 × 4 blocks | A broad forward neighborhood up to 12 blocks; nearby eligible nodes can change it |
| Fine | 5 × 5 × 5; 1 block | 4 × 4 × 4 blocks | A dense, narrow gaze focus within 7 blocks; the previous focus fades out on a turn |

Coarse averages five permitted positions per available center and neither
turns with the camera nor samples local nodes. Middle and Fine start their
focus only on the approved prefix of the real sightline. Samples behind a
blocker or outside the cone are absent. The HUD reports the authorized
focus sample, not a guessed field or the value of a targeted inventory.

The target cadence is one fresh snapshot per wearer every 10 server ticks
(about twice per second at 20 TPS). Mode requests are also spaced by 10
ticks. The server caps simultaneous wearers at 24 and computes at most three
snapshots per tick. The client rejects stale samples after 32 game ticks, or
sooner if you move too far from their origin. The HUD displays **No center
sample** if the current focus has no authorized sample. Removing
the goggles, switching off, changing dimensions, or disconnecting clears the
view; re-equipping or reconnecting does not turn it back on.

Use **O** (default Presentation Accessibility binding) for Reduced Motion,
photosensitivity, or lower density. These settings keep stationary
directional marks and reduce the number and opacity of paths. Lines respect
terrain depth and visibility. This is not Minecraft Night Vision: it does
not change ambient lighting, reveal surfaces behind walls, or scan players.

## Where readings come from

The regional pattern is deterministic for a given position and dimension.
The server derives its salt from the dimension, world seed, and a private
random 16-byte key kept in world SavedData. The key is created only for a
valid sample, persists across normal saves, and is replaced if malformed.
Neither the key, the seed, the derived salt, exact source positions, player
identities, nor stored mana balances travel in the snapshot.

Middle and Fine can respond to a real Mana Crystal Node's current charge.
The sampler considers existing node block entities in already-loaded
columns within six blocks of the wearer's eyes, and takes up to six visible
permitted sources from a bounded candidate scan. It requires the node to be
the first solid hit on the source ray. Empty, occluded, unpermitted, or
unloaded nodes contribute nothing. A busy column's bounded scan may omit a
node. The resulting scalar and vector change is an ambient observation,
not an exact readout of node charge. Unloaded, protected, or out-of-world
sample cells are absent, not zero readings, and the sampler does not request
chunks. Only the authenticated wearer can receive a snapshot.

These observations do not draw or grant mana, change existing mana stores,
create ambient worldgen, or show other players or their resources. **J**
(Field Sight by default) remains a separate learned view of eligible paid
force fields, their shapes, and interference. It does not require goggles.
The goggles do not grant Field Sight skill, reveal those fields, or let a
viewer affect anything.

## Natural hearing prototype

The ambient layer can also give an unaided first clue. Only unusually broad,
coherent current can sound, and only as a faint, short spatial grumble. A static
or diffuse field cannot hum just because density is high. It uses the same
signed current and area flux as the goggles observations, and no glyph, player
identity, world key, exact source location or nodal data is sent to the listener.
This is not spell audio. Ambient volume and the presentation audio control
both apply. If the goggles view is active, only that layer can play.

One unforced cue in the world [has been recorded](../ROADMAP.md#hearing-a-natural-current).
It is very faint. Do not infer a cue from a visual field or assume a quiet
area has no mana.

## Verification and human trial

The older small-footprint goggles checkpoint passed 540 Java tests and two consecutive
full runs of 250 live tests after an older aiming fixture failed once. Its
guarded fixed camera capture showed Coarse 58%, Middle 66% and Fine 65%.
At the identical pose, removing the temporary node's charge changed Fine to
62% and left Coarse at 58%. The HUD cleared on toggle off. The directional
lines were visible but faint in daylight. That checkpoint did not include the
later paid thermal coupling or natural audio. No command is needed for the
ordinary goggles controls below. The new broad and gaze-centered footprints and remembered fidelity are a separate, still unverified candidate.

1. In an approved test world, stand still next to a visible, charged node.
   Wear the goggles and use G. Wait for the HUD, then compare all three
   scales with Shift + G without moving. Compare the common center and
   directional tips, not just the colors.
2. With room in your mana reserve, use the node's normal empty-hand
   interaction to spend a charge from within reach. If using the node moves
   your character, return to the identical block before comparing again.
   Stay on the same mode and allow the next sample. Coarse should not
   respond to the charge change. Middle and Fine may change subtly; the
   rounded percentage need not change on every draw.
3. Block the line of sight to the same charged node without moving the
   observer, then reopen it. Compare at the same position. Remove the
   goggles and check the ambient display disappears. J is a separate
   control; only a player who earned Field Sight can check it.
4. Repeat at low density and with Reduced Motion, then ask another player
   wearing their own pair to describe direction and the difference between
   scales unaided. Record what they inferred and what they mistook for
   stored mana. Treat this as player evidence, separate from scripted
   registry, permission, and packet tests.
