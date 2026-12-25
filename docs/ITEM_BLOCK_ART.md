# Regnum item and block art

This local art pass starts from the previously verified 513 Java / 240 live
GameTest gameplay build. It changes the appearance of existing assets, not
balance, behavior, validity, saved identifiers, footprints, recipes, or world
generation. It is not a vanilla resource pack. Regnum has no separately
registered enchanting table: the Engraved Spell Circle is the carved
worktable-like object in this set. Vanilla enchanting tables, written journals
and lecterns are intentionally untouched.

## Still needing a model

Everything a player holds, wears or places has a finished model or stays plain on purpose.
The ring, linked rings, gloves and orb got theirs on December 24. 3D modeling work starts only when Ian asks for it. Vector-Regnum registers no
custom entities. `vector_regnum:mana_glow` (`src/main/resources/assets/vector_regnum/models/block/mana_glow.json`)
uses `minecraft:block/air` on purpose and needs no model.

| ID | What it has now | What is wanted |
| --- | --- | --- |
| `vector_regnum:alloy_ingot` | Flat tinted sprite (`src/main/resources/assets/vector_regnum/models/item/alloy_ingot.json`, `minecraft:item/generated` with `neoforge:item_layers`). | Kept flat on purpose like vanilla ingots unless Ian asks to sculpt it. |
| `vector_regnum:iron_shard` | Flat sprite (`src/main/resources/assets/vector_regnum/models/item/iron_shard.json`, `minecraft:item/generated`). | Kept flat like vanilla nuggets unless Ian asks. |
| `vector_regnum:mana_thread` | Flat provisional sprite (`src/main/resources/assets/vector_regnum/models/item/mana_thread.json`, `minecraft:item/generated`). | Kept flat like vanilla string, or a finished sprite or spool if Ian asks. |
| `vector_regnum:created_stone`, `created_ice`, `created_water`, `created_fire`, `created_light`, `created_arcane_force` | Vanilla full cubes (`src/main/resources/assets/vector_regnum/models/block/created_*.json`, `minecraft:block/cube_all` with vanilla textures). | Currently kept as vanilla cubes for clear material cues. Optional custom formed-matter models if Ian asks, keeping collision and danger cues clear. |
| `vector_regnum:starfall_*`, `rootbound_*`, `emberglass_*` (`hat`, `robe`, `skirts`, `boots`, `staff`) | Sculpted Priority 36 item models (`src/main/resources/assets/vector_regnum/models/item/{starfall,rootbound,emberglass}_*.json`) and worn armor models (`src/main/java/vectorregnum/neoforge/wardrobe/WizardRobeLayers.java`, `src/main/resources/assets/vector_regnum/textures/models/armor/{starfall,rootbound,emberglass}_layer_{1,2}.png`). | Open check in [ROADMAP priority 36](../ROADMAP.md#priority-36-enchanted-shapes-2026-12-23): live check with two real players viewing each other and Ian's final 3D art approval. |

Note: `vector_regnum:automation_relay` already has a sculpted block model and a
separate rune model (`src/main/resources/assets/vector_regnum/models/block/automation_relay_rune.json`),
but the rune does not turn yet because no block entity renderer drives it.

## Fantasy model rework

[Priority 36](../ROADMAP.md#next-priorities-canonical-order) changes the
silhouettes as well as the textures. A reservoir could cradle a glowing
crystal in a carved stand. A relay could signal its state with a turning
rune. Carry the same marks into the new spell editor in priority 37.
The new models have been in the game since alpha 7. Their sources and rules are in
[art/priority36](../art/priority36/README.md), and the
[roadmap](../ROADMAP.md#priority-36-enchanted-shapes-2026-12-23) lists what was checked.
The foundry notes below describe the art up to alpha 6.

A block that leaves part of its cube open needs `noOcclusion()`, or the faces behind it
vanish. That also makes `isSolidRender` false, so its class implements `CarvedShape`
and gameplay code asks `CarvedShape.solid` instead. Atlases may have sides of 16 to 256
pixels, always a power of two.

## Regnum wizard collection

Use [Iron’s armor](https://iron.wiki/armor/) and the
[3D armor overhaul gallery](https://www.curseforge.com/minecraft/texture-packs/irons-spells-n-spellbooks-armors-overhaul/gallery)
as references for detail and depth. Create original Regnum silhouettes,
textures and motifs without requiring either pack. Repeat a signature
shape across a hat brim, sleeve trim and staff head so each set reads
as a whole. Check that the sleeves clear the staff during casting.

## Visual language: the arcane foundry

Use dark quarried inkstone (#292733, #403d4a), burnished copper (#985638,
#cb8555), paper or pale stone marks (#d4bb89), and small, carefully placed
amethyst accents (#6c5399, #ab91d2). Shape identifies a tool before color does:
square precinct lines for stationary equipment, clear handles and apertures
for tools, a living irregular fracture for raw crystal, and specific closure
systems for media. Copper looks hand fitted, not luminous. Emitters should not
be added to static equipment. Prefer broad, quiet shapes with a deliberate
edge highlight and readable material changes over a pattern on every face.

Use native NeoForge-compatible baked block/item models, a compact pixel grid,
and original RGBA atlases. Model UVs are in the 0–16 model grid regardless of
the atlas resolution. Full collision blocks need a legible stationary
footprint: no deep visual void with an unrelated full collision. No model
sticks into an adjacent voxel. Static items should not depend on Veil, a
shader pack, PNG filtering, or full-bright rendering for recognition.
Explicitly stage GUI, first and third person, drop, and frame transforms.

## Source workflow

The pilot's reproducible authored sources are in `scripts/art/`. The new family
generators may use `kit.js` for the common palette, compact model vectors,
native PNG output and fixed destinations. Regeneration is never part of the
Gradle build. An optional `VECTOR_REGNUM_ART_OUTPUT` project root lets a family
regenerate into a disposable tree for byte comparison without modifying authored
source. Do not run the older art generator as part of this pass: its original
texture files are retained separately from the new ones.

## Coverage ledger

Registry source: `src/main/resources/data/vector_regnum/registration_parity.json`,
which is independently checked against the live registries and creative tabs.
There are **46 item IDs**. Ten of them are BlockItems.
Alloys are flat like vanilla ingots, drawn in grey by `scripts/art/alloy-ingot.js`
and tinted in the game. Mana Thread is flat on purpose, like vanilla string, and `scripts/art/mana-thread.js` draws it.
The Casting Ring, Linked Rings, Threaded Gloves and Casting Orb are sculpted. `scripts/art/casting-rings.js`,
`casting-gloves.js` and `casting-orb.js` build them from the parts in `casting-kit.js`. Ring metal is grey and takes the
colour of its alloy. The orb has no render type, because NeoForge's translucent one hides the back of an item frame.
On the hand, rings and gloves are shapes drawn by `WornRings.java` and `WornGloves.java`, because they have to follow every
finger. `worn-gloves.js` makes the glove swatches. Thread and stones are dull until mana passes through them.
Opus made these models at Ian's request. `dev/scenes/phase08-casting-gear` shows them all.
Those ten are the player-placeable members of the **19 block IDs**. One more,
`mana_glow`, is invisible light. The remaining eight are visible scheduled
spell effects without a corresponding BlockItem; they are listed separately rather than disappearing from the pass.

The dedicated **Vector Regnum** Creative tab collects all item icons in
one place. Existing entries retain their vanilla Creative categories and order.
The eight itemless spell props do not appear on the new tab.

| Family | Registry IDs | Intent |
| --- | --- | --- |
| Stationary carvings | `engraved_spell_circle`, `carved_spell_tablet` | Inkstone worktable with pale compass inlay; distinct low-relief relief tablet within its current occupied block. |
| Books and media | `spell_book`, `sigil_tome`, `spell_scroll` | Bound spell codex; thicker teaching tome with a separate spine and design; single-use rolled paper silhouette. |
| Geology and crystal tools | `mana_crystal_node`, `mana_crystal_shard`, `recording_crystal`, `elemental_prism` | Dark split geode, raw shard, precise marked recording mount, geometric prism. |
| Other instruments | `mana_goggles`, `mana_meter`, `resonance_lens`, `thaumometer` | Graduated meter, deliberately wide portable lens, directional detector. Different silhouettes and mass. |
| Conduits | `raw_crystal_conduit`, `runed_conduit`, `resonant_conduit` | Recognizable family and visible tier progression. Preserve true full footprints; ornament may suggest multiple access faces but not imply connections that are not actually shown by block state. |
| Reservoirs and automation | `crystal_vial`, `runed_mana_cell`, `resonant_vault`, `automation_relay` | Clear small vial, reinforced intermediate cell, broad large vault, and an obvious relay control panel. Do not invent visually dynamic fill or indicators absent real state. |
| Invisible light carrier | `mana_glow` | No art. It renders nothing and lights its surroundings at levels 1 to 15. |
| Scheduled spell props | `mage_light`, `oracle_signal`, `created_stone`, `created_ice`, `created_water`, `created_fire`, `created_light`, `created_arcane_force` | Maintain clear semantics and visible occupied volumes for formed matter. The lamp's collision-free center and the signal's solid footprint remain distinct. Don't hide danger/material cues or change render layers simply for a style effect. |

The **pilot** is the Engraved Spell Circle, Spell Book, and Mana Crystal Node.
Prove those three in the guarded Hermes client before applying the shared art
language to the other models. The installed block, inventory model, held view
and frames must not be mistaken for each other or be clipped; inspect at the
current compact 854×480 gate in daylight, plus a lower-light angle where practical.
The spellbook is not a placed block; a frame is the intended in-world witness
for a non-placeable item. Verify no missing models/textures and check the real
items, not screenshots of a modeling program.

Run `python3 scripts/check-item-block-art.py` to enumerate and resolve the
registered graph. `--require-sculpted ID` checks the art-candidate subset for
multi-part geometry and deliberate item display contexts. The catalog gate
`--all-player-content` requires both across all item IDs except the three flat ones, including every
paired world model of a player-placeable block. The script cannot
establish visual readability, correct occlusion, gameplay parity, or resource
reload in the real client. Those require Hermes. Do not call the overhaul
complete from the pilot.

## Scheduled Mage Light and Oracle Signal

Generate the lamp with `node scripts/art/mage-light.js` in a disposable
Hermes output tree using `VECTOR_REGNUM_ART_OUTPUT`. Compare the generated
block model and the three `light_*` textures with the checkout. The brackets
float apart around the central lens. The model retains the existing block
state, light level, passable space and scheduled expiry. For the inspected
frames see [December 21 verification](../ROADMAP.md#december-21-verification).

Generate Oracle Signal with `node scripts/art/oracle-signal.js` using
the same output workflow. Its red iris repeats on all six faces since
the block supplies power in all directions. Keep the full base and lid
when working on its corner guards and inset copper bezels.

## Pilot evidence

The first pilot snapshot passed the clean Hermes build, 513 Java tests and
all 240 required live GameTests. Its native model graph passed for all three
redesigned IDs. In the isolated client, grouped inventory and the three
first-person views directly exposed their distinct silhouettes and surfaces.
The first hand views motivated slightly smaller, more centered views for
the Spell Book and Engraved Spell Circle; the crystal lip and one lilac
facet received a modest contrast lift.

## Verified catalog and Creative tab

The complete local catalog uses 39 original 16-pixel textures. It sculpts all 19
item models and all 10 corresponding player-placeable block models.
The original eight itemless spell-effect forms were intentionally kept separate.
A real client check exposed the full-block culling gap beneath the three raised
conduits. They now sit on an opaque, full-footprint sill without changing
block behavior or collision.

The final exact catalog build passed 513 Java tests and all 240 live GameTests,
including the real ordered Creative tab, icon and title key. The model graph,
JSON and locale checks, and the temporary overlay check also passed.
The isolated 854 × 480 client showed the named tab on page 2/2, the two placed
gallery rows from oblique angles, all three conduit finishes on solid ground,
and first-person Spell Book, Mana Meter and Elemental Prism. Pilot footage also
shows the dropped book, not a flat sprite. Not every item was individually
tested in offhand, frame, or at every lighting level. The test-client tutorial
popup partially covers one inventory column; live parity independently checked
all 19 entries and their order. No missing-model or missing-texture warnings
appeared. The guarded development client and server were stopped and the
loopback development port was free after capture.

- Verified local JAR: `build/development/vector-regnum-20261216-art-catalog-513-240-226197407355.jar`
- JAR SHA-256: `226197407355e2c5033f5a672e0054f4044c860356e8da7d341f1c313a927817`
- Private Minecraft-framebuffer gallery: `visual-evidence/regnum-art-gallery-226197407355.html`
- Gallery SHA-256: `3587fcfbc55b4838db17b9b8c97911639abc1fafac8f43a7bde10cb49c91fd08`

These are development artifacts, not a release or public listing media.
