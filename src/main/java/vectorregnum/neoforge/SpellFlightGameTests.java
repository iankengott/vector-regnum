package vectorregnum.neoforge;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiConsumer;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.EffectCommand;
import vectorregnum.core.Element;
import vectorregnum.core.physics.Strike;
import vectorregnum.core.physics.ThrownMatter;
import vectorregnum.core.semantic.SemanticInstruction;
import vectorregnum.core.semantic.SemanticOpcode;
import vectorregnum.core.semantic.SemanticValue;
import vectorregnum.core.vm2.SourceLocation;
import vectorregnum.neoforge.presentation.CastStagePayload;
import vectorregnum.neoforge.presentation.CastStagePayload.Stage;
import vectorregnum.neoforge.presentation.SettledImpactPayload;

/** Thrown matter hurts where and when it arrives, and a radius is that of a ball. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class SpellFlightGameTests {
    private static final BlockPos STAND = new BlockPos(1, 2, 1), AIM = new BlockPos(1, 2, 6);
    private static final double POWER = 2;

    private static SemanticInstruction op(SemanticOpcode opcode) { return SemanticInstruction.simple(opcode, SourceLocation.at(0, "TEST")); }

    private static SemanticInstruction op(SemanticOpcode opcode, String name, double value) {
        return new SemanticInstruction(opcode, Map.of(name, new SemanticValue.NumberValue(value)), SourceLocation.at(0, "TEST"));
    }

    private static List<SemanticInstruction> bolt(SemanticOpcode element) {
        return List.of(op(element), op(SemanticOpcode.SHAPE_PROJECTILE), op(SemanticOpcode.SET_MAGNITUDE, "power", POWER), op(SemanticOpcode.APPLY_DAMAGE));
    }

    /** A caster, one husk ahead of them and whatever a test adds. */
    private static final class Range {
        final GameTestHelper test;
        final SpellLinkGameTests.Witness caster;
        final List<LivingEntity> bodies = new ArrayList<>();
        final Husk husk;

        Range(GameTestHelper test) {
            this.test = test;
            var area = new AABB(test.absolutePos(STAND)).inflate(24);
            test.getLevel().getEntitiesOfClass(Husk.class, area).forEach(Husk::discard);
            caster = SpellLinkGameTests.join(test, STAND, SettledImpactPayload.TYPE, CastStagePayload.TYPE);
            husk = husk(Vec3.atBottomCenterOf(AIM));
            look();
        }

        Husk husk(Vec3 where) {
            var one = test.spawn(EntityType.HUSK, where);
            one.setNoAi(true);
            one.setNoGravity(true);
            bodies.add(one);
            return one;
        }

        void look() { caster.player().lookAt(EntityAnchorArgument.Anchor.EYES, husk.getBoundingBox().getCenter()); }

        void cast(List<SemanticInstruction> steps) { SemanticSpellExecutor.execute(caster.player(), steps, false); }

        List<CastStagePayload> stages() { return caster.got().stream().filter(CastStagePayload.class::isInstance).map(CastStagePayload.class::cast).toList(); }

        boolean hurt(LivingEntity body) { return body.getHealth() < body.getMaxHealth(); }

        void close() {
            bodies.forEach(LivingEntity::discard);
            var players = test.getLevel().getServer().getPlayerList();
            if (players.getPlayer(caster.player().getUUID()) != null) players.remove(caster.player());
        }
    }

    /** Casts, does something at once, and looks again when the flight is over. */
    private static void throwing(GameTestHelper test, SemanticOpcode element, BiConsumer<Range, Integer> meanwhile, BiConsumer<Range, Integer> after) {
        var range = new Range(test);
        var began = new long[] {-1};
        // Asked for before the test runs: the game would run a check twice if one of them asked for more.
        test.onEachTick(() -> {
            if (began[0] == Long.MAX_VALUE) return;
            guarded(range, () -> {
                if (began[0] < 0) {
                    if (test.getTick() < 2) return;
                    began[0] = test.getTick();
                    range.caster.got().clear();
                    range.cast(bolt(element));
                    test.assertTrue(!range.hurt(range.husk), "nothing arrives at once");
                    test.assertValueEqual(SpellFlights.flying(range.caster.player()), 1, "it is on its way");
                    meanwhile.accept(range, 0);
                } else if (SpellFlights.flying(range.caster.player()) == 0) {
                    after.accept(range, (int) (test.getTick() - began[0]));
                    began[0] = Long.MAX_VALUE;
                    range.close();
                    test.succeed();
                }
            });
        });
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

    private static final BiConsumer<Range, Integer> NOTHING = (range, ticks) -> {};

    @GameTest(template = "empty", timeoutTicks = 80, batch = "flight_stone")
    public void aStoneHurtsWhenItArrivesAndNotBefore(GameTestHelper test) {
        throwing(test, SemanticOpcode.ELEMENT_EARTH, NOTHING, (range, ticks) -> {
            double speed = ThrownMatter.of(Element.EARTH, POWER, Strike.energy(POWER)).speed(), way = 4.7;
            test.assertTrue(Math.abs(ticks - way / speed) <= 1.5, "as long as its speed says, but it took " + ticks);
            var hit = Strike.bolt(Element.EARTH, POWER, Strike.energy(POWER), 0, SpellStrikes.body(range.husk));
            test.assertTrue(Math.abs(range.husk.getMaxHealth() - range.husk.getHealth() - hit.points()) < .01, "as hard as its energy says");
            test.assertTrue(Math.abs(range.husk.getDeltaMovement().length() - hit.speed()) < .03 * hit.speed(), "and it is thrown back");
            var stages = range.stages();
            test.assertValueEqual(stages.stream().map(CastStagePayload::stage).toList(), List.of(Stage.FLIGHT, Stage.LANDED), "its flight is told");
            test.assertTrue(Math.abs(stages.getFirst().toward().length() - speed) < 1e-6, "with its real speed");
            test.assertTrue(Math.abs(stages.getFirst().size() - .39) < .01, "and its real size");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "flight_flame")
    public void aFlameIsFasterThanAStone(GameTestHelper test) {
        throwing(test, SemanticOpcode.ELEMENT_FIRE, NOTHING, (range, ticks) -> {
            test.assertTrue(ticks <= 3, "it took " + ticks);
            test.assertTrue(range.hurt(range.husk), "and it burns");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "flight_dodged")
    public void whoeverStepsAsideIsMissed(GameTestHelper test) {
        throwing(test, SemanticOpcode.ELEMENT_EARTH, (range, ticks) -> {
            range.husk.setPos(range.husk.position().add(3, 0, 0));
            for (int y = 2; y <= 4; y++) test.setBlock(new BlockPos(1, y, 7), Blocks.STONE);
        }, (range, ticks) -> {
            test.assertTrue(!range.hurt(range.husk), "it was not there any more");
            test.assertTrue(range.stages().getLast().stage() == Stage.LANDED && range.stages().getLast().power() > 0, "it broke on the wall behind");
            test.assertTrue(range.caster.strikes().isEmpty(), "and struck nobody");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "flight_blocked")
    public void aWallThatComesBetweenStopsIt(GameTestHelper test) {
        throwing(test, SemanticOpcode.ELEMENT_EARTH, (range, ticks) -> {
            for (int y = 2; y <= 4; y++) test.setBlock(new BlockPos(1, y, 4), Blocks.STONE);
        }, (range, ticks) -> test.assertTrue(!range.hurt(range.husk), "the wall took it"));
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "flight_between")
    public void whoeverStepsBetweenIsHitInstead(GameTestHelper test) {
        throwing(test, SemanticOpcode.ELEMENT_EARTH, (range, ticks) -> range.husk(new Vec3(1.5, 2, 4)), (range, ticks) -> {
            test.assertTrue(range.hurt(range.bodies.getLast()), "the one in the way");
            test.assertTrue(!range.hurt(range.husk), "not the one it was meant for");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "flight_vanished")
    public void aTargetThatIsGoneIsNoFault(GameTestHelper test) {
        throwing(test, SemanticOpcode.ELEMENT_WATER, (range, ticks) -> range.husk.discard(), (range, ticks) -> {
            test.assertTrue(range.stages().getLast().stage() == Stage.LANDED, "it flies on and ends somewhere");
            test.assertTrue(range.stages().getLast().at().distanceTo(range.stages().getFirst().at()) > 5, "beyond where the target was");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "flight_left")
    public void aCasterWhoLeavesTakesTheirSpellsAlong(GameTestHelper test) {
        throwing(test, SemanticOpcode.ELEMENT_EARTH, (range, ticks) -> test.getLevel().getServer().getPlayerList().remove(range.caster.player()),
                (range, ticks) -> test.assertTrue(ticks <= 1 && !range.hurt(range.husk), "it does nothing any more"));
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "flight_protected")
    public void whoeverIsProtectedWhenItArrivesIsSpared(GameTestHelper test) {
        var friend = new SpellLinkGameTests.Witness[1];
        var board = test.getLevel().getScoreboard();
        throwing(test, SemanticOpcode.ELEMENT_EARTH, (range, ticks) -> {
            friend[0] = SpellLinkGameTests.join(test, new BlockPos(1, 2, 3));
            var team = board.addPlayerTeam("flight_test");
            team.setAllowFriendlyFire(false);
            board.addPlayerToTeam(range.caster.player().getScoreboardName(), team);
            board.addPlayerToTeam(friend[0].player().getScoreboardName(), team);
        }, (range, ticks) -> {
            try {
                test.assertTrue(!range.hurt(friend[0].player()), "a friend is not hurt");
                test.assertTrue(!range.hurt(range.husk), "and nobody behind them");
            } finally {
                board.removePlayerTeam(board.getPlayerTeam("flight_test"));
                test.getLevel().getServer().getPlayerList().remove(friend[0].player());
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "flight_blast")
    public void aFlameThatIsDodgedGoesOffWhereItLands(GameTestHelper test) {
        var range = new Range(test);
        test.runAfterDelay(2, () -> guarded(range, () -> {
            for (int y = 2; y <= 4; y++) test.setBlock(new BlockPos(1, y, 7), Blocks.STONE);
            range.caster.got().clear();
            range.cast(List.of(op(SemanticOpcode.ELEMENT_FIRE), op(SemanticOpcode.SHAPE_PROJECTILE), op(SemanticOpcode.SET_MAGNITUDE, "power", POWER),
                    op(SemanticOpcode.SET_RADIUS, "blocks", 2), op(SemanticOpcode.APPLY_EXPLOSION)));
            test.assertTrue(!range.hurt(range.husk), "not yet");
            // Out of the way, but still close to the wall.
            range.husk.setPos(range.husk.position().add(1.5, 0, 0));
        }));
        test.runAfterDelay(12, () -> guarded(range, () -> {
            test.assertTrue(range.hurt(range.husk), "the blast at the wall reaches it");
            test.assertTrue(!range.hurt(range.caster.player()), "and not the caster");
            range.close();
            test.succeed();
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 40, batch = "flight_instant")
    public void aDischargeIsThereAtOnce(GameTestHelper test) {
        var range = new Range(test);
        test.runAfterDelay(2, () -> guarded(range, () -> {
            range.cast(bolt(SemanticOpcode.ELEMENT_LIGHTNING));
            test.assertTrue(range.hurt(range.husk), "in the same moment");
            test.assertValueEqual(SpellFlights.flying(range.caster.player()), 0, "nothing flies");
            range.close();
            test.succeed();
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 40, batch = "flight_many")
    public void noMoreThanAFewAreOnTheirWayAtOnce(GameTestHelper test) {
        var range = new Range(test);
        test.runAfterDelay(2, () -> guarded(range, () -> {
            for (int i = 0; i < SpellFlights.MAX_OWN; i++) range.cast(bolt(SemanticOpcode.ELEMENT_EARTH));
            boolean refused = false;
            try { range.cast(bolt(SemanticOpcode.ELEMENT_EARTH)); }
            catch (SemanticSpellExecutor.ExecutionRejection rejected) { refused = !rejected.outcome().consumesResources(); }
            test.assertTrue(refused, "one more is refused and not paid for");
            range.close();
            test.succeed();
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 40, batch = "reach_ball")
    public void aRadiusReachesABallAndNotItsCorners(GameTestHelper test) {
        var range = new Range(test);
        range.husk.discard();
        var middle = range.caster.player().position();
        double half = range.husk.getBbWidth() / 2;
        // On the caster's own height the nearest part of a body is straight beside them.
        var edge = put(range, middle.add(0, 0, 2.95 + half));
        var past = put(range, middle.add(3.05 + half, 0, 0));
        var corner = put(range, middle.add(2.4 + half, 0, 2.4 + half));
        var inCorner = put(range, middle.add(2.05 + half, 0, -(2.05 + half)));
        test.runAfterDelay(2, () -> guarded(range, () -> {
            range.cast(List.of(op(SemanticOpcode.ELEMENT_ARCANE), op(SemanticOpcode.SHAPE_AURA), op(SemanticOpcode.SET_RADIUS, "blocks", 3), op(SemanticOpcode.APPLY_DAMAGE)));
            test.assertTrue(range.hurt(edge), "just within the radius");
            test.assertTrue(!range.hurt(past), "just out of it");
            test.assertTrue(!range.hurt(corner), "the corner of the box around it");
            test.assertTrue(range.hurt(inCorner), "the same way but near enough");
            range.close();
            test.succeed();
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 40, batch = "reach_blast")
    public void aBlastReachesABallAndNotItsCorners(GameTestHelper test) {
        var range = new Range(test);
        double half = range.husk.getBbWidth() / 2;
        var middle = range.husk.position();
        var edge = put(range, middle.add(1.95 + half, 0, 0));
        // Straight above, where the blast is measured from the middle of the body it hit.
        var past = put(range, middle.add(0, range.husk.getBbHeight() / 2 + 2.05, 0));
        var corner = put(range, middle.add(1.6 + half, 0, -(1.6 + half)));
        test.runAfterDelay(2, () -> guarded(range, () -> {
            range.look();
            range.cast(List.of(op(SemanticOpcode.ELEMENT_SPACE), op(SemanticOpcode.SHAPE_PROJECTILE), op(SemanticOpcode.SET_RADIUS, "blocks", 2), op(SemanticOpcode.APPLY_EXPLOSION)));
            test.assertTrue(range.hurt(range.husk), "the one it hit");
            test.assertTrue(range.hurt(edge), "just within the radius");
            test.assertTrue(!range.hurt(past), "just out of it");
            test.assertTrue(!range.hurt(corner), "the corner of the box around it");
            range.close();
            test.succeed();
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "reach_front")
    public void aNovaStrikesEachBodyWhenItsEdgeComesToThem(GameTestHelper test) {
        var range = new Range(test);
        range.husk.discard();
        var feet = range.caster.player().position();
        double half = range.husk.getBbWidth() / 2;
        var near = put(range, feet.add(0, 0, 2 + half));
        var far = put(range, feet.add(3.9 + half, 0, 0));
        var corner = put(range, feet.add(3 + half, 0, 3 + half));
        var when = new long[] {-1, -1};
        test.onEachTick(() -> {
            long since = test.getTick() - 2;
            if (since == 0) guarded(range, () -> SpellVisualManager.apply(range.caster.player(), new EffectCommand.Aura(range.caster.player().getStringUUID(),
                    new vectorregnum.core.Vec3(feet.x, feet.y + 1.35, feet.z), Optional.of(Element.ICE), 4, 1, 40)));
            if (when[0] < 0 && range.hurt(near)) when[0] = since;
            if (when[1] < 0 && range.hurt(far)) when[1] = since;
        });
        test.runAfterDelay(45, () -> guarded(range, () -> {
            // Half the way is a quarter of the area, and so of the time.
            test.assertTrue(Math.abs(when[0] - 8) <= 1, "near after " + when[0]);
            test.assertTrue(Math.abs(when[1] - 31) <= 1, "far after " + when[1]);
            test.assertTrue(!range.hurt(corner), "never the corner");
            // 40 mana for two bodies, half of it past them, and half of the rest as cold that lasts.
            for (var body : List.of(near, far)) {
                test.assertTrue(Math.abs(body.getMaxHealth() - body.getHealth() - 5 / Strike.HEALTH) < .01, "an equal part, only once, but " + (body.getMaxHealth() - body.getHealth()));
                test.assertTrue(body.hasEffect(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN), "and slowed");
            }
            range.close();
            test.succeed();
        }));
    }

    private static Husk put(Range range, Vec3 where) {
        var one = range.husk(new Vec3(0, 0, 0));
        one.setPos(where);
        return one;
    }
}
