# Settled presentation

In forward source the exact Fireball recipe no longer selects a cue. A paid
cast with a current client can produce a short, quiet invocation sound and
then additional presentation from real settled effects. The measured path
does not project an invocation cloud into the viewer’s eye. The executor, not the
name or authored opcode pattern, records the result. The archived two-angle
Fireball clip is an art reference, not a reason to special case an authored
spell or disguise an instantaneous ray as a projectile.

The first shared event is an impact. A real approved entity ray can provide
its start, picked hit, and actual impact area. A local effect has an area but
no invented route. Resolved element, loaded material context, effective
radius, and measured health/absorption or motion change shape the result.
The caster receives it, and so does every player within 64 blocks who has a
clear view of the hit and can see the body that was hit. Denied or hidden side
targets are not reported. Successful paid settlement releases at most four
receipts. Failure, zero realized change, or unsafe observation sends none.
Normal game damage, transport, timing and cost are unchanged.

Links are the second shared event (`SpellLinkPayload`): a jump, the bodies one spell
struck or took hold of, a body that is held or kept away, and a push. They are sent
after the effect settled. A bystander gets a strike or hold only for bodies they see
themselves, and only if they see the caster.

What lasts is the third (`SpellAuraPayload`): slow, barrier, featherfall, forced
attention, the edge of a nova and of a counterfield. `SpellAuras` asks every tick
whether the effect is still there, tells those in sight every ten ticks and once more
when it is over. A refund in the same tick is never told. How much of a barrier is
left shows to everyone in sight: its mana gives light by how dense it is, so a worn one is
dimmer and has holes. The exact number stays in the owner's interface. A counterfield is
told only to its owner.

What goes off at once is the fourth (`SpellBurstPayload`): mana that detonates in its
caster, a loose element, a miscast, a lasting effect that collapses, and the exact blocks
a spell broke or changed. `SpellBursts` sends it after the event and at most 64 a tick.

The renderer has bounded reusable travel and impact parts: a fire globule
may have attached flames, ice can use facets, and a local effect has no
long airborne trail. Directed travel is a retrospective 4–7 tick cosmetic
trace, not a delayed hit. Element/medium, approved path and intensity affect
geometry and optional short sound roles. Legacy clients retain generic
fallback. Explicit circle inspection and diagnostic previews remain
available; current clients no longer automatically project the whole draft
into the scene during a paid attempt. Unreplaced operations still use their
generic cues.

Not every authored arrangement has an independent mechanical interpretation.
In particular, the existing explosion resolves a gaze hit and bounded
target area; setting a visual-looking shape on that opcode cannot create
a physically different blast. The verified thermal link has its own real
signed transport output. Show ambience, casting cues and that committed
transport as distinct, not as extra energy.

## What drives each look

Rule: [looks follow the physics](EMERGENT_MAGIC.md#looks-follow-the-physics). Checked December 24
for the Veil looks of steps 1 to 5, the plain looks without Veil, and sounds. Relays and tablets send the same numbers as a player's own cast.

| Seen | Comes from |
| --- | --- |
| Brightness of a cast's wind-up | Mana reserved for it, less the growing share that leaves unseen (`ManaGlow`). That share shimmers instead |
| Thrown matter: size, speed, arrival | Mass and energy of the throw |
| Frost of a nova: how far, how thick, crystal size | Cold given off so far, and the water it can freeze |
| Barrier: brightness, wear, lit side | Energy in the pool, share left, where the blow came from |
| Explosions, broken and changed blocks | The real reach and exactly the blocks involved |
| Steam | One block of water, or less by the heat a hiss carried off |
| Wisps through a wall | Mana pressure |
| Rime and shimmering air | How far the ground is from its natural heat |
| A tether: how tight and bright | The change of speed it really made that tick. Twice gravity is a full line |
| A gaze | How strongly it turns the head |
| Ring of a counterfield | Share of its pool that is left |
| Plain rings, bursts and auras without Veil | Energy sent, and how far the wave has come |
| Plain motes of warm ground and of a hiss | Heat above the natural heat, heat carried off |
| Loudness of a cast, a strike, boiling, freezing, a quench, a hammer blow, leaking mana | The root of the energy, `Strike.loudness` |

Left as styling or as a fixed number, and why:

- **Character of each element**: ink, flicker, ribbon width, the shape of a crack or a curl, the
  tumbling of a stone. The simulation has no quantity for them.
- **Comfort and cost limits**, which cap what is drawn and never what the spell does: piece, quad and lamp caps, dimming for photosensitive players,
  easing, where a hand holds a circle.
- **How long a one-off sign stays**: melting 2 s, freezing 1.8 s, rime 2.6 s. The change itself takes one
  tick, so a true duration could not be seen.
- **The nova takes 32 ticks to spread.** That is gameplay, not only a look.
- **Wild magic**: how far a miscast or a loose element reaches is a gameplay envelope drawn at random.
- **A collapsing effect** always has the same strength.
- **Which sound an element makes**, and its pitch. The simulation has no quantity for them.
- **Teleport's sound**: its energy is the price of space, 2,500 and a little more, so one loudness
  fits all. Finger snaps and cloth are made by the caster's body, not by mana.
- **Wild magic has a floor of 0.4** so that a miscast is always heard. It is a warning.
- **Rings drawn along an authored contour** follow the author's shape.

## Verified measured examples

One exact guarded candidate passed **602 Java tests and 270 live Minecraft
tests twice** at different origins. Binary SHA-256:
`50b37e2f56b79d020170db7205acda6d2db310cf52356ae23b3b062c011fa4fd`.

Three ordinary paid authored casts produced their own observed results.
Renamed Cinder Orchard sent a warm globe along the real 5.95-block hit;
independently authored Snowglass Needle sent a smaller blue cue along a
longer 10.69-block hit. Quarry Hush applied local Earth damage and Slow:
no flight was reported or drawn. Actual caster-only receipts, balance and
control blocks were checked. The revised default-renderer recording shows
the directed hits with the environment visible, without the camera-filling
legacy wash. The local reaction is intentionally restrained. An isolated
Minecraft audio capture was aligned to three native sync cues and checked
for clipping; this is not a by-ear mix review. Older dedicated Fireball
footage remains a reference, not evidence for these shared cues.

Permission/refund and earlier-client controls have live coverage. Broader
accessibility and arbitrary authored combination readability remain separate
playtesting and presentation work, not a change to any spell's balance.
