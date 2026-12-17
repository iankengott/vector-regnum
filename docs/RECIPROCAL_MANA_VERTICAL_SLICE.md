# Reciprocal ambient mana: one paid copper route

**Design and acceptance contract, not a change log.** The shipped/tested direction described in [the current trial](MANA_THERMAL_CURRENT_TRIAL.md) is ambient sample → paid heat conversion. Goggles observe a procedural background and permitted finite-node perturbations. A node/reservoir can already credit a player through an authorized draw; equipping goggles or sampling a ley stream does not create spendable mana. Neither a score nor a pretty ribbon proves that ambient amounts move. This slice asks if one genuinely paid Heat → cardinal Conduct route also affects **later** motion of finite ambient mana without creating any. It does not change ordinary spells, node yields, capacity, thermal balance, or public rendering by implication.

## Exact accounting scope

Use one small bounded authorized region; the minimal proof has two indexed cells sharing one cardinal face, a distinct legal node and copper focus/receiver, and one authenticated living payer. For indexed ambient amounts `q_i ≥ 0` and fixed background references `b_i ≥ 0`, the excess driving local transfer is `E_i = q_i − b_i`. The procedural observation and its signed normalized vectors can inform the optical view and the existing heat conversion; **they cannot be used as inventories, re-sampled to refill finite amounts, or counted on top of `q_i`**. A node that perturbs a reading is still one finite node, not a duplicate environmental balance. Any actual seeded stock enters once through explicit initial conditions. Model-only escrow/state must never make an independently existing Minecraft store available to spend again.

| Ledger entry | Unit | Source and disposition |
|---|---|---|
| Finite node or reservoir `N` | Fixed-point mana, `q` | Snapshot real remaining authorized source capacity once. If that source transfers through another device, put the actual buffer in its own compartment; do not count intermediate flow as an extra inventory. Natural recharge and unrelated actions are excluded from the minimal closed measurement or are explicit boundary inputs, not inferred from same-looking charge. |
| Player purse `P` | `q` | Count the exact opening stored balance once, however previously funded. A real draw records source consumption `D`, purse credit `d`, and actual recorded route/draw loss `L_d` with `D = d + L_d`. Use actual live debit, attenuation, rounding, capacity and item state; do not assume a tooltip or nominal charge is a receipt. That draw is a distinct intentional committed transaction. The conductivity experiment starts from its **post-draw baseline**, preserving both the settled finite balances and any already authorized local charge-dependent observation. |
| Cast escrow `A` | `q` | Reserve the exact approved ordinary quote from `P` once, recording one payer and one reservation. On a successful terminal, `reserve = consumed + refunded`; on infrastructure/permission refusal of the valid route, all reserved mana returns (or none was reserved), no earlier completed draw or unrelated receipt is undone retroactively. An earlier valid charge-dependent observation remains true; the failed cast adds nothing to it. Preserve ordinary policy for genuine spell faults; do not reclassify them to claim free casts. Unused upkeep refunds are not consumption. |
| Finite ambient cells `Σq_i` | `q` | Move actual amounts between approved adjacent cells; neither the cast fee, conversion waste, displayed density nor a compass direction increases their sum. A cumulative signed face transfer is a diagnostic of crossings, not an additional bucket. If settlement buffers a cross-step transfer, count that quantity once in a pending bucket until delivery; the minimum atomic one-step face writes have no in-flight balance **after** commit. |
| Consumed mana `C`; dissipated source mana `L_d` | `q` | Terminal cumulative sink counters, **not** reusable stores. Coincident amounts with heat output or acoustic strength do not make either a mana refund. A future separately enabled node recharge from ambient would have to debit cells before crediting the node in this same ledger. This slice does not do so, and the ordinary draw takes no second debit from ambient. |
| Paid heat conversion and delivered heat | Thermal simulation units (HU), not `q` | `H_declared = H_realized + W_conversion`; `H_realized ≤ H_declared`. Separately, `H_realized` is accounted in heat added to the focus and subsequently moved, retained or lost by the material model. For this one initially ambient isolated copper link, absent material/environment loss at the observation instant, compare source rise + receiver rise to `H_realized`. Count receiver gain once as delivered HU, not newly converted HU. Conversion waste is the un-realized part of the allowed heat envelope, not ambient mana or a blanket mana-to-heat exchange rate. |

Unit convention: **1 mana = 1024 q** for this design ledger. The real server debit still comes from its existing mana service; if the exact source snapshot cannot be mapped without silent rounding, record residual explicitly or fail the controlled trial. In the test window, with unused terms zero and one audited copy of each stock,

```text
B       = N + P + A + explicit buffers + Σq_i + terminal C + terminal L_d
B_after = B_before + external inputs − external outputs
```

Count replenishment or storage-cap overflow explicitly if permitted at all; the default test window forbids it. A boundary face with no permitted loaded neighbor has **zero through-flow**, not an invented zero-density sink. An unknown side, denied face, unloaded world address or missing required source never becomes a new cell. An observer losing authorization does not destroy or refill physical stock. No trimming, expiry, cutoff, saving, retry or relaxation path may regenerate starting reserves or quietly discard an excess; preserve the closed state, or use a specifically ledgered boundary transaction. On an unhandled lifecycle transition, pause/reject experimental evolution rather than reset it.

## Minimal lawful feedback and order

1. Authenticate the current payer/world session and verify the actual focus and separate finite source, correct cardinal copper route, loaded cell identities, visibility and claims before deriving trusted numeric inputs. Recheck the exact same authority at commit; a replacement matching the old blockstate is not the previous block entity. Never invent a target or load a chunk to finish. The kernel receives bounded numbers and indices; domain IDs, world seed and coordinates stay in the authority adapter.
2. Compute the pre-commit permitted Middle current along the chosen authored unit normal: `s = clamp(ρ · (v·n), −1, 1)`. Apply the existing opt-in retained fraction `floor(H_declared × clamp(0.875 + 0.125s, 0.75, 1))` for the base one-way conversion control. The legal thermal solver still enforces budgets, capacity, material response and aim. The paid resource event, intended operation and effects queued for publication are distinct; only a final accepted write can stage feedback.
3. For the finite region, mobility is integer Q8: `m = clamp(256 + floorDiv(H − H_ambient, 4), 64, 512)`, where `H` is actual settled heat in that cell. Maintain paired unaltered references with `m = 256` at ambient. A committed change applies to the **next** transport step, never to its own conversion sample. Feedback changes movement of **existing** excess, not density by itself; no gradient gives no face flux, regardless of local heat. Cooling reduces mobility; it does not harvest mana from the heat. This rule is inherently gated, not a symmetric, free or reversible heat↔mana conversion.
4. Enumerate each permitted cardinal face once in canonical order; sign comes from its oriented excess difference. Offer `floor(|E_i − E_j| × mean(m_i,m_j) / 3072)` q per step to the lower excess side. Limit all offers together against old nonnegative donor stock minus prior outgoing reservations and old receiver space minus prior incoming reservations. Apply a face as one equal-and-opposite pair; arrivals cannot be re-exported and outgoing stock does not create receiver headroom until the next step. Take both ends from one frozen snapshot; define deterministic cap allocation and rounding. For diagonal, sealed, unloaded, invalidated or out-of-domain faces there is no flow. A two-cell local redistribution is the single proof; do not claim propagation to the whole procedural field.
5. A wake means a **measured change and later relaxation of the actual local distribution** relative to the no-feedback control performed with the same initial stock, observations, timing and boundary. Repeated two-cell relaxation should narrow the excess difference without decreasing total stock, and at exact equality generates no new transport. Integer fixed points with a tiny remainder are allowed when the offer rounds to zero. Do not paint a decay that returns cells to procedural values by erasing mass. An accepted no-op that generates no actual thermal deviation must not schedule feedback or a wake. Publish only after the same authorized settlement that made the physical change. On stale, detached, unpaid or blocked commits, there is no new heat, mobility/write, ambient/heat trace, sound or private source disclosure.

## Required cases and numerical checks

These are acceptance fixtures, not survival pricing. `H_declared = 256 HU` in the example is the bounded real operation input. The actual paid quote is read once per run, not set by the examples. All measured samples on a shaped control use the same payer, route length, material, opening real and ambient state and boundary. Mirroring changes the authored normal relative to the same ambient current, not the source inventory data. A matched real world run may have different measured `s`; use the exact signed pre-commit sample rather than invent a vector or pick outputs visually.

| Case | Required terminal accounting and observation |
|---|---|
| No cast, or ordinary route without the new opt-in | No cast leaves purse and escrow unchanged; independently allowed background diffusion can still occur, but no **cast-attributed** feedback/receipt. Ordinary paid Heat/Conduct preserves existing gameplay/presentation and must not write experimental mobility. Use an experimental domain seeded identically but no paid commit as the comparison run. |
| Aiding, `s = +1/4`, calibrated 256 HU | Real draw already recorded, then same ordinary paid terminal/debit as mirrored case. Expected `232 realized, 24 waste`; fresh copper receiver gains `116 HU` at exact immediate snapshot in absence of other transfers/losses. Exact genuine measurement if `s` differs. Positive measured movement attributed only where/when the subsequent update actually transfers. |
| Opposing, `s = −1/4`, calibrated 256 HU | Same funding/debit/policy, not a refund of less efficient work. Expected `216 realized, 40 waste`; fresh paired receiver gains `108 HU` under the same constraints. Heat still flows hot to cold; changing the normal does not imply heat moved uphill or mana transfer must reverse independently of its actual excess. |
| Protected, stale or blocked between reservation/commit | Cast escrow refunded exactly relative to the post-draw baseline. Prior authorized node debit, purse credit and observed perturbation stand. No heat write or changed mobility, no experimental signed transport receipt, no public/private target-derived new cue, packet or audio for the failure. Compare world/NBT, escrow and legitimate other actors' private data, not just absence of visible effects. |
| Authorized pure control, ambient `m_L=m_R=256`, opening `b_L=b_R=4096`, `q_L=7168`, `q_R=4096` q | Excess difference 3072 q. One allowed face moves exactly +256 q (canonical L→R), closes at 6912 and 4352; total 11264 q. A physically blocked face moves 0. With initial endpoints swapped the sign swaps, not the absolute amount. |
| Authorized pure feedback at that same opening gradient | A **pure calibration** stimulus of accepted `+512 HU` at L (not claimed as a single live 256-input cast) produces next-step `m_L=384, m_R=256`; mean 320 gives +320 q, closes at 6848 and 4416, still 11264 q. A balanced pair behaves identically at both temperatures: 0 flow. No increase in mobility for rolled-back heat. Closed follow-on steps keep exact total and reduce the actual difference until the fixed point. |

### Runtime evidence gates

- **Pure first:** One face per edge, deterministic caps, canonical orientation, exact stocks/boundary, unchanged balanced cells, same final total at each relaxation step, reversed sign, no overflow or double spend on shared donors, thermal change visible on next step only. Independent draw/admit/commit/refund tests compare exact opening and closing inventories and terminal spend, not number of observations.
- **Actual one-route live test:** Use a genuine authenticated survival actor, separately recorded finite draw with true credit/debit, authorized clean copper pair, and exact actual quote/debit. Compare no opt-in, legal opt-in in each matched orientation, invalidation between admission and settlement, zero-gradient/no-op, next-step physical receipt and quiet unseen/denied observer. Inspect actual persisted amounts (or the agreed tracked per-session state), affected copper blocks, and scoped observations before/after writes. Assert no load or neighbor sampling for unauthorized cells. Explicitly test repeat or reload cannot create a second draw/receipt; if production persistence is not yet implemented, fail the lifecycle gate rather than infer it from a unit test. Use latest tested snapshot receipts rather than historical test counts.
- **Direct guarded visual witness only after physics pass:** Show genuine same-actor funding, matched two-direction paid attempt and committed heat, and the local post-settlement movement vs no opt-in; label test-fixture conditions. Existing heat arcs depict measured HU, not ambient flow. New optional goggles may display only approved observations of actual signed/discrete transport or distribution; preserve the normal regional background, depth, visibility and accessibility, no accidental duplicate source glow. If a figure shows the raw integrated face receipt, label it **q per simulation step**; `J = ρv` is current density and `∫ J·n dA` is flux, not power. Do not synthesize a velocity from face amount without area/time/unit model; no literal quantum field claim. Sound, if independently authorized and eligibility met, uses actual coherent signed permitted flux and the existing weak threshold/gain limits; zero/stationary, narrow/denied and ordinary diffuse flows remain silent. Test strength and no-audio cases mechanically; a silent capture cannot certify sound or its perceptibility.

## Minimal opt-in and implementation boundary

Keep the trial off in ordinary worlds/casts. One explicitly enabled disposable experiment domain and one deliberately authored, narrow paid action provide consent to change the local physical model; goggles are independent read-only opt-in and never assent for nearby players. Use normal permissions, current actor/owner authority and private terminal results. No relay/ritual propagation, bystander notifications, new access gates, consumable rewards or progression. If the domain is missing when explicitly requested, refuse/refund without falling back to a synthesized field. After bounds/lifecycle/rollback evidence, choose any stock UI name, placement, geometry and balance separately; no new menu/default is claimed.

Responsibilities: the loader-neutral solver owns the integer invariants and canonical receipts; the server domain owns loaded/visible authority and opaque world identity; settlement owns real source/purse/escrow changes and ordering; client presentation may read only approved committed receipts. This document adds no runtime, networking, recipe or balance change and makes no build or release claim.

## Next slice: a paid mobile mana packet

**Separate proposal.** The two-cell mobility case above never feeds paid mana into the lattice. This follow-up would do so explicitly, using a **single actual packet** funded by a separately identified part of an actual paid cast. It is not permission to enable the experiment in existing worlds, migrate any world data, replace ordinary casting, or report that active mana transport already shipped.

### One funding source, one conserved packet

Use the already certified **1,044 mana CASTER debit** from the paid bare Heat/Conduct readability comparison as a reference scale for the experimental fixture, not available credit and not proof of a mobile-packet cast. For the proposed exact numerical control, a newly authorized and real cast must produce the matching final CASTER debit. The configured packet cap in that fixture is **16 mana = 16,384 q**. Only these 16 mana are reserved for experimental use inside the ordinary reservation. The other **1,028 mana = 1,052,672 q** are the non-packet cost, under the ordinary casting service's settlement accounting. Do not assume this split for other quotes, discard unused ordinary upkeep or tap another caster, node, route buffer or ambient cell to make up a shortfall. A new run that misses the required exact funding must disclose its actual debit and rerun the calibrated case or not claim the comparison.

1. Read the ordinary funded CASTER escrow and name the configured experimental portion `A_packet` and the rest `A_other`. This is classification of **one real reservation**, not two real payer debits. If real escrow includes separate refundable upkeep, keep it explicitly out of the certified consumed packet funding. Do not open packet occupancy on a simulated or merely quoted payment. At successful publication the active packet is debited once from `A_packet`, not from the opening purse a second time, and is removed from money available to the ordinary operation. Ordinary costs are not a second heat input for the packet route.
2. Bind one opaque ordered route of **at most three distinct adjacent cells total**, including ingress and terminal, with real loaded/authorized positions and stable identity. A fixed substep means **first transfer** actual occupancy to the next indexed cell, **then** remove the accepted amount from that same packet and deposit it directly in that cell's real `q_i`. Occupancy is `(currentIndex, remainingQ)`; do not mirror it in a static route bank, intermediate per-cell escrow, synthetic trail, or duplicate node reserve. Spend an amount once. Deposit at most the configured per-cell amount, old live receiving room in this ordered transaction and current packet balance; refused excess remains in the packet. Zero deposit emits zero deposit receipt. No loops, diagonals, teleports or skipped intermediate cells. Check the payer and permission/load/geometry identities through the bounded substeps, not just at the far endpoint.
3. For the first proof, make the whole small sequence one server-side atomic commit with a private ordered test receipt showing each completed substep and before/after amounts. No distributed client transaction or movement timeline; do not claim a multi-tick moving entity. If the route is invalid before this commit, none of those cell writes, heat or cues survive, and existing refund rules apply to that failed cast only. The preceding genuine node draw stays committed. A later design that spans actual server ticks would have to specify cancel/recovery for already committed deposits; visually backtracking or silently retracting real mass is not allowed.
4. At the terminal, convert only the **remaining** packet stock through an experiment-specific positive integer ratio `k` q per HU: `H_packet = min(allowedHeatHeadroom, declaredPacketHeatCap, floor(remainingQ / k))`, `q_converted = k × H_packet`, and `q_dissipated = remainingQ − q_converted`. Count both as terminal sinks, not usable mana or extra HU. A cap may raise dissipation; deposits and heat cannot be computed from the original full sub-budget separately. This ratio is not the base conversion envelope above and cannot stack another ordinary Heat emission onto this packet run. The default fixture records integer residual as dissipation. A different approved adapter may explicitly classify a refundable residual, but a remainder is **not** a free credit; only one genuine real-escrow policy can pay it and must remove it from the sink accounting.

Stand-alone numeric fixture (test calibration, not tuned gameplay): `k = 100 q/HU`; terminal heat cap and available headroom both at least 112 HU and no independent heat input. The total newly consumed payer amount is **1,069,056 q**:

| Ordered state | True packet occupancy | Separate committed write |
|---|---:|---|
| Source ingress | `S: 16,384 q` | `A_packet −16,384 q` once; no deposit at S |
| First adjacent cell | `A: 14,336 q` after deposit | `q_A +2,048 q` |
| Terminal cell adjacent to A | `B: 11,264 q` after deposit | `q_B +3,072 q` |
| Terminal settlement | No packet: `0 q` | `112 HU` formed from `11,200 q`; `64 q` dissipated |

```text
16,384 q packet = 2,048 deposited + 3,072 deposited + 11,200 converted + 64 dissipated
1,069,056 q actual cast cost = 1,052,672 other cost + 16,384 packet stock
```

The deposited **5,120 q** is real continuing ambient stock, not cast consumption counted a second time, nor a movie of where the remainder is imagined to be. The ledger now partitions total actual resource debit among retained physical stock and sink counters; do not also add the lump 1,069,056 q as a sink. With sealed boundaries and no new exchange, downstream evolution conserves the **increased** lattice sum; allowed later heat may alter mobility, and relaxation may smooth the difference, but must never reset the cells to their original net baseline. Node charge is unchanged by these deposits. The only reason a prior finite node draw remains related is that it had genuinely increased the caster's purse earlier.

### Compare actual observations, not a trail effect

Use matched camera, equipment, authorized viewer, visibility, material, opening observations and exact cadence for controls. Record the true authorized cells before the cast, after the deposits, and at fixed later relaxation steps. Render only existing observer-approved readings of changed stock or signed committed movement, no decorative glow, injected lens layer, or arrow for a path with no measured local change. Show the physical difference against (a) a matched no-deposit/no-op control and (b) a calibrated terminal-loss control, e.g. the same deposit budgets and exact deposit receipts but lower HU headroom, yielding greater terminal q loss without erasing placed stock. A control with zero deposits has no positive lattice delta. An unobservable or protected cell remains unobserved, including in any private viewer payload. No implicit audio or rays through denied or unloaded areas. If the visible maneuvers or resolution cannot distinguish the measured controls, document the limitation rather than exaggerate the view.

Evidence required before integration: one real payer/debit receipt; bounded ordered occupancy and exact same-bucket deposits; exact integer heat/loss and settled copper readback; rejected/stale case with real escrow result and **zero** new occupancy/heat/observer receipt relative to the post-draw baseline; no-op and genuine terminal-loss controls; conservation over at least two subsequent authorized relaxation steps. An already-finished cast cannot replay its packet. No legacy save conversions or new world migration are part of this experiment; use only the approved disposable isolated case and state any persistence or unload behavior still unverified.


## Current verified prerequisites and next proof

- The finite packet, actual node draw, and scoped custody snapshot passed
  613 Java tests and two full runs of 274 Minecraft tests.
- The private two-copper and escrow transaction passed 620 Java and two full
  runs of 283 Minecraft tests. It proves a bounded real write and paid
  terminal, or rollback and an exact refund with the previous draw intact.
  It is not registered as a normal cast.
- The independent authored-cap and authorized observation math passed 630
  Java and two full runs of 283 Minecraft tests. An authored Heat operand
  bounds the affordable envelope before applying alignment; unused carried
  quanta and actual alignment loss are separate terminal sinks. Actual
  Conduct limits bound transfer, and the receiver adds no extra heat. The
  private observation model does not by itself attest to a world commit.

- The private combined cast passed **633 Java tests and 293 real Minecraft
  tests twice**. An authenticated ordinary node draw planned and funded
  the exact native authored quote. The private coordinator then committed
  the same actual copper pair, paid amount and installed finite field
  revision. A blocked route made no field or heat write, returned the
  paid reserve without undoing the completed draw, and never silently
  withdrew another node charge. The public ordinary cast path is unchanged.

The first real packet in that proof is a bounded same-tick ordered
crossing, not a multi-tick projectile. The continuation passed **633 Java
tests and 294 Minecraft tests twice**. Two real later authorized steps
narrow the paid local gradient and conserve the installed finite ledger,
while a newly denied receiver blocks later observation and movement. The
uses of actual settled mobility and signed per-face transfers remain
private to this test; there is no background daemon or ordinary-cast
change.

A separately retained observer and composition gate passed **641 Java
tests and 301 Minecraft tests twice**. It checks the actual paid stock
and signed face quanta per step privately against a real Fine wearer
using the normal controls. A separate first-visible copper contact
check admits only the actual hit face after current authorization; it
does not make solids visible in the ordinary Fine sampler. Any signed
air cue still needs its own two visible permitted air endpoints.

The detached codec and client-policy snapshot passed **647 Java tests
and 301 Minecraft tests twice**. It checks bounded relative quantities
and session invalidation, not a registered connection, rendered wake,
or audible example. The previous test-suite failures remain preserved;
the teaching fixture now checks each synchronous send by synthetic
recipient. A later run identified unrelated vanilla advancement
broadcasts strictly outside teaching commands; the earlier message
whose body was not recorded remains unattributed. The optional
development transport subsequently passed **669 Java tests and two
301-test live runs with all opt-ins off**. Its unit gate distinguishes
real versioned negotiation from ad hoc channel declarations. This
does not verify an authenticated delivery or show a rendered frame.

The private next-cast loop passed **669 Java tests, two full 301-test
Minecraft regressions, and two fresh 2-test isolated runs** on the exact
same build. In the aligned experiment, a genuine finite node draw funds
a first heat cast, whose deposits disturb a previously flat finite stock.
The exact latest passive copper-face transfer then changes the whole
heat output of a second paid Heat/Conduct cast one tick later, while the
authored heat and conduct caps and closed accounting still bind. This
is a change in total settled heat; the conduct cap can leave the
difference in the focus rather than the receiver. Consent and loaded
world state are checked again before settlement. Same-tick, stale and
replayed receipts are refused. A signed real transfer with too little
coupling to change a heat unit reserves and refunds exactly; it does not
silently run an ordinary cast or replace the preceding observation.
This is a private one-route trial and not a default gameplay law.
A naturally opposed preceding wake is not yet established live.

An in-game wake capture requires a separate approved authenticated
disposable session and a verified signed-in client. The existing dev
profile is offline and does not satisfy that guard. The client and
server must both pass the independent development opt-in, and the
sole authenticated wearer must be a nonoperator in Survival. Do not
substitute an offline name or bind a public listener. Actual on-screen
wake, broader gameplay adoption, and a separately verified weak
sound example are still open; none requires a new standing source,
default balance change, or release.
