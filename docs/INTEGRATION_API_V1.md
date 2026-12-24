# Vector-Regnum integration API v1

Priority 27 publishes a small optional server API for the separate Regnum SMP
repositories. Vector-Regnum remains fully playable when none of them are
installed. Companion systems remain in their own repositories and may not
receive direct attachment, VM, renderer, escrow, or world-mutation access.

## Packages

`vectorregnum.api.v1` contains immutable contracts and callback registries. It
uses UUIDs, strings, primitive values, records, and Java collections only. It
does not import Minecraft, NeoForge, Veil, or a companion mod.

`vectorregnum.neoforge.api.v1` is the server adapter. It accepts Minecraft
players and worlds, verifies the authoritative server thread, reuses existing
PvP, lifecycle, disruption, progression, and mana rules, and converts
results into the loader-neutral v1 records.

Companion mods should declare Vector-Regnum as an optional compile-time
dependency, check that `vector_regnum` is loaded before linking their adapter,
and keep their standalone behavior when it is absent.

## Stable domains

API version 1 advertises exactly these domains in stable order:

1. `origins`
2. `combat`
3. `progression`
4. `world_story`
5. `administration`
6. `modpack`

The public registry accepts namespaced source IDs up to 128 characters. It
holds at most eight natural-element providers, eight cast-modifier providers,
and eight story listeners. Registration order never affects results. Duplicate
source IDs are rejected, handles unregister idempotently, callbacks run on the
calling server thread, and one failing callback cannot stop Vector-Regnum or
the other callbacks.

## Hooks

Origins may register a natural-element provider. On first login with no stored
identity, Vector-Regnum asks providers in source-ID order, accepts the first
canonical natural element, maps the legacy `frost` input to `ice`, rejects
Arcane, and otherwise uses its deterministic fallback. Stored identity remains
permanent. The NeoForge facade exposes an immutable player snapshot containing
natural element, mutable channel and an empty legacy unlock list.

A mod with classes or origins can bring the casting type, which a player chooses once for good:
`finger`, `hand`, `staff` or `orb`. There are two ways, and one is enough:

- Ask at spawn in your own screen, then call `VectorRegnumApi.chooseCastingType(player, id)`. It
  answers `APPLIED`, `ALREADY_PRESENT` or `UNKNOWN_ID`. To show Vector-Regnum's own screen after
  a magic class was picked, call `offerCastingType(player)`. `castingType(player)` reads the choice.
- Register a casting-type provider with `registerCastingTypeProvider(sourceId, uuid -> id or null)`.
  Vector-Regnum asks it at every login until there is a choice. At most eight can register, and the
  first known answer in source-ID order counts.

While any provider is registered, Vector-Regnum no longer asks by itself at the first cast. Give no
staff or orb with the choice: players make their first one. Whoever has not chosen casts by hand.
Do not add bonuses per type. They follow from [what the mana passes through](EMERGENT_MAGIC.md#what-a-cast-passes-through).

Research grants are retired. The v1 grantUnlock method returns UNAVAILABLE
for retired IDs and UNKNOWN_ID for unknown IDs. It never charges mana, changes
a save or publishes an event. The deprecated `publishProgressionEvent`
returns an inert receipt (`retired` for a recognized ID or `unknown_id`
otherwise), without invoking listeners. The generic registry also ignores
the reserved `vector_regnum:progression` kind. Companions should teach a
circle instead.

Reputation and patron systems may register a
cast modifier provider. Each provider returns finite multipliers from 0.5
through 2.0 for mana, casting time, upkeep, and instability. Providers compose
in source-ID order, the aggregate remains within 0.5 through 2.0, and the
existing server floors and reagent policy run afterward. The same central path
drives displayed and committed costs.

Combat submits a disruption request with attacker, target, source ID, stance
proof, weapon proof, and timing window. The adapter rechecks identity, loaded
state, dimension, line of sight, range, teams, PvP, active-spell state,
and the shared priority-26 limits before asking the authoritative VM service to
cancel anything. The result uses stable v1 codes and exposes no raw VM handle.
`CLAIM_BLOCKED` remains in v1 for compatibility but is never returned, because
claims no longer limit players.

World/Story may query a loaded mana region with a radius from 0 through 64
blocks. The adapter never loads a chunk, examines at most 256 in-range block
entity candidates in deterministic position order, and returns an immutable
summary of positive sources and reservoirs by canonical element. Zero-mana and
unrecognized candidates still consume the scan budget. The snapshot reports
unloaded and truncated results explicitly.

World/Story and Administration may register story listeners. Events contain a
stable UUID, revision, kind, game tick, actor UUID, dimension, bounded integer
position, subject ID, element ID, and outcome. Spell start and terminal events
share an ID and advance the revision. Their subject is the same spell ID that
cast-modifier providers receive, such as `vector_regnum:fire_orb`, so a companion
can recognise a spell it has seen cast. A shared ritual always uses
`vector_regnum:cooperative_ritual`. Persistent or restart-reconciled events
may be delivered at least once, so consumers deduplicate `(eventId, revision)`.
A relay casting without its owner publishes events under the relay's own stable
UUID, not the owner's. Events are observations and cannot cancel or rewrite Vector-Regnum state.

Administration and the modpack consume version, domain, snapshot, and event
metadata only. Configuration, pack manifests, distribution, and administration
actions remain owned by their repositories.

## Completion proof

`scripts/verify-priority27.sh` checks the package boundary, exact metadata,
bounds, absence of companion dependencies, focused JUnit coverage, production
GameTest inventory, JSON and shell syntax, and whitespace. The complete Hermes
ladder additionally runs every JUnit test, the live registration parity check,
all production GameTests, a clean-client checkpoint with no companion mods,
the overlay diff, direct visual inspection, unit shutdown, and the loopback
port check.
