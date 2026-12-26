package vectorregnum.neoforge.master;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import vectorregnum.core.physics.HeldMana;
import vectorregnum.core.physics.Strike;
import vectorregnum.api.v1.VectorRegnumApiV1;
import vectorregnum.core.Element;
import vectorregnum.core.ElementalAffinityMatrix;
import vectorregnum.core.automation.AutomationDataFrame;
import vectorregnum.core.automation.AutomationRule;
import vectorregnum.core.automation.AutomationScheduler;
import vectorregnum.core.casting.CastCost;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.CastingPolicy;
import vectorregnum.core.casting.Conduit;
import vectorregnum.core.casting.ReagentKind;
import vectorregnum.core.casting.ReagentLoadout;
import vectorregnum.core.casting.SpatialCost;
import vectorregnum.core.physics.SpatialOpening;
import vectorregnum.neoforge.HeldOpening;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.SpellArtifact;
import vectorregnum.core.effect.PersistentEffectContract;
import vectorregnum.core.effect.PersistentEffectLedger;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.presentation.PresentationCueKind;
import vectorregnum.core.presentation.PresentationLod;
import vectorregnum.core.presentation.PresentationTraceKind;
import vectorregnum.core.ritual.CooperativeRitual;
import vectorregnum.core.semantic.CreationMaterial;
import vectorregnum.core.semantic.LoweringContext;
import vectorregnum.core.semantic.SemanticVmLowerer;
import vectorregnum.core.vm2.Instruction;
import vectorregnum.core.vm2.VmFault;
import vectorregnum.core.vm2.VmLimits;
import vectorregnum.neoforge.CastingConfig;
import vectorregnum.neoforge.LibraryEditableCircles;
import vectorregnum.neoforge.LibrarySemanticAdapter;
import vectorregnum.neoforge.OracleSignalBlock;
import vectorregnum.neoforge.TutorialGuide;
import vectorregnum.neoforge.automation.AutomationDataBridges;
import vectorregnum.neoforge.editor.CircleEditorInteraction;
import vectorregnum.neoforge.editor.SigilPalette;
import vectorregnum.neoforge.effect.PersistentEffectService;
import vectorregnum.neoforge.guide.GuideDataLoader;
import vectorregnum.neoforge.guide.GuideRecipe;
import vectorregnum.neoforge.guide.GuideRecipeCatalog;
import vectorregnum.neoforge.multiplayer.CastAbuseGuard;
import vectorregnum.neoforge.multiplayer.PlayerDataMigration;
import vectorregnum.neoforge.progression.ManaThreadItem;
import vectorregnum.neoforge.progression.LibraryOpcode;
import vectorregnum.neoforge.progression.ManaReservoir;
import vectorregnum.neoforge.progression.ProgressionSpellLibrary;
import vectorregnum.neoforge.progression.SpellDefinition;

/** Builds reference entries from the same definitions used by the editor and server. */
public final class MasterBook {
    // Packaged recipes whose discovery is intentionally left out of the player manual.
    // MasterBookTest checks this supplement and the manual against all recipe JSONs.
    private static final List<String> SUPPLEMENTAL_RECIPES = List.of(
            "vector_regnum:alloy_staff",
            "vector_regnum:automation_relay",
            "vector_regnum:casting_gloves",
            "vector_regnum:casting_orb",
            "vector_regnum:casting_ring",
            "vector_regnum:iron_shard",
            "vector_regnum:linked_rings",
            "vector_regnum:emberglass_boots",
            "vector_regnum:emberglass_hat",
            "vector_regnum:emberglass_robe",
            "vector_regnum:emberglass_skirts",
            "vector_regnum:emberglass_staff",
            "vector_regnum:goliath_maul",
            "vector_regnum:resonant_conduit",
            "vector_regnum:rootbound_boots",
            "vector_regnum:rootbound_hat",
            "vector_regnum:rootbound_robe",
            "vector_regnum:rootbound_skirts",
            "vector_regnum:rootbound_staff",
            "vector_regnum:runecarver_hammer",
            "vector_regnum:runed_conduit",
            "vector_regnum:smith_hammer",
            "vector_regnum:starfall_boots",
            "vector_regnum:starfall_hat",
            "vector_regnum:starfall_robe",
            "vector_regnum:starfall_skirts",
            "vector_regnum:starfall_staff");

    public static final int EDITION = 2;
    private static final Conduit COPPER_STAFF = Conduit.staff(Conduit.plain(4, 0, 0, 0), Energy.Material.COPPER.openness);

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
        return policy(policy, CastingConfig.leyWarmsGround());
    }

    static Page policy(CastingPolicy policy, boolean leyWarmsGround) {
        StringBuilder body = new StringBuilder("Minimum costs\n").append(cost(policy.floors()))
                .append("\n\nMaximum discounts\n").append(cost(policy.discountCaps()))
                .append("\n\nReagents per kind ").append(policy.maxUnitsPerKind())
                .append(", total ").append(policy.maxTotalUnits()).append(", quartz offerings ")
                .append(policy.maxOfferingUnits()).append(". Quartz pays for a ritual without reducing cost."
                        + " No discount reaches the energy a spell puts out.");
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
                CastingMethod.SPELLBOOK, CastingMethod.SCROLL, CastingMethod.RITUAL,
                CastingMethod.INSTALLED_CIRCLE)) {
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
            if (method == CastingMethod.INSTALLED_CIRCLE) body.append(" / activation of an existing installed anchor");
        }
        body.append("\nFor an actual draft, use /vectorregnum circle quote with its method. These rows do not test the target, ")
                .append("authorize media or show a discount. Spatial work, if any, is added after the real discounted quote.");
        body.append("\n\nGround over a ley\nworld.ley_warms_ground: ").append(leyWarmsGround
                ? "on. Strong natural currents warm the open ground near players."
                : "off. No natural current warms ground, and ground already warm cools towards ambient.");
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

                If the target moves past the reserved band during wind-up, or something blocks the landing, the jump fails and its mana spills where the caster stands. A shorter jump leaves the unused part of its price loose at the landing. Neither is refunded, and both can be gathered. An unloaded path, crash or shutdown still refunds. Arrival clears velocity and fall distance. A circle holds one jump. A split ritual can pay for the leader's jump together. The others stay where they are.
                """.formatted(SpatialCost.OPENING, SpatialOpening.PER_BLOCK, SpatialCost.surcharge(8))));
        pages.add(new Page("Holding space open", """
                Teleport bends space between two places for a moment, around one body. Set Radius before it spreads the same bend over an area, up to %d blocks. By itself that takes along everything around you, once. Set Duration as well and the bend is held: both ends stay open for up to %,d ticks. Set Duration alone changes nothing for one body.

                At Place names the coordinates it leads to, however far away in the same world. Then an aimed block is where the near end stands. Without an aim it stands around the caster. Without At Place it leads to the aimed block.

                The price of a jump is multiplied by the radius in blocks, never by less than one. Holding it takes the same work again every %d ticks, because bent space springs back. An opening of radius 2 to a place 300 blocks away, held for 200 ticks, takes %,.0f mana. All of it is paid before it opens, so nobody has to stay. A split ritual can share it. The mana that holds it gets loose at both ends while it stands.

                Each end is a ball. Whoever crosses its surface leaves the other end on the far side, with the same speed and direction. That holds for players, creatures, items and shots, friend or foe, from either end. Whoever comes out higher is raised by the mana that holds it, so it shuts sooner. An end can stand in rock, but nothing passes while there is no room on the other side. One caster holds one opening at a time, and a world holds %d.

                The work goes into bending the distance between two places. Two worlds have no distance between them, so there is nothing to bend, and no opening leads from one to another.
                """.formatted(SpatialOpening.MAX_RADIUS, SpatialOpening.MAX_TICKS, SpatialOpening.SPRING,
                SpatialOpening.work(300, 2) + SpatialOpening.hold(300, 2, 200), HeldOpening.MAX_PER_WORLD)));
        pages.add(new Page("Light / tracing a beam", """
                VM_BEAM 1 to 256, then EXECUTE. Use a single beam in its own circuit, not another energy operation. Aim from your eyes. A tablet or relay starts above its block and shines straight up. The beam travels at most 24 blocks and 64 boundary steps. Its base input is one mana per unit. That pays for the light too, however long it lasts. Add ordinary casting costs and prepaid upkeep.

                Entering air takes one unit. Entering glass, ordinary or frosted ice, temporary ice, or water takes two. A full block of colored stained glass then passes three quarters of what is left, rounded down. Each filter acts separately. With a 40-unit beam, two adjacent full stained glass blocks after one air cell and before one more air cell leave 17 units, versus 34 for plain glass. A change in optical medium bends the ray. Iron, gold and total internal reflection turn it back at a cost of three. Ordinary stone and tinted glass stop it, and dense loose mana takes up light on the way. Protected or unavailable paths reject settlement rather than revealing what is behind them.

                The block that stops a beam keeps part of it as heat and scatters the rest. The share follows how dark the block looks on a map: of 97 arriving units, black concrete keeps 87, copper 41 and snow none; plain stone keeps a little over half. A beam that only runs out of range or clips a corner warms nothing. In a free final cell, a mage light lasts ten ticks per scattered unit, capped at 1,200 ticks. The first solid wall is not replaced. Exhausted energy cannot be recovered. A full final cell can still show a passing ray but does not become a light.
                """));
        pages.add(new Page("Light / window experiment", """
                Look east horizontally in an open corridor. Count east from the cell containing your eyes. Place plain glass two cells away at eye height and stone five cells away. Try VM_BEAM 40, EXECUTE. Along the way the beam enters three air cells and one glass cell. It arrives with 35 units. Stone keeps 19 as heat and the other 16 light the fourth cell for 160 ticks after settlement. Use snow or quartz in place of the stone and nothing is kept, so the light lasts 350 ticks.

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

                Air, refraction, reflections and filters use the same rules as another optical ray. So does the block it ends on: it keeps its share of the light as heat, so a dark receiver can feed a second page across open air. An ordinary opaque obstacle can stop a valid ray; a protected, unloaded or otherwise invalid optical path rejects the settlement and refunds the cast instead of exposing the blocked area.
                """));
        pages.add(new Page("Energy / cosmetic contour", """
                Put one VM_CONTOUR after an effect-producing native energy sigil and immediately before EXECUTE. Its one text parameter is telegraph, ward or illusion. Try VM_HEAT 40, VM_CONTOUR ward, EXECUTE. Selectors or conditions alone are not an energy effect.

                The bounded ring appears only after the energy cast successfully commits. It grants no ward, damage, hitbox, targeting or other gameplay effect. The executable energy and its settlement are unchanged. Use VM_SEM_RENDER for an authored semantic circle; do not mix native VM_CONTOUR into that family.
                """));
        pages.add(new Page("Editor / drawing in the grimoire", """
                The circle has the right page to itself. The left page lists the sigils above the notes on the chosen one, and the tabs beside it are chapters. The ribbons on the right edge undo, turn to a blank page, copy the spell in your hand, fix or clear a block face, check the spell, write it on a scroll, in a book or on a tablet, and close the grimoire. Every ribbon names itself under the pointer.

                Pick a sigil and click a place to draw it, or drag it there. Hold Shift to keep it in the pen. Drag a mark to move it with its values. Right-click erases a mark, or empties the pen. Each value has its own field under the sigil's name, and a list of any length shares one. The wheel changes the number under the pointer by 1, with Shift by 10 and, where fractions are allowed, with Ctrl by 0.1. Grey text in an empty field is a suggestion or the allowed range. Enter accepts a suggestion.

                Ink runs along the line mana follows. A drop marks a break. A red mark is wrong, and a slip beside it says why. Sigils that don't mix with those on the page are pale and come last in the list. The foot of the page shows what a bare cast would cost you now. Click the name above the circle to change it. Undo also brings back a blanked page and an old name.

                The wheel over the circle brings the page closer, up to eight times. From nearly twice the size every mark carries its name and values. Drag empty paper to move the page.
                """));
        pages.add(new Page("Editor / keyboard", """
                Type the name of a sigil and press Enter. The first match is drawn at the chosen place, or at the next empty one after it. If it has values, type the first and press Enter. After the last value the next place is chosen, so a whole spell can be written without the mouse. Ctrl+F searches as well.

                On the page, Left and Right go round a ring and Up and Down change rings. Enter edits a mark, or opens the list for an empty place. Digits start editing the chosen mark. Shift+Enter opens a nested circle. Delete erases. Plus, minus and 0 change the view. Ctrl+Z undoes. In the list, the arrows, Home, End and the Page keys browse and Enter draws. In a number field, Up and Down change the value. Escape empties the pen, then leaves a field, then closes the book. Tab moves through all controls. The narrator reads the chosen place, its values and what is wrong with it.
                """));
        pages.add(new Page("Teaching / copy held", """
                Hold a bound spellbook or an unused bound scroll in your main hand. Open the grimoire and choose the ribbon that copies the spell in your hand. The server reads the actual item. It makes an independent working design rather than granting a learned flag. Preview, change a parameter and compile it. Bind the new design separately.

                Copying does not cast, spend mana or consume the scroll. The original author and item are unchanged. Undo immediately after copying restores the prior draft. An empty, damaged or already spent medium cannot replace a draft.
                """));
        pages.add(new Page("Editor / a circle inside a circle", """
                Hold a bound spellbook or unused scroll in your main hand, pick Nested circle and place it. The whole design is copied into that position and the medium is unchanged. The design must be a complete circle ending with EXECUTE.

                It runs as if its sigils had been written there one after another. Mana, timing, heat and failures are the same as for one flat circle. Its final EXECUTE hands control to the next sigil of the page around it. Jumps and loops inside count the steps of their own circle, all its rings together, and cannot leave it. Loop and branch labels belong to each copy, so one component can be placed twice. Variables and the stack are shared with the page, which is how a component receives values and returns them. A whole program still has one JOIN.

                A nested circle is drawn small in its place. Choose it to read its steps. Shift+click it, press Shift+Enter, or run /vectorregnum circle open <ring> <slot> to make it your draft. Undo brings back the outer page. To replace a component, remove it and place the improved design.

                Every stroke needs room. A nested circle is drawn within its position, so each level is finer than the last. A position narrower than 1/256 of the page radius cannot be drawn, and one page holds at most 1,024 strokes at all levels together. An ordinary three-ring page has room for two levels inside it. A bigger spell needs more pages, joined by something you build. These two limits are provisional.
                """));
        pages.add(new Page("Editor / the size of the page", """
                The minus and plus buttons at the foot of the page change its rings (left) and the places on each ring (right). Hold Shift for larger steps. The command is /vectorregnum circle size <rings 1-16> <slots 1-64>. Sigils keep their ring and slot numbers, so a page cannot become smaller than the sigils on it. Undo restores the old size.

                In a circle of VM sigils all mana enters through the outer ring. An older circle, without them, has no such limit and no breaks or balance. Each slot of that ring carries %1$d mana a tick, so an ordinary eight-slot page carries %2$d. A cast whose mana needs longer than its ordinary wind-up winds up until the last of it has passed, and says so. This follows every discount: a reagent hurries the caster, never the rim. Rings inside, empty slots and nested circles do not change it. Ordinary spells never reach the limit. An eight-block jump costs at least %3$.0f mana and needs %4$d ticks on eight slots, but only %5$d on sixteen, which an ordinary wind-up already covers or nearly covers.

                A wider rim changes neither the cost nor the result. Waiting longer only gives the target, or an enemy, more time to move. The rate is provisional.
                """.formatted(vectorregnum.core.casting.RimCapacity.PER_SLOT, vectorregnum.core.casting.RimCapacity.perTick(8),
                SpatialCost.surcharge(8), (int) Math.ceil(vectorregnum.core.casting.RimCapacity.ticks(SpatialCost.surcharge(8), 8)),
                (int) Math.ceil(vectorregnum.core.casting.RimCapacity.ticks(SpatialCost.surcharge(8), 16)))));
        pages.add(new Page("Editor / breaks and balance", """
                The stroke runs clockwise through a ring's sigils, from the first one written to the last. An empty slot between them is a break, and the editor marks it with a drop. At each break 1/%1$d of the passing mana escapes. The caster or source pays for it on top of the spell, after every discount, and it stays as loose mana around the caster, relay or tablet. The spell itself gets its full amount. Empty slots before the first sigil or after the last are not breaks. Breaks inside nested circles count too. Three breaks add about %2$.0f%% to the mana.

                Sigils on opposite sides steady a page. Take every sigil as a weight at its place, outer rings counting for more, and find how far the middle of them lies from the middle of the page: 1 minus that distance is the balance. Balance removes up to half of the instability before reagents, so after a genuine fault the channel stays locked for less time. It changes nothing else.

                A page whose rings are exactly full has no breaks and perfect balance, so size the page to the spell. A spell that needs a wide rim has to choose between closing up, leaking and being unsteady. Both amounts are provisional.
                """.formatted((int) (1 / vectorregnum.core.casting.Linework.LOSS_PER_BREAK),
                100 * (1 / (1 - new vectorregnum.core.casting.Linework(8, 3, 0).escaping()) - 1))));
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

                Density is a normalized scalar, shown as a rounded percent for the available focus, not a mana reserve. Tapered lines follow the separate signed 3D flow vector. Middle and Fine can respond to the actual charge of nearby, visible, loaded, permitted nodes. Loose mana also raises density and pushes flow outward. A denied or masked cell has no value and does not load a chunk. Only the wearer receives these samples; no private world key, exact source records, other player data or balances are sent. Accessibility reduces detail without dropping direction. Observing neither draws nor creates mana.

                With a fresh active view, the first-person HUD adds only faint etched corner marks. They do not tint the world, the information in the center or the standard HUD, and do not improve vision in darkness. Setting Darkness / fog to zero hides the marks without turning off sampling. Reduced motion and Photosensitive mode use dimmer static marks instead of the brief normal onset.
                """));
        pages.add(new Page("Mana current / paid thermal conversion", """
                At an authorized visible solid focus, use VM_MANA_COUPLING 1, VM_HEAT 64, VM_LINK 6, VM_CONDUCT 64, EXECUTE. Compare fresh neighboring copper and the opposite Link 5. This small trial is bare and fully paid only. The goggles neither authorize nor change it. Compare existing mana, the actual positive or negative current along Link, and the resulting heat, not a spell name.

                The shared server model takes the Middle sample at the focus. Mana current density is density times the signed velocity vector. The component pointing along the selected Link linearly changes retained heat between 75 and 100 percent. A zero normal component retains 87.5 percent. Heat rounds down. The remainder is conversion waste, not additional heat at either site. It stays at the focus as loose mana, one per heat, and never more than that share of the mana paid. The full authored Heat remains in the quote. Unavailable current or a denied route refuses publication and refunds the cast.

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
        pages.add(new Page("Field geometry / stopping someone else's push", """
                A shaped Thrust reaches its body through the mana around it. Drive that mana the other way and less of the push arrives. VM_BODY 4 selects nobody, so you do not need to aim at the body or know who cast on it. Aim at a solid near the place you want to hold and try VM_BODY 4, VM_ANCHOR 1, VM_FIELD_RADIUS 8, VM_FIELD_PROFILE 3, VM_AXIS 1, VM_THRUST 40, EXECUTE. For its duration, shaped lifts inside those eight blocks weaken or stop. Axis 8 draws mana to the centre and works against anything driven outward. Axis 9 does the reverse.

                Your field weakens a push by its own strength along that push, at the body's centre. At most it stops the push. It never moves a body it did not select, and across the push it does nothing. A second field in the direction of the push can hold yours off. Each field pays from its prepaid work for what it stops or holds off, about what that push would have cost, so a fast body wears it down sooner. Any shaped Thrust does this, also one that selects a body of its own.

                It does not touch Gravity, Force, Drive, Spin or an unshaped Thrust, because no field of mana carries them. You need permission for the solid, and for the body: without PvP or friendly fire you cannot weaken another player's own lift. Body 4 must be shaped and end in Thrust. It also moves loose mana, as every shaped Thrust does. With field sight, a stopped push shows no flow where the two meet.
                """));
        pages.add(new Page("Field geometry / local strength and installed work", """
                An anchored native field samples the selected living body's bounding-box center, not its feet or everyone in the sphere. Distance d is measured from the center of the support's upper face; with authored radius R, the default local strength is max(0, 1 − d/R). VM_FIELD_PROFILE can square that falloff or keep full strength through the rim. Outside the sphere, all profiles are zero. The footprint does not expand target selection. Axis is fixed when the field releases. THRUST starts at 0.08 momentum per tick before this weight; GRAVITY starts at 0.08 velocity change, using the selected body's mass to convert to momentum.

                Concurrent fixed-reaction pulses on the same body add weighted vectors in stable field order. Parallel pulses reinforce, opposing pulses can partially or fully cancel, and crossing axes give a resultant. Net momentum divided by mass gives velocity change. Work uses midpoint velocity; positive work for each owner can spend only that field's own reserved budget. The shared velocity change shrinks if any prepaid pulse cannot afford its share or the speed ceiling would be exceeded. No unused or negative work becomes new mana; two opposing prepaid casts do not fund each other. Unanchored caster/target recoil uses its own paired update instead of this shared settlement.

                For a relay or tablet, the supporting solid and installed device must remain loaded, unchanged and permitted. BODY 3 starts with a living body just above the support/device; the installation rejects the body once it is outside the three-block limit. Recheck the owner, target, dimension, permissions and support each pulse. A rejected launch refunds or never commits its quote; a field already committed stops delivering future pulses if its support disappears, permissions change, its budget runs out or its duration ends. It does not take back motion already delivered or credit the reserve again. What is left of the reserve spills as loose mana around the caster or the device. Clear air and a supported, permitted body are useful controls for distinguishing an empty platform from cancellation.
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
        pages.add(new Page("Sigils / what they are made of", """
                Every sigil is an arrangement of quantum sigils. A quantum sigil is one gate that is open or shut. While open it passes one quantum, 1/%1$d mana, and that is all it can do. A design that uses 16 mana is an arrangement of 16384 gates. They exist to explain magic. Nobody places them singly, they have no item or editor mark, and no spell asks for them.

                All gates of a cast open on one shared signal, and only when every gate has its quantum waiting. That is why a short source gives nothing instead of part of a spell. The game adds them up in one step, which a test compares with opening them one by one: same mana, same time and same failure.

                Use the Resonance Lens on a planted tablet or engraving to read how many gates its lines hold.
                """.formatted(vectorregnum.core.physics.QuantumSigils.PER_MANA)));
        pages.add(new Page("Instruments / controlled trials", """
                Use the Resonance Lens on a visible permitted surface to compare heat conduction and light response, including whether a solid block absorbs a beam, keeps part of it or scatters it. Its third reading is how loose mana and the ley current cross the block at its present heat: passes from 0.7 open, slowed from 0.4, mostly held below that and blocked at 0. Use the Thaumometer in air to check for visible activity within eight blocks, even before innate sight. It gives no precise location or identity. The Elemental Prism reads your own prepared draft or the bound medium in your offhand.

                Aim at a copper pad or a sample directly on it. /vectorregnum experiment mark records a private baseline. Change one variable, then use /vectorregnum experiment compare on the same face before 1,200 server ticks elapse. Clear with /vectorregnum experiment clear. No experimental command draws mana or changes the sample.

                Compare reports elapsed ticks and the signed net heat change between readings, plus heat units per simulated second (change × 20 / ticks). A comparison within the same tick shows the change but no rate. A timed comparison with zero change reports zero rate. This is a net rate against the marked baseline, not wall-clock time, a material's conduction limit, or continuous monitoring. Re-mark to start a fresh interval.
                """));
        pages.add(new Page("Recording crystal / replay", """
                After a cast finishes, crouch and use one Recording Crystal to capture your own latest completed Ponder trace. Use that marked crystal normally during the same login to replay. A new capture replaces the one active clip and marks the new crystal or overwrites its marker. Another finished cast only updates what you can capture next. Live and compiler views never replace the latest completed trace.

                The item saves only a random public 128-bit marker in CUSTOM_DATA, not a trace, cast name, player identity or playback credential. Inventory sorting and normal item copies preserve the marker. Sharing, renaming or copying a crystal does not share a clip with another holder. An exact item copy can only alias the recording within the original authorized login. Logout clears the server's clip and capture history, even though the item may retain the marker. Use a journal to preserve or share an editable design instead.

                Replay is sent only to the authenticated holder. Sanitization keeps at most 64 steps with up to eight cues each; longer traces keep the beginning and end and compact the middle. Source indices 0–1023, ring indices 0–15 and slot indices 0–63 may survive as bounded circle coordinates, never world coordinates. There is no raw input, mana reserve, player or target data. The shared Ponder network format caps the encoded timeline at 196,608 characters; this is not item storage.
                """));
        pages.add(new Page("Library / authored combinations", """
                Copy a bound example or build its ordered sigils and parameters. /vectorregnum library lists every example with its tier, kind and what it would cost you now. /vectorregnum library cast <id> checks your actual draft. An edited design uses /vectorregnum circle cast. Only an operator player can load a template by ID with /vectorregnum library template <id>.

                Combine typed VM_SEM sigils in one circle. For a temporary form use VM_SEM_CREATE_FORM ice barrier 5 120, VM_SEM_RENDER telegraph, EXECUTE. Keep the whole shape clear and permitted. An unavailable cell rejects the entire temporary placement. Authored semantic forms stop at 16 whole blocks and cannot be permanent. Any effects can share a circle, and they act in the order you draw them. Selection, shape, power and repeats can change between them. It costs what the parts cost and settles as one. VM_HEAT 64, VM_LIFT 10, VM_SEM_SET_DURATION 200, VM_SEM_APPLY_FEATHERFALL, EXECUTE lifts you on the heat and lands you softly.

                If the first effect cannot act, nothing has happened and everything is refunded. After that nothing can be taken back. A later effect that finds nothing to act on misses: a second blow after the one that killed, for example. You still pay for it, its energy gets loose where you stand, and the spell goes on. Waits stay where you draw them, so a spell can strike, wait and strike again. Heat, light and motion of one circle are one route and act together, where the last of them is drawn.

                A circle holds one jump. Pulse, Counterfield, Exposed Link, Mana Coupling, Beam and Press need a circle of their own.
                """));
        String createdMaterials = Arrays.stream(CreationMaterial.values())
                .map(material -> String.format(Locale.ROOT,
                        "vector_regnum:created_%s (%s, up to %.0f blocks; forms: %s)",
                        material.id(), material.id(), material.maximumVolume(),
                        material.forms().stream().sorted()
                                .map(form -> form.name().toLowerCase(Locale.ROOT))
                                .collect(Collectors.joining(", "))))
                .collect(Collectors.joining("\n"));
        pages.add(new Page("Creation / temporary forms and legacy designs", """
                Native VM_CREATE_FORM keeps five parameters: material, form, volume, duration in ticks, then the legacy permanent boolean. Set the last parameter to false. Try VM_CREATE_FORM stone barrier 8 200 false, EXECUTE in a clear permitted area. A true value is refused; permanent stone cannot be bought with extra mana.

                Typed VM_SEM_CREATE_FORM uses material, form, whole block count and duration in ticks, without a permanence flag. It is always temporary. A bound or stored legacy design is not changed just by reading it. If its native creation has true, copy the design, change that parameter to false, compile and bind the corrected design before casting.

                Both sigils place temporary CreatedFormBlock blocks registered by TemporarySpellContent, with no loot table and 1 to %,d ticks duration:
                %s

                Every placed cell must be empty, loaded and permitted; any unavailable cell rolls back the placement. Each block is tracked in the PersistentEffectService world ledger (upkeep every %d ticks, up to %d handles per effect) and receives a chunk-persisted scheduled tick on CreatedFormBlock. At expiry, collapse or cancellation, the ledger cleans up its owned handles; the scheduled tick delegates to PersistentEffectService as a restart-safe fallback, re-arming only while a live contract or a cast that can still commit owns the block, and removing it once expired or orphaned. Removing a block early releases its cleanup lease; the record still finishes its payment schedule, and a later identical block at that cell is never removed by the old record.
                """.formatted(Instruction.MAX_DURATION_TICKS, createdMaterials,
                PersistentEffectService.UPKEEP_INTERVAL_TICKS, PersistentEffectContract.MAX_HANDLES)));
        pages.add(new Page("Motion / choosing a body", """
                Select one living body before applying motion. VM_BODY 1 means yourself and is the default. VM_BODY 2 picks the first visible creature or player on your 24-block ray. VM_BODY 3 samples the two spaces above a solid focus or installed device, nearest to the base first. Ties use UUID. VM_BODY 4 selects nobody and is only for a shaped Thrust. See Field geometry / stopping someone else's push. Installations accept modes 1, 3 and 4. Stay within three blocks of the device as the moving body and within 24 of the caster. Mounted bodies and spectators are excluded. Claims, PvP and friendly fire still apply.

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

                Both reserve three work units per tick plus ordinary control costs. That covers the time as well. Debit positive kinetic gains from the shared prepaid budget. VM_FORCE reserves its parameter in work units. What a push does not need becomes loose mana, at once around the body for VM_FORCE, and at the end for the other two around whoever fed them, the caster or the device. Spin adds one mana per started 30 degrees. Drag and capture add one per started 20 percent. Anchor adds four. Apply normal discounts and overhead.

                At most four continuing forces per caster and 128 server-wide. Sight, life, loaded chunks, distance, support and permissions are checked each tick. Loss of eligibility, shutdown or exhausted budget ends the pulses. Velocity already given remains. No permanent flight permission or gravity attribute changes.
                """));
        pages.add(new Page("Motion / recovering a fall", """
                Aim at amethyst or any permitted solid. VM_CAPTURE 100, VM_INSULATE 200, EXECUTE stops relative motion and holds the deposit against passive loss for ten seconds. At mass one and speed two, kinetic energy is 64 units. Capture returns 64. Ambient 256 becomes 320. Another caster can use VM_AXIS 2, VM_DRIVE 64, EXECUTE to rise at up to 0.656 blocks per tick from rest. Most of the fall is lost by then, because lukewarm heat holds little work.

                Sum 16 times mass times speed squared across both bodies. Capture applies percentage drag, returns the whole decrease as heat, rounded down, and vents overflow above 1024. Drive uses only surplus over 256, and only the part of it that can do work. As a block cools from heat a to heat b, that part is a - b - 256 ln(a / b). It caps momentum at 1.5 and takes the least heat that holds the work, minimum one on change. Thermal conditions and transfers can interleave with motion. A failed plan publishes neither.

                For a lift, put a relay on a solid with power at its side. Use VM_HEAT 32, VM_BODY 3, VM_AXIS 2, VM_DRIVE 16, VM_INSULATE 100, EXECUTE. A body above the relay receives the impulse. On an empty platform the cast refunds. A fresh support retains 16 surplus if the full drive budget was used.
                """));
        pages.add(new Page("Mana accounting", """
                The VM starts at 1 mana. Add half the square root of physical work, 0.02 times squared range, 0.025 for each tick of a wait, of VM_DURATION or of something held, 4 per rarity unit, 0.15 per memory slot, 0.4 per perception sample and 0.2 per control step. Heat, light, a signal, a slow and a VM_THRUST or VM_GRAVITY already pay for their time in their energy. Loop bounds count even when execution ends early.

                Divide mana and upkeep by the caster's affinity efficiency. At 50 percent a base 40 costs 80 and instability starts at 2. Apply method floors, companion modifiers and capped reagents. Add spatial work, then what breaks in the page lose on all of it. Reserve the resulting mana and prepaid upkeep before wind-up. If the spell leaves nothing standing when it ends, the prepaid upkeep comes back.

                Channel attunement controls source draw independently. Divide the source offer by squared distance (at least one), multiply by channel efficiency and round down. A 100-unit offer at two blocks and 50 percent gives 12. An attunement is not permission: remote draw rechecks the current loaded source in the caster's dimension and spawn protection, without requiring contact reach.

                Mana lost to distance becomes loose mana along the path. Mana lost to a channel mismatch heats the source, one heat per mana, and any the block cannot hold is loose too.
                """));
        pages.add(new Page("Loose mana / cubes and fields", """
                Loose mana is stored in 8-block cubes and raises the local density. Once a second a cube holding at least 64 mana passes 1/64 of the difference to each neighbour that is at least 64 lower, and the regional ley current carries up to 1/32 of it downstream along each axis. Both depend on how open the way is: the average over 64 straight lines between cube centres, where air counts 1, most solids 0.5, plain gold 1, copper 0.75, iron and diamond 0.25, netherite 0.125 and sealed blocks such as obsidian 0. A solid's share also follows its heat, times heat / 256 and at most 1: stone at 512 is as open as air, at 0 it holds like obsidian. Heating or chilling one block of a dam is a valve. A sealed wall 8 blocks wide and high dams one face, see Materials / sealed walls. What cannot cross goes around, so the current turns aside in front of a wall and runs faster past its edges and through gaps. Goggles show the same current. Readings are refreshed about every ten seconds, or two where a block is warmer or colder than its surroundings. Only loaded chunks take part. A crouching player gathers up to an eighth of a cube at a time into free capacity. On a random tick a crop grows a stage with probability L / (L + 400) for L loose mana in its cube, using 1 mana. Otherwise it keeps its vanilla chance. A dimension keeps at most 4096 such cubes; at that limit the thinnest one more than 8 cubes away joins its nearest neighbour.

                A shaped Thrust field also pushes loose mana, at 25 blocks a second per unit of force: 2 blocks a second for one full-strength Thrust, and no more than 3 along an axis. Axis 8 draws it toward the anchor from every side, 9 drives it away and the other axes blow it one way. Gravity does not move it. While a field acts, the cubes it reaches are followed block by block: neighbouring blocks even out at 1 square block a second, blocks count as above. Mana spreads back as it is pulled together, so a pull holds it e times denser for every 1 / speed blocks toward the middle and never gathers all of it. Holding m mana costs m times speed squared / 1024 mana a second from the field's prepaid work. Density readings, stores and vials inside the field use the block they are in, times 512, as L.

                Where a field gathers mana, and wherever a followed block holds 2 mana or more, mana is followed at 27 points a block: three along each side, at 1/6, 1/2 and 5/6 of the way across. Each point has a stock and a velocity. Left alone, mana gives its motion up over about a second, sooner inside a solid block that is less open. So it can be flung past the field that threw it, keeps swirling and sloshes in a small sealed room. It settles toward the same speed that a whole block takes at once, so both agree on where it ends up. One box of 7 blocks a side follows each such place, at most four in a dimension. A box ends once its blocks hold less than 1 mana, and the motion that is left goes to the surroundings. No mana is gained or lost by that.
                """));
        pages.add(new Page("Loose mana / light, heat and bodies", """
                Dense loose mana turns into light and heat by itself, half each. A block with m mana loses m cubed / 65536 a second, so a thinly filled cube loses practically nothing and a ball drawn tight by a pull burns brightly. 2 mana a second of light equals a level 15 lamp and a quarter of that is three levels less, carried by an invisible vector_regnum:mana_glow block that removes itself. The heat, and all work a field does on loose mana, goes into the solid blocks touching the densest spot. In open air it is lost.

                Dense loose mana also takes up light. Along one block holding m mana a beam keeps the share e to the power -(m / 32) squared: practically all at 2 mana, 78% at 16, 37% at 32 and 2% at 64. So an ordinary haze is clear and a ball held by a pull is a shutter. The light it takes becomes heat, one per unit, and leaves like the rest of its heat. It never becomes mana, because heat is much cheaper than mana. Beams and collimated waste heat follow the same rule, so a small field can cut a large beam or the light link between two pages.

                Mana is one medium with many frequencies, and heat is one band of it. A block with more in that band than its natural 256 is hot and one with less is cold. A field that sweeps loose mana past open ground sweeps the band along: 30 heat a second at one block a second, times heat / 256, from speeds of 0.25 up. The field pays 1 mana for 256 heat out of its prepaid work and stops acting when that runs out. Up to 40 heat a second goes into the solid blocks around the densest spot, for 1 mana per 4 heat. The rest leaves with the air. A strong pull therefore leaves a warm middle inside a cold ring. Only mana that streams on past a block counts. Where it arrives and stays, in the middle, the ground stays mild. At 160 or less water freezes on a chilled block, and crops stop growing on soil at 192 or less. The ground recovers by one heat a second.

                Moving mana also takes light bodies along where it is followed block by block: items, experience, projectiles and mobs, never players. A body takes on 1 percent of the speed difference a tick for each mana in its block, divided by its height. Where mana is followed at 27 points a block, it loses the motion that the body gains and gains what the body loses, and the energy that rubs away becomes heat in the blocks around it. One mana has 1/82 of a player's mass for this. A dense ball can catch an arrow, and is dragged along by it. Elsewhere mana has no motion of its own, so it spends stock on what the body gains, at the same price as any impulse.
                """));
        pages.add(new Page("Stores and crystals", """
                A Crystal Vial holds %1$,d mana, a Runed Cell %2$,d and a Resonant Vault %3$,d.

                A store harvested by a player keeps its mana and element inside the item. Any other removal spills it, as does losing the item to fire, the void or despawning. Once a minute a store moves permeability times (stored minus capacity times surroundings). A part of a mana is rounded up with that probability, so the average is exact. Surroundings are L / (L + 400) for L loose mana in the cube. A negative result draws loose mana in. Permeability is 1%% for a Crystal Vial, 0.25%% for a Runed Cell and 0 for a Resonant Vault. Items in a chest and unloaded stores do not exchange.

                A crystal, natural or crafted, takes in mana from the ley, which is the world's own supply: 100 a day in ordinary rock, shared with up to three crystals close by. It comes in through the crystal's six sides. It needs stone, deepslate, tuff or calcite against at least one side. Without it, or sealed all round, it neither fills, grows nor takes up loose mana. A sealed or frozen neighbour closes its side. A crystal holds 200 mana when small and 200 more for each of three growth stages. A crafted one starts empty and full-grown, with room for 800. A stage takes three days on its own, twice as long beside one other crystal and longer still beside more. Closed sides slow it too. Loose mana beside it seeps in too, by the same rule as for a Crystal Vial with the crystal's own capacity, and never seeps out again. The world counts what crystals took from the ley and debits the rest from the loose mana.
                """.formatted(ManaReservoir.Tier.CRYSTAL_VIAL.capacity(), ManaReservoir.Tier.RUNED_CELL.capacity(), ManaReservoir.Tier.RESONANT_VAULT.capacity())));
        pages.add(new Page("Energy / rates of exchange", """
                Heat, light and motion are counted in one unit. One base mana buys at most one unit of any of them, before discounts and overhead. Nothing turns back into mana.

                Mana to heat, light or motion: 1 for 1 with VM_HEAT, VM_BEAM and VM_FORCE. Heat above 256 to light: 1 for 1 with VM_RADIATE. Motion to heat: 1 for 1 with VM_CAPTURE. Heat to motion, lift or a signal with VM_DRIVE, VM_LIFT and VM_PULSE: only as much as the gap to the surroundings allows. The top unit of heat h does 1 - 256 / h of work, so a block at 1024 gives three quarters for its first units and one at 288 an eighth. The rest warms the surroundings. Light on a block becomes heat, all of it on black and none on white.

                Mana that shines away by itself gives half light and half heat. Mana lost in a conduit gives one heat each. Mana and bodies that rub against each other turn the motion they lose into heat.

                VM_PUMP pays 1 mana of work for every 4 heat you ask for, and moves as much of it as that work can lift. Each unit takes the gap divided by the heat of the colder place, and nothing on the way down. The work ends up as heat at the far end. What the pump had no use for escapes as loose mana. The heat it moved is missing from the place it came from, which stays cold until its surroundings warm it by one heat a second. No circle of pumps and engines comes out ahead.

                Light costs 2 mana a second at full strength and halves for every 1.5 levels less. A redstone signal costs the same at strength 15 and in proportion below it. Breaking or changing a block takes 2.56 mana for each point of its hardness, and so does binding new matter. Time costs 0.025 mana a tick where a spell waits or holds something that gives nothing off, and for the ticks of a VM_DURATION. It is paid once.

                A motion of v blocks a tick holds 16 times mass times v squared units.
                """));
        pages.add(new Page("Energy / how bright and how loud", """
                Looks and sound follow the energy. A sound that carries E mana of energy has the volume √(E / %1$.0f), and never more than 2. So four times the energy is twice as loud, and a bolt of power 4 is the measure. Each kind of event then has its own fixed share, because not all of its energy becomes sound.

                This holds for bolts, blasts, barriers, steam, freezing water, quenched metal, hammer blows, a wall that seeps, and an orb, a lump or string that takes mana from a crystal. A spell that comes apart is as loud as the mana it spills, but always loud enough to notice.

                Mana that gathers for a cast is brighter the more there is, but ever more slowly. Of m mana, m / (1 + m / %2$.0f) is seen. The rest leaves as heat shimmer, in a form no eye sees.
                """.formatted(Strike.energy(4), vectorregnum.core.physics.ManaGlow.HALF)));
        pages.add(new Page("Faults and refunds", """
                A real spell fault consumes committed resources, including a single-use scroll. Whatever the spell had finished before it broke still happens, and the rest of its mana spills where you stand. It does no harm by itself, but enough loose mana in one place burns. A rejected policy check, a target that is gone before anything has happened, interrupted owner lifecycle, shutdown or engine failure refunds the commitment. A hold saved before a crash is returned at the next login. A blocked jump spills its mana instead. A refund keeps back what a push has already put into a body. A refund that no longer fits the channel fills it and spills the rest where the player stands. Reusable books survive activation.

                After a genuine fault your channel is locked for 100 ticks times the instability of the quote, and you cannot pay for another cast until it opens.

                Continuous effects debit prepaid upkeep on schedule. When diagnosing a collapse, check the owner, loaded chunks, remaining balance and hard deadline. Exhaustion or timeout cleans it up with a flash that harms nobody. Normal expiration removes the effect without a collapse.
                """));
        pages.add(new Page("Worked circle / Vector Step", """
                Load /vectorregnum circle vm_starter. The starter uses three rings with eight slots each. Read the outer ring from north.

                0,0  VM_DURATION 1 sets the duration.
                0,1  VM_DELAY 20 waits one second at 20 TPS.
                0,2  VM_PUSH_SELF stores the caster.
                0,3  VM_PUSH_LOOK reads the current aim.
                0,4  VM_PUSH_NUMBER 1.2 supplies a scalar.
                0,5  VM_MULTIPLY scales that direction.
                1,0  VM_IMPULSE 24 0 pushes the caster with up to 24 mana of energy. This push needs 23.
                2,0  EXECUTE finishes the program.

                Compare /vectorregnum circle quote bare with the same circle after changing the energy. If you raise the scalar, raise the energy with its square, or the push falls short. A force changes velocity. Teleport changes position directly and pays the spatial surcharge.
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
        pages.add(new Page("Combat / the strike law", strikeLaw()));
        pages.add(new Page("Combat / what each element does", strikes()));
        pages.add(new Page("Combat / elements that change a place", """
                A spell of void, space, dark or time does not hit. Its energy opens a place at the target, or where a thrown one lands, and that place acts on everything near it. One caster can have 8 of them, a world 32. They end when their caster leaves or dies, and what they hold comes loose.

                Void pushes the mana field open. E mana opens a hole with room for 2 E, and mana flows in by itself from wherever there is more: loose mana first of all, then the mana a player holds, faster the more they hold. A life is mana too, 2.56 for each point of health. Held mana shields it for as long as it pushes back harder than the hole does. When the hole falls shut, all it took and all that opened it is loose there, so whoever stands near can gather it. A power of 4 reaches 2.8 blocks for 8 seconds. Vials, cells and vaults keep their mana, because their walls let no more through than usual.

                Space bends. Everything near falls toward the middle, light and heavy alike, friend, foe, item and you. What it gains in motion the well loses, and what flies out again pays it back. The rest comes loose over about a minute. A power of 4 pulls about as hard as the ground does, two blocks from its middle, and reaches 12 blocks. It bends the way of thrown spells too. A very strong one also slows time in its middle.

                Dark soaks up energy. It cools hot blocks, puts out burning bodies and takes the heat that is too much for you, from whatever is hotter than itself. Lamps that shine with mana feed it, and a beam leaves most of its light in it. It hides what is inside from eyes, yours too, and monsters lose sight of whoever stands in it. Sunlight and torches are only hidden and give it nothing. The mana you paid keeps it open and comes loose bit by bit, half a mana a second. It can hold four times that mana in heat. The fuller it is, the hotter it gets and the less it soaks up, and from a quarter on it glows. At the end all of it goes into the ground around as heat. More in one blow than it has room for bursts it, and burns whoever is near. A power of 4 reaches 3.6 blocks.

                A strike of time slows the place where it lands. It starts strong and lets go by itself, most of it within ten seconds. A power of 4 reaches 5 blocks and starts at about a third of the ordinary rate. A field from Tempo holds its rate as long as you paid for. One caster can have 4 of either, a world 16.

                A field of time has to hold the mana inside it as well. A stone or an arrow holds none. An empty-handed person already resists a little, and a mage with full vials resists a lot and weakens the field for everything in it. Dropping the vials helps only outside. Whoever stands across the rim is strained: that warms a player and hurts other creatures."""));
        pages.add(new Page("Wild Magic / seeded limits", """
                A spell that breaks off does no damage of its own. What it had finished still happens, and the mana that was left spills around the caster. Loose mana spreads out, or it shines and warms the place where it is dense. Spill enough of it into one block and it burns whoever stands there.

                What you see follows the kind of fault. Each seed gives a repeatable size:

                Internal mana detonation: 2–3 blocks, 20 ticks.
                Unstructured element burst: 3–5 blocks, 40 ticks.
                Violent miscast: 4–6 blocks, 50 ticks.
                Coercive attention: 6–8 blocks, 30 ticks. It turns a view by at most 3 degrees a step and 45 in all.
                """));
        StringBuilder transfer = new StringBuilder("""
                A crafted crystal starts empty. A crystal fills from the ley while it touches natural rock. It can be tuned to another element only when it is empty, as a reservoir can.

                Everything that glows spends mana on it. A full lamp gives off 2 mana a second as light, and every level and a half less is half of that. Crystals and vessels shine from what they hold, and would shine themselves empty in about a month of days. Conduits, relays and tablets shine from what flows through them. Glowstone gathers eight times the current of plain ground and turns it into light. It dims where the current is below 0.2, for example behind a dam.

                One capacity shard adds %d mana capacity. One Iron Shard (vector_regnum:iron_shard), made with an iron ingot in place of the glowstone dust, adds %d, and mana held in that room leaks faster. There is no most, but a body does not keep much for long. See Casting / mana in a body. A full node holds eight charges of 100 before distance and channel losses. Direct crystal draw, tuning and capacity shard use require the current loaded source within normal block reach, in the player's world, outside spawn protection. An attuned remote draw still requires the current loaded source in the same dimension; contact reach is not required. Claims do not restrict any of these.

                Use a reservoir to read it and crouch to draw from it. Direct reservoir status, draw and tuning require the current loaded reservoir block entity within normal block reach, in the player's world, outside spawn protection. A claim does not lock a reservoir or hide its reading. A meter additionally needs a visible face, and never draws mana. The permission checks for player actions do not change passive conduit routing, automated transfer or comparator output. They do not assign ownership of a conduit network.

                A conduit next to a redstone signal is closed and dark, and no route passes through it. The signal costs no mana. Mana already taken from a node still arrives.

                The rates below are for a full node and an empty store. Mana runs by the difference in fullness, so half the difference moves half as much and nothing runs from an emptier store to a fuller one. The same share arrives either way.

                Mana lost on the way becomes heat in the conduits it crossed, one heat per mana, shared evenly. A store beside its crystal warms itself. Loss that finds no loaded conduit with room stays at the store as loose mana. This heat cools in place and never spreads or reacts, because nobody cast it. It takes no new places once %d in a dimension hold heat, which leaves the rest for casts.
                """.formatted(vectorregnum.neoforge.progression.ManaDrawRules.CAPACITY_PER_SHARD,
                vectorregnum.neoforge.progression.ManaDrawRules.CAPACITY_PER_IRON_SHARD, vectorregnum.neoforge.ConduitHeat.UNCAST_PLACES).strip());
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

                A strong natural current warms open ground near players by itself, with 25 times current squared times open times (1 - open) heat a second, where open is how much mana the block lets through. It starts at a current of 0.4, and dirt or stone settles around 330 to 380. Gold, sealed and frozen blocks stay as they are. The ley pays one mana per heat. Rain and water carry the warmth off, and a cast starts from whatever the block reads.

                Operators have a switch for this: ley_warms_ground, under [world] in the server config vector-regnum-casting.toml. It is on by default. Off, no natural current warms ground, and ground already warm cools by one heat a second towards ambient. Live casting policy shows whether it is on.

                VM_HEAT 120 followed by EXECUTE adds up to 120 units. Excess escapes. A second circle with VM_CONDUCT 80 can move up to 80 units toward equilibrium with the block below. Plain copper and gold pass 128, netherite 96, iron 64, diamond 48, ordinary solids 24, logs or planks 8, obsidian 0. The focus shares its limit across every branch. Each neighbor also keeps its own limit throughout the cast.

                VM_LINK selects the direction for subsequent transfers. Use 1 down (default), 2 up, 3 north, 4 south, 5 west or 6 east. Directions are fixed in the world. Aim at copper with iron west and wood east. Try VM_HEAT 200, VM_LINK 5, VM_CONDUCT 128, VM_LINK 6, VM_CONDUCT 128, EXECUTE. From ambient, iron gains 64, wood gains 8 and copper keeps 128. Sparks mark the receiving end of each net transfer.

                VM_PUMP 80 can cool the focus below ambient. It pays 20 of work, which moves 62 between two blocks at ambient. The wider the gap grows, the less the same work moves. The selected endpoint must have room for the heat and the work.
                """));
        pages.add(new Page("Heat over distance", """
                VM_SPAN 1 to 8 selects the current leg length along VM_LINK. Both settings persist independently until changed within the cast. Each span setting adds one base mana per block beyond the first, before modifiers and normal overhead.

                Every block must be solid, loaded and permitted. A gap rejects the cast and refunds the reservation. Obsidian is a valid insulator and passes zero. Each block spends capacity on the full amount sent, including when multiple routes overlap.

                Each intermediate block retains one eighth of the passing heat (gold one thirty-second), rounded down and capped by available space. Conduction runs from hot to cold. The work of a pump reaches the endpoint. Try four copper blocks in a row from west to east. Cast VM_HEAT 256, VM_LINK 6, VM_SPAN 3, VM_CONDUCT 128, EXECUTE on the west end. Starting at ambient, the four blocks finish at 384, 272, 270 and 354 before cooling. The arcs show 128, 112 and 98 units. The pulse travels visually while the heat settles together.

                Heat that arrives on a block cannot leave it again until the next tick. A cast that would pass new heat on waits one tick, once. A single route still crosses its whole Span in one tick, so the delay appears between separate casts: splitting one spell over more relays makes it slower however the relays were placed.

                The chevron points toward the actual receiver on each link, even when heat flows back toward the focus. A wider silhouette means more absolute net heat moved along that link, not a higher temperature, an exact unit reading, or the chosen Channel Width. A zero net link has no transfer arrow. Compare direction and relative amount without relying on color. The width cue saturates at 128 heat units; the separate Channel Width is a cap, not a measurement. Reduced Motion, Photosensitive and very low particle density keep a static chevron rather than a moving pulse or sparks.
                """));
        pages.add(new Page("Surface reactions", """
                Drop one ordinary raw iron item on copper. Allow it to settle and cast VM_HEAT 256 then EXECUTE on the copper. From ambient the plate reaches 512. The iron becomes an ingot and the plate falls to 312. Sand becomes glass under the same conditions.

                Any eligible surface that gains heat this cast can react, including intermediate blocks. It needs air above, permission and at least 512 heat after other operations. The server smelting recipe spends one surplus heat per cooking tick. No fuel slot or furnace experience. The item changes in place only when the cast commits.

                Only the caster's own single, unmodified, grounded drop qualifies. A second drop, stack, reserved pickup for another player, nonempty recipe remainder, insufficient surplus or more than eight entities at the surface suppresses conversion. The heat still settles.
                """));
        pages.add(new Page("Thermal containment", """
                Adjacent obsidian, diamond and netherite faces hold a fresh temperature change for 100, 200 and 300 ticks respectively. Sum them up to 600 ticks. Count faces when the final temperature moves farther from ambient, after cooking. The longer of this hold and existing insulation wins. Removing the wall does not cancel a hold already earned. This works for cold as well as heat.

                Place three copper blocks west to east. Install a relay on the west end. Put obsidian beside the east end and drop one raw gold there. Run VM_HEAT 128, VM_LINK 6, VM_SPAN 2, VM_PUMP 128, EXECUTE three times within six seconds. The plate gets 112 heat and 16 of pump work the first time and reaches 384. The hotter it is, the less each pulse brings: about 500 after the second and 590 after the third. At 512 it can spend 200 to make the ingot. Only the caster who dropped the sample can trigger it.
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

                VM_RADIATE 20 spends up to 20 surplus heat for 200 ticks of light. Leave the hit face clear, or the space above a relay. VM_LIFT 20 spends up to 20 surplus heat on lift: 43 ticks from a block at 352, 6 from one at 276. Hot blocks lift far better. Installed lift needs the owner within two blocks. Active lift cannot stack.

                Heat changes settle together at the end of a successful cast. A maximum of 64 energy steps can settle together. World permissions apply at both ends. A split ritual can pay for one such cast together, but copies are refused. Each dimension can retain 4096 thermal sites. Read a warm surface by fire motes, a cold one by ice and a transfer by its traveling pulse.
                """));
        pages.add(new Page("Bends and shared capacity", """
                VM_LINK starts a route at the focus, clearing previous bends and keeping the current leg length. VM_TURN finishes that leg and turns in a world direction with length one. Use the same numbers as VM_LINK. VM_SPAN changes the current leg length. A turn adds one base mana before modifiers. Paths may use eight steps total. Revisiting a position within one route, exceeding eight steps or reading more than 48 distinct neighbors rejects the cast.

                VM_LINK 6, VM_TURN 4, VM_CONDUCT 128, EXECUTE goes east then south. A gold bend keeps 4 out of 128. Copper keeps 16. Paths that meet in the same cast share heat and remaining capacity. Opposite flows on the same edge cancel visually.

                Explicit element sigils take precedence for affinity and pricing. Otherwise the first VM_HEAT selects fire or the first VM_PUMP selects ice. Without either, the ordinary arcane default applies. Thermal casts suppress routine payment chat.
                """));
        pages.add(new Page("Measuring temperature", """
                Crouch and use an amethyst shard on a permitted block. Use it in open air to sample the air at eye level. The shard stays in hand. The dial lasts 50 ticks and the cooldown is eight ticks. The top notch is ambient 256. Cold is left, hot is right on a vertical face. Read the four inner marks clockwise as 160 freezing, 352 melting, 512 cooking and 640 boiling. The endpoints are zero and 1024.

                VM_ABOVE n and VM_BELOW n are strict checks on the focus. Consecutive checks must all pass. A failed check skips exactly one energy operation. A relay records thermal.heat under its base before a pulse. Use automation inspect for the last frame. Comparator output reports power from the last recorded input frame, not transfer or success.
                """));
        pages.add(new Page("Refrigeration and phase changes", """
                A changed surface or a scheduled visit can react with one block directly above. Only stationary source water freezes at 160 or less. Freezing returns 64 heat. Occupants prevent freezing. Ordinary ice melts at 352 or higher and takes 64 heat outside ultra-warm dimensions. Source water evaporates at 640 or higher and takes 320. Flowing water and waterlogged blocks are excluded. World permissions apply to the liquid too.

                Place a relay on the center of three east-west copper blocks. Contain a water source above the west block. Use VM_LINK 6, VM_ABOVE 156, VM_PUMP 256, VM_LINK 5, VM_CONDUCT 48, EXECUTE. Set while_high threshold 1 cooldown 30 and supply redstone. The east sink heats while the west plate cools. Each pulse moves less than the one before, because the gap grows. About seven from ambient freeze the water. A sink that sheds its heat keeps the pump cheap. A hot one limits it. Remove the sink to reject a requested pump. A failed condition does not need a sink.
                """));
        pages.add(new Page("Thermal / shared channel width", """
                Set one VM_CHANNEL_WIDTH before the first Conduct or Pump. Width 1–8 sets a shared cap of 16 times width on total absolute transfer across this cast. It must be unconditional. Both signs and all branches consume the same budget; reversing a flow does not restore it. Lower material limits, temperature gradients and receiving headroom still apply. Width adds its value in base mana; without the sigil the previous limits and prices still apply.

                Start a copper focus at 512, east copper at 256 and west copper at 768. Try VM_CHANNEL_WIDTH 3, VM_LINK 6, VM_CONDUCT 16, VM_LINK 5, VM_CONDUCT 128, EXECUTE. The first branch sends 16 east, leaving 32 of the 48 budget. The second branch moves 32 west to focus, for final heat 528 at focus, 272 east and 736 west. Compare with the same simple trial without a width limit.
                """));
        pages.add(new Page("Thermal / paid material comparison", """
                Reposition only the middle block of three in a line east from a copper focus to a copper sink. Start each trial at ambient 256. Pay for VM_HEAT 128, VM_LINK 6, VM_SPAN 2, VM_PUMP 128, EXECUTE. At commit, before passive decay:

                Middle material → moved | retained in middle | sink gains (heat and pump work)
                Iron → 64 | 8 | 56 (all of it runs down the gap by itself)
                Copper → 128 | 16 | 128 (112 heat + 16 work)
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
                1,019 → 1,023 | 255 and 256: against such a gap one unit takes 3 of work, and only one fits.
                1,023 → 1,023 | 255 and 256: valid paid pulse, no transfer or cooling.
                900 → 926 | 252 each: with room again, 20 of work moves 7 up this gap.

                Read after each pulse and compare to the marked baseline. No water freezes in these particular trials. Clearing sink headroom restores transfer; pulling out the requested sink instead rejects the cast. A power signal and a paid settlement alone do not prove cooling.
                """));
        pages.add(new Page("Room heat and control", """
                VM_BELOW 280, VM_HEAT 40, EXECUTE with while_high threshold 1 cooldown 48 will reheat an exposed copper base as it cools. Place a lever or redstone block next to the relay. Turn power off to stop new pulses. The owner must be alive, online in the same dimension and able to pay the full quote, unless the relay has a linked mana source.

                Passive visits run about every 100 ticks, at most 48 sites per dimension per tick. Each pair moves up to half its difference, capped by the weaker throughput divided by 16 rounded up. In air the caps are 16 upward, 4 sideways and 1 downward for heat, reversed for cold. Solids still cap throughput. Obsidian and active insulation block diffusion, and heat loss to water and rain as well.

                Water on a face carries heat off at each visit by the same rule, as if the water always stayed at 256. The cap per wet face is 8 for copper and gold, 4 for iron, 2 for stone and 1 for wood and wool. Flowing water counts, and so does rain on a top open to the sky. A cold block is warmed the same way. A block at 512 or more steams. Water right above a plate that is about to boil or freeze trades its heat in that reaction instead. This needs no owner nearby, only loaded ground.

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
            else text.append("\nEach value is needed, in its own field. Grey text there is a suggestion or the allowed range. Enter takes a suggestion.");
            text.append("\nDraw it on a ring. Types, bounds and order are checked at once, and a red mark says what is wrong.");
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

    private static String strikeLaw() {
        return """
                Every spell that attacks pays for the energy it gives off, one mana for one unit, and no discount touches that part: %s P^2 for power P. Affinity, spatial cost and everything else come on top.

                What a body takes up hurts it: one health for %s mana, which is what gravity gives a player over a fall of one block. What becomes motion pushes it and does not hurt. Heat that stays on a body burns, cold that stays slows, and a slow of level III costs %s mana a second. All of it comes out of the same energy, so nothing is paid once and given twice. The rest misses, stays behind on the way or stays in what was thrown.

                A spell that reaches several bodies shares its energy between them. A blast gives half of it away from any body, and beyond a block from its middle it thins out with the square of the distance. "Within a radius" is a ball, so the corners of its box are out of reach.

                Matter has weight and takes time to fly. It lands on whatever still stands in its way when it arrives, and a miss is not refunded. If the way is no longer loaded, or the target may no longer be hit, nothing happens. One caster can have 16 throws in the air and a server 128. A cast that would add one more is refunded. Light, lightning, sound and raw mana are there at once.

                Movement follows the same law. A body of mass m that gains the speed v, in blocks per tick, takes 16 m v^2 mana, and a player has the mass 1. Pushing yourself with power P gives you the speed P from rest and costs %s P^2. If you already move that way, the same energy adds less speed. Slowing a body down costs no energy, so Featherfall and VM_DAMPING keep their small price.

                VM_IMPULSE, VM_ACCELERATION, VM_MOVE_TOWARD, VM_FOLLOW_PATH and VM_KEEP_DISTANCE begin with the energy they may spend. You pay for all of it. When it is spent the force ends, and what it did not need escapes as loose mana, around the body for VM_IMPULSE and around you for the lasting ones. A barrier lets go of what no blow has used when it ends. Loops and several targets share it. Holding a body against friction or lifting it goes on costing energy, one block up for a player takes %s."""
                .formatted(Math.round(Strike.PER_POWER), Strike.HEALTH, String.format(java.util.Locale.ROOT, "%.2f", Strike.hold(20)),
                        Math.round(vectorregnum.core.physics.Motion.kinetic(1, 1)), Strike.HEALTH);
    }

    /** Worked out from the law, so the book cannot disagree with it. */
    private static String strikes() {
        var text = new StringBuilder("A bolt on a player-sized body 16 blocks away. Health at once, burning after it, push in blocks per tick, and how long it flies.\n\nPower 1 / 2 / 4");
        var body = new Strike.Body(1, .6 * 1.8);
        for (var element : vectorregnum.core.Element.values()) {
            if (vectorregnum.neoforge.SpellWell.opens(element)) continue;
            text.append("\n").append(element.name().charAt(0)).append(element.name().substring(1).toLowerCase(java.util.Locale.ROOT)).append(": ");
            for (double power : new double[]{1, 2, 4}) {
                double energy = Strike.energy(power);
                var hit = Strike.bolt(element, power, energy, 16, body);
                var matter = vectorregnum.core.physics.ThrownMatter.of(element, power, energy);
                text.append(power == 1 ? "" : " / ").append(String.format(java.util.Locale.ROOT, "%.1f", hit.points()));
                if (hit.lingering() > 0) text.append(String.format(java.util.Locale.ROOT, " +%.1f", hit.lingering() / Strike.HEALTH));
                if (hit.speed() > 0) text.append(String.format(java.util.Locale.ROOT, " push %.2f", hit.speed()));
                if (matter != null) text.append(String.format(java.util.Locale.ROOT, " %.1f s", 16 / matter.speed() / 20));
            }
        }
        return text.append("\n\nEarth, water, ice and wood collide with a body and go on together with it: the heavier what is thrown, the more it pushes and the less it hurts. Fire and air are too thin to push, and half goes past. A discharge heats the air on its way: 16 blocks take half. A body throws back two fifths of light. Sound spreads. Raw mana flows as easily past a body as into it. Void, space, dark and time do not strike, see Combat / elements that change a place. Ice where it grows, as in a nova, is only cold.").toString();
    }

    /** Describes settled effects, including limits not expressible in the authored sigils. */
    private static String libraryEffect(SpellDefinition spell) {
        return switch (spell.id()) {
            case "ember_lance" -> "Aim directly at a visible living target along the loaded look ray. "
                    + "Burning gas flies there and can be dodged. Half of it goes past the body, half of the rest hurts at once and the other half burns on it. "
                    + "No visible target means refusal; a protected target is not damaged. See Combat / the strike law.";
            case "chain_ice" -> "Shares its cold among up to %s nearest hostile monsters: half hurts, half slows "
                    .formatted(libraryNumber(spell, LibraryOpcode.REPEAT_BOUNDED, "count"))
                    + "in the caster-centered %s-block search. The apparent target origin does not move this search off the caster. "
                    .formatted(libraryNumber(spell, LibraryOpcode.SELECT_NEARBY_ENTITIES, "radius"))
                    + "The hold it pays for is 160 ticks for one body and is shared too. No eligible hostile means refusal; the count caps targets, not repeated damage.";
            case "gravity_slam" -> "One downward impulse and one hit, both shared by the permitted nearby hostile monsters, "
                    + "in the caster-centered %s-block search. No ongoing gravity field; "
                    .formatted(libraryNumber(spell, LibraryOpcode.SELECT_NEARBY_ENTITIES, "radius"))
                    + "if targets disappear or all selected targets are protected, it cannot apply.";
            case "fireball" -> "Aim at a visible living impact target. The fire flies there and then bursts. Its energy is shared by up to %s eligible living targets within a ball of %s blocks, which also pushes them outward. "
                    .formatted(libraryNumber(spell, LibraryOpcode.SET_TARGET_LIMIT, "count"),
                            libraryNumber(spell, LibraryOpcode.SET_RADIUS, "blocks"))
                    + "Each gets less the farther off it stands. It is not hostile-only; PvP and team rules still apply. "
                    + "It breaks no blocks and lights none. A lost or fully protected impact refuses.";
            case "storm_arc" -> "One immediate discharge shared by up to %s nearby permitted hostile monsters "
                    .formatted(libraryNumber(spell, LibraryOpcode.SET_TARGET_LIMIT, "count"))
                    + "in a %s-block search around the caster. Air takes more of it the farther a body is. It strikes no blocks and starts no fire. "
                    .formatted(libraryNumber(spell, LibraryOpcode.SELECT_NEARBY_ENTITIES, "radius"))
                    + "No usable hostile target means no hit.";
            case "tidal_prison" -> "Brakes bodies along the ground, %s ticks for one body and that much shorter for each more, to up to %s nearby permitted hostile monsters "
                    .formatted(libraryNumber(spell, LibraryOpcode.SET_DURATION, "ticks"),
                            libraryNumber(spell, LibraryOpcode.SET_TARGET_LIMIT, "count"))
                    + "in a %s-block search around the caster. It deals no damage, places no water and makes no cage. "
                    .formatted(libraryNumber(spell, LibraryOpcode.SELECT_NEARBY_ENTITIES, "radius"))
                    + "No usable hostile target means no status is applied.";
            case "aegis_shell", "stone_aegis" -> "Holds a pool of energy around the caster for %s ticks. At power %s it soaks up %.1f health, the same mana for the same harm as in an attack. "
                    .formatted(libraryNumber(spell, LibraryOpcode.SET_DURATION, "ticks"), libraryNumber(spell, LibraryOpcode.SET_MAGNITUDE, "power"),
                            Strike.energy(Double.parseDouble(libraryNumber(spell, LibraryOpcode.SET_MAGNITUDE, "power").toString())) / Strike.HEALTH)
                    + "It is gone when that is used up or the time is over. A second one adds to what is left. It is not a shared shield, places no blocks and stops no projectiles. "
                    + "No external target is required; the normal paid cast still has to be admitted.";
            case "kinetic_ward" -> "One outward impulse shared by the permitted nearby hostile monsters in a %s-block search. "
                    .formatted(libraryNumber(spell, LibraryOpcode.SELECT_NEARBY_ENTITIES, "radius"))
                    + "The %s-tick duration setting is not a repeating push field. No usable hostile means no impulse."
                    .formatted(libraryNumber(spell, LibraryOpcode.SET_DURATION, "ticks"));
            case "vector_step" -> "One impulse on the caster in the current look direction, with an upward component. "
                    + "You pay for the motion it gives you. No target block is required. This is normal movement, not teleportation through walls or a lasting speed effect.";
            case "featherfall" -> "Thickens the air around the caster for %s ticks. It brakes a fall to about half a block a tick, but needs a few blocks of way to do it. No external target is needed. "
                    .formatted(libraryNumber(spell, LibraryOpcode.SET_DURATION, "ticks"))
                    + "Use before landing; it does not retroactively heal fall damage or grant flight.";
            case "teleport" -> "Aim at a visible loaded block. The caster moves into the cell outside its struck face; "
                    + "motion and accumulated fall distance clear. The destination needs a loaded, permitted, collision-free body space "
                    + "inside build height and the world border. Quote at the intended aim; a change that exceeds the reserved spatial cost is refused.";
            case "mage_light" -> "Aim at a visible loaded block. A temporary vector_regnum:mage_light lamp can occupy the empty, permitted cell "
                    + "outside the struck face for %s ticks. You pay for the light it gives: power 1 is a full lamp at 2 mana a second, and less power is dimmer and cheaper. If that cell is occupied or protected, no lamp appears; "
                    .formatted(libraryNumber(spell, LibraryOpcode.SET_DURATION, "ticks"))
                    + "that is not permission to overwrite it or a guarantee of a refund.";
            case "excavate" -> "Aim at a visible loaded block. The safe template starts at the hit and checks a cube extending one "
                    + "block in each direction, dropping eligible blocks. Each takes 2.56 mana for a point of hardness, nearest first, until the energy runs out. It skips unloaded or protected cells, "
                    + "unbreakable blocks and all block entities; it does not require or guarantee breaking every cell.";
            case "stoneweave" -> "Changes one visible target to ordinary stone. It takes the energy that holds the old block together and the energy that binds the new one, 2.56 mana for a point of hardness. Air, unbreakable blocks, block entities and protected "
                    + "cells are not replaced. This is a replacement of existing material, not creation of permanent stone out of air.";
            case "life_sense" -> "Private outlines, for five seconds, around visible, permitted living actors within %s blocks. "
                    .formatted(libraryNumber(spell, LibraryOpcode.SELECT_NEARBY_ENTITIES, "radius"))
                    + "Only up to 16 selected actors are checked; the caster gets no marker. Invisible actors, spectators, unloaded sightlines and actors behind a solid obstruction are omitted. "
                    + "Server policy still governs visibility; it does not reveal names or apply a status.";
            case "ore_resonance" -> "Private outlines, for five seconds, around the nearest 32 world-border and spawn-protection-permitted tagged ores in a loaded cube "
                    + "extending %s blocks from the caster in each direction. Unlike Life Sense, it shows through walls. "
                    .formatted(libraryNumber(spell, LibraryOpcode.SET_RADIUS, "blocks"))
                    + "It skips unloaded or protected cells, neither mines ores nor exposes inventories, and can return no marks.";
            case "sentry_pulse" -> "One arcane hit shared by up to %s nearby permitted hostile monsters "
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
                    + "%s-strength vector_regnum:oracle_signal block in one empty, permitted horizontal neighbor for %s ticks "
                    .formatted(libraryNumber(spell, LibraryOpcode.EMIT_REDSTONE, "strength"), OracleSignalBlock.LIFETIME_TICKS)
                    + "(or the spell's duration if longer), cleaned up by its scheduled tick and PersistentEffectService ledger. "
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
                    + "path throughput, endpoint capacity and its work: one mana for every four heat asked for. "
                    + "The wider the gap, the less that work moves. The work ends up as heat in the sink. See Refrigeration and phase changes.";
            case INSULATE -> "Hold the focus against ambient drift and passive diffusion until the later of the "
                    + "existing deadline and now plus the supplied ticks. Explicit transfers and water "
                    + "reactions still apply. See Thermal containment.";
            case BELOW -> "Compare the current focus heat strictly below the parameter; equality fails. "
                    + "Failed conditions skip exactly the next energy step. A relay can still pay its full "
                    + "quote at equilibrium. See Room heat and control.";
            case RADIATE -> "Debit surplus heat above ambient 256 only, with at most 120 output units in one cast. "
                    + "The empty space in front of the aimed face, or above a relay or tablet, lights up for ten ticks per unit, never the end of a route. Collimate can redirect "
                    + "this output instead. See Energy outputs and feedback.";
            case COUNTERFIELD -> "Aim at an eligible solid support within five blocks. Use only this sigil "
                    + "and Execute in one newly paid personal cast. The radius-two protection stays centered where "
                    + "you cast it and ends if you leave, disconnect, lose permission, or the support changes. "
                    + "One field per wearer, 32 total, 1–100 ticks. Its prepaid momentum pool is 0.08 per tick "
                    + "requested; at most half of an admitted incoming shaped force and 0.16 total per tick "
                    + "can be absorbed. Base price: 16 mana plus 2 per requested tick. The requested ticks set how long it lasts, not the wind-up. The unused share spills as loose mana when it ends. It needs Survival mode and a caster who neither rides nor carries anyone. It never targets another body, refunds the source, or resists ordinary knocks. "
                    + "See Field geometry.";
            case PULSE -> "Use once, unconditional directly before Execute, with straight-line thermal "
                    + "preparation only. The integer 1–40 requests maximum powered ticks; each active tick "
                    + "takes 0.1 of work from the heat above ambient 256, and hot blocks hold more work. Heat 40 from ambient with Pulse 10 uses nine of it for "
                    + "ten ticks of redstone strength 15 via a temporary vector_regnum:oracle_signal block on the selected solid face's empty loaded neighbor. "
                    + "The heat pays for the signal, so its time costs nothing more. Below about eight "
                    + "surplus heat the cast makes no signal and pays the normal base quote. A denied, "
                    + "occupied or unloaded powered outlet refunds the cast before spending heat. "
                    + "Bare, book, scroll and personally funded ritual only. No installed, pooled, "
                    + "automatic or uncharged release; no extra mana or heat is produced. "
                    + "See Energy outputs and feedback.";
            case LIFT -> "Debit up to 60 surplus heat units per cast. The hotter the block, the "
                    + "longer it lifts the caster; an installed lift needs the owner within two blocks. Existing lift "
                    + "does not stack. See Energy outputs and feedback.";
            case BODY -> "Pick one living body before motion: 1 yourself (default), 2 first eligible visible "
                    + "living target, 3 nearest eligible living body above the focus or installation, "
                    + "4 nobody, for a shaped Thrust that only moves mana. "
                    + "Installed selection accepts 1, 3 and 4. See Motion / choosing a body.";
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
            case CAPTURE -> "Brake by this percentage and return all of the lost kinetic energy "
                    + "to the focus as heat, rounding down and losing overflow. Adds one base mana per "
                    + "started 20 percent. See Motion / recovering a fall.";
            case DRIVE -> "Spend up to the supplied amount of surplus focus heat to add directional momentum. "
                    + "Momentum is capped at 1.5; available heat and work limit actual motion, and "
                    + "unused allowance stays stored. See Motion / recovering a fall.";
            case THRUST -> "End the motion sequence with sustained directional momentum of up to 0.08 each "
                    + "tick for the specified duration. Reserve three work units per tick, plus normal "
                    + "control costs. A shaped field first pulses the following tick. "
                    + "It also pushes loose mana: pull gathers it at the anchor, repel clears it. "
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
                    + "256/264/262/308 after 4 of pump work, and loses 2 heat. Without Exposed Link the "
                    + "same path gives 256/264/263/309 and loses no heat to ambient. This is loss, not transit delay. "
                    + "See Thermal containment.";
            case PRESS -> "Use alone with Execute, on the aimed block or the one under a device. Work up to the block's "
                    + "toughness only makes it ring and becomes heat in it. More pulls bonds apart at 2.56 mana a point of "
                    + "hardness, and that damage stays. What is left when the block breaks, or cannot act, comes loose. "
                    + "See Materials / strain and cracks.";
            case CURRENT -> "Turn this much mana into a current through the aimed solid block, one for one. It takes every way "
                    + "to the ground at once and leaves heat, harm or a redstone signal in what it passes. With no way to the "
                    + "ground all of it comes loose. The last energy step, without a condition. See Materials / electric current.";
            case JET -> "Send this much mana out bare, one for one. It shines, and drags along what stands in it. Packed "
                    + "tightly it also throws sparks and in the end bends space. Alone it follows your aim, or goes up from "
                    + "a placed circle. One Axis from 1 to 7 may come before it. Cut into the ground at a great size with "
                    + "/vectorregnum circle carve, it sends off all that is poured into its rim. See Materials / great carvings.";
            case DYNAMO -> "Let up to this much surplus heat of the aimed solid block drive a current, as with Drive and Lift: "
                    + "hotter blocks give more work for the same heat, and the rest runs down to the surroundings. Uses no heat "
                    + "when there is no way to the ground. The last energy step, without a condition. See Materials / electric current.";
            case TEMPO -> "Third of the four steps Anchor, Field Radius, Tempo and Last. Sets the rate of time in the sphere, from "
                    + "25 to 400 percent. 100 is ordinary time and costs nothing to hold. Bodies keep their own speed and energy, "
                    + "and only get fewer or more moments. See Materials / local time.";
            case LAST -> "Ends a time field and says for how many ticks it holds, up to 1200. It carries the price of the "
                    + "whole field, which goes with volume, time and the square of how far the rate is from ordinary. "
                    + "Mana for time that was not used comes loose. See Materials / local time.";
            case MANA_COUPLING -> "Use mode 1 followed by Heat, a single explicit cardinal Link, Conduct and Execute in a "
                    + "newly paid bare cast. Other operations and branches are outside this trial. "
                    + "Coupling itself costs one base mana, and the original Heat amount remains priced; the authorized Middle current changes only conversion waste. "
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
                + "Conduits have separate transport tiers. Copper counts in every form: cut, chiseled, weathered or waxed. "
                + "Logs and planks are wood. Wool, snow blocks and hay hold still air and hardly pass heat. Other solids "
                + "count as stone. The block tags vector_regnum:made_of/copper, gold, iron, diamond, netherite, obsidian, "
                + "wood and wool decide this, so a data pack can add blocks from other mods.\n");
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
                K opens the last available Ponder trace, V opens the circle editor, O opens visual settings, J toggles trained field sight and G toggles the view of worn Mana Goggles by default. All are remappable. Fainter or absent optional flashes are not weaker spells. Distance, visual quality and accessibility adjust rendering without changing server authority or actual costs.

                Truth cues remain in supported quality modes; decorative motion, screen and particle layers can be reduced. Distance presets are %s, with ordinary full-range selection bounded at %.0f blocks. Authored presentation uses curated cues, never submitted shader programs. Cue families: %s. Authoritative trace families: %s.

                Distinguish the commitment telegraph, moving execution cue and terminal aftermath before diagnosing a cast. Compare baseline and reduced motion modes in daylight and darkness. Raw observer coordinates or target identities are not supplied by a private Recording Crystal or beginner Thaumometer. Veil can draw additional motifs; the vanilla backend still uses bounded fallback cues.
                """.formatted(enumNames(PresentationLod.values()), PresentationLod.MAXIMUM_DISTANCE,
                enumNames(PresentationCueKind.values()), enumNames(PresentationTraceKind.values()))));
        pages.add(new Page("Admin access / migration and recovery", """
                The Master Book is a per-page server response, not an inventory item. There is no craftable, lootable, transferable or ordinary client-synced copy. Use /vectorregnum master as a connected operator at level 2 or higher. Both the command source and the actual player must hold that permission. A cached command context cannot authorize a newly denied page. Deop closes the normal client screen; it cannot recall content already seen.

                Player data schema %d. On login, legacy Frost becomes Ice in both the permanent natural element and the mutable channel. Check each field separately. They can differ. Compare valid mana, capacity, linked dimension and source position with a backup. Finite mana is limited to the range from zero to the stored capacity. Nonfinite mana resets to zero. An invalid dimension clears the source link.

                A capacity shard used to add 100 and now adds %d. Data from before schema 4 is raised once to match: the first login multiplies the stored capacity by three and leaves the mana as it is. The schema number then keeps it from happening again. Capacity that /vectorregnum mana refill gave is tripled too, because nothing tells it apart. Capacity has no limit in play. The bound of %,.0f only catches damaged saves.

                New players get two short Field Notes pages and a starter Firebolt Sigil Tome (vector_regnum:sigil_tome, non-craftable; operators can grant one with /vectorregnum give_tome). The saved receipt prevents replacements even if both are discarded. Existing manuals stay in place. /vectorregnum guide gives a copy of %s and updates the manual receipt. None of these items grants admin access.

                Old progression_unlocks attachments decode a string list, keep recognized identifiers once in canonical order and ignore unknown identifiers. No retained value authorizes a spell, guide page, casting modifier or integration event. Do not remove mana, affinity, draft or artifact data to fix a legacy flag.

                When a cast will not start, check the draft, terminal, live permissions, loaded target, available mana plus first upkeep, staged items and whether another cast is active. When it starts but does not complete, inspect the last trace and /vectorregnum effect status before retrying. An unloaded or denied world action is not a spell fault.
                """.formatted(PlayerDataMigration.CURRENT_SCHEMA, vectorregnum.neoforge.progression.ManaDrawRules.CAPACITY_PER_SHARD,
                vectorregnum.neoforge.ManaData.MAX_CAPACITY, TutorialGuide.FIELD_MANUAL_TITLE)));
        var defaults = AutomationRule.risingEdge();
        pages.add(new Page("Automation / relays and adapter channels", """
                Place and program a relay with an authored draft using /vectorregnum automation program. Configure with /vectorregnum automation rule; inspect the last recorded dispatch with /vectorregnum automation inspect. /vectorregnum automation trigger is the owner's remote request. It does not need a redstone edge, but obeys the relay cooldown. Both redstone and remote requests bind to the exact loaded relay and its live program. A replacement at the same coordinates with identical blocks or data is not the same controller. Reprogramming, changing the rule or loading the device again invalidates the old live generation.

                A stale local request that is still queued is dropped without charging mana, firing, or writing its frame or outcome to the replacement. Queue acceptance and cooldown are not proof of payment or a successful cast. Without a linked source, the owner must be online, alive, not a spectator, in the same dimension and permitted at the relay. If authority changes during paid wind-up, the cast stops and refunds its reservation. A cancelled old generation cannot write status to the replacement. A settled sustained force stops giving future pulses when authority is lost: it does not undo past movement or trigger a retroactive refund.

                A linked crystal or reservoir pays for every cast, whether or not the owner is online. Link one with /vectorregnum automation link <relay> <target>, or crouch and use the relay with empty hands and then the target. The target must be within the linking player's reach. Draw loses mana with squared distance and channel mismatch, and stops near ten blocks. One spell can take at most %,.0f mana through a relay, with its upkeep. Unspent mana stays in the relay; breaking the relay spills it. The cast uses the owner's operator level, team, PvP and spawn-protection standing as last seen, but its own rate limits. It acts upward from the relay. Spells that move, ward or push their caster need the owner present, who then pays.

                A relay can cast a spellbook kept in a container, a placed tablet or engraving, or a spellbook its owner carries while online. It reads that exact item when it fires and never uses it up. Use a spellbook on the relay to link the one you carry. A link you have started waits a minute for its target. Scrolls cannot be linked. Program, link and unlink are for the owner or a level-2 operator; anyone can break the block.

                Modes: %s. Threshold is 1 through 15, cooldown 1 through %,d ticks. A new program uses %s, threshold %d, cooldown %d. Queue defaults: %d globally, %d per owner, %d dispatches per tick. A refund frees the active-cast slot; it does not rewind an accepted relay cooldown or the caster's rolling start count. The comparator reports power from the last recorded input frame, not cast success.

                The server runs %d casts at once and starts %d in %d ticks. One caster gets %d and %d of those. Relays with their own source may fill %d and %d of those, and one owner's relays %d, so there is always room to cast by hand. A relay that finds no room keeps its place in the queue and fires when a slot frees. Relays behind it that do have room go first.

                A click and /vectorregnum automation inspect use the same diagnostics check. Only the live same-dimension configured owner or a current level-2 operator can read the status and bridge frame, subject to the exact loaded device and spawn protection. Click uses normal reach; an explicit command can inspect a loaded relay farther away, without loading its chunk or choosing a console fallback player. Other eligible readers get only "Automation relay diagnostics are private". A permitted ownerless relay with no data may show its fixed setup hint. Public comparator output does not reveal the diagnostic frame.

                The bounded data frame exposes redstone.power and thermal.heat when the support is loaded. At most %d extension bridges and %d channels total; an invalid/throwing extension cannot publish arbitrary data or block other bridges. Trigger origins: %s. An external data frame names an owner and endpoint; at dequeue it targets the current loaded program, not a past relay generation. The specified owner must match that configured relay before any status is written. The actual owner, permissions and cooldown still control activation. The external message itself is not authority to cast.
                """.formatted(vectorregnum.neoforge.automation.RelayOperator.PURSE, enumNames(AutomationRule.TriggerMode.values()), AutomationRule.MAX_COOLDOWN_TICKS,
                defaults.mode(), defaults.threshold(), defaults.cooldownTicks(), AutomationScheduler.DEFAULT_GLOBAL_PENDING,
                AutomationScheduler.DEFAULT_OWNER_PENDING, AutomationScheduler.DEFAULT_PER_TICK,
                CastAbuseGuard.MAX_ACTIVE_GLOBAL, CastAbuseGuard.MAX_STARTS_GLOBAL_PER_WINDOW, CastAbuseGuard.WINDOW_TICKS,
                CastAbuseGuard.MAX_ACTIVE_PER_PLAYER, CastAbuseGuard.MAX_STARTS_PER_WINDOW,
                CastAbuseGuard.MAX_ACTIVE_DEVICES, CastAbuseGuard.MAX_DEVICE_STARTS_PER_WINDOW, CastAbuseGuard.MAX_ACTIVE_DEVICES_PER_OWNER,
                AutomationDataBridges.MAX_BRIDGES, AutomationDataFrame.MAX_CHANNELS,
                enumNames(vectorregnum.core.automation.AutomationInvocation.TriggerCause.values()))));
        pages.add(new Page("Rituals / roles, commitment and recovery", """
                Solo circle rituals need staged quartz and use the circle ritual path. Group rituals use /vectorregnum ritual, with explicit invitations, participant commitments and leader start. SPLIT shares reserved costs for one execution; REPLICATE makes a cast for each included participant. Check /vectorregnum ritual status before spending or replacing a draft. Invitations alone do not authorize a payment. Loss of eligibility or a policy cancellation refunds actual committed resources; success and genuine spell faults settle them. A group needs at least two participants, and an approval lasts five minutes. Use a new ceremony after a terminal state.

                Modes: %s. Ritual states: %s. Participant states: %s. Up to %d participants and %d active rituals per leader; title up to %d characters, encoded draft up to %,d characters, and %d reagent units per commitment. One participant can commit at most %,.0f mana and as much again for upkeep. SPLIT also accepts heat, light, motion and one jump, because one execution settles every share at once. The leader aims and is the one who moves. An opening that is held is open to everyone, whoever paid for it. Creating the ritual names the price of one cast, for a jump from where the leader stands and aims. If the leader has no clear landing at the start, or stands too far away for the approved sum, nothing is cancelled and they can try again. A jump blocked after the start spills everyone's mana around the leader, and offerings, reagents and upkeep go back. REPLICATE refuses all of this: a copy's heat could not be taken back when another copy fails. Pulse, Counterfield and Mana Coupling stay personal. A contributor who leaves after the start still pays.

                Player escrow records and the world ritual ledger are reconciled across restart. Read status rather than granting duplicate resources after a disconnect or failure.
                """.formatted(enumNames(CooperativeRitual.Mode.values()), enumNames(CooperativeRitual.State.values()),
                enumNames(CooperativeRitual.ParticipantStatus.values()), CooperativeRitual.MAX_PARTICIPANTS,
                CooperativeRitual.MAX_ACTIVE_PER_LEADER, CooperativeRitual.MAX_TITLE_LENGTH,
                CooperativeRitual.MAX_PAYLOAD_LENGTH, CooperativeRitual.MAX_COMMITMENT_REAGENTS, CooperativeRitual.MAX_COMMITMENT_MANA)));
        pages.add(new Page("Materials / sealed walls", """
                Blocks in the tag vector_regnum:mana_sealed shut loose mana out: obsidian, crying obsidian, reinforced deepslate, bedrock and a Resonant Vault. A sealed wall holds a difference in mana a block between its two sides. Each block of obsidian in a straight line through it adds %1$.0f. Diamond in that line adds %2$.0f and netherite %3$.0f, though neither ever shuts by itself: a wall needs one sealed layer.

                Past that limit the excess seeps straight through, one mana a second for each mana a block of excess, divided by the blocks between the two sides. Nothing stays in the wall, and it shuts again at the same limit. Far above the limit the wall itself cracks, see Materials / strain and cracks. Seepage shows as motes and a low hum where it comes out. The regional ley current never crosses a sealed wall.

                Heat divides a block's part by heat / 256, and cold raises it up to four times. A dense ball warms the wall beside it and so weakens it. Blocks in the tag vector_regnum:mana_unyielding (bedrock, reinforced deepslate, a Resonant Vault) and any line of more than %4$d such blocks never give way.

                Between whole cubes the pressure is the difference in their stock divided by 512, so an ordinary dam beside a few thousand mana holds. A paid pull can reach 35 to 100 mana in one block. Use a Resonance Lens on a sealed block to read the limit of its wall and what presses on it now.
                """.formatted(Energy.Material.OBSIDIAN.strength, Energy.Material.DIAMOND.strength, Energy.Material.NETHERITE.strength,
                vectorregnum.core.physics.ManaSeam.MAX_BLOCKS)));
        pages.add(new Page("Materials / strain and cracks", """
                A load strains a block, and a block takes up strain like a spring until it reaches its toughness. Within that it comes back unharmed when the load goes. What is beyond pulls bonds apart. That damage stays and adds up, shows as the ordinary cracks from 5%% on, and at 100%% the block breaks and drops what mining would drop. Pulling all bonds of a block apart takes 2.56 mana for each point of its hardness, the same for heat, mana, blows and Excavate, and the load pays for it.

                Toughness in mana, and the stress in mana a block that a sound block bears: %s. Untagged blocks count as stone. A cracked block is less tough.

                Heat strains a block by the part of a difference in heat that lies inside it. Dry blocks touch in few places, so sound stone never cracks against dry company. Water takes heat faster than stone brings it up: stone beside water, or under rain, cracks from about 720 heat. Iron survives any quench while it is sound, and no heat passes through obsidian, so heat never strains it. Metal near its melting point heals.

                Mana behind a sealed wall strains each block of the line by its part of the wall. VM_PRESS puts work into one block directly. A creature that magic drives into the ground faster than falling makes it puts half of the difference into itself and half into the blocks below.

                A load of yours may crack what your spells may change. A load that belongs to nobody follows the mobGriefing rule and leaves claims alone. Blocks with something inside, such as chests, are never strained. A dimension remembers %,d damaged blocks. Beyond that the least damaged one heals.
                """.formatted(java.util.Arrays.stream(Energy.Material.values()).filter(vectorregnum.core.physics.BlockStress::bears)
                        .map(m -> m.name().toLowerCase(java.util.Locale.ROOT) + " %.0f and %.0f".formatted(
                                vectorregnum.core.physics.BlockStress.toughness(m, 0), vectorregnum.core.physics.BlockStress.limit(m, 0)))
                        .collect(java.util.stream.Collectors.joining(", ")), vectorregnum.neoforge.BlockStrain.LIMIT)));
        pages.add(new Page("Materials / electric current", """
                VM_CURRENT, VM_DYNAMO, a lightning strike of a spell and a thunderbolt follow one law. The current goes through everything connected that conducts, down to the ground, and takes every way at once. A way that lets twice as much through gets twice the current. Each part keeps the square of its current times its resistance: as heat in a block, as harm in a body, or as a signal in redstone. The shares add up to all of the mana. What finds no way or no room comes loose.

                What a whole block passes at natural heat: %s. Water passes %.0f. Damp soil, and soil in the rain, passes more, and hot metal less. A thin part such as a rod or a bar passes less, by the share of a block that it fills. Soil and natural rock are the ground, and so is water that goes on out of reach.

                A body is a way beside the block it touches, through half a block of it. So dry wood shields whoever stands on it, thick metal leaves them almost nothing, and in a pond everybody gets a part, most of it near the source. Whoever is struck by lightning in water or on metal passes some of it on. A copper line into damp soil draws most of a current away.

                Redstone dust, lamps, repeaters and comparators turn their part into a signal of up to 15 for five seconds. One current reaches at most %d blocks, %d bodies and %d signals, the best ways first. Blocks and bodies your spells may not touch are left out.

                Try VM_HEAT 200 on a copper block that stands on dirt, then VM_DYNAMO 200 in a second cast. A lamp between the copper and the dirt lights.
                """.formatted(java.util.Arrays.stream(vectorregnum.core.physics.Conductance.Kind.values())
                        .map(k -> k.name().toLowerCase(java.util.Locale.ROOT) + " " + java.math.BigDecimal.valueOf(k.at(Energy.AMBIENT, false)).stripTrailingZeros().toPlainString())
                        .collect(java.util.stream.Collectors.joining(", ")), vectorregnum.core.physics.Conductance.WATER,
                vectorregnum.core.physics.Circuit.MAX_PARTS, vectorregnum.neoforge.ElectricCurrent.MAX_BODIES, vectorregnum.neoforge.ElectricCurrent.MAX_SIGNALS)));
        pages.add(new Page("Materials / great carvings", """
                A circle placed on the ground can be cut into it at any size from %d to %d blocks around the middle. Aim at an engraved circle that holds a spell and use /vectorregnum circle carve with the radius. Cutting takes an eighth of the bonds in every block a line runs through. The grooves lie in the tops of the blocks beneath the circle, and sand or gravel may cover them. A circle twice as large lets twice as much mana through its rim, for any spell, at half the resistance. Where the ground under a line is gone, one part in 32 escapes at each gap.

                VM_AXIS 2, VM_JET 1, EXECUTE only tells mana which way to go. Touch the rim of such a carving with anything but a block in your hand. That opens it, and touching it again or walking away shuts it. Every mana store that touches the rim empties through it, the faster the fuller it is, and you give what your hand can carry. A wide carving takes a while to open fully.

                The rest is what much mana does by itself. It drags along whatever stands in it, first the sand on the grooves. Flowing one way it draws together, and dense mana burns: half light, half heat. From about %.0f mana in a block it strips charges off and throws bolts, and near %.0f it bends space, which draws in all around it. Mana of one channel does this best. Mixed mana acts as if it were thinner. All of it comes out of what was poured in, and what is left comes loose far above. You are not spared if you stand in it.
                """.formatted(vectorregnum.core.casting.Carving.LEAST, vectorregnum.core.casting.Carving.MOST,
                vectorregnum.core.physics.ManaCascade.CHARGE, vectorregnum.core.physics.ManaCascade.SPACE)));
        pages.add(new Page("Materials / local time", """
                VM_ANCHOR 1, VM_FIELD_RADIUS 3, VM_TEMPO 50, VM_LAST 200, EXECUTE holds a sphere of three blocks at half the ordinary rate for ten seconds. Exactly these four energy steps in this order, and no other.

                Holding it takes %1$.4f mana a tick for each block of volume, times the square of the natural logarithm of the rate. So twice as fast costs what half as fast costs. Radius 3 at 25 percent for 200 ticks costs %2$.1f. The mana comes loose in the field as it works, and what is left at an early end comes loose at the caster or device. The field is full inside and fades over its last block. Where fields overlap their rates multiply, so opposite ones cancel, but together they reach no further than the work paid for, and never below 25 or above 400 percent.

                Creatures, arrows, dropped items, furnaces, brewing stands, campfires and plants inside get fewer or more of their own ticks. Nothing about them changes otherwise: a furnace burns its fuel just as much faster as it smelts. Players walk, strike, dig, fall and jump at the rate. Mana stores, conduits, heat, hoppers and spawners keep the time of the world.

                The caster stays within 24 blocks. Up to %3$d fields for each caster and %4$d in a dimension, and %5$d bodies and %6$d blocks a tick. Beyond that they keep ordinary time. The rules that protect players, animals and ground from spells count here too. No field survives a restart.
                """.formatted(vectorregnum.core.physics.LocalTime.PER_BLOCK, vectorregnum.core.physics.LocalTime.price(3, 25, 200),
                vectorregnum.neoforge.TimeField.MAX_PER_OWNER, vectorregnum.neoforge.TimeField.MAX_PER_WORLD,
                vectorregnum.neoforge.TimeField.MAX_BODIES, vectorregnum.neoforge.TimeField.MAX_BLOCKS)));
        pages.add(new Page("Materials / wardrobe", """
                Three sets of wizard clothes, each with a staff. The clothes change how a player looks and nothing else: no protection, no damage, no mana and no wear. Cloth does nothing to mana, so there is nothing for a benefit to come from. The staffs are plain wood, and staff casters can cast through them. See Casting / finger, hand, staff and orb. They are sewn from wool and one keepsake: blue wool and lapis lazuli for Starfall, green wool and a moss block for Rootbound, red wool and orange stained glass for Emberglass. Two sticks and the same keepsake make the staff.

                Starfall: vector_regnum:starfall_hat, vector_regnum:starfall_robe, vector_regnum:starfall_skirts, vector_regnum:starfall_boots, vector_regnum:starfall_staff.
                Rootbound: vector_regnum:rootbound_hat, vector_regnum:rootbound_robe, vector_regnum:rootbound_skirts, vector_regnum:rootbound_boots, vector_regnum:rootbound_staff.
                Emberglass: vector_regnum:emberglass_hat, vector_regnum:emberglass_robe, vector_regnum:emberglass_skirts, vector_regnum:emberglass_boots, vector_regnum:emberglass_staff.

                Whoever holds a staff, also an Alloy Staff, raises it while a spell of theirs runs and for a second after."""));
        pages.add(new Page("Materials / alloys", """
                Drop 2 to %1$d copper, gold, iron or netherite ingots onto one solid block, in any mix, and heat that block with a spell. They melt into one alloy (vector_regnum:alloy_ingot) when the block has the mix's melting heat and %2$d more per ingot, which the melting takes and freezing gives back. Meanwhile the lump stays at its melting heat, part liquid and part solid. The metal has to be warmed as well: nine ingots take as much heat as a whole block. A block holds at most 1024 heat, so from cold it melts 6 ingots of copper or gold at once, or 2 of iron. Netherite has to be warmed first, and so does a bigger heap. Ingots left on a hot block warm up with it. Every drop there has to be the caster's own, and more than eight entities on the block stop it. Alloys can be melted again, also with more ingots. Mana inside them then escapes.

                Copper and gold melt at 640, iron at 832 and netherite at 960. A mix melts at the average for its shares, less 384 times u, where u is the chance that two atoms picked at random differ, halved: 1/4 for an even mix of two.

                Hot metal shares its heat with everything around it. Most goes into the block it lies on, as fast as that block conducts, and into water, which quenches it in seconds. Air takes far less: about half of that rises, the rest leaves mostly to the sides. The blocks around it warm by what the metal loses. A small lump cools much sooner than a big one. Ingots you pick up take their heat along and go on cooling in your pack. If a hopper or a fire takes them, their heat stays where they lay. From about 450 heat metal glows dull red, and bright orange when it melts. While it is hot its atoms sort themselves and its stress fades, in about 20 seconds just below melting and twice as slowly for every 48 heat less. They only sort fully where the shares fit four places to a cell, such as 3 to 1 or 1 to 1. Quenching keeps the disorder and the stress. Warming a quenched alloy for a short while tempers it.

                Resistance to mana is the average of the metals' own, plus 8 u times the unsorted part, plus half the stress. Openness is 1 divided by that: gold 1, copper 0.75, iron 0.25, netherite 0.125. Heat follows the same rule. Strength is the average of copper 1, gold 0.5, iron 2 and netherite 4, plus 3 times the square root of u. Hardness adds 2 times the stress. Toughness is strength less 70%% of it at full stress. Hold a Resonance Lens in one hand and use the alloy in the other to read all four.

                Metal that sorts itself in dense mana weaves some into its grain. The grain moves toward d / (d + 16) for d mana a block around it, at the same rate as the sorting, and a full one keeps 8 mana an ingot. A grain g cuts scatter, stress and leaks by g, divides what resistance is left by 1 + g, and raises strength by g / 2 and room for mana by g. Kept hot without mana it lets go again, and melting undoes it. Crouch and hold use to pour in your own mana. Metal that sorts itself while full of one person's mana sets for that person: at a full bond it lets half of what it held back pass for them and three quarters less for anybody else. Someone else's mana undoes it the same way.

                To enrich a lump, let it cool below melting, then pull loose mana together around it, again and again. A pull makes no mana, so work where some is left, as after a jump, and out of a strong current. Read the plate with a Resonance Lens before each pull: the pull warms it at first, and a lump that melts forgets its mana.

                An alloy holds 25 mana an ingot. Use it on a mana crystal to take one charge of 100; what does not fit escapes. Hold use to draw its mana, 4 a second per ingot times openness. A quarter of what it resists stays behind as heat in the metal. It leaks like a vial, by 2%% times openness a minute. So an open core gives its mana fast and loses it fast.
                """.formatted(vectorregnum.core.physics.Alloy.MAX_INGOTS, vectorregnum.core.physics.Alloy.MELTING)));
        pages.add(new Page("Materials / alloy tools", """
                An alloy goes on a handle by crafting: one lump and two sticks for an Alloy Staff (vector_regnum:alloy_staff) or a Smith's Hammer (vector_regnum:smith_hammer), a lump of 8 ingots or more with two sticks and two leather for a Goliath Maul (vector_regnum:goliath_maul). Molten metal does not stay on a handle.

                The head is still that lump, with its mana, grain and bond, and does all that a lump does. Hold use to draw its mana, crouch to pour yours in, charge it at a crystal, warm it in dense mana. A staff is also a store in the hand: an open metal gives fast and leaks fast, and a bound one lets its owner draw more. Staff casters send their spells through it.

                A hammer hits as hard as its metal is hard: 3 damage plus the hardness, 1.2 times a second. A maul has 5 plus the hardness, 0.8 times a second. Hardness above 5 adds nothing. Either lasts 125 strikes for each unit of toughness. So a quenched head hits harder and cracks much sooner than the same metal left to cool slowly. A head that cracks is lost, and its mana goes loose. Heat one until its metal melts to get the lump back without the handle. Two worn tools do not mend each other.

                The Runecarver's Hammer (vector_regnum:runecarver_hammer) is iron and gold with an amethyst, not an alloy. It has 4 damage 1.6 times a second, lasts 250 strikes and is mended with iron at an anvil. The maul slows a player whose body is under 3 blocks tall (1.8 times the scale attribute) while either hand holds it.

                Use a hammer on a block with a lump on it to strike the lump. A blow shifts a share of the atoms: 1 - exp(-0.1 w / (n h)), for w work, n ingots and hardness h of the lump. The Runecarver's Hammer does 2 work, the Smith's Hammer 8 and the maul 24. Less gets through on ground of a hardness below 1.5, which is stone, and with a head softer than the lump, which also wears it up to 4 times as fast. Shifted atoms settle as they would in 100 seconds at the lump's heat. Those that don't are out of the pattern and under stress, and their mana and bond are lost to the surroundings. So hot blows sort, enrich and bind, and cold blows harden and embrittle. The work becomes heat and makes the lump 9 w / n hotter, as nine ingots take as much heat as a block. It also becomes hunger in the smith, 0.1 exhaustion for 8 work. Molten metal cannot be struck, and a smith with no food left cannot strike. All hammers share one cooldown. Anyone who may build there can strike, also a lump that someone else dropped, and can ruin it. Protecting it is up to its owner."""));
        pages.add(new Page("Casting / finger, hand, staff and orb", """
                Everybody casts in one of four ways and chooses once, for good. Whoever has not chosen casts with an open hand. The choice opens at the first cast, with the key "How you cast", or with /vectorregnum casting ask. /vectorregnum casting choose <finger|hand|staff|orb> chooses without the screen, and /vectorregnum casting shows your times. An operator can let somebody choose again with /vectorregnum casting forget. Staff and orb casters start without a staff or orb and cannot cast by hand until they make one.

                One law covers all four. Mana that flows through something leaves heat in it: m times m times R / t, for m mana in t ticks through a resistance R. So a spell twice as large leaves four times the heat, or takes longer. A cast takes the time its conduit needs to stay below the heat that hurts. The heat comes out of the working part of the price, and only what goes beyond that costs extra. It stays in the finger, the staff or the ring and fades, so casting again at once is slower. A channel also has to settle first, longer the more room there is in it.

                Finger: R %1$.5f, takes %2$.1f heat, settles in %3$.0f ticks. Hand: R %4$.5f, %5$.0f heat, %6$.0f ticks. Copper staff of 4 ingots: R %7$.5f, %8$.0f heat, %9$.0f ticks. Plain wooden staff: R %10$.5f, %11$.0f heat, as long. Orb: the hand that holds it, but settles in %12$.0f ticks.

                100 mana takes at least %13$.0f ticks by finger, %14$.0f by hand and %15$.0f by copper staff. 2,500 mana takes %16$.0f, %17$.0f and %18$.0f.

                A Casting Ring (vector_regnum:casting_ring) is a lump of 1 or 2 ingots under an amethyst shard. Linked Rings (vector_regnum:linked_rings) are a lump of 3 or 4 ingots under an amethyst shard between two chains: four rings, chained to a jewel and a bracelet. Threaded Gloves (vector_regnum:casting_gloves) are two mana threads over two leather. Use one to wear it. Each is a second path beside the skin, and mana takes the easier one. The more open the metal and the more of it, the more it carries. A bond counts too. /vectorregnum casting take_off takes it off, as does the screen. It falls with the rest when you die.

                A Casting Orb (vector_regnum:casting_orb) is a mana crystal shard with four glass around it. It holds %19$d mana. Hold use to fill it, crouch to take mana back, or use it on a mana crystal. What it holds goes straight into the spell and never through your hand, so a full orb casts that much at once. It leaks by the same rule as a vial, 1 percent a minute when full. A cast that is called off gives its mana back to you, not to the orb.

                Scrolls, tablets, engravings, relays and rituals carry their mana themselves. This concerns only casts from your own circle and from a book. The amounts are provisional.
                """.formatted(Conduit.FINGER.resistance(), Conduit.FINGER.heat(), 20 * Conduit.FINGER.settling(), Conduit.HAND.resistance(), Conduit.HAND.heat(), 20 * Conduit.HAND.settling(),
                COPPER_STAFF.resistance(), COPPER_STAFF.heat(), 20 * COPPER_STAFF.settling(), Conduit.WOODEN_STAFF.resistance(), Conduit.WOODEN_STAFF.heat(), 20 * Conduit.ORB.settling(),
                Math.max(20 * Conduit.FINGER.settling(), Conduit.FINGER.ticks(100)), Math.max(20, Conduit.HAND.ticks(100)), Math.max(20 * COPPER_STAFF.settling(), COPPER_STAFF.ticks(100)),
                Conduit.FINGER.ticks(2_500), Conduit.HAND.ticks(2_500), Math.max(20 * COPPER_STAFF.settling(), COPPER_STAFF.ticks(2_500)), vectorregnum.neoforge.channel.CastingOrbItem.CAPACITY)));
        pages.add(new Page("Casting / mana in a body", """
                Held mana leaves a body as it leaves any store, and faster the tighter it is packed. Of m mana, m / %1$,.0f times (1 + (m / %2$,.0f) squared) goes in a second. Half is light, which shows around you, and half is heat in your body.

                At 1,000 that is %3$.1f a minute, at 5,000 it is %4$.0f, and at 20,000 it is %5$.0f a second. Whatever you take in, about %6$,.0f is the most that is left after an hour. Nothing leaves while you are offline.

                Those amounts are for room from crystal shards. Iron passes mana only %10$.2f as well. A body's quality q is its room weighed by what gave it, 1 for crystal only and %10$.2f for iron only. Both numbers in the law above are multiplied by q. With all room from iron, 1,000 leaves at %11$.0f a minute.

                A body holds %7$.0f heat unharmed and gives off %8$.0f a second in air or %9$.0f in water. What goes in beyond that burns at 2.56 heat for a point of health. In air that starts a little under 7,000 mana. Cast it, store it or get into water.

                A spell that does not suit your natural element costs up to four times as much. The energy of the spell needs only its own share, so all the rest comes back at you, as a wave is thrown back where a rope changes thickness. Half of it warms your body while the body has room, and the rest runs off as loose mana, which you can gather. It never burns you. Arcane is unpolarized, so it suits nobody fully and its cost varies with your element.

                A hot body has hot hands. Fingers and hands then take less, so large casts are slower until you have cooled. A staff does not care. A relay has no body, so everything runs off it. The amounts are provisional.
                """.formatted(vectorregnum.core.physics.ManaLight.LIFETIME, HeldMana.QUIET, 60 * HeldMana.leaving(1_000), 60 * HeldMana.leaving(5_000), HeldMana.leaving(20_000),
                HeldMana.left(1e9, 3_600), HeldMana.ROOM, HeldMana.IN_AIR, HeldMana.IN_WATER,
                vectorregnum.core.physics.Energy.Material.IRON.openness,
                60 * HeldMana.leaving(1_000, vectorregnum.core.physics.Energy.Material.IRON.openness))));
        pages.add(new Page("Materials / mana thread", """
                Mana thread (vector_regnum:mana_thread) is string with mana focused into it. Every strand holds %1$d mana. There are two ways to make it.

                Use string on a mana crystal or on a reservoir holding at least %2$d. The store gives up %2$d for each strand. What the string cannot hold, %3$d, escapes beside the store as loose mana and can be gathered. Crouch to place string against a store instead.

                Or let string lie where loose mana has been focused. A block must hold about two mana before string can draw on it, which an even haze would need over a thousand mana in one eight-block cube to reach. A paid pull does it easily: drop string on the anchor, then cast VM_BODY 4, VM_ANCHOR 1, VM_FIELD_RADIUS 8, VM_FIELD_PROFILE 3, VM_AXIS 8, VM_THRUST 100, EXECUTE where there is plenty of loose mana. Each stack takes one strand's worth a second while the ball lasts. Nothing escapes this way, because what the string leaves was loose already.

                A strand does not leak. If it burns, falls into the void or despawns, its mana becomes loose again there. One strand mends one damaged tablet, and its mana is spent on that work. The amounts are provisional.
                """.formatted(ManaThreadItem.HELD, ManaThreadItem.DRAWN, ManaThreadItem.DRAWN - ManaThreadItem.HELD)));
        pages.add(new Page("Media / paid activation and upkeep", """
                Media states: %s. A handheld spellbook or scroll must match the physical item, contain a valid bounded payload and be READY before activation. A settled scroll cannot cast again; a book is reusable. A planted spell tablet is an anchored medium, not a portable book. Tablets have no owner: anyone can use or break one, and a broken one drops as DAMAGED, which keeps the design and cannot be placed. Hold one mana thread in the other hand and use the damaged tablet to mend it. The design and its count of casts are kept, and the thread is spent. Copy held and journal study only replace the editable draft. They never arm media, execute a cast, or debit mana.

                /vectorregnum circle quote bare, spellbook, scroll or installed_circle prices the current draft for that individual method, with staged reagents. Select the actual method and keep the draft, target and staged items consistent to compare activation. A quote is not a reservation and does not validate the physical book, scroll or installation. An individual ritual uses quote ritual with staged quartz and then circle ritual; this is not SPLIT or REPLICATE.

                Mage lights, temporary forms and other continuing effects can depend on the world ledger. Upkeep is due every %d ticks, the first installment at start, and the whole lifetime is prepaid at admission. Limits: %,d tracked effects, %d handles per record, %,d ticks maximum lifetime and %,d ticks maximum upkeep interval. Follow /vectorregnum effect status, check owner/target/support and loaded chunks, and allow ledger reconciliation to clean up after restart. Do not manually duplicate a record as a recovery shortcut.

                Warm/cold motes mark thermal change, a traveling pulse marks transfer, a narrow strand shows motion and a returning trail shows recoil. Compare the first world sample, selected body, actual shape, terminal outcome and upkeep before treating a visual cue as proof. Coincident fields can cancel physically while both are paid.
                """.formatted(enumNames(SpellArtifact.State.values()), PersistentEffectService.UPKEEP_INTERVAL_TICKS,
                PersistentEffectLedger.MAX_WORLD_EFFECTS,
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
                CHANNEL_WIDTH, FIELD_RADIUS, FIELD_PROFILE, COLLIMATE, EXPOSED_LINK and MANA_COUPLING must not be skipped or repeated by a native jump, conditional jump, loop, or iterator edge. Going forward across one would skip a priced modifier; going backward would repeat it. A forked plan cannot contain any of these operations. Ordinary straight-line code and control transfers that stay on the same side of every such modifier are unaffected. A circle with EXPOSED_LINK or MANA_COUPLING is stricter: it takes no jump, loop, iterator or fork at all.

                GEOMETRY_CONTROL_FLOW reports the offending jump, iterator or fork at its ring and slot. For an old plan whose jump bypasses Channel Width to reach Conduct, remove the crossing edge. Put VM_CHANNEL_WIDTH 3, VM_LINK 6, VM_CONDUCT 32, EXECUTE in straight-line order and compile again. If the old logic needs iterations, confine them to a section wholly before or after the modifier; design forked work in a separate circle without these paid geometry operations. A heat condition must also not guard the modifier itself.
                """));
        pages.add(new Page("Companion API / version, permissions and events", """
                Optional v%d domains: %s. Origins resolve permanent natural element once. Channel attunement affects draw separately. The immutable player snapshot contains no active research flags. A known retired v1 grant returns UNAVAILABLE; an unknown ID returns UNKNOWN_ID. Neither spends or grants mana, changes a save, or publishes a progression event. The deprecated publishProgressionEvent call returns an inert retired or unknown_id receipt and does not reach listeners. The reserved vector_regnum:progression kind is ignored by the generic publisher as well.

                Reputations and patrons can add bounded cast modifiers, not bypass floors or spatial pricing. Combat disruption rechecks actor identity, stance and weapon proof, timing, target, loaded state, line of sight, range, teams and PvP. No raw VM handle is shared. World/story queries are loaded-only, radius 0 through %d, with at most %d block-entity candidates. Inspect unloaded and truncated indicators.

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
