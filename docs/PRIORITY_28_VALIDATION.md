# Priority 28 balance and validation

The canonical queue remains in `ROADMAP.md`. This document describes the
candidate and the scope of its evidence; the append-only decision trail is
`PRIORITY_28_DECISIONS.tsv`.

## Configuration and economy

NeoForge loads `vector-regnum-casting.toml` as a server config. The effective
values belong to that server/world. `BalanceTuning` supplies the same fresh
defaults to both the live adapter and loader-neutral casting policy.

| Setting | Default | Boundary |
|---|---|---|
| Final mana / casting ticks / upkeep / instability floors | 1 / 5 / 0.25 / 0.25 | Config may raise these floors |
| Per-unit amethyst / sugar / glowstone / fermented-eye discounts | 5 / 4 / 1 / 0.15 | Each clips to the configured aggregate discount cap |
| Aggregate discounts in the same dimensions | 100 / 100 / 50 / 1 | Final cost floors still apply |
| Reagents per kind / total / ritual offerings | 8 / 16 / 64 | Compiled reservation maxima 64 / 128 / 64 |
| Active casts per player / server | 4 / 32 | Compiled ceilings |
| Starts per 20 ticks per player / server | 12 / 128 | Shared admission for immediate and VM casts |
| Editor / Ponder requests per player per 20 ticks | 12 / 4 | Authenticated server-thread admission; at most 1,024 retained players |

Tightening one reagent cap also tightens the effective related cap. Setting a
discount cap or reagent limit to zero remains valid even when the other config
entries retain their defaults. The loaded-config regression exercises those
combinations through NeoForge's real config spec.

The existing economy is retained: zero starting mana/capacity, 100 capacity per
shard up to 5,000, 100 mana per source charge, eight mature charges, and storage
capacities of 200/1,000/8,000. Element efficiency remains 100/75/50/25 percent.
The balance report covers all 20 runtime spell quotes and all 196 affinity
pairs. Its legacy `estimated_mana` column is descriptive library metadata,
not the price charged by the VM. Source conversion and distance losses remain
additional constraints; the spell-price columns alone are not a remote-draw
income estimate.

The placed-feature height now matches the custom crystal feature's -56 to 20
range. Entity area queries cap the Minecraft candidate collection before
filtering or sorting. An overcrowded area fails closed, including one crowded
with non-hostile items, and library preflight rejection preserves resources.
Crop scans examine at most 4,096 positions and break at most 32 crops. Spell
disruption selects one oldest eligible cast; lifecycle cancellation remains
owner-wide.

## Evidence scope

The six priority-28 production GameTests exercise survival-mode shard use,
first source draw, research and first library cast; two-player finite-source
contention and attachment isolation; live default configuration; burst
rejection without resource loss; lifecycle refund/migration; and overcrowded
query rejection. The shard is supplied by the fixture. These are scripted
survival/multiplayer playtests, not a claim of a human playthrough or crafting
the entire survival progression. Existing cooperative, permission, persistence,
and API GameTests also run in the complete suite.

The logical-work profile checks bounded VM ticks, selection, automation,
transport, persistent effects and admission using fixed inputs. A separate
timing report measures warmed compilation for all 20 spells with 501 samples
each. These measurements are host observations, not tick-rate guarantees.

The runtime ladder requires an ordinary Veil client checkpoint, a real
preserve-world process restart, and a production client/server boot of the
hashed installed target-pack snapshot on Hermes. It uses only the owned
development units and loopback port 25575. A one-client recording proves
presentation and connection only; multiplayer evidence comes from the real
GameTests. Commands and cleanup rules are in `scripts/README.md`.

## Acceptance record

The final Hermes candidate passed 341 JUnit tests, all 59 production GameTests,
the six-GameTest focused verifier, balance and logical-work reports, warmed
compile timing report, and the fresh-public-clone overlay diff. Separate Java
processes created and then restored the saved showcase claim with player schema
3 and `unlocks_added=0`.

The production compatibility gate loaded the installed target-pack snapshot in
isolated Hermes client/server directories. Its snapshot records 277 effective
pack JARs, 227 server-compatible pack JARs, and the same candidate JAR on each
side. The installed runtime lacked the manifest's
`subphysicsstaff-0.1.1b.jar`; `missing-manifest-artifacts.tsv` records it, so
that artifact is not claimed as tested. AutoModpack distribution was disabled
only in the isolated server because the full installed snapshot was already
copied and hash-checked; `runtime-overrides.tsv` records the setting. No pack
JAR was excluded from the client.

Direct timestamped inspection of
`visual-evidence/hermes-window-20260907T081202Z.mp4` showed the production pack
client in-world with the priority-28 title, 20 spells, four affinity bands,
server config, bounded load, and isolated pack gate readable over the staged
structure. Inspection of
`visual-evidence/hermes-window-20260907T082239Z.mp4` showed the ordinary Veil
client's restored-world priority-28 checkpoint over the same structure. Both
development units stopped and loopback port 25575 was free. Priority 28 now has
its coherent alpha pass. Priority 29 owns release packaging, final
art/localization, public media, and Regnum Hub imagery.
