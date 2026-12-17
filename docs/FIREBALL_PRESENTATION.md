# Archived Fireball visual reference

This is evidence for the archived reference build only. Its exact recipe
selector was rejected and removed from forward source. See
[settled presentation](SETTLED_PRESENTATION.md) for the general design.

An actual paid Fireball still resolves a ray hit and applies damage and
knockback at settlement. It does not create a gameplay projectile. When an
updated client has negotiated the optional Fireball cue and the exact canonical
typed spell design succeeds, the server sends the approved path from caster
to hit. It does not send an entity ID or show a protected or obscured hit.

The client presents a short near hand tell, one rounded globe with attached
flames, a tapering trail, then a brief localized impact. The moving globe is
presentation after the real hit; do not use the animation to infer delayed
damage. Only this upgraded automatic cast preview is suppressed. Explicit
circle previews, compiler errors, other spells, and older clients retain
their existing behavior. Reduced motion keeps static launch and impact cues.

The four client audio cues use Minecraft assets. Their timing follows this
same presentation path. The Players slider and Regnum audio setting apply.
This is deliberately separate from faint natural mana sound, which is driven
by measured current rather than a spell name.

## Guarded visual receipt

The exact development source passed 565 Java tests and all 261 required
Minecraft GameTests, plus resource, art, and handoff gates. Its binary
SHA-256 is `41ab4aac72dc5cf97a0cbbd543f9e5a1950707a7425e114886bbd97fd91be5ae`.

The private eight second reference
`fireball-clarity-native-audio-20261217T052426Z.mp4` contains two actual
paid views. Both debited 56.99681 mana, hit the intended living target,
and left the 25 arena control blocks unchanged. Direct frames show the
traveling flame globe and a separate local arrival with no large pale
authoring preview or stray debris. Only the owned Minecraft process's
native audio was recorded; the two sound slates aligned the tracks within
20 milliseconds and were removed. The output contains a verified decoded
stereo track. This does not establish subjective audibility of each short
phase, crowded multiplayer readability, or release media eligibility.

Newly authored effects still need a separate consistency and usability
check. If damage is ever timed to a real flight, that must be an explicit
gameplay change with revalidation and payment rules, not inferred from this
cosmetic trace.
