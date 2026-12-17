# Migration and rollback

## From the Fabric alpha

There is no supported Fabric-to-NeoForge world or player-data migration.
Keep the Fabric instance, its saves and its mods together as an archive.
Create a separate NeoForge 1.21.1 instance and world for this release. Do not
copy Fabric attachments, mod JARs or generated development worlds into it.

## From the NeoForge development alpha

Stop clients and the server. Make a restorable copy of the complete world,
its `serverconfig/`, and the old mod JAR before replacing Vector-Regnum with
`vector-regnum-0.1.0-alpha.1.jar`. Keep only one Vector-Regnum JAR installed.
Test a copy of the world first, using matching client and server versions.

This release retains registry IDs and the existing versioned player,
circle/media, cooperative escrow and persistent-effect codecs. Player schema
3 keeps the permanent natural element separate from mutable channel
attunement. Legacy Frost becomes Ice. Field Manual v15 is delivered to
players whose recorded guide version is older; `/vectorregnum guide` provides
another copy. The manual update does not reset research or elemental identity.

Stop active casting before maintenance. Continuing effects reconcile their
saved deadlines and prepaid upkeep after loading; an expired or unpaid effect
may conclude or collapse under the normal bounded rules. Pending cooperative
reservations reconcile or refund according to their saved state. Backup and
restore the entire world together so player escrow and world ledgers stay
consistent. Do not copy only `playerdata/` from one save into another.

The release workflow verifies an actual process restart, player schema and
no duplicate research unlocks, plus production GameTests for persistence and
refund rules. This is not verification of every historical development save
or an uninterrupted human full-progression campaign.

## Rollback

Stop the server and clients. Restore the old mod JAR and the complete matching
world/config backup as one unit. Never downgrade a world in place or delete
individual Vector-Regnum data tags to force it to load. Preserve the failed
candidate's copy and logs separately if they are needed to reproduce a bug.
