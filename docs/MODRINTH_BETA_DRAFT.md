# Beta listing

The page text and version notes for [beta 1](../ROADMAP.md#beta-1-package). Ian approved the trailer and the upload on December 25.
Modrinth has them as version `h7ij6sDs`.

[Beta 2](../ROADMAP.md#beta-2-package) keeps this page. It adds the video of
[a wizard alone in the arena](https://youtu.be/31M8GW9gy5g) and three things to try: a wait between two effects, a jump that is
held open, and a circle cut into the ground. Its texts are in `out/modrinth/0.1.0-beta.2/listing/`.

## Emergent things to discover

None of these is a recipe or a scripted trick. They follow from the same rules your spells obey.

- **Catch a storm.** Lightning is a current, and copper is an easy road. What waits at the end of the wire is up to you.
- **Mind the puddle.** Water carries a current to everyone standing in it. A line of copper can save you.
- **Overfill a dam.** Mana pushes on its walls. Obsidian holds until it doesn't. Look for the cracks, then think about the lining.
- **Heat a stone, then throw water on it.**
- **Too much mana makes you hot.** Smart wizards duel near a river.
- **Put out the glowstone.** It drinks from the mana flowing past. Build a wall upstream and watch.
- **Walk where the ground is warm.** Something strong runs below.
- **Build a machine nobody named.** A fridge, a thermostat, a furnace, a lamp and a lift are the same few sigils in another order.
- **Bend a beam.** Light turns at mirrors and glass, and so does the energy in it.
- **Hurry a furnace, slow an arrow.** Inside a time field, matter keeps its own clock.
- **Be a smith.** Mix metals, cool them slowly or quench them, hit them hot or cold. A hammer, a staff and a ring each want another metal.
- **Hide a circle in a circle.** Every sigil has room for a whole smaller design.

## What each line rests on

Every automated check below passed on the source of the beta JAR. "Beta film" means that it was also filmed in the game
with a build of beta 1 on December 25, on the main PC.

| Line | Automated check | Seen in game |
| --- | --- | --- |
| Storm | `naturalLightningRunsOnButStrikesNobodyTwice`, `aDynamoGivesNoMoreThanTheGapInHeatAllows` | beta film: the rod, the wire and three lamps that light |
| Puddle | `aPondCarriesItToEveryBodyInItAndTheBooksBalance`, `aCopperLineBeatsThePond` | December 24, on the build before the new gear models |
| Dam | `onlyAnOverfullDamCracks`, `toughBlocksTakeMoreAndEveryUnitIsFound` | beta film: both dams get the same mana, the plain wall loses two blocks and the lined wall shows no crack |
| Hot stone | `waterCracksHotStoneAndSlowCoolingDoesNot` | December 24. Beta film: hot copper steams in the river |
| River | `waterCoolsABody`, `waterCarriesHeatOffByEachFaceItTouches` | beta film: with 11,000 mana the body had room for 0 more heat, after ten seconds in the river for 6 |
| Glowstone | `lightFollowsTheCurrentAndADamPutsItOut` | earlier scenes |
| Warm ground | `strongCurrentsWarmOpenGroundAndTheLeyPays` | earlier scenes |
| Machines | `FiveDevicesGameTests` | beta film: fridge, furnace, lamp and lift. The thermostat only in the automated check |
| Beam | `mirrorReturnsLessEnergyAndDoesNotEnterTheReflector`, `opticalReferenceReproducesTheWindowAndFilteredGlassReadings` | beta film: off gold |
| Time | `aFurnaceSmeltsAndBurnsTwiceAsFast`, `anArrowInASlowFieldGoesAQuarterOfTheWayAndKeepsItsSpeed` | beta film: furnaces and falling metal inside and outside a slow field |
| Smith | `metalsMeltTogetherAndWaterQuenchesThem`, `hammersStrikeAsHardAsTheirMetal`, `linkedRingsCarryMoreOnlyBecauseTheyAreMoreMetal` | beta film: two hammers on hot metal |
| Circle in a circle | `nestedDesignMakesTheSameProgramAsTheFlatOne`, `nestingSharesOneLifetimeAndOneWorkBudget` | beta film: the first shot of the trailer |

Left out: scrolls that call other scrolls. The game has no such step.

Pictures of December 24: `visual-evidence/nixos-discoveries-20261224/`, made by `dev/scenes/phase08-discoveries`.

## New media

In `visual-evidence/nixos-beta-media-20261225/`, filmed without HUD on builds of beta 1 with
`LOW-ComplementaryUnbound + Euphoria`. The trailer's snap, its three huge pages and their casts are from the exact JAR.
The other shots, `discoveries.mp4` and the gallery are from the build before the last three small fixes:

- `trailer-three-great-spells.mp4` (84 s) is the trailer Ian approved on December 25. It opens on a finger snap in first
  person and shows three huge pages form in slow motion. The older `trailer.mp4` is not for upload.
- `discoveries.mp4` (55 s) has the sound of the game and a quiet chord. Both are 1080p at 60 pictures a second.
  Modrinth takes videos only as links: [trailer](https://youtu.be/ibaGsFbqzNI) and
  [discoveries](https://youtu.be/OI41EspeWMw), both public on YouTube since December 25.
- The page icon is the sigil tome Ian picked on December 25, `out/modrinth/icon/e-sigil-tome.png`.
- `gallery/`: 20 pictures, 1920 by 1080. They and the videos are slightly brighter than the game showed them.
- The reels are in `dev/films/`, and [the scripts guide](../scripts/README.md) tells how to film them again.
