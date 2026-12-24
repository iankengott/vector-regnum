# Vector-Regnum priority-29 art

These textures and model motifs are original Vector-Regnum work authored for
the NeoForge 1.21.1 release pass on 2026-09-15. The pixel textures are
deterministically generated on the guarded Hermes development host by
[`scripts/generate-priority29-art.js`](../scripts/generate-priority29-art.js)
from the palette and drawing primitives in that file. The block models are
hand-authored Minecraft model JSON using the same ink, copper, and amethyst
visual language. No third-party texture, font, logo, or other third-party
asset is embedded in this pass; the files are released with the repository
under its project license.

The palette uses deep blue-black inkstone for authored media and structural
backs, oxidized copper for conduits and machine edges, and amethyst/violet
cores for mana. Cyan and ember accents identify active channels without
changing gameplay truth. Item icons have a transparent 16×16 background so
they remain legible in inventories and hotbars.

The following temporary created-form blocks intentionally keep their vanilla
material textures because the material is the result of the spell and is
meaningful to the player: `created_stone` uses stone, `created_ice` uses ice,
`created_water` uses blue stained glass, `created_fire` uses magma,
`created_light` uses sea lantern, and `created_arcane_force` uses amethyst.
Their use is limited to those material forms; all persistent Vector-Regnum
blocks and registered item icons use the original namespaced art in
`assets/vector_regnum`.

**Don't run it into the repository any more.** Most of these textures were deleted on
2026-12-23, after the [priority 36 models](priority36/README.md) replaced them, and the
generator would bring them back. The same goes for the foundry generators in `scripts/art/`
whose models were replaced. It used to run like this:

```bash
node scripts/generate-priority29-art.js
```

For a remote reproducibility check, point the same source at an isolated
output tree and compare its `textures/block` and `textures/item` SHA-256
digests with the checked-in files:

```bash
VECTOR_REGNUM_ART_OUTPUT=/tmp/vector-regnum-priority29-art \
  node scripts/generate-priority29-art.js
```

Solid block models cover the existing full-block collision volume. Their core
and glyph textures are exposed on outer faces, with no opaque nested cores or
coplanar decorative plates. Mage Light is a smaller floating light and retains
its existing non-colliding behavior. The vial uses opaque stylized glass art;
it does not depend on a translucent render layer.

For this repository, regenerate and inspect on Hermes. The source uses only
Node standard modules; the checked-in PNGs need no Node runtime to build or play.
