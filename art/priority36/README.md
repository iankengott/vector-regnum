# Priority 36 fantasy art, staged

Original models and textures for the [fantasy rework](../../ROADMAP.md#next-priorities-canonical-order).
The lead agent has integrated everything except the three hammers. Copy later changes from here into `src/`.

- `resources/assets/vector_regnum/` has the same layout as `src/main/resources`, ready to copy over it.
- `java/vectorregnum/neoforge/wardrobe/` holds the generated robe shapes and the client code that puts them on a player.
- `src/` holds the generators. They use only Node's standard library and download nothing.
- `previews/` holds offline renders of the generated files. They are not game captures.

```bash
node art/priority36/src/blocks.js   # blocks and spell props
node art/priority36/src/items.js    # tools, staffs, hammers, hats
node art/priority36/src/armor.js    # robes, skirts, boots and WizardRobeLayers.java
node art/priority36/src/check.js    # static checks, then a rebuild compared byte for byte
node art/priority36/src/preview.js  # redraws previews/
```

## What is in the set

| Family | IDs | Notes |
| --- | --- | --- |
| Wizard sets | `starfall_`, `rootbound_`, `emberglass_` with `hat`, `robe`, `skirts`, `boots`, `staff` | Each set repeats one shape on hat, robe and staff: a star or moon, a forked branch, a flame. |
| Smith gear | `smith_hammer`, `runecarver_hammer`, `goliath_maul`, `alloy_staff` | All but the runecarver's hammer have grey metal with tint index 0, so they take the colour of their alloy. |
| Reworked blocks | all 10 placeable blocks, `mage_light`, `oracle_signal` | |
| Reworked items | all 10 sculpted handheld items | `alloy_ingot` and `mana_thread` stay flat on purpose. |

The six `created_*` blocks keep their vanilla materials, as the older art notes require.

## States now visible

These use block state properties that already exist, so they need no code.

- **Conduits** show crossed bars when redstone closes them.
- **Mana crystals** grow through four shapes. One of eight shards around the rim is lit for each charge left.
- **Mana crystals, vials, cells and vaults** take the colour of their affinity. Items show arcane violet.

The relay has no state for running or stopped, so its rune disc doesn't move. The disc is a separate model,
`block/automation_relay_rune`, for a block entity renderer to turn.

## Fixes after the first look in game (2026-12-23)

- Starfall and Rootbound skirts have a lining around each leg, as Emberglass already did. No skin shows inside a stride.
- The Starfall boot has a lower toe. Sneaking sinks the feet 2 px into the ground, which used to leave only the curl in view.
  Now the skirt and the ground hide the toe and the foot together.
- `check.js` paints the wearer's legs magenta and looks for them from eight sides, walking and sneaking, in full outfits.
  `previews/legs.png` shows those poses. Its second column is one leg seen from inside the stride.

Neither fix has been seen in game yet.

## To integrate

1. Copy `resources/` over `src/main/resources/`. This replaces the models of existing IDs and 12 block state files.
   The new textures are under `p36/` and overwrite nothing. The old foundry textures are then unused.
2. **Decide on occlusion.** These seven blocks now have open shapes: `engraved_spell_circle`, `carved_spell_tablet`,
   `mana_crystal_node`, `automation_relay`, `crystal_vial`, `runed_mana_cell`, `resonant_vault`. Without `.noOcclusion()`
   the game hides the faces of neighbouring blocks and you can see through the world beside them.
   - `.noOcclusion()` also makes `isSolidRender` false. `LooseMana`, `ThermalStorage`, `MotionCast` and `PersonalCounterfield`
     read it, so mana flow, heat and spell supports would change around these blocks. Light would pass through them too.
   - To keep today's physics, have those four classes ask a shared helper that still counts these seven as solid.
   - The conduits and `oracle_signal` are closed on all sides and need no change.
3. Register the 19 new items. IDs match the model file names. Hats work like `ManaGogglesItem`: an `Equipable` in the head
   slot that isn't an `ArmorItem`, because the `head` pose draws them.
4. Robes, skirts and boots are `ArmorItem`s for chest, legs and feet. Name the material layer `vector_regnum:<set>`, then
   move the `wardrobe` package into `src/main/java` and call its methods from the client mod bus.
5. Register `AlloyItem.color` for `smith_hammer`, `goliath_maul` and `alloy_staff`. A stack without an alloy then shows plain copper.
6. Add names in both languages, recipes, creative tab entries and `registration_parity.json`. Protection, durability,
   attack and which mod owns the smith's gear are still Ian's to decide.
7. Raise the casting arm to about -80 degrees with a custom arm pose. The staffs lean out for that angle.

## Still to check in the game

- Hats, sleeves and staffs on a standard player and on 3 to 4 block Goliaths, still, walking, sneaking and casting.
  In the renders, staff heads pass close to the hat brim during a cast.
- Capes, elytra and the slim arm model with the robes.
- First-person poses, dropped items and item frames.
- Evo Era shaders, distant blocks and night light.
