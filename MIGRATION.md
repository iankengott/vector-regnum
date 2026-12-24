# Migration and rollback

## From the Fabric alpha

There is no supported Fabric-to-NeoForge world or player-data migration.
Keep the Fabric instance, its saves and its mods together as an archive.
Create a separate NeoForge 1.21.1 instance and world for this release. Do not
copy Fabric attachments, mod JARs or generated development worlds into it.

## From the NeoForge development alpha

Stop clients and the server. Make a restorable copy of the complete world,
its `serverconfig/`, and the old mod JAR before replacing Vector-Regnum with
`vector-regnum-0.1.0-alpha.8.jar`. Keep only one Vector-Regnum JAR installed.
Test a copy of the world first, using matching client and server versions.

Use a fresh world for this alpha if possible. Request the current manual with
`/vectorregnum guide`.

- From alpha.1: research purchases no longer gate casting, and redstone signals
  close conduits. Check automated supply lines before leaving relays unattended.
- From alpha.2: saved circles open in the grimoire, and push spells now move
  players.
- From alpha.3 or alpha.4: nothing to do.
- From alpha.5: obsidian no longer holds unlimited mana. Add layers, or line the wall
  with diamond or netherite, where a wall has to hold a dense ball. Alloys load
  unchanged.
- From alpha.6: back up the world before anyone joins. A shard now adds
  300 capacity instead of 100, so each player's stored capacity is multiplied by three,
  at their next login. The mana they hold does not change. Player schema 4
  marks it as done. The 500 that `/vectorregnum mana refill` gives at least is raised too,
  because old saves do not record where it came from. Do not go back to an older JAR on
  the same world. It would clear the mark, and the capacity would be raised again.
- From alpha.7: nothing to do. Alloys, rings and capacity load unchanged. Do not go back to
  alpha.7 on the same world.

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
