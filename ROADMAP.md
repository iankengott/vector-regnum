# Vector-Regnum roadmap

> **Platform transition:** priorities 1–19 describe the verified but deprecated
> Fabric 1.21.1 alpha. NeoForge 1.21.1 is now the active target. Priority 20
> freezes the Fabric line in its own legacy repository and establishes the
> separate NeoForge repository before any new gameplay work.

The priorities 1–10 milestone is implemented as a playable alpha. A checked item
means its first coherent end-to-end pass exists; it does not mean final balance,
art, UX, or production hardening is complete.

## Working foundations

- [x] NeoForge 1.21.1 build, dedicated server, guarded Hermes workflow, and
  one-click local launch; the Fabric alpha remains frozen separately.
- [x] Compatibility compiler/runtime with exact source faults and Wild Magic.
- [x] Persistent tutorial guide, Sigil Tome, Firebolt, Ice Nova, effects,
  collision, cooldowns, and finite server-authoritative mana.
- [x] 353 JUnit/contract tests, 62 production NeoForge GameTests, plus real
  Hermes server/client boots and direct visual/video inspection through
  priority 29.

## Priorities 1–10 milestone

1. [x] Typed, tick-driven spell VM: closed runtime values, stack memory,
   resumable delays/durations, and immutable loader-neutral bytecode.
2. [x] Player-authored spell format: geometric ring/slot circles, deterministic
   checksummed saving, persistent per-player draft, and typed parameters.
3. [x] Circle editor/compiler feedback: place/remove/parameterize/undo/show,
   exact physical diagnostics, cost preview, and animated execution order.
4. [x] Control flow/server safety: comparisons, boolean logic, jumps, bounded
   loops, termination budgets, duration caps, result/range limits, and visual
   deduplication.
5. [x] Selection/perception: stable entity snapshots, radius filters, hostile
   filtering, capped results, and block-occluded entity raycasts.
6. [x] Physics/movement: impulse, acceleration, damping, ordered paths,
   move-toward, keep-distance, and Fabric-side validation/application.
7. [x] Mana-cost model: named work/range/duration/rarity/memory/perception/
   control dimensions, inverse-square range cost, and repeated loop-body quote.
8. [x] Scrolls, spellbooks, and stone tablets: recipes, checksummed payloads,
   single-use/reusable/permanent lifecycles, persistent tablet block entity, and
   verified world-anchor casting.
9. [x] Mana-crystal progression: zero start, capacity shards, finite permanent
   source nodes, elemental tuning, inverse-square local/remote draw,
   same-dimension loaded-source validation, research, recipes, and advancements.
10. [x] Expanded spell library: 20 playable programs across combat, defense,
    movement, utility, detection, and automation, all quoted by vm2 cost
    dimensions.

## Next priorities (canonical order)

When choosing new work, take the first unfinished item in this list unless Ian
explicitly reprioritizes it. The detailed sections below describe the broader
acceptance scope.

11. [x] Create-style spell/scroll **Ponders**: an in-world warded-scribe
    workshop animates authoritative compilation order, execution, mana flow,
    effects, exact faults, and every Wild Magic category. Bounded live VM
    snapshots, explicit subscriptions, long-trace compaction, replay/scrubbing,
    Primer/Trace views, and authored success/failure scenes are complete.
12. [x] Replace the vanilla Field Manual with a Vector-Regnum-themed visual
    guidebook: illustrated diagrams, recipes and examples; searchable chapter
    navigation; contextual item/block links; progression-aware entries; and
    readable, accessible scaling. Prototype a native screen against maintained
    Fabric 1.21.1 guidebook libraries before choosing the implementation.
    The selected native backend is data-driven; its current v7 content adds three original
    illustrated plates, scrolling and scrollbars, search/history/bookmarks,
    scaling and compact layouts, tooltips/alt text, contextual links, unlock
    gating, live recipes with bounded tag/alternative cycling, item icons, and
    client book interception. The documented comparison retains Patchouli and
    GuideME as authoring/interaction inspiration without adding a dependency.
13. [x] Graphical in-world circle editor with a discoverable sigil palette,
    parameter editing, diagnostics, and media binding without command fluency.
    Its responsive native UI provides searchable typed sigils, drag placement
    and movement with parameter preservation, safe removal and one-step undo,
    quoted parameter editing, diagnostics, compilation/media binding, and a
    server-only raycast that captures a validated fixed dimension/block/face
    anchor without trusting client coordinates.
14. [x] Natural mana-crystal world generation plus balanced geology, source
    growth/recharge, transport, and storage progression. Three persistent
    storage tiers and matching conduit tiers provide bounded loaded-chunk
    routing, atomic restart-safe transfer, player draw/tuning interactions,
    comparator output, recipes, upgrades, loot, and balance envelopes.
15. [x] Fabric GameTests for commands, attachments, media/block-entity round
    trips, crystals, scheduled effects, restart behavior, and multiplayer.
    Sixteen production tests cover the real command parser, two-player
    isolation, attachment/item/block-entity codecs, verified tablet anchors,
    crystals, actual scheduled expiry, persisted tick-queue reload contracts,
    multiplayer claims/death migration, and programmable-relay behavior.
16. [x] Complete the spell language: static stack-type analysis,
    creation/form opcodes, and generic lowering/execution for every curated
    semantic opcode. All 30 library opcodes map losslessly to the 32-opcode
    semantic vocabulary and one authoritative opcode-driven server backend;
    authored `VM_CREATE_FORM` programs execute bounded permission-checked forms
    with persisted cleanup, exact diagnostics, complete mana quotes, and VM
    presentation events.
17. [x] Formal multiplayer lifecycle and security: active spells now fail
    closed on disconnect, death/copy, dimension changes, and owner-chunk
    unload; private/team chunk claims compose with vanilla/Fabric protection
    and PvP/friendly-fire policy; bounded start/concurrency admission resists
    abuse; and versioned player/claim data migrates corrupt or older state.
18. [x] Expand programmable automation with a persistent Automation Relay:
    rising/falling/change/while-high redstone rules, owner-only remote
    activation, bounded read-only data bridges and comparator output, a
    1,024-global/32-owner/16-per-tick queue, immutable messages, isolated VMs,
    and explicit many-producer/single-server-thread ownership rules.
19. [x] Replace placeholder presentation with the compiler-driven, deeply
    layered sensory system specified in `SPELL_PRESENTATION.md`: original
    deterministic procedural geometry, particles, glow/contrast/haze and
    compatible screen treatment, spatial audio, material response, aftermath,
    near/mid/far/telegraph-only LODs, localized UI, and independent accessible
    sensory controls. Essential telegraphs do not depend on shaderpacks;
    signature depth-aware shaders, including the planned Veil-backed
    compositor, and final bespoke art remain optional release-quality
    enhancement rather than a gameplay dependency.
20. [x] **NeoForge 1.21.1 migration and repository split.** The archived Fabric
    alpha is fixed at `c7371ca`; the active repository now uses NeoForge
    21.1.248 and ModDevGradle with Mojang/Parchment mappings. Registrations,
    attachments and claim SavedData, seven payloads, lifecycle/events,
    custom-feature worldgen, client rendering/guide, commands, guarded NixOS
    and Hermes launchers, the 172-test migration checkpoint, and 18 live
    NeoForge GameTests passed their gates. The manifest-driven parity test
    queries the running
    registries, payload directions, attachments, creative tab, and command
    dispatcher and was proved by an intentional negative control. Behavioral
    parity, hard safety limits, the loader-neutral presentation IR, and the
    built-in client renderer remain intact, so dedicated-server startup and
    baseline telegraphs do not depend on Veil.
    The final human-controlled Main-PC desktop-launch gate passed on
    2026-08-20: the client joined `127.0.0.1:25575`, rendered Vector-Regnum
    content and items in-world, closed normally, and left the owned server
    inactive with the development port free.
20a. [x] **Veil-backed modular presentation overhaul and compatibility gate.**
    After priority 20 establishes the NeoForge baseline—and before priority 21
    gameplay work—add [FoundryMC Veil](https://github.com/FoundryMC/Veil) as an
    optional client rendering backend beneath the existing bounded
    `PresentationProgram`. Map semantic parameters such as origin, target,
    normal, radius, element, magnitude, duration, and deterministic seed into a
    curated reusable vocabulary of particles, beams, ribbons, trails, runes,
    animated meshes, surfaces, volumes, deferred lights, framebuffers, and
    optional post-processing. Player-authored spells may select only bounded
    modules and parameters; they cannot upload arbitrary GLSL, Veil JSON,
    assets, packets, or executable code. The built-in renderer remains the
    mandatory fallback and must preserve mechanics-derived truth telegraphs
    when Veil is absent, fails to initialize, post-processing is disabled, a
    shaderpack is incompatible, or accessibility/LOD settings remove expressive
    layers. Pin an exact tested Minecraft 1.21.1 Veil version during
    implementation, then verify Veil present/absent, dedicated-server
    classloading, resource reload, low LOD, reduced-motion/photosensitivity,
    representative library and player-authored spells, and the target SMP
    renderer/Create compatibility matrix. Veil 4.4.1 is pinned as an optional
    client dependency and isolated behind one reflectively loaded adapter. The
    semantic mapper exposes the complete curated bounded module vocabulary.
    Every mapped visual geometry family receives a capped Quasar motif; capped
    deferred lights and optional bloom add more depth when the renderer supports
    them without replacing the built-in truth renderer. The default runtime
    and dedicated GameTest server load without Veil; backend faults fail closed.
    The initial adapter passed its then-current 197-test JUnit suite, 18
    GameTests, resource reload, minimal LOD,
    reduced-motion/photosensitive controls, authored and library casts, guarded
    Veil-present/absent Hermes clients, and the exact Veil/Create/Sodium/Iris/
    Bliss target-pack matrix passed. That matrix stages and visibly renders a
    Create mechanical press and cogwheel. Iris compatibility mode disables
    Veil deferred lights and bloom while retaining Quasar and mandatory truth
    cues; this removed repeated invalid instanced draws. Ian repeated the
    Main-PC desktop gate after those fixes on 2026-08-20. The client exercised
    authored and library spells, F3+T reload, and accessibility fallbacks, then
    closed normally with the owned unit absent and port 25575 free.
    This initial adapter and its gates were not enough to complete the priority.
    The 2026-08-21 migration finished that work: every Vector-Regnum
    particle-emission path was inventoried and migrated so servers emit only
    compact `presentation_trace`/`circle_preview` payloads through the budgeted
    `ServerTraces` choke point, and each client renders them through its active
    backend. With Veil active, Quasar motifs (19 authored emitters: element
    motes, torus rings, cylinder beams, bursts, sparks, smoke, light) own every
    Vector-Regnum particle-based animation; built-in vanilla particles are
    emitted only through one guarded choke point whose runtime allowlist admits
    exactly `ParticleTypes.ENCHANT`, and remain fully available for the
    Veil-absent or failed fallback. Enforcement is automated:
    `ParticleAllowlistSourceScanTest` proves no ungated emission or stray
    `ParticleTypes` reference exists, `VanillaParticleAllowlistTest` proves the
    active-backend allowlist behavior, `PresentationTracePayloadTest` covers
    wire bounds and cue synthesis, and `QuasarEmitterVocabularyTest` proves
    every requestable motif exists and stays capped. The full ladder passed:
    212 JUnit tests, all 18 GameTests on the real server, JSON/script checks,
    `verify-priority20a.sh`, guarded Hermes clients with Veil present (all 19
    motifs loaded, checkpoint staged, live capture inspected) and absent
    (built-in backend, checkpoint staged), and both dev units stopped with port
    25575 free. Ian then passed the human-controlled Main-PC desktop attestation
    through `scripts/priority20-local-visual-wizard.sh` on the final artifact:
    authored and library casts, F3+T reload, minimal LOD, reduced motion,
    photosensitive mode, mandatory truth cues, normal shutdown, unloaded owned
    unit, and free port 25575 all passed.
21. [x] **Elemental identity and affinity expansion.** Replace Frost with Ice;
    add Water, Air, Earth, Lightning, Time, Space, Light, Dark, Nature, Sound,
    and rare Void around the ordinary twelve; retain Arcane only as neutral raw
    mana. Every character receives exactly one permanent natural element while
    channel attunement remains mutable. Use a data-driven symmetric affinity
    matrix with 100/75/50/25% efficiency bands and a 25% opposed floor. The
    schema-3 implementation gives each player one server-authored permanent
    natural element and a separate mutable channel, migrates legacy Frost data
    and block states to Ice, and drives source conversion, spell quotes,
    instability, all 14 tuning items, the then-current Field Manual v7 (now
    v10), and the complete
    59-emitter Quasar palette from the canonical data. Remote source draws are
    atomic even when insufficient. The final ladder passed 235 JUnit tests,
    all 19 production GameTests, the focused verifier, JSON/shell/diff checks,
    guarded Hermes build/client/checkpoint inspection, and the real Main-PC
    desktop launcher. The guide audit removed dark-text shadows, corrected
    full-source image scaling, and proportionally fitted compact illustrations;
    before/after screenshots were directly inspected. Both development stacks
    stopped normally with port 25575 free.
22. [x] **Casting media, reagents, and resource escrow.** Distinguish bare
    casting, rituals, engravings, spellbooks, scrolls, and installed circles.
    Optional reagents may reduce mana, casting time, upkeep, and instability
    within server-configured floors. Genuine miscasts consume committed
    resources; policy/unloaded/rate/shutdown/internal failures refund or never
    withdraw them. The schema-2 checksummed staging contract separates four
    discount-bearing vanilla reagents from quartz ritual offerings; all six
    methods use one server-owned quote and escrow boundary. Quotes show
    requested versus applied clipping. Exact mana, reagent, offering, and
    scroll settlement survives owner lifecycle loss and shutdown, with missing
    execution targets classified as refundable rather than genuine faults.
    The final Hermes-only ladder (per Ian's machine instruction) passed 254
    JUnit tests, all 23 production GameTests, focused/JSON/shell/diff checks,
    guarded build/client launch, a Veil 59-emitter checkpoint, live ritual
    quote inspection, and direct screenshot inspection. Both Hermes units were
    stopped and port 25575 was free.
23. [x] **Persistent upkeep and natural conclusions.** Give every continuing
    effect a versioned owner, endpoint/deadline or termination predicate,
    upkeep payer/escrow, offline and unloaded-chunk policy, restart recovery,
    and idempotent atomic cleanup. Unpaid or non-concluding magic transitions
    into bounded deterministic Wild Magic rather than becoming free or orphaned.
    Successful continuing casts now atomically transfer their quoted prepaid
    upkeep into one schema-1 per-dimension SavedData contract that records the
    owner, program hash, dimension, natural and hard deadlines, upkeep cadence
    and balance, deterministic collapse seed, and bounded opaque cleanup
    handles with independent deadlines. Casts without continuing handles refund the unused upkeep claim.
    Continuing VM forces remain active through pre-halt delays and transfer
    only their unexpired remainder. A failed synchronous registration save
    restores and re-saves the prior ledger before escrow can refund.
    Loaded contracts debit exact elapsed cadence; unloaded chunks pause their
    reconciliation, while offline or invalid owners cannot drive world
    mutations. Natural expiry cleans exactly once. Unpaid and hard-cap paths
    persist deterministic collapsed and emitted states around bounded Wild
    Magic, then clean and remove idempotently across ticks and restarts. Status,
    force, mage-light, redstone-oracle, and temporary-form handles all use the
    same durable ledger. `/vectorregnum effect status`, Field Manual v10, and
    the Ponder primer expose the contract and conclusion rules. The final
    Hermes-only ladder passed 262 JUnit tests, all 30 production GameTests,
    focused/JSON/shell/overlay-diff checks, and a guarded client run with all 59
    Quasar emitters. Its inspected priority-23 frame showed three active
    contracts, their natural endpoints and prepaid balances, visible spell
    particles, and 12.15 mana remaining in escrow. Both Hermes units stopped
    and port 25575 was free.
24. [x] **Advanced shared-memory spell control.** Add bounded variables,
    iterators, collision, watcher/signal/output operations, and logical parallel
    branches while retaining a shared `Push`/`Pop` stack. Branches advance in a
    deterministic server-tick order; shared operations are atomic and traced;
    branch count, work, lifetime, messages, and stack depth remain hard-capped.
    The final candidate implements the append-only operation vocabulary, typed
    static analysis, structured iterator and branch validation, atomic
    same-tick message rollback, conservative costing, server-side collision and
    owner-only output, compiler/palette support, Field Manual v12, a Ponder,
    `/vectorregnum vm control_demo`, and a guarded Hermes showcase. It passed
    289 JUnit tests, all 39 production GameTests, the focused verifier, and the
    Hermes overlay diff. Video debugging reproduced camera-obscuring
    Featherfall clouds in both Veil and built-in renderers, traced them to an
    eye-centered sustained truth cue, and corrected the cue to a bounded
    feet-anchored volume while delaying the showcase until earlier preludes
    expire. The directly inspected eight-second final recording
    `visual-evidence/hermes-window-20260829T214514Z.mp4` retained readable
    world geometry, HUD, staged blocks, and checkpoint text throughout. Every
    Hermes test start now resets generated world state while preserving player
    data, advancements, and statistics.
25. [x] **Cooperative rituals and multicasting.** Split/replicate circles and
    combine mana without implicit consent. Every contributor must approve each
    ritual's exact maximum mana, reagent, and upkeep commitment; reservations
    are atomic, auditable, restart-safe, and refunded if pre-start approval or
    funding fails. The completed alpha freezes the exact compiled circle and
    per-contributor terms in a bounded versioned ledger, stores each exact
    mana/upkeep/reagent reservation in a checksummed player attachment, and
    reconciles or refunds idempotently across retries, disconnects, expiry,
    invalid launch, shutdown, and restart. Split allocates the combined pool to
    one execution; replicate starts one copy per contributor in stable order on
    the server tick thread. Only upkeep actually transferred into durable
    continuing effects is consumed; unused upkeep refunds, and a refundable
    batch failure durably concludes any earlier successful persistent copies
    before releasing contributor escrows. Stable ritual/contributor effect IDs
    make that cleanup recoverable across a crash before the copy callback, and
    failed finalization remains registered for bounded server-tick retry.
    `/vectorregnum ritual` exposes
    create, invite, approve, decline, cancel, start, and status. Field Manual
    v13 and the cooperative Ponder teach the consent boundary. The final Hermes ladder
    passed 296 JUnit tests, all 44 production GameTests, the focused verifier,
    overlay diff, and a guarded 59-emitter client run. Direct inspection of
    `visual-evidence/hermes-window-20260830T042821Z.mp4` confirmed that the
    authored single-client contract checkpoint clearly labels both modes,
    exact approval, atomic escrow, and the five-GameTest multiplayer evidence;
    live two-player split and replicate execution are covered by the
    production GameTests rather than misrepresented by the one-client visual.
26. [x] **Recovered-mechanic security and accessibility hardening.** Preserve
    dangerous magic, render-only constructs, spell disruption, forced-attention
    effects, and Wild Magic through curated bounded capabilities, claim/team/PvP
    checks, deterministic randomness, rate/range/lifetime limits, mandatory
    telegraphs, client sensory controls, and atomic cleanup. The completed pass
    adds a curated loader-neutral capability policy, bounded render-only and
    forced-attention semantic operations, stance/weapon/window disruption with
    authoritative tick cancellation, deterministic Wild Magic envelopes,
    claim/team/PvP/range/lifecycle checks, capped visual state, and versioned
    local sensory preferences. It adds three production GameTests, 305 JUnit
    tests, Field Manual v14, the recovered-mechanic Ponder, and a guarded Hermes
    Veil recording whose checkpoint and truth telegraph remained readable. The
    screenshot portal's Share control was unavailable, so the recording is the
    visual artifact; both Hermes development units were stopped and loopback
    port 25575 was free.
27. [x] **Versioned SMP integration API.** Expose narrow optional hooks for the
    separate Origins, Combat, Progression, World/Story, Administration, and
    modpack repositories without absorbing those systems or making them hard
    dependencies. Repository ownership is defined in
    `docs/REPOSITORY_MAP.md`. The completed v1 surface separates immutable,
    loader-neutral records and bounded source-ordered registries from the thin
    server-thread NeoForge facade. It gives Origins first assignment of a
    missing permanent element, exposes structured progression grants and
    player snapshots, composes bounded reputation/patron cast modifiers before
    reagent escrow, revalidates Combat disruption through existing security,
    scans only loaded chunk block entities for bounded mana-region summaries,
    and publishes immutable revisioned story observations. The registration
    parity manifest advertises the exact six optional domains and public
    bounds; Vector-Regnum has no companion dependency. The Hermes candidate
    passed 320 JUnit tests, all 53 production GameTests, the focused priority-27
    verifier, the public-clone overlay diff, and the guarded client checkpoint.
    Direct timestamped inspection of
    `visual-evidence/hermes-window-20260901T053159Z.mp4` found the API-v1 title,
    all six domains, no-dependency statement, and bounded hook summary readable
    from source seconds 4–10 over the staged scene. Both guarded units stopped
    and loopback port 25575 was free.
28. [x] **Configuration, balance, profiling, abuse, and compatibility.**
    NeoForge server config now owns the shared casting floors, reagent
    potency/caps, and per-player/server admission limits. The 20-spell and
    196-affinity-pair balance report, deterministic logical-work profile, and
    warmed 501-sample compile timings make the current economy and bounded
    work reviewable without turning host timing into a correctness threshold.
    Six live GameTests cover scripted survival progression, two-player finite
    source contention and isolation, live config, burst rejection, lifecycle
    refund/migration, and crowded-query rejection without resource loss.
    Minecraft entity collection is capped before filtering or sorting, and
    editor/Ponder ingress has bounded authenticated admission. The final
    Hermes candidate passed 341 JUnit tests, all 59 production GameTests, the
    focused verifier, balance/profile reports, and the public-clone overlay
    diff. Separate Java processes proved saved-state creation and restoration
    with schema 3 and no duplicate unlocks. A production NeoForge client and
    server loaded the installed target-pack snapshot in isolated directories:
    277 effective pack JARs plus the candidate on the client, and 227 filtered
    server JARs plus the candidate. One manifest artifact absent from the
    installed snapshot is recorded rather than claimed as tested. Direct
    inspection of `visual-evidence/hermes-window-20260907T081202Z.mp4` and
    `visual-evidence/hermes-window-20260907T082239Z.mp4` found the priority-28
    title, 20 spells, four affinity bands, server config, bounded load, and
    isolated pack gate readable over the staged world. These are scripted
    survival/multiplayer checks, not a human full-progression playthrough.
    Both guarded units stopped and loopback port 25575 was free.
29. [x] Release packaging: installation guide, changelog, localization,
    screenshots/video, versioning, migration notes, and distributable artifacts.
    The 0.1.0-alpha.1 package is release-ready as an alpha: original block/item
    art, v15 survival manual, partial Spanish localization, installation and
    migration notes, binary/source archives, manifest and SHA-256 checksums.
    The extracted source build reproduces the binary byte-for-byte. Hermes
    verified 353 JUnit tests, 62 GameTests, restart restoration, ordinary Veil,
    accessible builtin faults and the matching production-pack candidate.
    The isolated pack contains 278 third-party client and 228 server JARs;
    one absent manifest artifact remains explicitly outside the claim.
    Directly inspected world/manual images and accurate captions update the
    [Regnum Hub](https://iankengott.github.io/regnum-hub/#screenshots).
    See `docs/PRIORITY_29_VALIDATION.md` for evidence and sampling limits.
    This is not a complete human multiplayer progression playthrough.
30. [x] Create a public showcase for Modrinth and sharing with others: several
    directly inspected in-game photos with labels explaining what each shows,
    plus a video that follows the mod's gameplay progression from early
    discovery through advanced spellcraft. Present the real playable experience
    clearly and keep the images, captions, and video consistent with the
    release build. Eight labeled images and a 65-second staged gameplay video
    are published on the Regnum Hub; see `docs/PRIORITY_30_VALIDATION.md`.
30a. [ ] Release Vector-Regnum on Modrinth with the verified NeoForge build,
     installation details, description, labeled showcase images, and progression
     video. Check the public listing and download after publication.

31. [ ] Remove research purchases and discovery gates from casting, guides and
    integrations. Migrate saves and replace first-join spoilers with sparse
    guidance. Start the admin-only Master Book with the complete existing
    system and maintain it with every change. Enforce the exceptional minimum
    cost for all spatial operations after modifiers.
32. [ ] Build shared energy, heat, motion, light, containment and material laws.
    Make mana one conserved, coupled simulation in ordinary play and in the
    world when nobody casts. Cover ambient and ley flow, carried and placed
    stores, node and conduit supply, authorized caster reserves and spell
    routes, and measured feedback with heat, force and light. Pass the
    five-device experiment without bespoke device code. The paid copper
    route is evidence for one slice only. See the
    [open unified simulation requirements](#priority-32-unified-mana-simulation-open)
    and [design and acceptance tests](docs/UNIFIED_MANA_SIMULATION.md).
    The thermal portion passed the [automated device tests](#priority-32-thermal-verification-2026-12-16).
    [Motion and force](#priority-32-motion-and-force-2026-12-16) passed the powered lift test.
    Keep the full milestone open for the other disciplines and player trials.
    Treat mana as one field among others: current density is J = ρv and flux is
    ∫ J·n dA across a surface, not power. Coupling to sound is weak; static mana stays
    silent. A very dense slower flow or a broad fast ley stream at moderate density
    can make a faint local grumble if its measured current warrants it. Ordinary
    flows stay quiet; separately adjustable cast/impact cues are not this coupling.
    Verify one opt-in authored heat route end to end: measured ambient current changes
    paid conversion efficiency, never supplies free mana, and the settled route drives
    the real heat and cues. See the [causal trial](docs/EMERGENT_MAGIC.md#causal-coupling-trial).
    Magic is a [branch of physics](docs/EMERGENT_MAGIC.md#magic-is-a-branch-of-physics):
    a weak human input gates a high-potential source, like a transistor, and the
    source pays for the output. Lasting world phenomena need lasting physical
    causes: a warm, humming ley crossing, poor capture from a fast current, and
    altered plant growth where a spell left mana unable to flow. See
    [reading an invisible current](docs/UNIFIED_MANA_SIMULATION.md#reading-an-invisible-current).
33. [ ] Give geometry physical effects and subtle visual feedback. Support
    overlapping fields, counterspelling and toggleable innate field sight
    earned through skill. Verify legibility and bounded multiplayer performance.
    A whole circle can act as one component inside another, nested as deeply as
    space, energy and simulation budgets allow. Players may invent links between
    inscriptions from ordinary operations, so a mountainside spell can be split
    across about 30 scrolls whose final sigils feed marks in the parent. Signals,
    energy transport, delay, loss and capacity follow the chosen mechanism. See
    [one mountainside or thirty scrolls](docs/EMERGENT_MAGIC.md#one-mountainside-or-thirty-scrolls).
34. [ ] Extend conversions and material interactions. Reproduce all library
    designs through player-accessible operations. Apply the same rules to
    artifacts, rituals, automation and companion integrations.
    Hardcode only primitive quantum sigils, physical laws and simulation limits.
    Represent sigils as inspectable compositions of quantum sigils, the way
    functions are built from binary operations. Existing operations such as
    `VM_HEAT` count only once an optimized form matches its expanded design in
    cost, timing, outputs, side effects and failure.
35. [ ] Complete instruments, editable copies, journals and teaching through
    world clues, NPCs, quests and players. Verify independent invention,
    knowledge transfer and full Master Book coverage in survival tests.
    A new player can grab a spell and use it without learning sigils. Deeper
    study stays optional: modifying spells, designing circles, then investigating
    quantum sigils. Keep the divine origin and machinery out of onboarding and
    explain it fully in the Master Book.

Across all milestones, treat spectacular procedural visuals as a core requirement.
The renderer must compose effects for novel player designs from the simulation.
Illustrations for the admin Master Book are a separate, very low priority follow-up.

[Emergent magic](docs/EMERGENT_MAGIC.md) sets acceptance criteria for 31–35
and supersedes earlier gameplay plans wherever they conflict. Earlier checked
milestones describe the alpha as built. The [open acceptance ledger](docs/NEXT_ROADMAP_GATES.md)
separates current local code, human trials, and publication eligibility.

## Priority 32: unified mana simulation (open)

- [ ] Simulate bounded passive ambient and ley evolution without casts.
  Track which world or stored source supplies each real transfer. Include
  inventory crystals and other carried stores, not just placed devices:
  higher potential can drive slow leakage through a permeable boundary,
  lowering the actual carried stock and redistributing the same mana near
  the moving carrier. Verify charged, uncharged, equilibrium and sealed
  controls without casting; an item-specific trail is not a result.
- [ ] Join world nodes, reservoirs, conduits, carried stores, authorized
  caster reserves, and paid spell routes under the same accounting.
  Account for actual stock, cross-boundary transfer, conversion, and loss
  without duplicating a source or granting free mana. Define limits and
  failure behavior through unload, save, multiplayer, and claim changes.
- [ ] Verify a costly large draw that genuinely depletes its surrounding
  ambient stock and temporarily concentrates mana. Test a bright, hot
  confined sphere visible without Goggles and a colder surrounding zone
  with plant stress under general coupled laws and controlled conditions.
  Distinguish [temporary containment, explicit release, and conversion](docs/UNIFIED_MANA_SIMULATION.md#future-acceptance-a-large-draw-and-temporary-containment).
  Neither the sphere nor the depleted zone gets a bespoke effect or
  damage rule; each result needs a measured causal path.
- [ ] Connect reciprocal heat, force and light through defined shared laws,
  and render or sonify only authorized settled effects. Mobility, loss,
  conversion rates, thresholds and permitted feedback remain design work;
  the copper prototype does not close the wider milestone.
- [ ] Gate a high-potential source with the same weak control input across
  several source potentials and a disconnected battery. Track control cost,
  source depletion, delivered work and waste separately.
- [ ] Verify emergent field phenomena without bespoke rules: warmth and faint
  sound from qualifying flow, lower capture efficiency in a fast current, and
  vegetation that diverges where an obstruction blocks normal flow and then
  recovers after removal, across save and reload.

[Unified mana simulation](docs/UNIFIED_MANA_SIMULATION.md) is the design
and test contract. [Emergent magic](docs/EMERGENT_MAGIC.md#laws-shared-by-every-spell)
retains the broader gameplay laws, and the
[reciprocal heat trial](docs/RECIPROCAL_MANA_VERTICAL_SLICE.md) records the
limited verified implementation separately.

## Item and block art pass

Track the separate local [item and block art overhaul](docs/ITEM_BLOCK_ART.md)
by registered IDs and Hermes screenshots. It does not change the priority order,
existing gameplay, vanilla media, or release status.

## Development checkpoint for priorities 31–35 (2026-12-16)

This is the development source, not the published priority-29 alpha. The
guarded Hermes suite passed **513 JUnit tests and 240 Minecraft GameTests**.
All 118 JUnit suites ran without skips, errors or failures. Three full live
runs passed on the same clean mirror at different test origins. The binary
development artifact for this snapshot has SHA-256
`30fc7312b7be0b9b4e4b96a3a5b353382ba0367a4229fa65153332504f532e08`.
This is an integrity reference, not a release or a reproducibility claim.
Use matching client and server builds (field sight snapshot protocol 2).
For reproducible instructions see [the experiments](docs/EMERGENT_MAGIC.md#light-and-materials).
Use the [player sheet](docs/SURVIVAL_TRIAL_PLAYER.md) for the blind trial
and the [moderator sheet](docs/SURVIVAL_TRIAL_MODERATOR.md) for controls.

| Priority | Implemented and exercised | What the result does not establish |
|---|---|---|
| 31 | Paid authoring without unlock purchases, old attachment compatibility, v16 guide, second-edition admin reference and live revocation, post-discount jump pricing and proposal checks | Exhaustive help for every interaction and historical whole-world upgrade testing |
| 32 | Paid light through ice, water, glass and connected dry panes, stable expiry, route reversal, lift, full-sink refrigerator recovery, furnace and thermostat | Blind five-device invention by human players or balance across economies |
| 33 | Anchor-centered linear, quadratic and uniform profiles, shared transfer width, same-body opposing forces, branch guards, revoked permissions, practice-gated sight and low-detail geometry | All geometry proposals, a general-purpose dispel or crowded-server readability |
| 34 | Typed editable library operations, temporary forms, heat-to-beam conversion, committed contours, batch impulses, material swaps, paid books, scrolls, engravings, tablets, relays and solo rituals, stale activation rejection, consented cooperative status compositions | Arbitrary cross-domain mixtures, external companion builds or pooled energy and teleport support |
| 35 | Five crafted instruments, copper trials, journal inspection, comparison and lectern transfer, four optional lessons, villager and shelf clues, opt-in peer instruction, manually placed thermal and optical stations, a paid student revision | Authored story campaigns, human understanding or a complete multiplayer playthrough |

The Mana Meter now samples personal and reservoir balances separately.
A raw conduit delivered 160 μ to a vial in 20 ticks. An authorized draw
then reduced its balance by 100 μ over the next 20 ticks. The meter showed
both signed rates. A second draw within one tick showed only the change.
Additional cases checked replacement, a private claim and a revoked crystal
link. Passive conduit inputs and comparators retain their original rules.

A repeated live run initially exposed an intermittent Field Sight test.
The isolated fixture uses a stationary caster and a visible subject, then
checks paid settlement and visibility before, during and after invisibility
without recasting. The final three live runs include those assertions.

The final Veil capture `visual-evidence/hermes-window-20261217T032744Z.mp4`
starts at the end of the heat path. It shows both optical paths at
2.5 s, the intersecting fields at 8.5 s and a clear view at 15.8 s. It
does not show the heat junction. Only `FieldMotionGameTests.class` differs
between the two JARs. The client code and assets are identical.

For the complete sequence, the preceding 513/240 Veil recording
`visual-evidence/hermes-window-20261217T031821Z.mp4` shows a heat junction at
0.8 s. White chevrons point into the junction from below and out along both
upper branches. At 8.5 s the glass path bends and the mirror path returns.
At 15.8 s the overlapping fields have segmented rims and directional marks.
The fields are gone by 22.5 s. These are staged cues, not a player trial.
Separate paid GameTests check signed heat flow after publication, including
64 then 56 units through iron, one unit on each link and zero flow.

Previous visual proof: the 476/184 Veil recording
`visual-evidence/hermes-window-20261217T022413Z.mp4` shows marked bends on
the upper ray and a lower reflected V at 5.5 s. At 12.7 s, overlapping
segmented boundaries are visible even against sky after adding a dark
backing to the strokes. Both paths and fields have cleared at 18.5 s.
The preceding built-in recording showed the same geometry before the
contrast change. It is a staged rendering check:
the client receives known geometry. It does not prove human recognition,
real users earning or toggling sight, or crowded multiplayer behavior.

Each of the 20 curated designs has an individual live survival example:
a non-operator borrows a bound book, copies the design and casts their
own draft for its quoted price. The checks cover six combat designs,
six movement and defense designs, five utility and detection designs,
and three automation designs. The same suite rejects stale, absent or
wrong-dimension actors where relay or ritual authority is required.
It does not establish that a human could invent those designs from scratch.

The optional Light Station uses the same paid input on matched glass lanes.
Plain glass leaves 180 ticks of light and the blue stained glass lane 130.
An iron return behind the original eye, in the starting voxel, lasts 170
ticks. No station is automatically generated in a player world.

A separate migration exercise passes the same real bound spellbook between
a fresh survival player and a player loaded from mixed legacy attachments.
Both copy and edit it independently, fail cleanly without mana, and pay
equal charges under matched settings. Old permanent-stone programs remain
readable but cannot publish permanent matter, even as raw programs. A
temporary stone control still settles, tracks its cells and cleans up.

The teaching fixture transfers a physical Book and Quill between distinct
survival actors. Starting from identical ambient copper, the author pays for
a 24-unit heater and the learner changes the design to 48 units. The resulting
readings are 280 and 304. A missing reserve blocks each attempt. The original
draft and book remain independent. The claim test separately revokes one
caster's permission and observes the still-authorized field on the same body.

## Priority 32 motion and force (2026-12-16)

Ten more editor sigils cover body and axis selection, anchoring, impulse,
rotation of velocity, drag, timed thrust, gravity, kinetic capture and heat
drive. Heat and motion share the same paid transaction. The Master Book
and docs/EMERGENT_MAGIC.md describe the formulas, controls and examples.
The older stack operations keep their existing behavior.

- Hermes passed 382 JUnit tests and 101 required NeoForge GameTests. A mock
  player's supplied downward velocity charged amethyst. A second cast spent
  that heat on upward motion. A powered relay lifted a live pig. Tests also
  covered recoil, braking, rotation, blocked sight, loss of support, gravity
  expiry and an invalid sequence refund. Random trials checked work and
  momentum over 25,000 changes.
- The Veil client showed opposing cyan trails and a lower gold trail in
  visual-evidence/vr32-motion.png. The showcase used a simulated pair and
  a fixed conversion impulse. Other showcase motes overlap the trails.
  Searches in vr32-force.png and vr32-capture.png showed both entries.
  The vanilla tutorial covers part of the diagnostics area at 854 × 480.
- The verified jar is build/priority32/vector-regnum-motion-dev.jar.
  SHA-256 10c617adad53f05d5f9690cc5be7ff8300e8269e828eef8c99dc0732d585f292.
  Both Hermes development units stopped. Loopback port 25575 was free.
  No local game launch or modpack deployment. Human fall timing, latency
  and multiplayer balance still need playtesting. Keep priority 32 open
  for light, containment, further materials and the five-device player trial.

## Priority 32 thermal verification (2026-12-16)

The heat portion is implemented in the paired development build. The other
priority 32 disciplines and the full player-led device trial remain open.
The thermal results below supersede the earlier prototype notes.

- `VM_TURN` bends an eight-block route. Shared physical cells retain one
  capacity budget. Gold absorbs less than copper. Diamond and netherite
  extend containment. `VM_ABOVE` complements `VM_BELOW`.
- Passive heat spreads through permitted loaded solids and air. Warm air
  rises and cold sinks. Water freezes, melts as ice and evaporates over a
  charged surface. A crouching amethyst shard user can measure a block or air.
- The Master Book and docs/EMERGENT_MAGIC.md cover thresholds, reaction
  costs, persistence, relay setup, failure cases and limits. The survival
  relay tests froze water after three pulses and restarted a heater after
  cooling. Broken sinks, missing mana, power cuts, occupied water and
  offline owners were tested.
- Hermes passed 377 JUnit tests and 92 NeoForge GameTests. Schedule and
  ownership persistence passed a serialization round trip. Direct client
  inspection showed distinct cold and hot needles, a six-ray ice pattern
  and both editor entries. Evidence is in visual-evidence/vr32-dial.png,
  vr32-turn.png and vr32-above.png. The dial preview used fixed values.
  The vanilla movement tutorial still covers part of the diagnostics pane.
- Both development units stopped and port 25575 was free. The local jar
  is build/priority32/vector-regnum-thermal-dev.jar. No modpack deployment.

## Priority 32 surface reactions (2026-12-16)

A warmed surface reaching 512 can process the caster’s single plain drop
through the server smelting recipe. Each cooking tick costs one surplus heat.
Each obsidian face holds newly stored heat or cold for 100 ticks. See the
Master Book for the two-pulse gold experiment. The hold is sampled when the
charge settles. Passive diffusion was added in the thermal verification pass. General containment fields remain separate.

Hermes passed 370 JUnit tests and 77 GameTests. Raw iron, glass, remote gold,
stack handling, ownership and custom names passed. Three inspected frames
in `visual-evidence/vr32-plate.png` show four orange arcs at a preview point.
The preview does not include the item. Server GameTests verified conversion.
Both dev units stopped and port 25575 was free. The paired dev jar is
`build/priority32/vector-regnum-contact-dev.jar`. No pack deployment.

## Priority 32 straight heat paths (2026-12-16)

`VM_SPAN` selects a distance from one to eight blocks along `VM_LINK`.
Each intermediate block absorbs one eighth of the passing heat rounded down,
up to free space. Overlapping paths share capacity and invalid paths refund.
The Master Book includes the four-block copper experiment. Heat settles
together. Only the visual pulse takes four ticks per segment.

Hermes passed 368 unit tests and 71 GameTests. The four-frame preview shows
the pulse traveling through three arcs using temporary copper cells.
See `visual-evidence/vr32-span.png` and `visual-evidence/vr32-span-editor.png`.
Search found Span at 854 × 480. The tutorial still overlaps diagnostics.
The jar is `build/priority32/vector-regnum-span-dev.jar`. No pack deployment.
The subsequent surface and thermal passes cover smelting and thermal containment.

## Priority 32 directional heat (2026-12-16)

`VM_LINK` selects any adjacent face. Each block has one throughput limit per
cast, even if the circle returns to the same face. The client draws a curved
ribbon for each net transfer. The Master Book includes the iron and wood split.

Hermes passed 364 JUnit tests and 69 GameTests, including a relay split and
a refund covering both blocks. Direct inspection of the synthetic preview
showed a thicker, higher branch for the stronger flow. Search for Link worked
at 854 × 480. The vanilla tutorial still overlaps the diagnostics panel.
Local evidence is in `visual-evidence/vr32-ribbon.png` and
`visual-evidence/vr32-search-final.png`. Both development units stopped.
The jar at `build/priority32/vector-regnum-links-dev.jar` is for paired dev
clients and servers only. No pack deployment. Longer links, smelting,
containment and the full device trials remain open.

## Priority 32 thermal prototype (2026-12-16)

Seven energy sigils share heat between casters and across casts. Hand casts
target a surface. Installed casts use the block beneath the relay or tablet.
See README and docs/EMERGENT_MAGIC.md for the copper experiment and limits.
The Master Book includes two thermal chapters.

Hermes passed 362 JUnit tests and all 68 NeoForge GameTests, including
shared heat, serialization, installed light and lift, expiry and refund.
The dev jar is in `build/priority32/vector-regnum-priority32-dev.jar`.
No pack deployment. Another pack client occupied Hermes, so direct visual
inspection of the palette, motes and beam remains open. Next steps include
arbitrary links, device trials, smelting and broader motion and containment.

## Priority 31 progress (2026-12-16)

The development source removes the seven discovery requirements, paid research,
school commands, locked manual pages and research advancement. Existing saves
retain inert IDs. First join gives a short note and the starter tome.
The detailed player manual is available on request. At this early checkpoint
the 20 library commands were directly usable. The later priority 34 work now
requires the matching editable design; a spell name alone cannot create it.

Teleport charges 2,500 mana plus 75 per started block in addition to the
ordinary discounted cost. Recheck the target at execution and refund if it
exceeds the reservation. The first Master Book edition opens via
`/vectorregnum master` with per-page operator checks and no inventory item.
Routine casts no longer print detailed quotes or VM queue messages.

Hermes passed 357 unit tests and 65 GameTests. Coverage includes a fresh
survival cast, old save flags, attempted privilege elevation, insufficient
funds, a funded jump and a changed destination with full refund. The Dev
operator saw 161 entries. Search, paging, live command usage and scrolling
worked. See local evidence `visual-evidence/vr31-{index,commands,scroll,final}.png`.
The vanilla movement tutorial overlapped the upper right of the page at
854 × 480. The temporary operator was removed and both dev units stopped.

Keep 31 open for exhaustive reference coverage, live revocation and migration
checks, note layout inspection and survival cost tuning. Borrowed-book editing
remains part of 35. No release or pack replacement.

## Current conversation checkpoint (2026-09-30)

- [ ] Recover the old ChatGPT spell-editing website demo. Ian's current
  requested continuation is this search; resume T3 thread
  `63f126cc-6f52-4d47-bc86-df54540f84ad` ("Publish Progression Showcase").
  The reference recording is
  `/home/iank/Downloads/20260502-1817-36.5466658.mp4` on the main PC.
  Inspected frames are in `visual-evidence/spell-editor-reference/`;
  Hermes has the recording and contact sheet in
  `.audit/spell-editor-recovery/`. The demo shows nested sigil circles,
  animated dotted paths, and labels `loop_tick`, `signal`, `bind`,
  `execute(red)` and `execute(green)`. Around 14 seconds it switches to a
  simpler spell. The Regnum Hub landing-page circle was rejected as the
  wrong site. The demo's source and URL are still unfound. Searches checked
  local web files, older archives, T3/Claude references, browser-history
  matches, GitHub repositories and all 19 surviving Vector-Regnum branches.
  April 30, 2026 branches preserve sigil SVGs, circle JSON/image tools and
  a Windows batch spell manager, but no browser editor. Continue searching
  older ChatGPT conversations/exports and archived or deleted source history
  around April 30–May 2; the date is inferred from the recording filename.
  Completion requires locating the actual source or hosted demo and comparing
  it with the recording. Modrinth publication remains canonical priority 30a.

## Language/runtime follow-up

- [x] Direct clockwise circle-to-vm2 lowering for typed values, memory,
  arithmetic/logic, control/time, perception, and physics sigils.
- [x] Fabric tick scheduler and read-only perception/world-effect boundary.
- [x] Static stack-type analysis before execution (runtime faults are already
  precise and bounded).
- [x] Executable creation/form opcodes with concrete material/rarity,
  permanence, volume, duration, range, replacement, and permission constraints.
- [x] Generic lowering/execution for every semantic library opcode through one
  opcode-driven semantic adapter shared by all 20 curated spells.
- [x] Multithreaded automation ingress with immutable data and explicit
  many-producer/single-server-thread queue, VM, world, and mana ownership.

## Player authoring and teaching

- [x] Command-based server-authoritative editor and persistent draft.
- [x] Save, inspect, validate, copy into media, and recover via checksums.
- [x] Animated actual circle topology with compiler order/error highlighting.
- [x] Versioned Field Manual v14 with exact crystal/media/infrastructure/ritual recipes and commands,
  data-driven visual elements, search/history/bookmarks/scaling/scrolling,
  progression gating, live recipe/item rendering, and a native Ponder action.
- [x] Illustrated custom Field Manual inspired by Patchouli/Lexica Botania and
  GuideME: a distinctive but familiar visual layout, categories and search,
  history/bookmarks, contextual links from relevant content, annotated circle
  and mana diagrams, live recipe/item displays, progression-aware chapters,
  data-driven/localizable pages, and legible rendering across GUI scales.
- [x] Prototype native and maintained-library implementations on Fabric 1.21.1;
  select one using dependency stability, extensibility, visual identity,
  accessibility, authoring effort, and compatibility as explicit criteria.
- [x] Graphical/in-world placement editor with discoverable sigil palette.
- [x] **Create-style spell/scroll Ponders** showing compilation, execution,
  mana breakdown, and representative failure states step by step.
- [ ] Advancements/tutorial sequence that guides the complete survival arc.

## World, progression, and automation

- [x] Constructible finite crystal sources, capacity growth, extraction,
  elemental compatibility, attunement, and loaded-source remote draw.
- [x] First survival recipes, seven persistent research unlocks, and two
  advancement guidance entries.
- [x] Deterministic natural crystal world generation, geology/rarity balance,
  source recharge/growth, persistent progress, three storage/conduit tiers,
  loaded-chunk routing, restart-safe transfer, recipes, and upgrades.
- [x] Redstone logic expansion, remote activation, bounded data bridges, and
  multithreaded automation ingress with server-thread world ownership.
- [x] Formal chunk-unload, claim, team, PvP, and multiplayer permission policy.

## Content and release quality

- [x] Useful 20-spell library with concrete bounded world effects, including
  Fireball, Storm Arc, Tidal Prison, Stone Aegis, and safe loaded-destination
  Teleport programs.
- [x] Persisted scheduled expiry for temporary light/redstone spell blocks.
- [x] Stable bounded presentation IR, codec, S2C execution-event bridge, and
  budgeted client runtime shared by library and player-authored spells; see
  `SPELL_PRESENTATION.md`.
- [x] Richly layered compiler-generated spell presentation. Every production
  spell receives a readable primary gesture
  supported by restrained microeffects across form/motion, illumination and
  atmosphere, spatial audio, tactile response, impact, and aftermath. The list
  is intentionally non-exhaustive, and the system should generate additional
  context-appropriate layers from spell semantics.
- [x] Priority-20a Veil-backed modular renderer with full Veil ownership of
  particle animations except enchanting-table particles, plus a built-in
  truth-telegraph fallback. Migration, automated enforcement,
  Hermes-present/absent gates, and the human-controlled Main-PC desktop
  attestation passed 2026-08-21.
- [x] Original Vector-Regnum block/item texture pass for the packaged alpha.
  Further presentation polish remains iterative.
- [x] Sixteen production Fabric GameTests in the frozen legacy repository cover commands, attachments,
  media/block-entity round trips, crystal interactions, timers, serialized
  restart contracts, two-player isolation, claims/death migration, relay
  persistence, remote ownership, and redstone/data behavior.
- [x] Sixty-two production NeoForge GameTests replace and extend the legacy integration
  coverage and add live registration parity while preserving and expanding the
  loader-neutral JUnit suite.
- [x] Server configuration, elemental/reagent/upkeep balance reports,
  deterministic work and observed compile profiling, accessibility boundaries,
  scripted survival/multiplayer checks, lifecycle/restart coverage, broader
  abuse protection, and isolated target-pack compatibility.
- [x] Partial Spanish localization, alpha release packaging, changelog,
  inspected screenshots and validation clips, migration notes, distributable
  artifacts, and installation docs.
- [ ] Public progression video and Modrinth publication, priorities 30 and 30a.

## Recovered SMP design

The canonical decisions extracted from the recovered design—including the
NeoForge transition, elemental identity, reagents, upkeep, shared memory,
per-ritual consent, safety constraints, and project boundaries—live in
`docs/SMP_INTEGRATION_DECISIONS.md`. Broader SMP systems are deliberately
separate projects; see `docs/REPOSITORY_MAP.md`.
