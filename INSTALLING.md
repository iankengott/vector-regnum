# Install Vector-Regnum

Vector-Regnum 0.1.0-beta.1 is a NeoForge programming-magic beta for
Minecraft 1.21.1. Install the same Vector-Regnum version on the client and
server. The Fabric alpha is a different, frozen mod and cannot be mixed with
this release. See [what is new](CHANGELOG.md).

## Requirements

- Minecraft Java Edition 1.21.1 and Java 21.
- NeoForge 21.1.248, the tested loader version.
- The binary `vector-regnum-0.1.0-beta.1.jar`. The `-sources.jar` is for
  developers and must not go in `mods/`.
- Optional client renderer: Veil 4.4.1 for NeoForge 1.21.1 and its declared
  dependencies. Vector-Regnum works without Veil, including its essential
  spell telegraphs. Do not install Veil on a dedicated server for this mod.

Use your launcher's NeoForge installation feature or the official NeoForge
installer. Start the new instance once, close it, and put the binary JAR in
that instance's `mods/` folder. Remove older Vector-Regnum JARs from that
folder so there is exactly one copy. For a dedicated server, use a separate
NeoForge 21.1.248 server directory, accept Minecraft's EULA yourself, and put
the same binary in its `mods/` folder. Restart the server and join with the
matching client. No companion Regnum mod is required.

For existing worlds, follow [MIGRATION.md](MIGRATION.md) first. Release files
are subject to [LICENSE](LICENSE); use or redistribution requires Ian's
permission. This package does not include Minecraft, NeoForge, Veil or the
third-party SMP modpack.

## Verify the download

Keep `SHA256SUMS` beside the downloaded files. On Linux run
`sha256sum --check --ignore-missing SHA256SUMS` to verify the files you
downloaded; require an `OK` line for the binary JAR. On PowerShell use
`Get-FileHash .\vector-regnum-0.1.0-beta.1.jar -Algorithm SHA256` and compare
its result with the corresponding line. Check the manifest's Minecraft,
NeoForge and mod versions before starting. A failed hash means the file is
incomplete or different; obtain the intended artifact again.

## First session

New players receive a short note and a starter tome. Use `/vectorregnum guide`
for the Field Manual. Find underground crystals, use a shard to grow your
capacity and draw mana before casting. Spells require no research purchases.
At your first cast you choose how you cast, once and for good: finger snap, open
hand, staff or orb. Staff and orb casters must make one first.

Press **V** for the grimoire, **K** for a Ponder trace, **O** for sensory
settings, **J** for field sight (learned after eight paid casts), and **G** (**Shift+G** for scale)
while wearing Mana Goggles. An unbound casting key is also available in
Minecraft's Controls screen, where you can change any binding. A Ponder needs a
completed spell trace. The grimoire is backed by the server and marks a faulty
sigil before you cast.

Choose Español (España) in Minecraft's language menu for Spanish item/block
names, advancements, the grimoire and Field Manual content. Sigil names,
server messages and the Ponder interface are translated too. English is the fallback for unsupported locales.
Command identifiers remain English; see [README.md](README.md) for commands.

## Server configuration and renderer compatibility

After the world starts, casting settings are in
`<world>/serverconfig/vector-regnum-casting.toml`. Stop the server and back up
the world and config before editing. The config documents its limits; hard
runtime ceilings still apply. Restart and verify the effective settings.

The built-in renderer is the baseline. Veil adds Quasar particle animation;
with Iris active, the adapter disables Veil deferred lights and bloom while
preserving Quasar and essential telegraphs. A trial with a
copy of the current Regnum SMP pack, with Create, Veil, Iris and Sodium, ran without mod errors.
Test this build in a separate instance before adding it to a modpack.

If joining fails, compare the Minecraft, loader and mod versions on both
sides and check `logs/latest.log`. A dedicated-server startup failure that
mentions a client rendering class may indicate a client-only dependency in
its `mods/` folder. For a missing texture or other defect, report the exact
mod version, renderer, locale, steps and relevant log excerpt without private
server information. Development launch scripts are for the guarded project
machines; players should use their own launcher.
