package vectorregnum.neoforge.gametest;

import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.Strike;
import vectorregnum.neoforge.SpellForces;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.LooseMana;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.NeoForgeVmService;
import vectorregnum.neoforge.ThermalStorage;
import vectorregnum.neoforge.effect.PersistentEffectService;

/**
 * One circle with several effects. They act in the order they are drawn. As long as nothing has happened a refusal gives
 * everything back. After that an effect that finds nothing misses, and its mana gets loose.
 */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class MixedCircuitGameTests {
    private static final double FUNDS = 1000;
    private static final BlockPos STAND = new BlockPos(1, 2, 3);
    private static final BlockPos WALL = new BlockPos(5, 3, 3);
    private static final List<String> SOFT_LIFT = List.of("VM_HEAT 64", "VM_LIFT 10", "VM_SEM_SET_DURATION 200",
            "VM_SEM_APPLY_FEATHERFALL", "EXECUTE");
    private static final List<String> COLD_SNARE = List.of("VM_SEM_SELECT_NEARBY_ENTITIES 8", "VM_SEM_FILTER_HOSTILE",
            "VM_SEM_SET_DURATION 120", "VM_HEAT 40", "VM_SEM_APPLY_SLOW", "EXECUTE");

    @GameTest(template = "empty", batch = "mixed_soft_lift", timeoutTicks = 120)
    public void heatLiftsTheCasterAndTheSameCircleLandsThemSoftly(GameTestHelper t) {
        var p = caster(t, SOFT_LIFT);
        guard(t, p, () -> {
            var quote = CircleAuthoringService.quote(p, CastingMethod.BARE).orElseThrow().finalCost();
            t.assertTrue(CircleAuthoringService.cast(p), "the mixed circle is admitted");
            whenSettled(t, p, () -> {
                t.assertTrue(p.hasEffect(SpellForces.LIFTED), "the heat lifts");
                t.assertTrue(p.hasEffect(SpellForces.CUSHIONED), "and the fall is slow");
                int heat = heat(t) - Energy.AMBIENT;
                t.assertTrue(heat > 40 && heat <= 54, "lift was paid out of the new heat: " + heat);
                t.assertTrue(Math.abs(FUNDS - quote.mana() - quote.upkeep() - ManaData.available(p)) < 1e-6,
                        "paid exactly the quote, got " + (FUNDS - ManaData.available(p)));
                t.assertValueEqual(PersistentEffectService.ownedBy(p).size(), 1, "one contract covers the whole circle");
            });
        });
    }

    @GameTest(template = "empty", batch = "mixed_refusal", timeoutTicks = 120)
    public void aFirstEffectThatCannotActTakesTheWholeCircleBack(GameTestHelper t) {
        var p = caster(t, SOFT_LIFT);
        guard(t, p, () -> {
            t.assertTrue(CircleAuthoringService.cast(p), "admitted while the wall is there");
            t.setBlock(WALL, Blocks.GLASS);
            whenSettled(t, p, () -> {
                t.assertTrue(!p.hasEffect(SpellForces.LIFTED) && !p.hasEffect(SpellForces.CUSHIONED), "no effect remains");
                t.assertTrue(PersistentEffectService.ownedBy(p).isEmpty(), "nor a contract");
                t.assertTrue(Math.abs(FUNDS - ManaData.available(p)) < 1e-6, "and everything came back");
            });
        });
    }

    @GameTest(template = "empty", batch = "mixed_snare", timeoutTicks = 120)
    public void heatAndASlowShareACircleAndAMissingTargetIsPaidFor(GameTestHelper t) {
        var p = caster(t, COLD_SNARE);
        guard(t, p, () -> {
            Husk husk = t.spawn(EntityType.HUSK, new BlockPos(3, 2, 6));
            husk.setNoAi(true);
            t.assertTrue(CircleAuthoringService.cast(p), "admitted with a hostile near");
            whenSettled(t, p, false, () -> {
                t.assertTrue(husk.hasEffect(SpellForces.HELD), "the husk is slowed");
                int first = heat(t);
                t.assertTrue(first > Energy.AMBIENT + 24, "and the wall is hot: " + first);
                double before = ManaData.available(p);
                t.assertTrue(CircleAuthoringService.cast(p), "a second cast is admitted");
                husk.discard();
                whenSettled(t, p, () -> {
                    t.assertTrue(heat(t) > first, "the wall is heated before the snare finds nobody: " + first + " to " + heat(t));
                    t.assertTrue(before - ManaData.available(p) > 40, "so the cast is paid for: " + (before - ManaData.available(p)));
                });
            });
        });
    }

    @GameTest(template = "empty", batch = "mixed_leap", timeoutTicks = 120)
    public void oneCircleThrowsTheCasterAndLandsThemSoftly(GameTestHelper t) {
        var p = caster(t, List.of("VM_SEM_SET_DURATION 200", "VM_SEM_APPLY_FEATHERFALL", "VM_SEM_SET_MAGNITUDE 1.5",
                "VM_SEM_APPLY_IMPULSE text:target text:caster", "EXECUTE"));
        guard(t, p, () -> {
            var quote = CircleAuthoringService.quote(p, CastingMethod.BARE).orElseThrow().finalCost();
            t.assertTrue(CircleAuthoringService.cast(p), "the leap is admitted");
            whenSettled(t, p, () -> {
                t.assertTrue(p.hasEffect(SpellForces.CUSHIONED), "the fall is slow");
                t.assertTrue(told(p) > 1, "and their own client is told of the push: " + told(p));
                t.assertTrue(Math.abs(FUNDS - quote.mana() - quote.upkeep() - ManaData.available(p)) < 1e-6,
                        "paid exactly the quote, got " + (FUNDS - ManaData.available(p)));
            });
        });
    }

    @GameTest(template = "empty", batch = "mixed_older_pushes", timeoutTicks = 300)
    public void everyOlderPushAlsoReachesARealPlayer(GameTestHelper t) {
        var up = Vec3.atBottomCenterOf(t.absolutePos(STAND)).add(0, 3, 0);
        var pushes = List.of(
                List.of("VM_PUSH_SELF", "VM_PUSH_VECTOR 0 1 0", "VM_IMPULSE 20 0", "EXECUTE"),
                List.of("VM_PUSH_SELF", "VM_PUSH_VECTOR 0 .5 0", "VM_ACCELERATION 5 0", "EXECUTE"),
                List.of("VM_DURATION 10", "VM_PUSH_SELF", "VM_PUSH_VECTOR 0 .5 0", "VM_ACCELERATION 5 0", "EXECUTE"),
                List.of("VM_DURATION 10", "VM_PUSH_SELF", "VM_PUSH_POINT %s %s %s".formatted(up.x, up.y, up.z),
                        "VM_PUSH_NUMBER .5", "VM_MOVE_TOWARD 5 0", "EXECUTE"));
        var p = caster(t, pushes.getFirst());
        guard(t, p, () -> push(t, p, pushes, 0));
    }

    private static void push(GameTestHelper t, ServerPlayer p, List<List<String>> pushes, int index) {
        write(t, p, pushes.get(index));
        outbound(p).clear();
        t.assertTrue(CircleAuthoringService.cast(p), "admitted: " + pushes.get(index));
        boolean last = index == pushes.size() - 1;
        whenSettled(t, p, last, () -> {
            t.assertTrue(told(p) > .4, "the client is told of " + pushes.get(index) + ": " + told(p));
            if (!last) t.runAfterDelay(15, () -> guard(t, p, () -> {
                p.setKnownMovement(Vec3.ZERO);
                push(t, p, pushes, index + 1);
            }));
        });
    }

    @GameTest(template = "empty", batch = "mixed_guarded_strike", timeoutTicks = 120)
    public void aGuardedStrikeWithoutATargetStillGuards(GameTestHelper t) {
        var p = caster(t, List.of("VM_SEM_SELECT_NEARBY_ENTITIES 8", "VM_SEM_FILTER_HOSTILE", "VM_SEM_SHAPE_BARRIER",
                "VM_SEM_SET_DURATION 120", "VM_SEM_APPLY_FEATHERFALL", "VM_SEM_APPLY_SLOW", "VM_SEM_APPLY_DAMAGE", "EXECUTE"));
        guard(t, p, () -> {
            Husk husk = t.spawn(EntityType.HUSK, new BlockPos(3, 2, 6));
            husk.setNoAi(true);
            float health = husk.getHealth();
            t.assertTrue(CircleAuthoringService.cast(p), "admitted with a hostile near");
            whenSettled(t, p, false, () -> {
                t.assertTrue(husk.hasEffect(SpellForces.HELD) && husk.getHealth() < health, "the husk is slowed and hurt");
                t.assertTrue(p.getAbsorptionAmount() > 2 && p.hasEffect(MobEffects.ABSORPTION)
                        && p.hasEffect(SpellForces.CUSHIONED), "the caster is guarded and falls slowly");
                t.assertTrue(packets(p).anyMatch(sent -> sent instanceof ClientboundSoundPacket heard
                        && heard.getSound().value() == SoundEvents.SHIELD_BLOCK), "the caster hears their own barrier");
                t.assertValueEqual(PersistentEffectService.ownedBy(p).size(), 1, "one contract covers the whole circle");
                p.removeAllEffects();
                double before = ManaData.available(p), loose = loose(t);
                double missed = Strike.hold(120) + Strike.energy(1);
                t.assertTrue(CircleAuthoringService.cast(p), "a second cast is admitted");
                husk.discard();
                whenSettled(t, p, () -> {
                    t.assertTrue(p.hasEffect(SpellForces.CUSHIONED) && p.hasEffect(MobEffects.ABSORPTION), "what needs no target still acts");
                    t.assertTrue(before - ManaData.available(p) > missed, "all of it is paid for");
                    t.assertTrue(loose(t) - loose > missed - 1, "the slow and the blow got loose: " + (loose(t) - loose) + " of " + missed);
                });
            });
        });
    }

    private static final List<String> NEAREST_HOSTILE = List.of("VM_SEM_SELECT_NEARBY_ENTITIES 8", "VM_SEM_FILTER_HOSTILE");

    private static List<String> page(List<String> start, String... then) {
        return Stream.of(start.stream(), Stream.of(then), Stream.of("EXECUTE")).flatMap(part -> part).toList();
    }

    private static Husk husk(GameTestHelper t, BlockPos at) {
        Husk husk = t.spawn(EntityType.HUSK, at);
        husk.setNoAi(true);
        return husk;
    }

    @GameTest(template = "empty", batch = "mixed_second_misses", timeoutTicks = 120)
    public void aBlowAfterTheKillingOneMissesAndItsManaGetsLoose(GameTestHelper t) {
        var p = caster(t, page(NEAREST_HOSTILE, "VM_SEM_SET_MAGNITUDE 2", "VM_SEM_APPLY_DAMAGE", "VM_SEM_SET_MAGNITUDE 4",
                "VM_SEM_APPLY_DAMAGE"));
        guard(t, p, () -> {
            Husk husk = husk(t, new BlockPos(3, 2, 6));
            husk.setHealth(1);
            var quote = CircleAuthoringService.quote(p, CastingMethod.BARE).orElseThrow().finalCost();
            double loose = loose(t);
            t.assertTrue(CircleAuthoringService.cast(p), "two blows share a circle");
            whenSettled(t, p, () -> {
                t.assertTrue(!husk.isAlive(), "the first one kills");
                double paid = FUNDS - ManaData.available(p);
                t.assertTrue(paid > quote.mana() - 1e-6 && paid < quote.mana() + quote.upkeep() + 1e-6, "both are paid for: " + quote + ", paid " + paid);
                double got = loose(t) - loose, second = Strike.energy(4);
                t.assertTrue(got > second - 1 && got < second + Strike.energy(2) + 1, "the second is loose: " + got + " of " + second);
            });
        });
    }

    @GameTest(template = "empty", batch = "mixed_apart", timeoutTicks = 200)
    public void aWaitBetweenTwoBlowsKeepsThemApart(GameTestHelper t) {
        var p = caster(t, page(NEAREST_HOSTILE, "VM_SEM_APPLY_DAMAGE", "VM_SEM_WAIT_TICKS 30", "VM_SEM_APPLY_DAMAGE"));
        guard(t, p, () -> {
            Husk husk = husk(t, new BlockPos(3, 2, 6));
            var hits = new java.util.ArrayList<Long>();
            float[] health = {husk.getHealth()};
            t.onEachTick(() -> {
                if (husk.getHealth() < health[0]) hits.add(t.getTick());
                health[0] = husk.getHealth();
            });
            t.assertTrue(CircleAuthoringService.cast(p), "admitted");
            whenSettled(t, p, () -> t.assertTrue(hits.size() == 2 && Math.abs(hits.get(1) - hits.get(0) - 30) <= 2,
                    "two blows thirty ticks apart: " + hits));
        });
    }

    @GameTest(template = "empty", batch = "mixed_broken", timeoutTicks = 200)
    public void aCastThatEndsAfterItsFirstBlowIsNotGivenBack(GameTestHelper t) {
        var p = caster(t, page(NEAREST_HOSTILE, "VM_SEM_APPLY_DAMAGE", "VM_SEM_WAIT_TICKS 60", "VM_SEM_SET_MAGNITUDE 4", "VM_SEM_APPLY_DAMAGE"));
        guard(t, p, () -> {
            Husk husk = husk(t, new BlockPos(3, 2, 6));
            float health = husk.getHealth();
            double loose = loose(t);
            boolean[] ended = {false};
            t.onEachTick(() -> {
                if (ended[0] || husk.getHealth() == health) return;
                ended[0] = true;
                NeoForgeVmService.cancelOwner(p.getUUID(), "test");
            });
            t.assertTrue(CircleAuthoringService.cast(p), "admitted");
            whenSettled(t, p, () -> {
                t.assertTrue(ended[0] && Math.abs(health - husk.getHealth() - Strike.energy(1) / Strike.HEALTH) < 1.5,
                        "only the first blow fell: " + (health - husk.getHealth()));
                double paid = FUNDS - ManaData.available(p), got = loose(t) - loose;
                t.assertTrue(paid > Strike.energy(4) + Strike.energy(1), "nothing comes back: " + paid);
                t.assertTrue(got > Strike.energy(4) - 1 && got < paid - Strike.energy(1) + 1, "what it did not do spills: " + got + " of " + paid);
            });
        });
    }

    @GameTest(template = "empty", batch = "mixed_jump_strike", timeoutTicks = 600)
    public void aJumpAndABlowShareACircleAndTheBlowStartsFromTheLanding(GameTestHelper t) {
        var p = caster(t, List.of("VM_SEM_RAYCAST_BLOCK", "VM_SEM_TELEPORT_CASTER", "VM_SEM_SELECT_NEARBY_ENTITIES 2.5",
                "VM_SEM_FILTER_HOSTILE", "VM_SEM_APPLY_DAMAGE", "EXECUTE"));
        guard(t, p, () -> {
            ManaData.setForTesting(p, 8000, 8000);
            Husk husk = husk(t, new BlockPos(4, 2, 5));
            float health = husk.getHealth();
            double before = p.getX();
            var quote = CircleAuthoringService.quote(p, CastingMethod.BARE).orElseThrow().finalCost();
            t.assertTrue(quote.mana() > 2500, "the distance is paid for");
            t.assertTrue(CircleAuthoringService.cast(p), "admitted");
            whenSettled(t, p, () -> {
                t.assertTrue(p.getX() - before > 2.5, "the caster has jumped " + (p.getX() - before));
                t.assertTrue(husk.getHealth() < health, "and strikes from there");
                t.assertTrue(8000 - ManaData.available(p) > quote.mana() - 1, "paid for: " + (8000 - ManaData.available(p)));
            });
        });
    }

    @GameTest(template = "empty", batch = "mixed_push_fall", timeoutTicks = 200)
    public void aDirectPushAndASemanticEffectShareACircle(GameTestHelper t) {
        var p = caster(t, List.of("VM_PUSH_SELF", "VM_PUSH_VECTOR 0 1 0", "VM_IMPULSE 20 0", "VM_SEM_SET_DURATION 100",
                "VM_SEM_APPLY_FEATHERFALL", "EXECUTE"));
        guard(t, p, () -> {
            t.assertTrue(CircleAuthoringService.cast(p), "admitted");
            whenSettled(t, p, () -> {
                t.assertTrue(told(p) > .4, "pushed: " + told(p));
                t.assertTrue(p.hasEffect(SpellForces.CUSHIONED), "and the fall is slow");
                t.assertTrue(ManaData.available(p) < FUNDS - 20, "paid for");
            });
        });
    }

    private static double loose(GameTestHelper t) { return LooseMana.get(t.getLevel()).accounted(); }

    private static ServerPlayer caster(GameTestHelper t, List<String> sigils) {
        for (int x = 1; x < WALL.getX(); x++) for (int y = 2; y < 6; y++) t.setBlock(new BlockPos(x, y, 3), Blocks.AIR);
        t.setBlock(WALL, Blocks.STONE);
        var p = PooledEnergyRitualGameTests.join(t, PooledEnergyRitualGameTests.profile());
        guard(t, p, () -> {
            var at = Vec3.atBottomCenterOf(t.absolutePos(STAND));
            p.moveTo(at.x, at.y, at.z, 0, 0);
            p.setNoGravity(true);
            p.setDeltaMovement(Vec3.ZERO);
            PooledEnergyRitualGameTests.aim(p, WALL, t);
            ManaData.setForTesting(p, FUNDS, FUNDS);
            write(t, p, sigils);
        });
        return p;
    }

    private static void write(GameTestHelper t, ServerPlayer p, List<String> sigils) {
        CircleAuthoringService.newCircle(p, "mixed");
        for (int slot = 0; slot < sigils.size(); slot++) {
            var words = sigils.get(slot).split(" ", 2);
            t.assertTrue(CircleAuthoringService.place(p, 0, slot, words[0]), "place " + words[0]);
            if (words.length > 1) t.assertTrue(CircleAuthoringService.parameterizeValues(p, 0, slot, words[1]), "set " + words[0]);
        }
    }

    private static Stream<?> packets(ServerPlayer p) {
        return outbound(p).stream().flatMap(sent -> sent instanceof ClientboundBundlePacket bundle
                ? StreamSupport.stream(bundle.subPackets().spliterator(), false) : Stream.of(sent));
    }

    private static java.util.Queue<Object> outbound(ServerPlayer p) {
        return ((EmbeddedChannel) p.connection.getConnection().channel()).outboundMessages();
    }

    /** The fastest motion sent to a player for their own body. The server's number alone moves nobody. */
    private static double told(ServerPlayer p) {
        return packets(p)
                .filter(ClientboundSetEntityMotionPacket.class::isInstance).map(ClientboundSetEntityMotionPacket.class::cast)
                .filter(motion -> motion.getId() == p.getId())
                .mapToDouble(motion -> new Vec3(motion.getXa(), motion.getYa(), motion.getZa()).length()).max().orElse(0);
    }

    private static int heat(GameTestHelper t) {
        var at = t.absolutePos(WALL);
        return ThermalStorage.get(t.getLevel()).read(at, t.getLevel().getBlockState(at), t.getLevel().getGameTime()).heat();
    }

    private static void whenSettled(GameTestHelper t, ServerPlayer p, Runnable check) { whenSettled(t, p, true, check); }

    private static void whenSettled(GameTestHelper t, ServerPlayer p, boolean last, Runnable check) {
        t.runAfterDelay(1, () -> guard(t, p, () -> {
            if (CastingResourceService.activeCount(p.getUUID()) > 0) {
                whenSettled(t, p, last, check);
                return;
            }
            // Motion is sent to clients at the end of a tick.
            t.runAfterDelay(2, () -> guard(t, p, () -> {
                check.run();
                if (!last) return;
                t.getLevel().getServer().getPlayerList().remove(p);
                t.succeed();
            }));
        }));
    }

    private static void guard(GameTestHelper t, ServerPlayer p, Runnable work) {
        try {
            work.run();
        } catch (RuntimeException | Error failure) {
            var players = t.getLevel().getServer().getPlayerList();
            if (players.getPlayer(p.getUUID()) == p) players.remove(p);
            throw failure;
        }
    }
}
