# Mana thermal current trial

This is a controlled comparison of two different effects: converting paid mana
into heat, and moving the resulting heat between blocks. Use fresh copper for
each run so the focus and receiver both start at ambient. Keep the payer,
natural element, reagents, declared heat, conductor material and quote
conditions the same. No prism, equipment, starter kit, free mana or active
relay is required.

## Two directions, same paid input

1. Place a copper focus beside a second copper block. If you have Mana Goggles,
   wear them, turn the view on, and choose middle fidelity. From above the open
   focus, inspect the local signed current. Its horizontal projection may aid
   one cardinal direction and oppose the other. Do not use an obscured or
   protected site to infer what is behind a wall. If the directional component
   is inconclusive, choose a clearer open site.
2. Author `VM_MANA_COUPLING 1 → VM_HEAT 256 → VM_LINK d → VM_CONDUCT 128 →
   EXECUTE`. LINK directions are 1 down, 2 up, 3 north, 4 south, 5 west and
   6 east. Use the horizontal direction supported by the observed current.
   Point at the copper focus and pay for the cast yourself. Read the focus and
   receiver; record the real heat-flow cue rather than treating it as a current
   arrow.
3. At nearby freshly placed ambient copper, keep that same axis and reverse
   the LINK direction. Recheck the current still points the same way, confirm
   the quote is the same, then cast with the same declared input. The focus
   should not start warm from the first trial.
4. As a control, omit MANA_COUPLING and run the otherwise matched pair once
   without goggles and once wearing them. The helmet only observes. Normal
   casts keep the legacy conversion regardless of what you are wearing or
   where the current points. The normal quote may exclude the coupling
   operation; compare costs between the two coupled runs and between the two
   ordinary runs, not across those two sets.

For coupled conversion, project the signed middle-scale flow onto the chosen
cardinal direction and multiply by density. If this bounded component is
`s`, realized heat is `floor(declaredHeat × (0.875 + 0.125 × s))`; the
remainder never becomes heat. Even an aiding current cannot improve conversion
beyond the original declared input. Copper's direct conduction still transfers
at most the requested amount, half the actual gradient, and the material budget.
For this ambient one-step 256-input fixture the receiver gains half the
realized heat rounded down. Opposing the current lowers conversion; it does
not make the already converted heat spontaneously flow uphill.

The server samples only a permitted loaded player focus and legal, visible
local contributions. This does not expose private seeds, hidden sources, or
claim contents. The trace encodes the actual settled heat direction and
magnitude, not the sampled current vector. A glass or copper visual seen
without settlement is not evidence of a successful paid trial.

## Automated observer

The isolated live GameTest chooses a repeatable mirrored axis from real allowed
samples at four fresh copper foci rather than injecting a current. It uses
one authenticated ordinary survivor's real circle commands and mana escrow,
compares full quotes and post-settlement debit, and reads both copper cells
during outbound publication of the single authorized HEAT_FLOW cue. Two
ordinary casts with the same input, with and without equipped goggles, are the
legacy controls. A green result covers this authored in-world route. It is
not evidence that humans can identify experimental variables without guidance.

## Verified development checkpoint

The exact guarded snapshot passed 564 Java tests and 260 required live Minecraft
tests (binary SHA-256
`3799e62ffc04ea38892a440e8651cc0067afa994208a04b131630915fa19c315`).
A separate nonoperator fixture began at zero mana, rejected a valid cast, then
used a finite charged node, raw conduit, and ordinary reservoir draw to fund
the same paid cast. Claimed draws and a blocked thermal route did not provide
free mana or publish heat.

In the separate paired world demonstration both real bare casts paid 1,044
mana for 256 declared heat. The aligned link realized 226 and lost 30; it
delivered 113 units to its fresh copper receiver. The opposed link realized
221 and lost 35; it delivered 110. The five unit difference is conversion
waste, not a difference in copper or extra ambient mana. The comparison was
silent and does not verify natural audio or prove survival balance.

## Coarse view and heat in the same shot

The separate readability build passed 591 Java tests and 268 required live
Minecraft tests twice at different origins. Binary SHA-256:
`d13ae146c9970a9e575bde84c9d254c7cfb4759bebd318b7c652719b4bb3e2ca`.

Its two genuine bare casts each cost 1,044 mana against an authored 256
heat input. Aided conversion realized 233, lost 23, and delivered **116**
to the receiver. Opposed conversion realized 214, lost 42, and delivered
**107**. One short shot shows the amber paid transfer heading left to
right; the matched shot reverses it. Broad pale bands from the actual
enabled Coarse lens remain visible before, during, and after both copper
transfers. The Coarse display is regional context: conversion still uses
the independent permitted Middle observation. The nine-unit outcome
difference comes from the numbers and committed copper state, not from
the apparent brightness of a ribbon.

On a settled nonzero link, the signed trace replaces the redundant focus
cloud. Direct heating without a nonzero link retains local feedback. The
moving head is visual presentation after authoritative settlement, not
gameplay transit delay or new heat. The guarded Minecraft capture is
silent and does not verify a by-ear mana sound or natural audio encounter.
