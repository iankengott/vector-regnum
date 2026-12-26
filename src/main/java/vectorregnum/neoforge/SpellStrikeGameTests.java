package vectorregnum.neoforge;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.Element;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.ReagentKind;
import vectorregnum.core.physics.Strike;
import vectorregnum.core.semantic.LoweringContext;
import vectorregnum.core.semantic.SemanticCostModel;
import vectorregnum.core.semantic.SemanticInstruction;
import vectorregnum.core.semantic.SemanticOpcode;
import vectorregnum.core.semantic.SemanticProgram;
import vectorregnum.core.semantic.SemanticValue;
import vectorregnum.core.semantic.SemanticVmLowerer;
import vectorregnum.core.vm2.Program;
import vectorregnum.core.vm2.SourceLocation;

/** What a strike does to real bodies is never more than what was paid for. The log has it as a table. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class SpellStrikeGameTests {
    private static final BlockPos STAND = new BlockPos(3, 2, 3);
    private static final double[] POWERS = {1, 2, 4};
    private static final double FAR = 16;
    /** Void and space change a place instead, see SpellWellGameTests. */
    private static final Element[] STRIKES = java.util.Arrays.stream(Element.values()).filter(element -> !SpellWell.opens(element)).toArray(Element[]::new);

    private static SemanticInstruction op(SemanticOpcode opcode) { return SemanticInstruction.simple(opcode, SourceLocation.at(0, "TEST")); }

    private static SemanticInstruction op(SemanticOpcode opcode, String name, double value) {
        return new SemanticInstruction(opcode, Map.of(name, new SemanticValue.NumberValue(value)), SourceLocation.at(0, "TEST"));
    }

    private static List<SemanticInstruction> bolt(Element element, double power) {
        return List.of(op(SemanticOpcode.LOOK_VECTOR), op(SemanticOpcode.valueOf("ELEMENT_" + element)), op(SemanticOpcode.SHAPE_PROJECTILE),
                op(SemanticOpcode.SET_MAGNITUDE, "power", power), op(SemanticOpcode.APPLY_DAMAGE), op(SemanticOpcode.EXECUTE));
    }

    private static List<SemanticInstruction> area(Element element, double power) {
        return List.of(op(SemanticOpcode.SELECT_NEARBY_ENTITIES, "radius", 5), op(SemanticOpcode.valueOf("ELEMENT_" + element)), op(SemanticOpcode.SHAPE_AURA),
                op(SemanticOpcode.SET_MAGNITUDE, "power", power), op(SemanticOpcode.APPLY_DAMAGE), op(SemanticOpcode.EXECUTE));
    }

    private static List<SemanticInstruction> blast(Element element, double power) {
        return List.of(op(SemanticOpcode.LOOK_VECTOR), op(SemanticOpcode.valueOf("ELEMENT_" + element)), op(SemanticOpcode.SHAPE_PROJECTILE), op(SemanticOpcode.SET_RADIUS, "blocks", 3),
                op(SemanticOpcode.SET_MAGNITUDE, "power", power), op(SemanticOpcode.APPLY_EXPLOSION), op(SemanticOpcode.EXECUTE));
    }

    private static Program program(List<SemanticInstruction> steps) {
        return SemanticVmLowerer.lowerChecked(new SemanticProgram(steps), new LoweringContext("strike", 0L, Map.of()));
    }

    private static final class Range {
        final GameTestHelper test;
        final SpellLinkGameTests.Witness caster;
        final List<LivingEntity> bodies = new ArrayList<>();

        Range(GameTestHelper test) {
            this.test = test;
            test.getLevel().getEntitiesOfClass(LivingEntity.class, new AABB(test.absolutePos(STAND)).inflate(28)).forEach(body -> { if (!(body instanceof net.minecraft.world.entity.player.Player)) body.discard(); });
            caster = SpellLinkGameTests.join(test, STAND);
        }

        Vec3 middle() { return caster.player().getBoundingBox().getCenter(); }

        /** A body that nothing kills, as heavy as it looks. */
        LivingEntity put(Vec3 feet) {
            var one = test.spawn(EntityType.HUSK, Vec3.ZERO);
            one.setPos(feet);
            one.setNoAi(true);
            one.setNoGravity(true);
            one.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1024);
            one.setHealth(1024);
            bodies.add(one);
            return one;
        }

        void restore() {
            for (var body : bodies) {
                body.setHealth(1024);
                body.setDeltaMovement(Vec3.ZERO);
                body.setRemainingFireTicks(0);
                body.removeAllEffects();
            }
        }

        /** Checks what one body got against the law, and returns the energy it took up. */
        double took(LivingEntity body) {
            double harm = (1024 - body.getHealth()) * Strike.HEALTH, speed = body.getDeltaMovement().length();
            var slow = body.getEffect(SpellForces.HELD);
            return harm + Math.max(0, body.getRemainingFireTicks()) / 20 * Strike.HEALTH + (slow == null ? 0 : Strike.hold(slow.getDuration()))
                    + 16 * SpellStrikes.mass(body) * speed * speed;
        }

        void report(String shape, Element element, double power, LivingEntity body, int ticks, List<SemanticInstruction> steps) {
            var slow = body.getEffect(SpellForces.HELD);
            VectorRegnumMod.LOGGER.info(String.format(Locale.ROOT, "STRIKE %s %s power=%.0f damage=%.2f burn_s=%d slow_ticks=%d push=%.3f ticks=%d mana=%.2f", shape, element, power,
                    1024 - body.getHealth(), Math.max(0, body.getRemainingFireTicks()) / 20, slow == null ? 0 : slow.getDuration(), body.getDeltaMovement().length(), ticks, program(steps).manaCost().total()));
        }

        void close() {
            bodies.forEach(LivingEntity::discard);
            var players = test.getLevel().getServer().getPlayerList();
            if (players.getPlayer(caster.player().getUUID()) != null) players.remove(caster.player());
        }
    }

    private static void guarded(Range range, Runnable work) {
        boolean passed = false;
        try {
            work.run();
            passed = true;
        } finally {
            if (!passed) range.close();
        }
    }

    /** Straight up, where there is room for sixteen blocks. */
    @GameTest(template = "empty", timeoutTicks = 1200, batch = "strike_bolts", skyAccess = true)
    public void aBoltGivesNoMoreThanItsEnergy(GameTestHelper test) {
        var range = new Range(test);
        var player = range.caster.player();
        var husk = range.put(player.position().add(0, player.getEyeHeight() + FAR, 0));
        player.setXRot(-90);
        var at = new int[] {-1, 0};
        test.onEachTick(() -> guarded(range, () -> {
            if (at[0] >= STRIKES.length * POWERS.length || test.getTick() < 2) return;
            if (at[0] >= 0) {
                if (SpellFlights.flying(player) > 0) return;
                var element = STRIKES[at[0] / POWERS.length];
                double power = POWERS[at[0] % POWERS.length], took = range.took(husk), energy = Strike.energy(power);
                int ticks = (int) test.getTick() - at[1];
                var hit = Strike.bolt(element, power, energy, element == Element.LIGHTNING || element == Element.SOUND ? SpellStrikes.distance(player, husk) : 0, SpellStrikes.body(husk));
                range.report("bolt", element, power, husk, ticks, bolt(element, power));
                test.assertTrue(took > 0 && took <= energy * 1.001, element + " " + power + " gave " + took + " of " + energy);
                test.assertTrue(Math.abs(took - (energy - hit.lost())) < .02 * energy + .1, element + " " + power + " gave " + took + " and not " + (energy - hit.lost()));
                range.restore();
            }
            if (++at[0] >= STRIKES.length * POWERS.length) {
                range.close();
                test.succeed();
                return;
            }
            at[1] = (int) test.getTick();
            SemanticSpellExecutor.execute(player, bolt(STRIKES[at[0] / POWERS.length], POWERS[at[0] % POWERS.length]), false);
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "strike_area")
    public void oneAreaIsOnePortionForAll(GameTestHelper test) {
        var range = new Range(test);
        var player = range.caster.player();
        range.put(player.position().add(2, 0, 0));
        test.runAfterDelay(2, () -> guarded(range, () -> {
            for (var element : STRIKES) for (double power : POWERS) {
                double energy = Strike.energy(power), alone;
                SemanticSpellExecutor.execute(player, area(element, power), false);
                alone = range.took(range.bodies.getFirst());
                range.report("area1", element, power, range.bodies.getFirst(), 0, area(element, power));
                test.assertTrue(alone > 0 && alone <= energy * 1.001, element + " " + power + " gave " + alone + " of " + energy);
                range.restore();
                var more = List.of(range.put(player.position().add(-2, 0, 0)), range.put(player.position().add(0, 0, 2)), range.put(player.position().add(0, 0, -2)));
                SemanticSpellExecutor.execute(player, area(element, power), false);
                double all = range.bodies.stream().mapToDouble(range::took).sum();
                range.report("area4", element, power, range.bodies.getFirst(), 0, area(element, power));
                test.assertTrue(all <= energy * 1.001, element + " " + power + " gave four bodies " + all + " of " + energy);
                test.assertTrue(range.took(range.bodies.getFirst()) < alone * .45, element + " gives each less");
                more.forEach(LivingEntity::discard);
                range.bodies.removeAll(more);
                range.restore();
            }
            range.close();
            test.succeed();
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 1200, batch = "strike_blast")
    public void aBlastIsSharedToo(GameTestHelper test) {
        var range = new Range(test);
        var player = range.caster.player();
        var feet = player.position();
        range.put(feet.add(0, 0, 3.5));
        range.put(feet.add(1.8, 0, 3.5));
        range.put(feet.add(-1.8, 0, 3.5));
        player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, range.bodies.getFirst().getBoundingBox().getCenter());
        var at = new int[] {-1, 0};
        test.onEachTick(() -> guarded(range, () -> {
            if (at[0] >= STRIKES.length * POWERS.length || test.getTick() < 2) return;
            if (at[0] >= 0) {
                if (SpellFlights.flying(player) > 0) return;
                var element = STRIKES[at[0] / POWERS.length];
                double power = POWERS[at[0] % POWERS.length], energy = Strike.energy(power), all = range.bodies.stream().mapToDouble(range::took).sum();
                range.report("blast", element, power, range.bodies.getFirst(), (int) test.getTick() - at[1], blast(element, power));
                range.report("beside", element, power, range.bodies.get(1), (int) test.getTick() - at[1], blast(element, power));
                test.assertTrue(all > 0 && all <= energy * 1.001, element + " " + power + " gave " + all + " of " + energy);
                test.assertTrue(range.took(range.bodies.get(1)) < range.took(range.bodies.getFirst()), "less beside it");
                range.restore();
            }
            if (++at[0] >= STRIKES.length * POWERS.length) {
                range.close();
                test.succeed();
                return;
            }
            at[1] = (int) test.getTick();
            SemanticSpellExecutor.execute(player, blast(STRIKES[at[0] / POWERS.length], POWERS[at[0] % POWERS.length]), false);
        }));
    }

    /** The older sigils pay for heating, shaping, widening and strengthening, and that is their energy. */
    @GameTest(template = "empty", timeoutTicks = 400, batch = "strike_older")
    public void olderSpellsGiveWhatIsPaidForThem(GameTestHelper test) {
        var range = new Range(test);
        var player = range.caster.player();
        range.put(player.position().add(0, 0, 3.4));
        player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, range.bodies.getFirst().getBoundingBox().getCenter());
        for (int i = 0; i < 6; i++) {
            boolean nova = i >= 3;
            double power = POWERS[i % 3];
            var sigils = new ArrayList<>(nova ? SpellPresets.ICE_NOVA : SpellPresets.FIREBOLT);
            if (power > 1) sigils.add(sigils.size() - 1, new vectorregnum.core.Sigil("AMPLIFY", power));
            var program = vectorregnum.core.SpellCompiler.compile(sigils);
            test.runAfterDelay(5 + i * 50, () -> guarded(range, () -> {
                range.restore();
                test.assertTrue(CastService.cast(player, sigils, false) instanceof vectorregnum.core.CastResult.Success, "it casts");
            }));
            test.runAfterDelay((nova ? 40 : 8) + i * 50, () -> guarded(range, () -> {
                var body = range.bodies.getFirst();
                double took = range.took(body), energy = program.strikeEnergy();
                VectorRegnumMod.LOGGER.info(String.format(Locale.ROOT, "STRIKE older_%s power=%.0f damage=%.2f burn_s=%d slow_ticks=%d mana=%.2f energy=%.2f", nova ? "nova" : "firebolt", power, 1024 - body.getHealth(),
                        Math.max(0, body.getRemainingFireTicks()) / 20, body.hasEffect(SpellForces.HELD) ? body.getEffect(SpellForces.HELD).getDuration() : 0, program.totalManaCost(), energy));
                test.assertTrue(energy <= program.totalManaCost() && took > .4 * energy && took <= energy, "it gave " + took + " of " + energy);
            }));
        }
        test.runAfterDelay(300, () -> { range.close(); test.succeed(); });
    }

    /** Offerings and natural affinity change the price of the work around a strike, never of its energy. */
    @GameTest(template = "empty", timeoutTicks = 60, batch = "strike_price")
    public void noDiscountReachesTheEnergy(GameTestHelper test) {
        var range = new Range(test);
        var player = range.caster.player();
        test.runAfterDelay(2, () -> guarded(range, () -> {
            var library = vectorregnum.neoforge.progression.ProgressionSpellLibrary.ALL;
            ManaData.growCapacity(player, 1000);
            player.getInventory().add(new net.minecraft.world.item.ItemStack(CastingResourceService.reagentItem(ReagentKind.MANA), 8));
            boolean staged = CastingResourceService.stage(player, ReagentKind.MANA, 8);
            test.assertTrue(staged, "eight reagents are laid out");
            for (var spell : library) {
                var compiled = program(LibrarySemanticAdapter.adapt(spell).instructions());
                double strike = SemanticCostModel.deliveredEnergy(compiled);
                CircleAuthoringService.session(player).replaceDraft(LibraryEditableCircles.copy(spell));
                var quote = CircleAuthoringService.price(player).orElse(null);
                if (quote == null) continue;
                VectorRegnumMod.LOGGER.info(String.format(Locale.ROOT, "LIBRARY %s energy=%.2f base=%.2f quoted_with_8_reagents=%.2f before_reagents=%.2f natural=%s", spell.id(), strike,
                        compiled.manaCost().total(), quote.finalCost().mana(), quote.baseline().mana(), ManaData.naturalElement(player)));
                test.assertTrue(quote.finalCost().mana() >= strike - 1e-9, spell.id() + " costs " + quote.finalCost().mana() + " for " + strike);
            }
            range.close();
            test.succeed();
        }));
    }
}
