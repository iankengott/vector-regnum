# Regnum item and block art

This local art pass starts from the previously verified 513 Java / 240 live
GameTest gameplay build. It changes the appearance of existing assets, not
balance, behavior, validity, saved identifiers, footprints, recipes, or world
generation. It is not a vanilla resource pack. Regnum has no separately
registered enchanting table: the Engraved Spell Circle is the carved
worktable-like object in this set. Vanilla enchanting tables, written journals
and lecterns are intentionally untouched.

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
There are **19 item IDs**: nine handheld/media/tool IDs and ten BlockItems.
Those ten are the player-placeable members of the **18 block IDs**. All eight
remaining IDs are visible scheduled spell effects without a corresponding
BlockItem; they are listed separately rather than disappearing from the pass.

The dedicated **Vector Regnum** Creative tab collects all 19 item icons in
one place. Existing entries retain their vanilla Creative categories and order.
The eight itemless spell props do not appear on the new tab.

| Family | Registry IDs | Intent |
| --- | --- | --- |
| Stationary carvings | `engraved_spell_circle`, `carved_spell_tablet` | Inkstone worktable with pale compass inlay; distinct low-relief relief tablet within its current occupied block. |
| Books and media | `spell_book`, `sigil_tome`, `spell_scroll` | Bound spell codex; thicker teaching tome with a separate spine and design; single-use rolled paper silhouette. |
| Geology and crystal tools | `mana_crystal_node`, `mana_crystal_shard`, `recording_crystal`, `elemental_prism` | Dark split geode, raw shard, precise marked recording mount, geometric prism. |
| Other instruments | `mana_meter`, `resonance_lens`, `thaumometer` | Graduated meter, deliberately wide portable lens, directional detector. Different silhouettes and mass. |
| Conduits | `raw_crystal_conduit`, `runed_conduit`, `resonant_conduit` | Recognizable family and visible tier progression. Preserve true full footprints; ornament may suggest multiple access faces but not imply connections that are not actually shown by block state. |
| Reservoirs and automation | `crystal_vial`, `runed_mana_cell`, `resonant_vault`, `automation_relay` | Clear small vial, reinforced intermediate cell, broad large vault, and an obvious relay control panel. Do not invent visually dynamic fill or indicators absent real state. |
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
`--all-player-content` requires both across all 19 item IDs, including every
paired world model of a player-placeable block. The script cannot
establish visual readability, correct occlusion, gameplay parity, or resource
reload in the real client. Those require Hermes. Do not call the overhaul
complete from the pilot.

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
