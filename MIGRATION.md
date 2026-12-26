# Migration and rollback

## From the Fabric alpha

There is no supported Fabric-to-NeoForge world or player-data migration.
Keep the Fabric instance, its saves and its mods together as an archive.
Create a separate NeoForge 1.21.1 instance and world for this release. Do not
copy Fabric attachments, mod JARs or generated development worlds into it.

## From a NeoForge alpha or beta

Stop clients and the server. Make a restorable copy of the complete world,
its `serverconfig/`, and the old mod JAR before replacing Vector-Regnum with
`vector-regnum-0.1.0-beta.2.jar`. Keep only one Vector-Regnum JAR installed.
Test a copy of the world first, using matching client and server versions.

Use a fresh world for this beta if possible. Request the current manual with
`/vectorregnum guide`.

Changes add up: read every entry that covers your old version.

- From beta.1: nothing to do. Circles, items and stores load unchanged. Void, space, dark and time spells no longer hit:
  they change the place where they land. Slow, Featherfall and Lift are forces now, and how well two elements go together
  has changed, so try saved circles that use them before you rely on them.
- From alpha.7 or alpha.8: nothing to do. Alloys, rings, capacity, circles and stores load unchanged.
  Blocks can now crack from heat, blows and extreme mana pressure, so look after walls that hold a lot of mana.
  `/vectorregnum cast` and `/vectorregnum vm` are for operators only.
- From alpha.6 or older:
  - A shard now adds 300 capacity instead of 100, so each player's stored capacity
    is multiplied by three, once, at their next login. The mana they hold does not
    change. Player schema 4 marks it as done. The 500 that
    `/vectorregnum mana refill` gives at least is raised too, because old saves do
    not record where it came from.
  - Saved circles, books, scrolls and tablets load but cost the new energy prices.
    A force pushes only as hard as the energy written in it, and a barrier circle
    without a power stops little damage. Raise those numbers where they fall short.
  - Heat pumps and heat engines run weaker. Conduits only flow from fuller to
    emptier.
  - Each player chooses a casting type at their first cast.
- From alpha.5 or older: obsidian no longer holds unlimited mana. Add layers, or
  line the wall with diamond or netherite, where a wall has to hold a dense ball.
  Alloys load unchanged.
- From alpha.2 or older: saved circles open in the grimoire, and push spells now
  move players.
- From alpha.1: research purchases no longer gate casting, and redstone signals
  close conduits. Check automated supply lines before leaving relays unattended.

Tested: small worlds from each of alphas 1 to 8 opened in this beta and kept
their element, circle, scroll, shards, crystals and stored mana. The alpha 8 JAR
also opened a copy of a September modpack world from before alpha.1.

### Going back

Going back to an older alpha on the same world is not supported. In a trial, a world that had been
opened in this beta still opened in alpha 8 and kept its circle, scroll, mana and stores, but
alpha 8 knows none of the new blocks, items and saved cracks, so it drops them. Alpha.6 and older
would clear the schema 4 mark, so returning to alpha 8 would triple capacity again.
Alpha.7 has no Linked Rings. Use [rollback](#rollback) instead.

## Saved effects and rituals

Stop active casting before maintenance. Continuing effects reconcile their
saved deadlines and prepaid upkeep after loading; an expired or unpaid effect
may conclude or collapse under the normal bounded rules. Pending cooperative
reservations reconcile or refund according to their saved state. Backup and
restore the entire world together so player escrow and world ledgers stay
consistent. Do not copy only `playerdata/` from one save into another.

Migration from real multiplayer saves still needs human testing.

## Rollback

Stop the server and clients. Restore the old mod JAR and the complete matching
world/config backup as one unit. Never downgrade a world in place or delete
individual Vector-Regnum data tags to force it to load. Preserve the failed
candidate's copy and logs separately if they are needed to reproduce a bug.
