package vectorregnum.neoforge.master;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import vectorregnum.api.v1.VectorRegnumApiV1;
import vectorregnum.core.Element;
import vectorregnum.core.ElementalAffinityMatrix;
import vectorregnum.core.automation.AutomationDataFrame;
import vectorregnum.core.automation.AutomationRule;
import vectorregnum.core.automation.AutomationScheduler;
import vectorregnum.core.casting.CastCost;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.CastingPolicy;
import vectorregnum.core.casting.ReagentKind;
import vectorregnum.core.casting.ReagentLoadout;
import vectorregnum.core.casting.SpatialCost;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.SpellArtifact;
import vectorregnum.core.effect.PersistentEffectContract;
import vectorregnum.core.effect.PersistentEffectLedger;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.presentation.PresentationCueKind;
import vectorregnum.core.presentation.PresentationLod;
import vectorregnum.core.presentation.PresentationTraceKind;
import vectorregnum.core.ritual.CooperativeRitual;
import vectorregnum.core.semantic.LoweringContext;
import vectorregnum.core.semantic.SemanticVmLowerer;
import vectorregnum.core.vm2.VmFault;
import vectorregnum.core.vm2.VmLimits;
import vectorregnum.neoforge.LibraryEditableCircles;
import vectorregnum.neoforge.LibrarySemanticAdapter;
import vectorregnum.neoforge.OracleSignalBlock;
import vectorregnum.neoforge.automation.AutomationDataBridges;
import vectorregnum.neoforge.editor.CircleEditorInteraction;
import vectorregnum.neoforge.editor.SigilPalette;
import vectorregnum.neoforge.guide.GuideDataLoader;
import vectorregnum.neoforge.guide.GuideRecipe;
import vectorregnum.neoforge.guide.GuideRecipeCatalog;
import vectorregnum.neoforge.progression.LibraryOpcode;
import vectorregnum.neoforge.progression.ManaReservoir;
import vectorregnum.neoforge.progression.ProgressionSpellLibrary;
import vectorregnum.neoforge.progression.SpellDefinition;

/** Builds reference entries from the same definitions used by the editor and server. */
public final class MasterBook {
    // Packaged recipes whose discovery is intentionally left out of the player manual.
    // MasterBookTest checks this supplement and the manual against all recipe JSONs.
    private static final List<String> SUPPLEMENTAL_RECIPES = List.of(
            "vector_regnum:automation_relay",
            "vector_regnum:resonant_conduit",
            "vector_regnum:runed_conduit");

    public static final int EDITION = 2;

    private MasterBook() {}

    public record Page(String title, String body) {
        public boolean matches(String query) {
            String needle = searchable(query);
            if (needle.isEmpty()) return true;
            String haystack = searchable(title + " " + body);
            return Arrays.stream(needle.split(" ")).allMatch(haystack::contains);
        }
    }

    private static String searchable(String text) {
        return text.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    public static String cost(CastCost value) {
        return String.format(Locale.ROOT, "%.2f mana / %.2f ticks / %.2f upkeep / %.2f instability",
                value.mana(), value.castingTime(), value.upkeep(), value.instability());
    }

    public static Page policy(CastingPolicy policy) {
        StringBuilder body = new StringBuilder("Minimum costs\n").append(cost(policy.floors()))
                .append("\n\nMaximum discounts\n").append(cost(policy.discountCaps()))
                .append("\n\nReagents per kind ").append(policy.maxUnitsPerKind())
                .append(", total ").append(policy.maxTotalUnits()).append(", quartz offerings ")
                .append(policy.maxOfferingUnits()).append(". Quartz pays for a ritual without reducing cost.");
        for (ReagentKind kind : ReagentKind.values()) {
            body.append("\n\n").append(kind).append(" per unit\n").append(cost(policy.discountPerUnit(kind)));
        }
        var baseline = new CastCost(Math.max(40, policy.floors().mana()),
                Math.max(CastingMethod.BARE.baseCastingTicks(4), policy.floors().castingTime()),
                Math.max(1, policy.floors().upkeep()), Math.max(1, policy.floors().instability()));
        int manaReagents = Math.min(2, Math.min(policy.maxUnitsPerKind(), policy.maxTotalUnits()));
        var loadout = ReagentLoadout.of(ReagentKind.MANA, manaReagents, policy);
        var example = policy.quote(CastingMethod.BARE, baseline, loadout);
        body.append("\n\nWorked policy example / bare, before spatial work")
                .append("\nUse a 40-mana baseline, four instructions, one upkeep and one instability, or raise each to its live floor.")
                .append("\nStarting quote: ").append(cost(baseline))
                .append("\nAllowed amethyst units: ").append(manaReagents)
                .append("\nApplied reduction: ").append(cost(example.totalAppliedDiscount()))
                .append("\nFinal quote: ").append(cost(example.finalCost()))
                .append("\nThis isolates reagent policy. For the current player, target and staged items, use /vectorregnum circle quote.");
        body.append("\n\nWorked methods / same five instructions, no discounts or spatial surcharge")
                .append("\nHold the affinity- and companion-adjusted inputs constant: 40 mana, 6 upkeep, 0.75 instability. ")
                .append("The live floors apply. The initial reserve adds final mana and prepaid upkeep; ")
                .append("it is not a count of later upkeep cycles. Round wind-up up to a whole tick.");
        for (CastingMethod method : List.of(CastingMethod.BARE, CastingMethod.ENGRAVING,
                CastingMethod.SPELLBOOK, CastingMethod.SCROLL, CastingMethod.RITUAL)) {
            var adjusted = new CastCost(40, method.baseCastingTicks(5), 6, .75).max(policy.floors());
            if (method.requiresOffering() && policy.maxOfferingUnits() == 0) {
                body.append("\n").append(method.stableId()).append(" / no offering allowed by this policy");
                continue;
            }
            var requirements = method.requiresOffering()
                    ? ReagentLoadout.empty().withOfferingUnits(1, policy) : ReagentLoadout.empty();
            var price = policy.quote(method, adjusted, requirements).finalCost();
            body.append("\n").append(method.stableId()).append(" / ").append(cost(price))
                    .append(String.format(Locale.ROOT, " / %d whole wind-up ticks / %.2f μ initial reserve",
                            Math.max(1, (int) Math.ceil(price.castingTime())), price.mana() + price.upkeep()));
            if (method.requiresOffering()) body.append(" / 1 staged quartz, no discount");
            if (method.singleUse()) body.append(" / 1 physical scroll");
            if (method == CastingMethod.ENGRAVING) body.append(" / construction paid at binding, outside this quote");
        }
        body.append("\nFor an actual draft, use /vectorregnum circle quote with its method. These rows do not test the target, ")
                .append("authorize media or show a discount. Spatial work, if any, is added after the real discounted quote.");
        return new Page("Live casting policy", body.toString());
    }

    public static List<Page> reference() {
        List<Page> pages = new ArrayList<>();
        pages.add(new Page("Reading a cast", """
                Search by title, sigil ID, spell or ingredient. You can combine terms in any order. Press Enter to search. Clear the text and press Enter to see all entries.

                Work from the outside inward, clockwise from north. Trace what each sigil takes from memory and what it leaves. Check the first rejected ring and slot before changing later instructions.

                Reference edition %d. Use K for the last cast, /vectorregnum effect status for active upkeep and /vectorregnum ritual status for group commitments. Research flags from earlier saves have no effect.
                """.formatted(EDITION)));
        pages.add(new Page("Spatial distortion", """
                Teleport requires a visible block within a 24-block eye ray. The destination is the bottom center of the adjacent block on the face you hit. It must be loaded, inside the border and clear for the caster.

                Add %d mana plus %d per block of three-dimensional distance, rounded up. Measure from the caster's feet. An eight-block jump adds %.0f mana. Affinity, equipment and reagents affect only the ordinary quote.

                A longer jump than the reserved band during wind-up cancels and refunds the cast. A shorter jump keeps the reserved price. Arrival clears velocity and fall distance. Pooled jumps and multiple jumps in one cast are unavailable.
                """.formatted(SpatialCost.OPENING, SpatialCost.PER_BLOCK, SpatialCost.surcharge(8))));
        pages.add(new Page("Light / tracing a beam", """
                VM_BEAM 1 to 256, then EXECUTE. Use a single beam in its own circuit, not another energy operation. Aim from your eyes. A tablet or relay starts above its block and shines straight up. The beam travels at most 24 blocks and 64 boundary steps. Its base input is one mana per unit. Add the duration term for ten ticks per unit (up to 1,200), ordinary casting costs and prepaid upkeep.

                Entering air takes one unit. Entering glass, ordinary or frosted ice, temporary ice, or water takes two. A full block of colored stained glass then passes three quarters of what is left, rounded down. Each filter acts separately. With a 40-unit beam, two adjacent full stained glass blocks after one air cell and before one more air cell leave 17 units, versus 34 for plain glass. A change in optical medium bends the ray. Iron, gold and total internal reflection turn it back at a cost of three. Ordinary stone and tinted glass stop it. Protected or unavailable paths reject settlement rather than revealing what is behind them.

                With energy left in a free final cell, a mage light lasts ten ticks per remaining unit, capped at 1,200 ticks. The first solid wall is not replaced. Exhausted energy cannot be recovered. A full final cell can still show a passing ray but does not become a light.
                """));
        pages.add(new Page("Light / window experiment", """
                Look east horizontally in an open corridor. Count east from the cell containing your eyes. Place plain glass two cells away at eye height and stone five cells away. Try VM_BEAM 40, EXECUTE. Along the way the beam enters three air cells and one glass cell. It has 35 units left and the fourth cell lights for 350 ticks after settlement.

                Replace the glass with stone. The ray stops before the new wall. Try an oblique view through water, or use an iron block as a mirror. Watch the path rather than relying on the endpoint alone.
                """));
        pages.add(new Page("Light / dry panes and actual contact", """
                A dry vanilla clear or stained pane is a thin surface, not a whole-cell optical block. The beam checks the pane's actual connected shape. Crossing it costs two units; a stained pane also passes only three quarters of the remainder, rounded down. Missing the shape costs one unit as air. A single-point touch has no effect, but following a closed pane-box face for a positive distance counts as contact; a thin pane does not bend the outgoing direction as a full block does. Waterlogged panes remain opaque.

                For a controlled comparison, put a clear pane, then a matching stained pane, in the same orientation. Hold aim on the visible pane surface for a contact trial, then adjust aim through open space in that cell. The Resonance Lens and a copper-supported experiment sample report the first visible, permitted surface only: clear transmits, stained filters, waterlogged blocks. A ray through the empty part does not provide a reading of that pane, and none of these tools certifies an entire beam route.
                """));
        pages.add(new Page("Light / clear ice and refraction", """
                Ordinary ice, frosted ice and spell-created temporary ice use the ICE optical profile: index 1.31, two units on entering a new cell, and no extra transmission loss. Packed ice and blue ice are opaque in this implementation. Air is index 1, water is 4/3, and plain or colored glass is 1.5. Full colored glass loses a further quarter of post-entry energy, unlike ordinary ice.

                For a small angled comparison, start a 40-unit ray at the center of cell (0,0,0), direction (1, 0.1, 0). Put water, ice and plain glass in order at x = 1, 2 and 3; air at 4 and stone at 5. Air to water bends toward the normal. Water to ice bends slightly away; ice to glass bends toward it again. The beam stops on the near side of stone with 33 units left. A protected or unloaded path still refunds; a visible opaque block merely stops an otherwise valid ray.
                """));
        pages.add(new Page("Light / collimating waste heat", """
                Try VM_HEAT 80, VM_RADIATE 40, VM_COLLIMATE 1, EXECUTE on copper with the selected face exposed. All VM_RADIATE steps must be unconditional and come before one unconditional VM_COLLIMATE 1. Do not add VM_BEAM. The modifier contributes one base mana before the normal overhead and modifiers.

                The ray reuses up to 120 already debited radiant heat units. It adds no second source of energy and replaces the ordinary local light. The ray leaves along the outward normal of the chosen face, or vertically above an installed anchor. From ambient with no surplus to radiate, there is no ray. Changing the sample, direction or surface can change what the path reaches.

                Air, refraction, reflections and filters use the same rules as another optical ray. An ordinary opaque obstacle can stop a valid ray; a protected, unloaded or otherwise invalid optical path rejects the settlement and refunds the cast instead of exposing the blocked area.
                """));
        pages.add(new Page("Energy / cosmetic contour", """
                Put one VM_CONTOUR after an effect-producing native energy sigil and immediately before EXECUTE. Its one text parameter is telegraph, ward or illusion. Try VM_HEAT 40, VM_CONTOUR ward, EXECUTE. Selectors or conditions alone are not an energy effect.

                The bounded ring appears only after the energy cast successfully commits. It grants no ward, damage, hitbox, targeting or other gameplay effect. The executable energy and its settlement are unchanged. Use VM_SEM_RENDER for an authored semantic circle; do not mix native VM_CONTOUR into that family.
                """));
        pages.add(new Page("Editor / keyboard and scrolling", """
                Ctrl+F focuses the palette search. Type a filter, then press Down to focus the first matching entry. In the palette, Up and Down select entries. Home and End go to the first and last match; Page Up and Page Down move by a visible page. Enter picks the highlighted sigil and sends focus to the circle. It does not place a sigil yet.

                On the circle, Up and Down move outward and inward between rings. Left and Right move counterclockwise and clockwise, wrapping around the selected ring. Enter places the picked sigil in an empty slot, or selects an occupied slot without overwriting it. Enter in the parameter field applies the values instead.

                Scroll over the palette to reveal more matching sigils without changing the circle. Scroll over the inspector to read more details. Drag a palette sigil onto a free slot if you prefer the mouse. Ctrl+F and palette navigation are editor controls; the Master Book uses the Find box and Enter for reference search.
                """));
        pages.add(new Page("Teaching / copy held", """
                Hold a bound spellbook or an unused bound scroll in your main hand. Open the circle editor and choose Copy held. The server reads the actual item. It makes an independent working design rather than granting a learned flag. Preview, change a parameter and compile it. Bind the new design separately.

                Copying does not cast, spend mana or consume the scroll. The original author and item are unchanged. Undo immediately after copying restores the prior draft. An empty, damaged or already spent medium cannot replace a draft.
                """));
        pages.add(new Page("Failed cast / escrow recovery", """
                No reservation? Compile the current draft, then run /vectorregnum circle quote with its actual method. A reserve must cover both the final mana and prepaid upkeep. Check staged reagents against the live caps, return an unsuitable selection with /vectorregnum reagents clear, and stage quartz separately for a solo ritual. Use the intact, correct physical item for a book or scroll; matching its title is not enough.

                Reservation refunded? Fix the reported target, loaded chunk, permission, owner or device issue, then try again once. Use /vectorregnum effect status for continuing effects and /vectorregnum ritual status for cooperative escrow; do not grant a second refund for an already reconciled failure. A genuine spell fault is different: it settles the cast and can consume the scroll. Inspect the trace and first failing ring or slot before paying to retry.

                A failed cast is never fixed by granting a research flag. Recognized old flags are inert; unknown IDs are ignored during load. Use /vectorregnum guide for the current public instructions, and copy intact authored media if the old draft is missing. Do not delete unrelated mana, affinity or draft data to repair an unrecognized legacy flag.
                """));
        pages.add(new Page("Mana meter / measurement", """
                Craft a compass, copper ingot and quartz together in any order. Use the meter in air for your available mana and capacity. A repeat reading with the same meter and in the same dimension adds the signed change, elapsed ticks and average net rate if 1 through 1,200 server ticks elapsed. Rate = change × 20 / elapsed ticks, in μ per simulated second. From 40 to 52 μ across 60 ticks is +12 μ and +4 μ/s. That combines every gain and expenditure in the interval, not conduit throughput, an individual effect's cost, or change per wall-clock second. Mana reserves do not regenerate on their own.

                Two readings in the same tick can show a difference without a rate. The first read, a longer gap, a different dimension or a new session starts a baseline and shows no change or rate. History belongs only to this player and meter; trading does not carry it. Each history is limited to eight live meters per holder.

                Reservoir measurements use a separate history. Use your held meter on the visible, loaded, permitted reservoir within reach; even sneaking is read-only and never draws mana. The first sample shows stored mana and capacity. On the same exact reservoir, a same-tick read shows the delta only, and a second read 1 through 1,200 ticks later reports the signed net change and average rate. A denied read, a click on another block, device replacement, expiry or a new dimension or login starts a new baseline. The meter does not read through walls, load chunks or report remote network statistics.

                Example: a Crystal Vial holds %d μ. If its ordinary storage changes from 80 to 76 μ in 5 server ticks, the net change is -4.00 μ and the average is -16.00 μ/s. The meter did not remove that mana. A reservoir can receive and lose mana during the same interval, so the sampled balance is not the transfer rate along any conduit.
                """.formatted(ManaReservoir.Tier.CRYSTAL_VIAL.capacity())));
        pages.add(new Page("Mana Goggles / ambient density and flow", """
                Equip Mana Goggles in the actual head slot. They replace the helmet and provide no armor or night vision. G toggles the ambient view; Shift + G cycles Coarse, Middle, Fine while it is on. These are the default controls. The last accepted fidelity is remembered after removing them or reconnecting. The view itself stays off after re-equipping, dimension travel or reconnecting until G is used. J is separate learned Field Sight for ongoing force fields.

                Coarse maps a 7 × 3 × 7 regional lattice, with centers 8 blocks apart horizontally and 4 vertically (48 × 48 × 8 blocks across). It averages five permitted background samples at each available center. Coarse covers all directions independent of which way you face. Middle uses a forward 5 × 3 × 5 lattice, with 3 block horizontal and 2 block vertical spacing. Fine uses a gaze-centered 5 × 5 × 5 lattice at 1 block spacing, a narrow 34-degree half-angle and a 7 block maximum. A first blocker or unavailable space stops the focus. Turning hides stale focused lines until a new authorized observation arrives.

                Density is a normalized scalar, shown as a rounded percent for the available focus, not a mana reserve. Tapered lines follow the separate signed 3D flow vector. Middle and Fine can respond to the actual charge of nearby, visible, loaded, claim-permitted nodes. A denied or masked cell has no value and does not load a chunk. Only the wearer receives these samples; no private world key, exact source records, other player data or balances are sent. Accessibility reduces detail without dropping direction. Observing neither draws nor creates mana.

                With a fresh active view, the first-person HUD adds only faint etched corner marks. They do not tint the world, the information in the center or the standard HUD, and do not improve vision in darkness. Setting Darkness / fog to zero hides the marks without turning off sampling. Reduced motion and Photosensitive mode use dimmer static marks instead of the brief normal onset.
                """));
        pages.add(new Page("Mana current / paid thermal conversion", """
                At an authorized visible solid focus, use VM_MANA_COUPLING 1, VM_HEAT 64, VM_LINK 6, VM_CONDUCT 64, EXECUTE. Compare fresh neighboring copper and the opposite Link 5. This small trial is bare and fully paid only. The goggles neither authorize nor change it. Compare existing mana, the actual positive or negative current along Link, and the resulting heat, not a spell name.

                The shared server model takes the Middle sample at the focus. Mana current density is density times the signed velocity vector. The component pointing along the selected Link linearly changes retained heat between 75 and 100 percent. A zero normal component retains 87.5 percent. Heat rounds down; the remainder is counted once as conversion waste, not additional heat at either site. The full authored Heat remains in the quote. Unavailable current or a denied route refuses publication and refunds the cast.

                On clear equivalent copper at ambient 256, 64 authored heat at zero normal current becomes 56 heat; Conduct divides it into 284 and 284 before subsequent ambient loss. Compare the ordinary uncoupled Heat route, at 288 and 288. These are initial rules for this restricted opt-in, not a new global mana supply. Thermal direction cues describe the actual settled transported heat, not assumed current. Observed cross-section flux and its rare faint audio are distinct from a heat packet or normal cast cues.
                """));
        pages.add(new Page("Field sight / practice", """
                Complete eight paid personal casts in survival with a bare circle, scroll or spellbook. Automation, refunds, retries and genuine faults give no practice. Skill survives death. Toggle innate sight with J by default; the key is remappable. Skill persists between logins, but opting in does not. A change of dimension clears the prior view on refresh; toggle again in the new dimension.

                A contour marks a sustained force. Follow the chevrons for its direction and compare stroke widths for relative strength. Doubled rims indicate reinforcement and interrupted rims indicate opposition. These estimates reflect only fields the current viewer is eligible to see, not a hidden or protected target's actual forces. Every snapshot rechecks the field and its selected body against the viewer's permissions, loaded area and visibility. Being able to see the caster alone is not enough.

                If a shaped installed field's center lies at the support's upper face, at the very bottom boundary of its controller cell, seeing that exact verified controller first can make the center visible. No other obstructing block is exempt. The eligible body still needs its own unobstructed sightline; the controller does not reveal a body behind it. A maximum of eight nearby visible fields refresh every five ticks, within 24 blocks. At most 64 viewers can use sight at once.
                """));
        pages.add(new Page("Field geometry / counterspelling", """
                Aim at the same support and choose the same body. Try VM_BODY 3, VM_ANCHOR 1, VM_FIELD_RADIUS 8, VM_AXIS 2, VM_THRUST 40, EXECUTE. A second design with axis 1 pushes downward instead. At the same radius and timing these influences cancel; a smaller radius loses strength faster. Both still cost mana. This opposes motion, not every kind of spell.

                Use one radius from 1 to 8 after an explicit Anchor. End the energy sequence with Thrust or Gravity. The extra base price is radius squared. By default, strength falls linearly to zero at the edge of the sphere centered on the top face. Opposing pulses need matching local strengths; different profiles or center distances can leave a residual. Only the selected body is affected. A shaped field begins on the next tick, so simultaneous opposing pulses settle together. Permission and support are checked again per caster.
                """));
        pages.add(new Page("Field geometry / local strength and installed work", """
                An anchored native field samples the selected living body's bounding-box center, not its feet or everyone in the sphere. Distance d is measured from the center of the support's upper face; with authored radius R, the default local strength is max(0, 1 − d/R). VM_FIELD_PROFILE can square that falloff or keep full strength through the rim. Outside the sphere, all profiles are zero. The footprint does not expand target selection. Axis is fixed when the field releases. THRUST starts at 0.08 momentum per tick before this weight; GRAVITY starts at 0.08 velocity change, using the selected body's mass to convert to momentum.

                Concurrent fixed-reaction pulses on the same body add weighted vectors in stable field order. Parallel pulses reinforce, opposing pulses can partially or fully cancel, and crossing axes give a resultant. Net momentum divided by mass gives velocity change. Work uses midpoint velocity; positive work for each owner can spend only that field's own reserved budget. The shared velocity change shrinks if any prepaid pulse cannot afford its share or the speed ceiling would be exceeded. No unused or negative work becomes new mana; two opposing prepaid casts do not fund each other. Unanchored caster/target recoil uses its own paired update instead of this shared settlement.

                For a relay or tablet, the supporting solid and installed device must remain loaded, unchanged and permitted. BODY 3 starts with a living body just above the support/device; the installation rejects the body once it is outside the three-block limit. Recheck the owner, target, dimension, claims and support each pulse. A rejected launch refunds or never commits its quote; a field already committed stops delivering future pulses if its support disappears, permissions change, its budget runs out or its duration ends. It does not take back motion already delivered or credit the reserve again. Clear air and a supported, permitted body are useful controls for distinguishing an empty platform from cancellation.
                """));
        pages.add(new Page("Field geometry / profile experiment", """
                After VM_ANCHOR 1 and VM_FIELD_RADIUS 8 add one unconditional VM_FIELD_PROFILE 2 before the final Thrust or Gravity. Mode 1 is linear (the default if omitted); mode 2 squares max(0, 1 − d/R); mode 3 is uniform through the rim. Mode 2 has no influence past the radius. All three profiles are zero outside the sphere.

                Keep the same target, support and radius. With a body center at half radius, the strength fractions are 1/2, 1/4 and 1 respectively. With Thrust, that is 0.04, 0.02 and 0.08 momentum per tick before work limits. A linear upward field and quadratic downward field leave 0.02 upward there if otherwise identical. One profile sigil costs its mode number in base mana; default circuits without it keep their previous price. The sustained per-tick budget rule and single selected body do not change.
                """));
        pages.add(new Page("Teaching / field lessons", """
                /vectorregnum lesson begin opts into four comparisons: heat input, heat direction, light input and motion direction. Vary one setting between two paid personal casts. Repeating the same cast, using a relay or failing a cast earns no second observation. Check /vectorregnum lesson and click an earned clue to copy a teaching question. No lesson grants casting authority.

                For heat, use a single unconditional Heat step with no transfer; the focus must actually end warmer. For heat direction, use one unconditional Conduct or Pump with an explicit Link, an actual nonzero flow and a changed cell along the route. A valid paid attempt against a full sink does not count as transfer. For light, use one unconditional Beam or Radiate and leave a free permitted cell for a lamp to be placed. A visible ray without a lamp is not publication evidence for the lesson.

                Motion requires a published self push, not just a parameter. Use one explicit unconditional world axis 1–6 and one unambiguous Force, or an immediate unshaped Thrust or Gravity. Self is the default; explicit BODY 1 also works. Your velocity must actually change along the chosen axis in that settlement. From rest in open space, try VM_AXIS 6, VM_FORCE 36, EXECUTE, then from rest use axis 2 with the same paid Force. A speed-capped eastward push can settle and charge without recording an observation.

                Another body, its recoil, a later shaped or combined field, automation, or extra axes or motion operations do not count. Drag, Spin, Capture and Drive are not standalone direction trials. The server records the qualifying axis, not distance, coordinates or target data. Heat, flow and light also need unambiguous outcomes; a condition or a second candidate operation can prevent lesson credit.

                Within five blocks look at a librarian, cleric or cartographer and use /vectorregnum lesson ask. Or aim at a bookshelf, including a chiseled shelf with a book, and use /vectorregnum lesson inspect. These give a clue without enrolling you or reading the contents of a book.

                A learner can accept one nearby player clue with /vectorregnum lesson listen for 600 server ticks (30 simulated seconds), or revoke it with /vectorregnum lesson listen stop. An enrolled teacher looks at that player within five blocks and uses /vectorregnum lesson show. Visibility, consent and local permissions are checked; successful delivery uses the consent and starts a 40-tick teacher cooldown. The message gives only the fixed clue and question for the teacher's next incomplete lesson, not an identity, draft, position, automatic enrollment, or progress. Use /vectorregnum lesson teach to copy an already completed public clue instead.
                """));
        pages.add(new Page("Journals / sharing a design", """
                Hold one blank Book and Quill and use /vectorregnum journal record. Write your hypothesis on page one. Keep the numbered VR DESIGN pages intact. At most 48 design pages are used. Give the writable or signed book to a friend. They use /vectorregnum journal study to copy the design into an independent, undoable draft. The transfer itself neither spends mana nor grants a free cast.

                /vectorregnum journal inspect [page] previews a valid signed or unsigned journal in your main hand. Page 1 is the default; each preview lists up to eight sigils in clockwise order from the outer ring inward, with ring, slot and canonical sigil ID. The command accepts page numbers 1–128 and reports the actual page count if the request is past the end. Unknown labels are shown as UNRECOGNIZED. It does not show parameters, the author's notes or other private labels, change the book, or import the design.

                /vectorregnum journal compare [page] compares the current draft with the valid signed or unsigned journal in your main hand. Page 1 is the default. A page lists up to eight changed ring/slot coordinates and their status only. Added means the draft has a sigil where the journal did not; removed means the journal had one that the draft does not. If both have a sigil, the ID difference is counted as sigil changed, otherwise a differing parameter list counts as parameters changed. The rows do not reveal either ID or any values. Unchanged occupied slots are counted, not listed; slots empty in both designs are ignored. If layouts differ, the comparison still matches ring and slot numbers. Nothing is imported, changed, cast or charged.

                Use /vectorregnum journal study to import the held journal. /vectorregnum journal desk imports from a signed journal on a nearby permitted lectern; /vectorregnum journal desk held imports a journal from your main hand at that lectern. Desk operations preserve the book and its current page. Corrupt or hidden records do not replace your draft.
                """));
        pages.add(new Page("Instruments / controlled trials", """
                Use the Resonance Lens on a visible permitted surface to compare heat conduction and light response. Use the Thaumometer in air to check for visible activity within eight blocks, even before innate sight. It gives no precise location or identity. The Elemental Prism reads your own prepared draft or the bound medium in your offhand.

                Aim at a copper pad or a sample directly on it. /vectorregnum experiment mark records a private baseline. Change one variable, then use /vectorregnum experiment compare on the same face before 1,200 server ticks elapse. Clear with /vectorregnum experiment clear. No experimental command draws mana or changes the sample.

                Compare reports elapsed ticks and the signed net heat change between readings, plus heat units per simulated second (change × 20 / ticks). A comparison within the same tick shows the change but no rate. A timed comparison with zero change reports zero rate. This is a net rate against the marked baseline, not wall-clock time, a material's conduction limit, or continuous monitoring. Re-mark to start a fresh interval.
                """));
        pages.add(new Page("Recording crystal / replay", """
                After a cast finishes, crouch and use one Recording Crystal to capture your own latest completed Ponder trace. Use that marked crystal normally during the same login to replay. A new capture replaces the one active clip and marks the new crystal or overwrites its marker. Another finished cast only updates what you can capture next. Live and compiler views never replace the latest completed trace.

                The item saves only a random public 128-bit marker in CUSTOM_DATA, not a trace, cast name, player identity or playback credential. Inventory sorting and normal item copies preserve the marker. Sharing, renaming or copying a crystal does not share a clip with another holder. An exact item copy can only alias the recording within the original authorized login. Logout clears the server's clip and capture history, even though the item may retain the marker. Use a journal to preserve or share an editable design instead.

                Replay is sent only to the authenticated holder. Sanitization keeps at most 64 steps with up to eight cues each; longer traces keep the beginning and end and compact the middle. Source indices 0–1023, ring indices 0–15 and slot indices 0–63 may survive as bounded circle coordinates, never world coordinates. There is no raw input, mana reserve, player or target data. The shared Ponder network format caps the encoded timeline at 196,608 characters; this is not item storage.
                """));
        pages.add(new Page("Library / authored combinations", """
                Copy a bound example or build its ordered sigils and parameters. /vectorregnum library cast <id> checks your actual draft. An edited design uses /vectorregnum circle cast. Only an operator player can load a template by ID with /vectorregnum library template <id>.

                Combine typed VM_SEM sigils in one circle. For a temporary form use VM_SEM_CREATE_FORM ice barrier 5 120, VM_SEM_RENDER telegraph, EXECUTE. Keep the whole shape clear and permitted. An unavailable cell rejects the entire temporary placement. Authored semantic forms stop at 16 whole blocks and cannot be permanent. Keep native VM energy and optical circuits separate from these sigils.
                """));
        pages.add(new Page("Creation / temporary forms and legacy designs", """
                Native VM_CREATE_FORM keeps five parameters: material, form, volume, duration in ticks, then the legacy permanent boolean. Set the last parameter to false. Try VM_CREATE_FORM stone barrier 8 200 false, EXECUTE in a clear permitted area. A true value is refused; permanent stone cannot be bought with extra mana.

                Typed VM_SEM_CREATE_FORM uses material, form, whole block count and duration in ticks, without a permanence flag. It is always temporary. A bound or stored legacy design is not changed just by reading it. If its native creation has true, copy the design, change that parameter to false, compile and bind the corrected design before casting.
                """));
        pages.add(new Page("Motion / choosing a body", """
                Select one living body before applying motion. VM_BODY 1 means yourself and is the default. VM_BODY 2 picks the first visible creature or player on your 24-block ray. VM_BODY 3 samples the two spaces above a solid focus or installed device, nearest to the base first. Ties use UUID. Installations accept modes 1 and 3. Stay within three blocks of the device as the moving body and within 24 of the caster. Mounted bodies and spectators are excluded. Claims, PvP and friendly fire still apply.

                A free target pushes back on the caster. VM_ANCHOR 1 before motion sends the reaction into the aimed solid instead. Installations anchor automatically. A self-cast pushes against the spell field. Breaking the anchor ends sustained force. Blue strands narrow along the velocity change. Gold marks a cast with thermal conversion. A separate trail shows recoil.

                VM_AXIS uses 1 down, 2 up, 3 north, 4 south, 5 west, 6 east, 7 aim, 8 pull or 9 repel. The center for pull and repel is the caster for free targets and the focus for anchored or self motion. Choose an axis again between operations. Sustained force locks its direction at release.
                """));
        pages.add(new Page("Motion / inertia and rotation", """
                Standing width squared times height divided by 0.648 gives mass before resistance. Multiply by one plus knockback resistance and clamp to 0.25 through 4. A typical player weighs one. Speed is in blocks per tick. An input above 3.8 fails. If either output would exceed 3.8, neither body takes that impulse.

                VM_FORCE 50 delivers up to 0.5 momentum along the axis, normally aim. Divide by mass for velocity change. The other body receives opposite momentum. VM_DRAG 25 removes one quarter of relative speed. VM_SPIN 90 rotates relative velocity a quarter turn around the axis by the right-hand rule. Center of mass keeps moving. Spin cannot start a stationary pair.

                Try VM_AXIS 6, VM_FORCE 100, VM_AXIS 2, VM_SPIN 90, VM_DRAG 50, EXECUTE from rest. A player leaves north at half a block per tick before terrain and friction. Reducing downward speed scales fall distance by the square of the remaining downward fraction.
                """));
        pages.add(new Page("Motion / sustained acceleration", """
                End motion with one VM_THRUST or VM_GRAVITY. The parameter counts up to 100 ticks, starting at release for ordinary forces or the next tick for a shaped field. Thrust supplies 0.08 momentum per tick. Gravity supplies 0.08 velocity change independent of mass before work limits. Gravity defaults up to oppose ordinary falling. VM_AXIS 1 doubles ordinary downward acceleration with VM_GRAVITY. Friction, collisions and existing velocity still apply.

                Both reserve three work units per tick plus ordinary duration and control costs. Debit positive kinetic gains from the shared prepaid budget. VM_FORCE reserves its parameter in work units. Spin adds one mana per started 30 degrees. Drag and capture add one per started 20 percent. Anchor adds four. Apply normal discounts and overhead.

                At most four continuing forces per caster and 128 server-wide. Sight, life, loaded chunks, distance, support and permissions are checked each tick. Loss of eligibility, shutdown or exhausted budget ends the pulses. Velocity already given remains. No permanent flight permission or gravity attribute changes.
                """));
        pages.add(new Page("Motion / recovering a fall", """
                Aim at amethyst or any permitted solid. VM_CAPTURE 100, VM_INSULATE 200, EXECUTE stops relative motion and holds the deposit against passive loss for ten seconds. At mass one and speed two, kinetic energy is 64 units. Capture returns 48. Ambient 256 becomes 304. Another caster can use VM_AXIS 2, VM_DRIVE 48, EXECUTE to rise at up to 1.5 blocks per tick from rest.

                Sum 16 times mass times speed squared across both bodies. Capture applies percentage drag, returns three quarters of the decrease rounded down and vents overflow above 1024. Drive uses only surplus over 256. It caps momentum at 1.5 and charges the gain divided by 0.75 rounded up, minimum one on change. Thermal conditions and transfers can interleave with motion. A failed plan publishes neither.

                For a lift, put a relay on a solid with power at its side. Use VM_HEAT 32, VM_BODY 3, VM_AXIS 2, VM_DRIVE 16, VM_INSULATE 100, EXECUTE. A body above the relay receives the impulse. On an empty platform the cast refunds. A fresh support retains 16 surplus if the full drive budget was used.
                """));
        pages.add(new Page("Mana accounting", """
                The VM starts at 1 mana. Add half the square root of physical work, 0.02 times squared range, 0.025 per tick, 4 per rarity unit, 0.15 per memory slot, 0.4 per perception sample and 0.2 per control step. Loop bounds count even when execution ends early.

                Divide mana and upkeep by the caster's affinity efficiency. At 50 percent a base 40 costs 80 and instability starts at 2. Apply method floors, companion modifiers and capped reagents. Add spatial work last. Reserve the resulting mana and prepaid upkeep before wind-up.

                Channel attunement controls source draw independently. Divide the source offer by squared distance (at least one), multiply by channel efficiency and round down. A 100-unit offer at two blocks and 50 percent gives 12. An attunement is not permission: remote draw rechecks the current loaded source in the caster's dimension and its world and claim permissions, without requiring contact reach.
                """));
        pages.add(new Page("Faults and refunds", """
                A real spell fault consumes committed resources, including a single-use scroll. A rejected policy check, lost target, interrupted owner lifecycle, shutdown or engine failure refunds the commitment. Reusable books survive activation.

                Continuous effects debit prepaid upkeep on schedule. When diagnosing a collapse, check the owner, loaded chunks, remaining balance and hard deadline. Exhaustion or timeout triggers bounded Wild Magic and cleanup. Normal expiration removes the effect without a collapse.
                """));
        pages.add(new Page("Worked circle / Vector Step", """
                Load /vectorregnum circle vm_starter. The starter uses three rings with eight slots each. Read the outer ring from north.

                0,0  VM_DURATION 1 sets the duration.
                0,1  VM_DELAY 20 waits one second at 20 TPS.
                0,2  VM_PUSH_SELF stores the caster.
                0,3  VM_PUSH_LOOK reads the current aim.
                0,4  VM_PUSH_NUMBER 1.2 supplies a scalar.
                0,5  VM_MULTIPLY scales that direction.
                1,0  VM_IMPULSE 20 0 pushes the caster.
                2,0  EXECUTE finishes the program.

                Compare /vectorregnum circle quote bare with the same circle after changing the scalar. A force changes velocity. Teleport changes position directly and pays the spatial surcharge.
                """));
        StringBuilder methods = new StringBuilder("Base wind-up in ticks. Add half a tick per instruction, capped at 100 extra ticks. Apply modifiers and discounts, then round the final time up to a whole tick.");
        for (var method : CastingMethod.values()) {
            methods.append("\n\n").append(method.stableId()).append(" / ").append(method.baseCastingTicks(0));
            if (method.requiresOffering()) methods.append(" / offering required");
            if (method.singleUse()) methods.append(" / single use");
            if (method.isPortable()) methods.append(" / portable");
            if (method.requiresInstallation()) methods.append(" / anchored");
        }
        pages.add(new Page("Casting methods", methods.toString()));
        pages.add(new Page("Wild Magic / seeded limits", """
                Each seed and category determines a repeatable variation between 0 and 1. Radius is in blocks. Magnitude is effect strength, not a guarantee of damage.

                Internal mana detonation
                Radius 2–3, magnitude 3–5, 20 ticks, one target.

                Unstructured element burst
                Radius 3–5, magnitude 1–2, 40 ticks, up to eight targets.

                Violent miscast
                Radius 4–6, magnitude 2–5, 50 ticks, up to four targets.

                Coercive attention
                Radius 6–8, magnitude 0.8, 30 ticks, up to four targets. Attention is bounded to 45 degrees and at most 3 degrees per step.
                """));
        StringBuilder transfer = new StringBuilder("""
                One capacity shard adds 100 mana capacity, up to 5000. A full node holds eight charges of 100 before distance and channel losses. Direct crystal draw, tuning and capacity shard use require the current loaded source within normal block reach, in the player's world, with current world and claim permission. An attuned remote draw still requires the current loaded source in the same dimension and rechecks world and claim permission; contact reach is not required.

                Direct reservoir status, draw and tuning require the current loaded reservoir block entity within normal block reach, in the player's world, with current world and claim permission. A meter additionally needs a visible face, and never draws mana. The permission checks for player actions do not change passive conduit routing, automated transfer or comparator output. They do not assign ownership of a conduit network.
                """.strip());
        for (var tier : vectorregnum.neoforge.progression.ManaTransportRules.ConduitTier.values()) {
            transfer.append("\n\n").append(tier).append(" / ").append(tier.maximumDistance())
                    .append(" blocks / ").append(tier.throughputPerTick()).append(" per tick / ")
                    .append(tier.efficiencyBasisPoints() / 100.0).append("% efficiency");
        }
        pages.add(new Page("Supply and transmission", transfer.toString()));
        pages.add(new Page("Companions and old saves", """
                Only natural identity sets casting affinity. Changing a channel affects draw efficiency. Companion modifiers combine in source order. Each aggregate multiplier stays between 0.5 and 2 before server floors and reagent policy.

                Earlier school flags remain inert. A v1 grant for a retired ID returns UNAVAILABLE. The player snapshot returns an empty unlock list. No mana charge or event accompanies the request.

                Keep the server and client builds paired. Use /vectorregnum guide to inspect the player guide. A new character receives Field Notes. Previously issued manuals remain in the world.
                """));
        pages.add(new Page("Aiming / first loaded focus", """
                A native cast that needs a block focus checks its eye ray, up to 24 blocks, in bounded segments. It stops at the first actual block outline. The server needs the chunks touched by that prefix and a one-block shape-query fringe. It does not check or load a distant column beyond a confirmed near hit. A missing chunk before the hit is unavailable, not transparent air; the ray never reads farther through it.

                For example, a loaded target face at x=14 from x=13.5 can be reached without reading x=16's unloaded column. A face at x=15 can need that column for the outline fringe and is refused if it is missing. A nearer opaque, protected or unsuitable face cannot be skipped to reach a better target behind it. If no valid focus remains at execution, the pending paid cast rejects and refunds rather than reporting a hidden target. Beams and passive instruments retain their own optics or interaction limits.
                """));
        pages.add(new Page("Thermal experiments", """
                Cast at a solid surface within 24 blocks. A relay or tablet uses its supporting block. Heat belongs to the site and block type. Values range from 0 to 1024. Ambient is 256. Heat moves one unit toward ambient each second unless insulated. Changing block type resets the reading on the next cast.

                VM_HEAT 120 followed by EXECUTE adds up to 120 units. Excess escapes. A second circle with VM_CONDUCT 80 can move up to 80 units toward equilibrium with the block below. Plain copper and gold pass 128, netherite 96, iron 64, diamond 48, ordinary solids 24, logs or planks 8, obsidian 0. The focus shares its limit across every branch. Each neighbor also keeps its own limit throughout the cast.

                VM_LINK selects the direction for subsequent transfers. Use 1 down (default), 2 up, 3 north, 4 south, 5 west or 6 east. Directions are fixed in the world. Aim at copper with iron west and wood east. Try VM_HEAT 200, VM_LINK 5, VM_CONDUCT 128, VM_LINK 6, VM_CONDUCT 128, EXECUTE. From ambient, iron gains 64, wood gains 8 and copper keeps 128. Sparks mark the receiving end of each net transfer.

                VM_PUMP 80 can cool the focus below ambient. The selected endpoint must have room for the transfer and one extra unit per four moved, rounded up. That waste comes from the paid pump work.
                """));
        pages.add(new Page("Heat over distance", """
                VM_SPAN 1 to 8 selects the current leg length along VM_LINK. Both settings persist independently until changed within the cast. Each span setting adds one base mana per block beyond the first, before modifiers and normal overhead.

                Every block must be solid, loaded and permitted. A gap rejects the cast and refunds the reservation. Obsidian is a valid insulator and passes zero. Each block spends capacity on the full amount sent, including when multiple routes overlap.

                Each intermediate block retains one eighth of the passing heat, rounded down and capped by available space. Conduction runs from hot to cold. Pump waste reaches the endpoint. Try four copper blocks in a row from west to east. Cast VM_HEAT 256, VM_LINK 6, VM_SPAN 3, VM_CONDUCT 128, EXECUTE on the west end. Starting at ambient, the four blocks finish at 384, 272, 270 and 354 before cooling. The arcs show 128, 112 and 98 units. The pulse travels visually while the heat settles together.

                The chevron points toward the actual receiver on each link, even when heat flows back toward the focus. A wider silhouette means more absolute net heat moved along that link, not a higher temperature, an exact unit reading, or the chosen Channel Width. A zero net link has no transfer arrow. Compare direction and relative amount without relying on color. The width cue saturates at 128 heat units; the separate Channel Width is a cap, not a measurement. Reduced Motion, Photosensitive and very low particle density keep a static chevron rather than a moving pulse or sparks.
                """));
        pages.add(new Page("Surface reactions", """
                Drop one ordinary raw iron item on copper. Allow it to settle and cast VM_HEAT 256 then EXECUTE on the copper. From ambient the plate reaches 512. The iron becomes an ingot and the plate falls to 312. Sand becomes glass under the same conditions.

                Any eligible surface that gains heat this cast can react, including intermediate blocks. It needs air above, permission and at least 512 heat after other operations. The server smelting recipe spends one surplus heat per cooking tick. No fuel slot or furnace experience. The item changes in place only when the cast commits.

                Only the caster's own single, unmodified, grounded drop qualifies. A second drop, stack, reserved pickup for another player, nonempty recipe remainder, insufficient surplus or more than eight entities at the surface suppresses conversion. The heat still settles.
                """));
        pages.add(new Page("Thermal containment", """
                Adjacent obsidian, diamond and netherite faces hold a fresh temperature change for 100, 200 and 300 ticks respectively. Sum them up to 600 ticks. Count faces when the final temperature moves farther from ambient, after cooking. The longer of this hold and existing insulation wins. Removing the wall does not cancel a hold already earned. This works for cold as well as heat.

                Place three copper blocks west to east. Install a relay on the west end. Put obsidian beside the east end and drop one raw gold there. Run VM_HEAT 128, VM_LINK 6, VM_SPAN 2, VM_PUMP 128, EXECUTE twice within five seconds. The middle block retains 16 each time. The plate receives 112 plus 32 pump waste each time. It reaches 400, then 544 and spends 200 to make the ingot. Only the caster who dropped the sample can trigger it.
                """));
        pages.add(new Page("Field station / compare heat loss", """
                This optional template is not generated in survival. In an approved test world, choose a clear 9 by 7 footprint with four blocks of headroom and place its northwest corner with /place template vector_regnum:teaching/heat_loss_station <x> <y> <z>. Placement writes blocks into the pad. The station has no reward, loot, enrollment or progression flag.

                The signs invite a matched trial on two copper plates. One touches obsidian and the other stone brick. Start both at ambient 256 and cast the same VM_HEAT 64, EXECUTE once on each, without separate spell insulation. At the same roughly three-second wait after settlement, the held plate should still read 320 while the exposed plate reads lower, for the same mana payment. Sneak and use an amethyst shard for temperature; the Lens compares the copper material response, not its current heat. Players can build the same comparison themselves and may skip the station entirely.
                """));
        pages.add(new Page("Light / optional test station", """
                Not generated in survival. On an approved test map, use /place template vector_regnum:teaching/light_station <x> <y> <z> on a clear 13 by 9 pad with five blocks of headroom; this writes blocks at the station footprint. Three marked lanes compare clear glass, blue stained glass and an iron reflector under the same paid aim. The station does not cast, enroll players, award progress or generate loot. See docs/LIGHT_STATION.md for controlled positions and expected outcomes.
                """));
        pages.add(new Page("Energy outputs and feedback", """
                VM_BELOW 300 gates the next energy operation only. Follow with VM_HEAT 10 and EXECUTE on a repeating relay. Each trigger pays the full quote even when already warm. VM_INSULATE 100 suspends ambient drift and passive diffusion for five seconds. Deliberate transfers and water reactions still work.

                VM_RADIATE 20 spends up to 20 surplus heat for 200 ticks of light. Leave the hit face clear, or the space above a relay. VM_LIFT 10 spends up to ten surplus heat for 20 ticks of levitation. Installed lift needs the owner within two blocks. Active lift cannot stack.

                Heat changes settle together at the end of a successful cast. A maximum of 64 energy steps can settle together. Claims apply at both ends. Cooperative copies are unavailable. Each dimension can retain 4096 thermal sites. Read a warm surface by fire motes, a cold one by ice and a transfer by its traveling pulse.
                """));
        pages.add(new Page("Bends and shared capacity", """
                VM_LINK starts a route at the focus, clearing previous bends and keeping the current leg length. VM_TURN finishes that leg and turns in a world direction with length one. Use the same numbers as VM_LINK. VM_SPAN changes the current leg length. A turn adds one base mana before modifiers. Paths may use eight steps total. Revisiting a position within one route, exceeding eight steps or reading more than 48 distinct neighbors rejects the cast.

                VM_LINK 6, VM_TURN 4, VM_CONDUCT 128 goes east then south. A gold bend keeps 4 out of 128. Copper keeps 16. Paths that meet in the same cast share heat and remaining capacity. Opposite flows on the same edge cancel visually.

                Explicit element sigils take precedence for affinity and pricing. Otherwise the first VM_HEAT selects fire or the first VM_PUMP selects ice. Without either, the ordinary arcane default applies. Thermal casts suppress routine payment chat.
                """));
        pages.add(new Page("Measuring temperature", """
                Crouch and use an amethyst shard on a permitted block. Use it in open air to sample the air at eye level. The shard stays in hand. The dial lasts 50 ticks and the cooldown is eight ticks. The top notch is ambient 256. Cold is left, hot is right on a vertical face. Read the four inner marks clockwise as 160 freezing, 352 melting, 512 cooking and 640 boiling. The endpoints are zero and 1024.

                VM_ABOVE n and VM_BELOW n are strict checks on the focus. Consecutive checks must all pass. A failed check skips exactly one energy operation. A relay records thermal.heat under its base before a pulse. Use automation inspect for the last frame. Comparator output reports power from the last recorded input frame, not transfer or success.
                """));
        pages.add(new Page("Refrigeration and phase changes", """
                A changed surface or a scheduled visit can react with one block directly above. Only stationary source water freezes at 160 or less. Freezing returns 64 heat. Occupants prevent freezing. Ordinary ice melts at 352 or higher and takes 64 heat outside ultra-warm dimensions. Source water evaporates at 640 or higher and takes 320. Flowing water and waterlogged blocks are excluded. Claims apply to the liquid too.

                Place a relay on the center of three east-west copper blocks. Contain a water source above the west block. Use VM_LINK 6, VM_ABOVE 156, VM_PUMP 80, VM_LINK 5, VM_CONDUCT 48, EXECUTE. Set while_high threshold 1 cooldown 30 and supply redstone. The east sink heats while the west plate cools. Three pulses from ambient freeze the water. A saturated sink limits pumping. Remove the sink to reject a requested pump. A failed condition does not need a sink.
                """));
        pages.add(new Page("Thermal / shared channel width", """
                Set one VM_CHANNEL_WIDTH before the first Conduct or Pump. Width 1–8 sets a shared cap of 16 times width on total absolute transfer across this cast. It must be unconditional. Both signs and all branches consume the same budget; reversing a flow does not restore it. Lower material limits, temperature gradients and receiving headroom still apply. Width adds its value in base mana; without the sigil the previous limits and prices still apply.

                Start a copper focus at 512, east copper at 256 and west copper at 768. Try VM_CHANNEL_WIDTH 3, VM_LINK 6, VM_CONDUCT 16, VM_LINK 5, VM_CONDUCT 128, EXECUTE. The first branch sends 16 east, leaving 32 of the 48 budget. The second branch moves 32 west to focus, for final heat 528 at focus, 272 east and 736 west. Compare with the same simple trial without a width limit.
                """));
        pages.add(new Page("Thermal / paid material comparison", """
                Reposition only the middle block of three in a line east from a copper focus to a copper sink. Start each trial at ambient 256. Pay for VM_HEAT 128, VM_LINK 6, VM_SPAN 2, VM_PUMP 128, EXECUTE. At commit, before passive decay:

                Middle material → moved | retained in middle | sink gains (includes waste)
                Iron → 64 | 8 | 72 (56 heat + 16 waste)
                Copper → 128 | 16 | 144 (112 heat + 32 waste)
                Obsidian → 0 | 0 | 0 (valid insulator, not a missing block)

                The same installed circle can keep its quote while delivered transfer changes. A failed path or unloaded cell rejects settlement instead; a valid insulated route can settle and pay without moving heat. Replace a material with a fresh sample rather than crediting its previous heat to the new block.
                """));
        pages.add(new Page("Thermal / one real unit through a bottleneck", """
                Put copper, iron and copper in a line east from a powered relay focus. The paid test plan is VM_LINK 6, VM_SPAN 2, VM_CONDUCT 128, VM_INSULATE 120, EXECUTE. Compare the committed results before passive cooling. Iron can pass at most 64 units here; at strong flow it retains 8 of those, leaving 56 for the second hop. The arrow points from actual sender to receiver even if the gradient reverses the authored link.

                With starting heat 258 / 256 / 256, one unit crosses each hop. Iron retains floor(1/8) = 0, so the result is 257 / 256 / 257, conserving 770. The narrow arrow is still present and carries a normalized intensity of 1/128, not a claim of a threshold, a hotter source, or a width setting. By contrast, starting 257 / 256 / 256 rounds to no transfer, so the paid cast emits no heat-flow arrow. These cues follow committed heat; the configuration alone does not produce them.
                """));
        pages.add(new Page("Thermal / matching reversed installed link", """
                Set five copper blocks in a line, a relay centered above. Hold the center at 512 and the four other cells at ambient 256 for each trial. Pay for VM_LINK 6, VM_SPAN 2, VM_CONDUCT 128, EXECUTE on a rising redstone edge. From center outward, the east trial ends at 384, 272, 368; the west pair stays at 256.

                Reset the same starting temperatures and change only the Link parameter to 5. The west route gets the same center, middle and endpoint results while the east pair stays at 256. Both circuits settle the same quoted installed mana and conserve the five-cell total, 1,536. Reversing the link selects the mirrored path; it does not make conduction run against the heat gradient.
                """));
        pages.add(new Page("Thermal / paid sink saturation and recovery", """
                Place a relay above the copper focus, cold plate with contained water to the west, copper sink to the east; isolate measurements from passive drift. Pay for VM_LINK 6, VM_ABOVE 156, VM_PUMP 80, VM_LINK 5, VM_CONDUCT 48, VM_INSULATE 200, EXECUTE on while_high, threshold 1, cooldown 40. Starting focus and cold plate: 256.

                Sink before → sink after | focus and cold plate after
                1,019 → 1,024 | 254 each: only 4 transferred plus 1 pump waste fits.
                1,024 → 1,024 | 254 each: valid paid pulse, no transfer or cooling.
                900 → 1,000 | 214 each: once only the sink has room again, 80 moves and 20 is waste.

                Read after each pulse and compare to the marked baseline. No water freezes in these particular trials. Clearing sink headroom restores transfer; pulling out the requested sink instead rejects the cast. A power signal and a paid settlement alone do not prove cooling.
                """));
        pages.add(new Page("Room heat and control", """
                VM_BELOW 280, VM_HEAT 40, EXECUTE with while_high threshold 1 cooldown 48 will reheat an exposed copper base as it cools. Place a lever or redstone block next to the relay. Turn power off to stop new pulses. The owner must be alive, online in the same dimension and able to pay the full quote.

                Passive visits run about every 100 ticks, at most 48 sites per dimension per tick. Each pair moves up to half its difference, capped by the weaker throughput divided by 16 rounded up. In air the caps are 16 upward, 4 sideways and 1 downward for heat, reversed for cold. Solids still cap throughput. Obsidian and active insulation block diffusion.

                Exchange requires loaded permitted sites and an available owner. Different owners' active sites need an explicit cast to exchange. Ambient drift continues when unloaded. Legacy sites without an owner drift until cast on again. New sites stop forming at the dimension cap. Passive heat never converts loose items.
                """));
        for (var op : Energy.Op.values()) {
            pages.add(new Page("Energy opcode / VM_" + op.name(), "Required: integer 1.." + op.max
                    + "\n\n" + energyOperationDetail(op)));
        }
        addOperationalReference(pages);
        var limits = VmLimits.DEFAULT;
        pages.add(new Page("VM limits", limits.toString().replace(", ", "\n")
                + "\n\nThe per-tick budget yields to the next tick. The total work and lifetime ceilings stop the program."));
        for (var entry : SigilPalette.defaults().entries()) {
            StringBuilder text = new StringBuilder(entry.category() + " / " + entry.label() + "\n\n" + entry.description());
            for (var param : entry.parameters()) {
                text.append("\n\n").append(param.name()).append(" (").append(param.kind()).append(")\n").append(param.hint());
            }
            if (entry.parameters().isEmpty()) text.append("\nNo authored parameters.");
            else if (entry.repeatingParameters()) text.append("\nEnter at least one complete group, repeating in the order shown.");
            else text.append("\nEnter each parameter in the order shown; the editor does not supply omitted values.");
            text.append("\nIn the editor, place it on a ring. Compilation checks types, bounds and compatible sequencing. "
                    + "Inspect the source ring and slot on a rejection.");
            pages.add(new Page(entry.id(), text.toString()));
        }
        for (var spell : ProgressionSpellLibrary.ALL) {
            var program = SemanticVmLowerer.lowerChecked(LibrarySemanticAdapter.adapt(spell),
                    new LoweringContext(spell.id(), 0L, java.util.Map.of()));
            StringBuilder body = new StringBuilder(spell.id() + " / " + spell.category() + " / Tier " + spell.tier()
                    + "\n\nBase VM mana " + program.manaCost().total()
                    + (SpatialCost.jumps(program) > 0 ? " plus spatial distortion" : "") + "\n");
            body.append("\nEffect and limits: ").append(libraryEffect(spell)).append("\n");
            var circle = LibraryEditableCircles.copy(spell);
            body.append("\nAuthored circle: ").append(circle.ringCount()).append(" rings, ")
                    .append(circle.slotsPerRing()).append(" slots per ring. Ring and slot are zero based.")
                    .append("\nOutside inward; clockwise from north. Enter the exact values shown after each sigil ID into its parameter field.");
            for (var sigil : circle.executionOrder()) {
                body.append("\n").append(sigil.coordinate().ring()).append(',')
                        .append(sigil.coordinate().clockwiseSlot()).append("  ").append(sigil.type());
                for (var value : sigil.parameters()) body.append(' ').append(CircleEditorInteraction.formatParameter(value));
            }
            body.append("\nAuthor these sigils or independently copy a shared medium or journal. ")
                    .append("Use /vectorregnum circle quote before paying to cast. ")
                    .append("/vectorregnum circle cast uses your actual draft, including your edits. ")
                    .append("/vectorregnum library cast ").append(spell.id())
                    .append(" also uses your actual draft, but only if ordered sigils and typed values match this design. ")
                    .append("Neither a name nor a template is a payment. Operator players can load a draft using /vectorregnum library template ")
                    .append(spell.id()).append(".");
            pages.add(new Page(spell.title(), body.toString()));
        }
        for (Element element : Element.values()) {
            StringBuilder body = new StringBuilder("Efficiency against each spell element or source channel\n");
            for (Element other : Element.values()) {
                body.append("\n").append(other.id()).append("  ")
                        .append(ElementalAffinityMatrix.canonical().percentage(element, other)).append("%");
            }
            pages.add(new Page("Affinity / " + element.id(), body.toString()));
        }
        try {
            var loader = MasterBook.class.getClassLoader();
            var book = GuideDataLoader.loadDefault(loader);
            var recipes = GuideRecipeCatalog.load(book, loader);
            for (var chapter : book.chapters()) for (var page : chapter.pages()) {
                pages.add(new Page(page.title(), page.body()));
                for (var element : page.elements()) {
                    String id = element.metadata().get("recipe");
                    if (id == null) continue;
                    recipes.recipe(id).ifPresent(recipe -> addRecipePage(pages, id, recipe));
                }
            }
            for (String id : SUPPLEMENTAL_RECIPES) {
                addRecipePage(pages, id, GuideRecipeCatalog.loadRecipe(id, loader));
            }
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
        return List.copyOf(pages);
    }

    /** Describes settled effects, including limits not expressible in the authored sigils. */
    private static String libraryEffect(SpellDefinition spell) {
        return switch (spell.id()) {
            case "ember_lance" -> "Aim directly at a visible living target along the loaded look ray. "
                    + "On impact it deals one fire-element magic hit, not a traveling projectile or ignition. "
                    + "No visible target means refusal; a protected target is not damaged.";
            case "chain_ice" -> "Slows and deals one ice-element magic hit to each of up to %s nearest hostile monsters "
                    .formatted(libraryNumber(spell, LibraryOpcode.REPEAT_BOUNDED, "count"))
                    + "in the caster-centered %s-block search. The apparent target origin does not move this search off the caster. "
                    .formatted(libraryNumber(spell, LibraryOpcode.SELECT_NEARBY_ENTITIES, "radius"))
                    + "Slow lasts 160 ticks by default. No eligible hostile means refusal; the count caps targets, not repeated damage.";
            case "gravity_slam" -> "One downward impulse and one magic hit on permitted nearby hostile monsters "
                    + "in the caster-centered %s-block search. No ongoing gravity field; "
                    .formatted(libraryNumber(spell, LibraryOpcode.SELECT_NEARBY_ENTITIES, "radius"))
                    + "if targets disappear or all selected targets are protected, it cannot apply.";
            case "fireball" -> "Aim at a visible living impact target. The instantaneous blast deals magic damage "
                    + "and outward knockback to up to %s eligible living targets in a %s-block impact box. "
                    .formatted(libraryNumber(spell, LibraryOpcode.SET_TARGET_LIMIT, "count"),
                            libraryNumber(spell, LibraryOpcode.SET_RADIUS, "blocks"))
                    + "Damage falls with distance. It is not hostile-only; claim and PvP rules still apply. "
                    + "It does not ignite or break blocks. A lost or fully protected impact refuses.";
            case "storm_arc" -> "An immediate lightning-element magic hit on up to %s nearby permitted hostile monsters "
                    .formatted(libraryNumber(spell, LibraryOpcode.SET_TARGET_LIMIT, "count"))
                    + "in a %s-block search around the caster. No drawn bolt strikes blocks or starts a fire. "
                    .formatted(libraryNumber(spell, LibraryOpcode.SELECT_NEARBY_ENTITIES, "radius"))
                    + "No usable hostile target means no hit.";
            case "tidal_prison" -> "Applies Slowness III for %s ticks to up to %s nearby permitted hostile monsters "
                    .formatted(libraryNumber(spell, LibraryOpcode.SET_DURATION, "ticks"),
                            libraryNumber(spell, LibraryOpcode.SET_TARGET_LIMIT, "count"))
                    + "in a %s-block search around the caster. It deals no damage, places no water and makes no cage. "
                    .formatted(libraryNumber(spell, LibraryOpcode.SELECT_NEARBY_ENTITIES, "radius"))
                    + "No usable hostile target means no status is applied.";
            case "aegis_shell", "stone_aegis" -> "Applies Resistance II and Absorption II to the caster for %s ticks. "
                    .formatted(libraryNumber(spell, LibraryOpcode.SET_DURATION, "ticks"))
                    + "The barrier is a personal status: its radius does not set a shared shield, place blocks or stop projectiles. "
                    + "No external target is required; the normal paid cast still has to be admitted.";
            case "kinetic_ward" -> "One outward impulse on permitted nearby hostile monsters in a %s-block search. "
                    .formatted(libraryNumber(spell, LibraryOpcode.SELECT_NEARBY_ENTITIES, "radius"))
                    + "The %s-tick duration setting is not a repeating push field. No usable hostile means no impulse."
                    .formatted(libraryNumber(spell, LibraryOpcode.SET_DURATION, "ticks"));
            case "vector_step" -> "One impulse on the caster in the current look direction, with an upward component. "
                    + "No target block is required. This is normal movement, not teleportation through walls or a lasting speed effect.";
            case "featherfall" -> "Applies Slow Falling I to the caster for %s ticks. No external target is needed. "
                    .formatted(libraryNumber(spell, LibraryOpcode.SET_DURATION, "ticks"))
                    + "Use before landing; it does not retroactively heal fall damage or grant flight.";
            case "teleport" -> "Aim at a visible loaded block. The caster moves into the cell outside its struck face; "
                    + "motion and accumulated fall distance clear. The destination needs a loaded, permitted, collision-free body space "
                    + "inside build height and the world border. Quote at the intended aim; a change that exceeds the reserved spatial cost is refused.";
            case "mage_light" -> "Aim at a visible loaded block. A temporary lamp can occupy the empty, permitted cell "
                    + "outside the struck face for %s ticks. If that cell is occupied or protected, no lamp appears; "
                    .formatted(libraryNumber(spell, LibraryOpcode.SET_DURATION, "ticks"))
                    + "that is not permission to overwrite it or a guarantee of a refund.";
            case "excavate" -> "Aim at a visible loaded block. The safe template starts at the hit and checks a cube extending one "
                    + "block in each direction, dropping eligible blocks. It skips unloaded or protected cells, "
                    + "unbreakable blocks and all block entities; it does not require or guarantee breaking every cell.";
            case "stoneweave" -> "Changes one visible target to ordinary stone. Air, unbreakable blocks, block entities and protected "
                    + "cells are not replaced. This is a replacement of existing material, not creation of permanent stone out of air.";
            case "life_sense" -> "Private outline particles for visible, permitted living actors within %s blocks. "
                    .formatted(libraryNumber(spell, LibraryOpcode.SELECT_NEARBY_ENTITIES, "radius"))
                    + "Only up to 16 selected actors are checked; the caster gets no marker. Invisible actors, spectators, unloaded sightlines and actors behind a solid obstruction are omitted. "
                    + "Server policy still governs visibility; it does not reveal names or apply a status.";
            case "ore_resonance" -> "Private markers for up to 32 world-border and claim-permitted tagged ores in a loaded cube "
                    + "extending %s blocks from the caster in each direction. Unlike Life Sense, it can mark through walls. "
                    .formatted(libraryNumber(spell, LibraryOpcode.SET_RADIUS, "blocks"))
                    + "It skips unloaded or protected cells, neither mines ores nor exposes inventories, and can return no marks.";
            case "sentry_pulse" -> "One arcane magic hit each on up to %s nearby permitted hostile monsters "
                    .formatted(libraryNumber(spell, LibraryOpcode.REPEAT_BOUNDED, "count"))
                    + "in the caster-centered %s-block search. No persistent sentry or aim requirement; "
                    .formatted(libraryNumber(spell, LibraryOpcode.SELECT_NEARBY_ENTITIES, "radius"))
                    + "no eligible hostiles means no hit.";
            case "harvest_cycle" -> "Works even while aiming skyward: no aimed block is needed. After the %s-tick wait, "
                    .formatted(libraryNumber(spell, LibraryOpcode.WAIT_TICKS, "ticks"))
                    + "it scans around the caster, %s blocks horizontally each way and two vertically. "
                    .formatted(libraryNumber(spell, LibraryOpcode.SET_RADIUS, "blocks"))
                    + "Up to %s passes (not a repeating timer), each capped at 32 crops and 4,096 examined cells. "
                    .formatted(libraryNumber(spell, LibraryOpcode.REPEAT_BOUNDED, "count"))
                    + "Only loaded, permitted mature crop blocks produce drops; protected and young crops remain. "
                    + "It does not replant, and an empty harvest can still be paid.";
            case "redstone_oracle" -> "Checks sight and permission for at most 32 nearby hostile candidates, within %s blocks. "
                    .formatted(libraryNumber(spell, LibraryOpcode.SELECT_NEARBY_ENTITIES, "radius"))
                    + "Invisible, occluded or protected hostiles never justify a signal. An eligible hostile permits a temporary "
                    + "%s-strength output in one empty, permitted horizontal neighbor for %s ticks. "
                    .formatted(libraryNumber(spell, LibraryOpcode.EMIT_REDSTONE, "strength"), OracleSignalBlock.LIFETIME_TICKS)
                    + "No eligible hostile or outlet means no output, not a free probe.";
            default -> throw new IllegalStateException("Missing Master Book effect for " + spell.id());
        };
    }

    private static String libraryNumber(SpellDefinition spell, LibraryOpcode opcode, String operand) {
        return spell.program().stream().filter(step -> step.opcode() == opcode)
                .map(step -> (Number) step.operands().get(operand))
                .map(number -> CircleEditorInteraction.formatParameter(CircleValue.number(number.doubleValue())))
                .findFirst().orElseThrow();
    }

    private static String energyOperationDetail(Energy.Op op) {
        return switch (op) {
            case TURN -> "Complete the current thermal leg, then bend in the numbered world direction. "
                    + "The new leg starts one block long. A bend costs one base mana; a repeated position "
                    + "or more than eight steps invalidates the route. See Bends and shared capacity.";
            case SPAN -> "Set the length of this thermal leg in blocks without changing direction. "
                    + "Distance starts at one and each additional block costs one base mana. "
                    + "Every intervening cell must be solid, loaded and permitted. See Heat over distance.";
            case ABOVE -> "Compare the current focus heat strictly above the parameter; equality fails. "
                    + "Combine consecutive conditions with AND. If false, skip only the next energy step, "
                    + "not its already quoted cost. See Measuring temperature.";
            case LINK -> "Clear earlier bends and choose a world direction from the focus: "
                    + "1 down, 2 up, 3 north, 4 south, 5 west, 6 east. Default down. "
                    + "Keep the current leg length. See Thermal experiments.";
            case HEAT -> "Buy input heat, one base mana per requested unit; the focus caps at 1024, "
                    + "venting excess. A surface that gains heat can later trigger a paid thermal reaction. "
                    + "See Thermal experiments and Surface reactions.";
            case CONDUCT -> "Move heat downhill toward equilibrium by up to half the signed difference and the "
                    + "requested units. All cells consume shared throughput. Intermediates may retain part "
                    + "of the flow; reversing the gradient reverses the transfer. See Heat over distance.";
            case PUMP -> "Move heat from focus to endpoint even against the gradient, limited by source heat, "
                    + "path throughput and endpoint capacity. One paid waste unit per four transferred, "
                    + "rounded up, goes to the sink. See Refrigeration and phase changes.";
            case INSULATE -> "Hold the focus against ambient drift and passive diffusion until the later of the "
                    + "existing deadline and now plus the supplied ticks. Explicit transfers and water "
                    + "reactions still apply. See Thermal containment.";
            case BELOW -> "Compare the current focus heat strictly below the parameter; equality fails. "
                    + "Failed conditions skip exactly the next energy step. A relay can still pay its full "
                    + "quote at equilibrium. See Room heat and control.";
            case RADIATE -> "Debit surplus heat above ambient 256 only, with at most 120 output units in one cast. "
                    + "An exposed final cell can light up for ten ticks per unit. Collimate can redirect "
                    + "this output instead. See Energy outputs and feedback.";
            case COUNTERFIELD -> "Aim at an eligible solid support within five blocks. Use only this sigil "
                    + "and Execute in one newly paid personal cast. The radius-two protection stays centered where "
                    + "you cast it and ends if you leave, disconnect, lose permission, or the support changes. "
                    + "One field per wearer, 32 total, 1–100 ticks. Its prepaid momentum pool is 0.08 per tick "
                    + "requested; at most half of an admitted incoming shaped force and 0.16 total per tick "
                    + "can be absorbed. It never targets another body, refunds the source, or resists ordinary knocks. "
                    + "See Field geometry.";
            case PULSE -> "Use once, unconditional directly before Execute, with straight-line thermal "
                    + "preparation only. The integer 1–40 requests maximum powered ticks; each active tick "
                    + "uses four heat above ambient 256. Heat 40 from ambient with Pulse 10 gives exactly "
                    + "ten ticks of redstone strength 15 on the selected solid face's empty loaded neighbor. "
                    + "The normal quote includes the requested duration and can reserve upkeep. Below four "
                    + "surplus heat the cast makes no signal and pays the normal base quote. A denied, "
                    + "occupied or unloaded powered outlet refunds the cast before spending heat. "
                    + "Bare, book, scroll and personally funded ritual only. No installed, pooled, "
                    + "automatic or uncharged release; no extra mana or heat is produced. "
                    + "See Energy outputs and feedback.";
            case LIFT -> "Debit up to 60 surplus heat units per cast. Each unit provides up to two ticks of lift "
                    + "for the caster; an installed lift needs the owner within two blocks. Existing lift "
                    + "does not stack. See Energy outputs and feedback.";
            case BODY -> "Pick one living body before motion: 1 yourself (default), 2 first eligible visible "
                    + "living target, 3 nearest eligible living body above the focus or installation. "
                    + "Installed selection accepts 1 and 3. See Motion / choosing a body.";
            case AXIS -> "Set world directions 1–6 as for Link; 7 uses aim, 8 pulls toward the relevant center "
                    + "and 9 repels. Sustain fixes the direction on release. Gravity defaults upward; "
                    + "other directional motion uses aim by default. See Motion / choosing a body.";
            case ANCHOR -> "Route reaction into a loaded, permitted solid support before applying motion. "
                    + "This costs four base mana and is required by Field Radius. Installations anchor "
                    + "by default, but shaped spell order still requires the explicit sigil. See Field geometry.";
            case FORCE -> "Deliver the parameter in hundredths of a momentum unit, subject to paid work "
                    + "and speed limits. Divide the impulse by the selected body's mass, and route the "
                    + "opposite free-target impulse to the caster. See Motion / inertia and rotation.";
            case DRAG -> "Remove the given percent of relative speed without changing center-of-mass "
                    + "motion for a free pair. Braking alone does not store the lost energy. "
                    + "See Motion / inertia and rotation.";
            case SPIN -> "Rotate relative motion by the supplied degrees around the chosen axis, retaining "
                    + "center-of-mass motion. It cannot start a stationary pair. Costs one base mana per "
                    + "started 30 degrees. See Motion / inertia and rotation.";
            case CAPTURE -> "Brake by this percentage and return three quarters of lost kinetic energy "
                    + "to the focus as heat, rounding down and losing overflow. Adds one base mana per "
                    + "started 20 percent. See Motion / recovering a fall.";
            case DRIVE -> "Spend up to the supplied amount of surplus focus heat to add directional momentum. "
                    + "Momentum is capped at 1.5; available heat and work limit actual motion, and "
                    + "unused allowance stays stored. See Motion / recovering a fall.";
            case THRUST -> "End the motion sequence with sustained directional momentum of up to 0.08 each "
                    + "tick for the specified duration. Reserve three work units per tick, plus normal "
                    + "duration and control costs. A shaped field first pulses the following tick. "
                    + "See Field geometry / local strength and installed work.";
            case GRAVITY -> "End the motion sequence with up to 0.08 velocity change per tick before work and "
                    + "field weight. Default up; choosing down supplements ordinary falling. Reserve three work "
                    + "units per tick. No permanent gravity attribute is changed. See Motion / sustained acceleration.";
            case BEAM -> "A dedicated prepaid optical ray from caster aim or upward from a device. "
                    + "Material losses and range bound the endpoint. Do not mix another energy operation "
                    + "or use it to pay for local heat light. See Light / tracing a beam.";
            case FIELD_RADIUS -> "Set one spherical footprint after explicit Anchor and before the final "
                    + "Thrust or Gravity. Price adds radius squared in base mana. Default falloff is linear, "
                    + "and the footprint changes strength, not body selection. See Field geometry / counterspelling.";
            case FIELD_PROFILE -> "After Field Radius, choose one unconditional falloff before the final sustain. "
                    + "Linear is default, quadratic squares the remaining fraction, uniform stays full through "
                    + "the rim. The mode adds its number in base mana. See Field geometry / profile experiment.";
            case EXPOSED_LINK -> "Before one straight paid Conduct or Pump, set exposed mode 1. Every "
                    + "interior hop dissipates one remaining heat into ambient after material retention. "
                    + "Reversal follows the actual heat direction. No mixed outputs, branches or substitutions "
                    + "for denied or missing endpoints; publication remains atomic. Adds one base mana. "
                    + "Use a copper focus at 320 and three at 256: Pump 64 sends 64, 55 and 48, stores "
                    + "256/264/262/320 after 16 pump waste, and loses 2 heat. Without Exposed Link the "
                    + "same path gives 256/264/263/321 and loses no heat to ambient. This is loss, not transit delay. "
                    + "See Thermal containment.";
            case MANA_COUPLING -> "Use mode 1 followed by Heat, a single explicit cardinal Link, Conduct and Execute in a "
                    + "newly paid bare cast. Other operations and branches are outside this trial. "
                    + "The original Heat amount remains priced; the authorized Middle current changes only conversion waste. "
                    + "Aiding flow can reduce that waste but never supplies mana or extra heat above the uncoupled amount. "
                    + "See Mana current / paid thermal conversion.";
            case CHANNEL_WIDTH -> "Set one unconditional shared thermal channel before Conduct or Pump. "
                    + "Each unit of width adds 16 to the maximum absolute transfer, across signs and branches. "
                    + "Material and sink caps still apply, and width adds its number in base mana. "
                    + "See Thermal / shared channel width.";
            case COLLIMATE -> "After the last unconditional Radiate, redirect the already debited radiant heat "
                    + "into one ray, never alongside Beam or extra local light. It adds one base mana and "
                    + "requires a valid exposed route for any emitted units. See Light / collimating waste heat.";
        };
    }

    private static void addOperationalReference(List<Page> pages) {
        var materials = new StringBuilder("Throughput is thermal units per cast at a site, not mana capacity. "
                + "Conduits have separate transport tiers. The world maps full vanilla metal blocks to their material. "
                + "Logs and planks are wood; ordinary solids use the stone fallback.\n");
        for (var material : Energy.Material.values()) {
            materials.append("\n").append(material.name()).append(" / ")
                    .append(material.throughput).append(" units");
        }
        materials.append("\n\nIn a path, gold retains one thirty-second of passing heat compared with "
                + "one eighth for other intermediates, rounded down and capped by free capacity. "
                + "Obsidian stops deliberate heat transfer while an allowed, intact path can still be checked. "
                + "Read the separate optical response with a Resonance Lens; heat and light materials need not agree.");
        pages.add(new Page("Materials / thermal throughput", materials.toString()));
        pages.add(new Page("Presentation / cues, accessibility and replay", """
                K opens the last available Ponder trace, V opens the circle editor, O opens visual settings and J toggles trained field sight by default. All are remappable. Fainter or absent optional flashes are not weaker spells. Distance, visual quality and accessibility adjust rendering without changing server authority or actual costs.

                Truth cues remain in supported quality modes; decorative motion, screen and particle layers can be reduced. Distance presets are %s, with ordinary full-range selection bounded at %.0f blocks. Authored presentation uses curated cues, never submitted shader programs. Cue families: %s. Authoritative trace families: %s.

                Distinguish the commitment telegraph, moving execution cue and terminal aftermath before diagnosing a cast. Compare baseline and reduced motion modes in daylight and darkness. Raw observer coordinates or target identities are not supplied by a private Recording Crystal or beginner Thaumometer. Veil can draw additional motifs; the vanilla backend still uses bounded fallback cues.
                """.formatted(enumNames(PresentationLod.values()), PresentationLod.MAXIMUM_DISTANCE,
                enumNames(PresentationCueKind.values()), enumNames(PresentationTraceKind.values()))));
        pages.add(new Page("Admin access / migration and recovery", """
                The Master Book is a per-page server response, not an inventory item. There is no craftable, lootable, transferable or ordinary client-synced copy. Use /vectorregnum master as a connected operator at level 2 or higher. Both the command source and the actual player must hold that permission. A cached command context cannot authorize a newly denied page. Deop closes the normal client screen; it cannot recall content already seen.

                New players get two short Field Notes pages and a starter tome. Existing notes and manuals are left alone; /vectorregnum guide opens the current public manual. None is an admin credential. Old progression_unlocks attachments decode a string list, keep recognized identifiers once in canonical order and ignore unknown identifiers. No retained value authorizes a spell, guide page, casting modifier or integration event. Do not remove mana, affinity, draft or artifact data to fix a legacy flag.

                When a cast will not start, check the draft, terminal, live permissions, loaded target, available mana plus first upkeep, staged items and whether another cast is active. When it starts but does not complete, inspect the last trace and /vectorregnum effect status before retrying. An unloaded or denied world action is not a spell fault.
                """));
        var defaults = AutomationRule.risingEdge();
        pages.add(new Page("Automation / relays and adapter channels", """
                Place and program a relay with an authored draft using /vectorregnum automation program. Configure with /vectorregnum automation rule; inspect the last recorded dispatch with /vectorregnum automation inspect. /vectorregnum automation trigger is the owner's remote request. It does not need a redstone edge, but obeys the relay cooldown. Both redstone and remote requests bind to the exact loaded relay and its live program. A replacement at the same coordinates with identical blocks or data is not the same controller. Reprogramming, changing the rule or loading the device again invalidates the old live generation.

                A stale local request that is still queued is dropped without charging mana, firing, or writing its frame or outcome to the replacement. Queue acceptance and cooldown are not proof of payment or a successful cast. Before casting, the owner must be online, alive, not a spectator, in the same dimension and permitted at the relay. If authority changes during paid wind-up, the cast stops and refunds its reservation. A cancelled old generation cannot write status to the replacement. A settled sustained force stops giving future pulses when authority is lost: it does not undo past movement or trigger a retroactive refund.

                Modes: %s. Threshold is 1 through 15, cooldown 1 through %,d ticks. A new program uses %s, threshold %d, cooldown %d. Queue defaults: %d globally, %d per owner, %d dispatches per tick. A refund frees the active-cast slot; it does not rewind an accepted relay cooldown or the caster's rolling start count. The comparator reports power from the last recorded input frame, not cast success.

                A click and /vectorregnum automation inspect use the same diagnostics check. Only the live same-dimension configured owner or a current level-2 operator can read the status and bridge frame, subject to the exact loaded device and world/claim policy. Click uses normal reach; an explicit command can inspect a loaded relay farther away, without loading its chunk or choosing a console fallback player. Other eligible readers get only "Automation relay diagnostics are private". A permitted ownerless relay with no data may show its fixed setup hint. Public comparator output does not reveal the diagnostic frame.

                The bounded data frame exposes redstone.power and thermal.heat when the support is loaded. At most %d extension bridges and %d channels total; an invalid/throwing extension cannot publish arbitrary data or block other bridges. Trigger origins: %s. An external data frame names an owner and endpoint; at dequeue it targets the current loaded program, not a past relay generation. The specified owner must match that configured relay before any status is written. The actual owner, permissions and cooldown still control activation. The external message itself is not authority to cast.
                """.formatted(enumNames(AutomationRule.TriggerMode.values()), AutomationRule.MAX_COOLDOWN_TICKS,
                defaults.mode(), defaults.threshold(), defaults.cooldownTicks(), AutomationScheduler.DEFAULT_GLOBAL_PENDING,
                AutomationScheduler.DEFAULT_OWNER_PENDING, AutomationScheduler.DEFAULT_PER_TICK,
                AutomationDataBridges.MAX_BRIDGES, AutomationDataFrame.MAX_CHANNELS,
                enumNames(vectorregnum.core.automation.AutomationInvocation.TriggerCause.values()))));
        pages.add(new Page("Rituals / roles, commitment and recovery", """
                Solo circle rituals need staged quartz and use the circle ritual path. Group rituals use /vectorregnum ritual, with explicit invitations, participant commitments and leader start. SPLIT shares reserved costs for one execution; REPLICATE makes a cast for each included participant. Check /vectorregnum ritual status before spending or replacing a draft. Invitations alone do not authorize a payment. Loss of eligibility or a policy cancellation refunds actual committed resources; success and genuine spell faults settle them. Use a new ceremony after a terminal state.

                Modes: %s. Ritual states: %s. Participant states: %s. Up to %d participants and %d active rituals per leader; title up to %d characters, encoded draft up to %,d characters, and %d reagent units per commitment. Both pooled modes reject spatial and native energy circuits before anyone sets resources aside. This includes motion, heat and optical operations expressed as ENERGY. An individual quote does not make those circuits admissible in a pooled ritual.

                Player escrow records and the world ritual ledger are reconciled across restart. Read status rather than granting duplicate resources after a disconnect or failure.
                """.formatted(enumNames(CooperativeRitual.Mode.values()), enumNames(CooperativeRitual.State.values()),
                enumNames(CooperativeRitual.ParticipantStatus.values()), CooperativeRitual.MAX_PARTICIPANTS,
                CooperativeRitual.MAX_ACTIVE_PER_LEADER, CooperativeRitual.MAX_TITLE_LENGTH,
                CooperativeRitual.MAX_PAYLOAD_LENGTH, CooperativeRitual.MAX_COMMITMENT_REAGENTS)));
        pages.add(new Page("Media / paid activation and upkeep", """
                Media states: %s. A handheld spellbook or scroll must match the physical item, contain a valid bounded payload and be READY before activation. A settled scroll cannot cast again; a book is reusable. A planted spell tablet is a persistent anchored medium, not a portable book. Copy held and journal study only replace the editable draft. They never arm media, execute a cast, or debit mana.

                /vectorregnum circle quote bare, spellbook, scroll or installed_circle prices the current draft for that individual method, with staged reagents. Select the actual method and keep the draft, target and staged items consistent to compare activation. A quote is not a reservation and does not validate the physical book, scroll or installation. An individual ritual uses quote ritual with staged quartz and then circle ritual; this is not SPLIT or REPLICATE.

                Mage lights, temporary forms and other continuing effects can depend on the world ledger. Limits: %,d tracked effects, %d handles per record, %,d ticks maximum lifetime and %,d ticks maximum upkeep interval. Follow /vectorregnum effect status, check owner/target/support and loaded chunks, and allow ledger reconciliation to clean up after restart. Do not manually duplicate a record as a recovery shortcut.

                Warm/cold motes mark thermal change, a traveling pulse marks transfer, a narrow strand shows motion and a returning trail shows recoil. Compare the first world sample, selected body, actual shape, terminal outcome and upkeep before treating a visual cue as proof. Coincident fields can cancel physically while both are paid.
                """.formatted(enumNames(SpellArtifact.State.values()), PersistentEffectLedger.MAX_WORLD_EFFECTS,
                PersistentEffectContract.MAX_HANDLES, PersistentEffectContract.MAX_LIFETIME_TICKS,
                PersistentEffectContract.MAX_UPKEEP_INTERVAL_TICKS)));
        pages.add(new Page("Media / controller identity and liveness", """
                For a carved tablet or engraving, the saved media type and installed world address must match the physical block. Activation is refused before reservation if the actor is not the live, eligible player, is outside reach, or cannot modify the site. An installed activation then rechecks the exact loaded carving and its bound design, not merely the coordinates or appearance, through wind-up. An unavailable installation refunds paid pending work. An old completion cannot increment a replacement carving's success count.

                For a settled sustained field, relay, tablet and engraving authority stays bound to the precise original loaded controller and its live design. Replacement, unload or lost permission stops future pulses; settled cost and motion already delivered are not reversed. Normal block reach still applies during the wind-up of a carving you activated by hand; a sustained field is governed by its own caster, target, support and distance limits instead. Field Sight will omit a revoked installed field on its next authorized refresh.

                Same-looking replacement does not transfer reservations, authority or callbacks. Compare the current device and current owner before retrying. An invalid preflight does not enter the casting rate limiter. Once admitted, a refunded winding-up cast gives back its reservation and frees its active slot, but still counts in the normal start-rate window.
                """));
        pages.add(new Page("VM / diagnosis and source errors", """
                The diagnostic uses the retained ring and slot and instruction pointer. Check stack values and types first; then loop, branch, iterator and watcher budgets; then world availability and the result's source. A per-tick yield is not failure. Client effects and Ponder traces describe outcomes; they do not settle them.

                Fault codes: %s.

                Check the terminal outcome before administering refunds. A genuine authored spell fault can trigger Wild Magic and consume committed resources. A policy rejection or internal failure is not an authored fault.
                """.formatted(enumNames(VmFault.Code.values()))));
        pages.add(new Page("VM / paid geometry and control flow", """
                CHANNEL_WIDTH, FIELD_RADIUS, FIELD_PROFILE, COLLIMATE and EXPOSED_LINK must not be skipped or repeated by a native jump, conditional jump, loop, or iterator edge. Going forward across one would skip a priced modifier; going backward would repeat it. A forked plan cannot contain any of these operations. Ordinary straight-line code and control transfers that stay on the same side of every such modifier are unaffected.

                GEOMETRY_CONTROL_FLOW reports the offending jump, iterator or fork at its ring and slot. For an old plan whose jump bypasses Channel Width to reach Conduct, remove the crossing edge. Put VM_CHANNEL_WIDTH 3, VM_LINK 6, VM_CONDUCT 32, EXECUTE in straight-line order and compile again. If the old logic needs iterations, confine them to a section wholly before or after the modifier; design forked work in a separate circle without these paid geometry operations. A heat condition must also not guard the modifier itself.
                """));
        pages.add(new Page("Companion API / version, permissions and events", """
                Optional v%d domains: %s. Origins resolve permanent natural element once. Channel attunement affects draw separately. The immutable player snapshot contains no active research flags. A known retired v1 grant returns UNAVAILABLE; an unknown ID returns UNKNOWN_ID. Neither spends or grants mana, changes a save, or publishes a progression event. The deprecated publishProgressionEvent call returns an inert retired or unknown_id receipt and does not reach listeners. The reserved vector_regnum:progression kind is ignored by the generic publisher as well.

                Reputations and patrons can add bounded cast modifiers, not bypass floors or spatial pricing. Combat disruption rechecks actor identity, stance and weapon proof, timing, target, loaded state, line of sight, range, claims, teams and PvP. No raw VM handle is shared. World/story queries are loaded-only, radius 0 through %d, with at most %d block-entity candidates. Inspect unloaded and truncated indicators.

                Story events are read-only. Start and terminal revisions share an event ID; deduplicate (eventId, revision) because durable events can reappear after restart. Administration and pack integrations consume metadata and events. None grants admin Master Book access or authority to publish a release.
                """.formatted(VectorRegnumApiV1.VERSION, String.join(", ", VectorRegnumApiV1.domains()),
                vectorregnum.neoforge.api.v1.VectorRegnumApi.MAX_QUERY_RADIUS,
                vectorregnum.neoforge.api.v1.VectorRegnumApi.MAX_QUERY_ENTRIES)));
    }

    private static String enumNames(Enum<?>[] values) {
        return Arrays.stream(values).map(Enum::name).collect(Collectors.joining(", "));
    }

    private static void addRecipePage(List<Page> pages, String id, GuideRecipe recipe) {
        String grid = recipe.ingredients().stream()
                .map(i -> i.isEmpty() ? "·" : i.sourceDescription())
                .collect(Collectors.joining("\n"));
        Page page = new Page("Recipe / " + id.replace("vector_regnum:", ""),
                recipe.kind() + " / " + recipe.resultCount() + " × " + recipe.result()
                + "\n\nSlots from top left, three per row\n" + grid);
        if (!pages.contains(page)) pages.add(page);
    }
}
