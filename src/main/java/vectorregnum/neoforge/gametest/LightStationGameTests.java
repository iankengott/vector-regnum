package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.casting.CastQuote;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.ResourceEscrow;
import vectorregnum.core.effect.PersistentEffectContract;
import vectorregnum.core.physics.Optics;
import vectorregnum.core.vm2.Vector3;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.OpticalWorld;
import vectorregnum.neoforge.PlayerAttachmentContent;
import vectorregnum.neoforge.TemporarySpellContent;
import vectorregnum.neoforge.effect.PersistentEffectSavedData;
import vectorregnum.neoforge.effect.PersistentEffectService;

/** Real authored station laid out in the working teaching template, without worldgen or special station code. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class LightStationGameTests {
    // GameTest measures from the structure block, one Y below the NBT template.
    private static final int CLEAR = 2, BLUE = 6, MIRROR = 10;
    private static final int BUDGET = 24;
    private static final double INITIAL_MANA = 5_000;

    @GameTest(template = "teaching/light_station", batch = "light_station_isolated", timeoutTicks = 250)
    public void teachingStationShowsEqualPaidBeamsLastUnequalTimesThroughRealWindows(GameTestHelper test) {
        test.assertBlockPresent(Blocks.GLASS, window(CLEAR));
        test.assertBlockPresent(Blocks.BLUE_STAINED_GLASS, window(BLUE));
        test.assertBlockPresent(Blocks.IRON_BLOCK, window(MIRROR));
        test.assertBlockPresent(Blocks.QUARTZ_BRICKS, stop(CLEAR));
        test.assertBlockPresent(Blocks.QUARTZ_BRICKS, stop(BLUE));
        test.assertBlockPresent(Blocks.AIR, end(CLEAR));
        test.assertBlockPresent(Blocks.AIR, end(BLUE));
        test.assertValueEqual(sign(test, new BlockPos(1, 2, 0)),
                List.of("LIGHT STATION", "Equal charge.", "Aim down lane.", "Where is light?"),
                "open-ended instruction comes from the actual installed sign");
        test.assertValueEqual(sign(test, new BlockPos(5, 2, 0)),
                List.of("BLUE WINDOW", "Same distance.", "Which lasts", "longer?"),
                "the matched-window riddle is in the real template");
        test.assertValueEqual(sign(test, new BlockPos(9, 2, 0)),
                List.of("METAL FACE", "Look behind.", "Does light", "come back?"),
                "mirror clue remains independent of the matched window comparison");

        var clear = visitor(test, CLEAR);
        var blue = visitor(test, BLUE);
        Runnable cleanup = () -> {
            cleanup(test, clear);
            cleanup(test, blue);
        };
        try {
            sample(test, clear, CLEAR, 18, Optics.Material.GLASS);
            sample(test, blue, BLUE, 13, Optics.Material.FILTERED_GLASS);
            var plain = launch(test, clear);
            var stained = launch(test, blue);
            test.assertValueEqual(plain.quote.finalCost(), stained.quote.finalCost(),
                    "same paid design and affinity, only the in-world window changed");
            test.runAfterDelay(46, () -> {
                try {
                    assertStance(test, clear, CLEAR);
                    assertStance(test, blue, BLUE);
                    assertSettled(test, clear, plain);
                    assertSettled(test, blue, stained);
                    test.assertBlockPresent(TemporarySpellContent.mageLight(), end(CLEAR));
                    test.assertBlockPresent(TemporarySpellContent.mageLight(), end(BLUE));
                    assertBackstops(test);
                    var longer = requireLease(test, clear, 180);
                    var shorter = requireLease(test, blue, 130);
                    test.assertTrue(longer.naturalDeadlineTick() > shorter.naturalDeadlineTick(),
                            "same-endpoint comparison presents the shorter real lifetime");
                    var world = test.getLevel();
                    test.runAfterDelay(shorter.naturalDeadlineTick() + 3 - world.getGameTime(), () -> {
                        try {
                            test.assertBlockPresent(Blocks.AIR, end(BLUE));
                            test.assertBlockPresent(TemporarySpellContent.mageLight(), end(CLEAR));
                            assertBackstops(test);
                            test.runAfterDelay(longer.naturalDeadlineTick() + 3 - world.getGameTime(), () -> {
                                try {
                                    test.assertBlockPresent(Blocks.AIR, end(CLEAR));
                                    test.assertBlockPresent(Blocks.AIR, end(BLUE));
                                    assertBackstops(test);
                                } finally {
                                    cleanup.run();
                                }
                                test.succeed();
                            });
                        } catch (RuntimeException | AssertionError failure) {
                            cleanup.run();
                            throw failure;
                        }
                    });
                } catch (RuntimeException | AssertionError failure) {
                    cleanup.run();
                    throw failure;
                }
            });
        } catch (RuntimeException | AssertionError failure) {
            cleanup.run();
            throw failure;
        }
    }

    private static void sample(GameTestHelper test, ServerPlayer player, int lane, int residual, Optics.Material material) {
        assertStance(test, player, lane);
        var eye = player.getEyePosition();
        var aim = player.getViewVector(1);
        var adapter = new OpticalWorld(player);
        var ray = Optics.trace(vector(eye), vector(aim), BUDGET, adapter);
        test.assertValueEqual(ray.stop(), Optics.Stop.OPAQUE, "the taught light route actually stops at the wall");
        test.assertValueEqual(new BlockPos(ray.x(), ray.y(), ray.z()), test.absolutePos(end(lane)),
                "real route ends in the same relative dry air cell: " + ray);
        test.assertTrue(ray.segments().stream().anyMatch(leg -> leg.material() == material),
                "route actually passed through the authored window");
        test.assertValueEqual(ray.remaining(), residual, "the measured route delivered the expected remaining units");
        test.assertTrue(adapter.validate(), "every sampled cell is loaded, unchanged and permitted");
    }

    private static void assertStance(GameTestHelper test, ServerPlayer player, int lane) {
        var expectedEye = feet(test, lane).add(0, player.getEyeHeight(), 0);
        var eye = player.getEyePosition();
        var aim = player.getViewVector(1);
        test.assertTrue(eye.distanceToSqr(expectedEye) < 1e-8
                        && aim.z > .999 && Math.abs(aim.x) < .001 && Math.abs(aim.y) < .001,
                "visitor holds the authored southward lane " + lane + " at " + eye + " with gaze " + aim);
    }

    private static Admission launch(GameTestHelper test, ServerPlayer player) {
        CircleAuthoringService.newCircle(player, "station_beam");
        test.assertTrue(CircleAuthoringService.place(player, 0, 0, "VM_BEAM"), "visitor authored the Beam sigil");
        test.assertTrue(CircleAuthoringService.parameterize(player, 0, 0, Integer.toString(BUDGET)),
                "visitor set the shared beam budget");
        test.assertTrue(CircleAuthoringService.place(player, 0, 1, "EXECUTE"), "ordinary terminal sigil");
        var quote = CircleAuthoringService.quote(player, CastingMethod.BARE).orElseThrow();
        var design = CircleAuthoringService.session(player).current();
        var settled = new AtomicReference<ResourceEscrow.Outcome>();
        test.assertTrue(CircleAuthoringService.activateCircleAt(player, design, true, player.getEyePosition(),
                CastingMethod.BARE, true, ItemStack.EMPTY, settled::set), "normal survival cast admitted");
        test.assertValueEqual(CastingResourceService.activeCount(player.getUUID()), 1, "normal paid reservation");
        assertDebit(test, player, quote);
        return new Admission(quote, settled);
    }

    private static void assertSettled(GameTestHelper test, ServerPlayer player, Admission cast) {
        test.assertValueEqual(cast.settled.get(), ResourceEscrow.Outcome.SUCCESS, "actual optic cast settled successfully");
        test.assertValueEqual(CastingResourceService.activeCount(player.getUUID()), 0, "no unfinished escrow");
        assertDebit(test, player, cast.quote);
    }

    private static void assertDebit(GameTestHelper test, ServerPlayer player, CastQuote quote) {
        double expected = INITIAL_MANA - quote.finalCost().mana() - quote.finalCost().upkeep();
        double actual = ManaData.available(player);
        test.assertTrue(actual < INITIAL_MANA && Math.abs(actual - expected) < .000001,
                "actual debit matches the ordinary quote: expected " + expected + ", actual " + actual);
    }

    private static PersistentEffectContract requireLease(GameTestHelper test, ServerPlayer player, long expectedTicks) {
        var leases = leases(test, player);
        test.assertValueEqual(leases.size(), 1, "precisely one bound light lease for this participant");
        var lease = leases.getFirst();
        test.assertValueEqual(lease.handles().size(), 1, "only the real endpoint is leased");
        test.assertValueEqual(lease.naturalDeadlineTick() - lease.startTick(), expectedTicks,
                "remaining paid beam energy determines the exact lifetime");
        return lease;
    }

    private static List<PersistentEffectContract> leases(GameTestHelper test, ServerPlayer player) {
        return PersistentEffectSavedData.get(test.getLevel()).ledger().entries().values().stream()
                .filter(effect -> effect.ownerId().equals(player.getUUID())).toList();
    }

    private static void assertBackstops(GameTestHelper test) {
        for (int lane : new int[]{CLEAR, BLUE}) {
            test.assertBlockPresent(Blocks.QUARTZ_BRICKS, stop(lane));
            test.assertBlockNotPresent(TemporarySpellContent.mageLight(), stop(lane).south());
        }
        test.assertBlockPresent(Blocks.GLASS, window(CLEAR));
        test.assertBlockPresent(Blocks.BLUE_STAINED_GLASS, window(BLUE));
    }

    private static ServerPlayer visitor(GameTestHelper test, int lane) {
        var world = test.getLevel();
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "light" + id.toString().substring(0, 8)), false);
        var player = new ServerPlayer(world.getServer(), world, cookie.gameProfile(), cookie.clientInformation());
        var link = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(link);
        world.getServer().getPlayerList().placeNewPlayer(link, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        player.setNoGravity(true);
        var feet = feet(test, lane);
        player.moveTo(feet.x, feet.y, feet.z, 0, 0);
        // The server ray uses living-entity head rotation, not only teleport yaw.
        // Pin the same pose as the pending login teleport for the embedded client.
        player.lookAt(EntityAnchorArgument.Anchor.EYES, player.getEyePosition().add(0, 0, 1));
        player.connection.teleport(feet.x, feet.y, feet.z, player.getYRot(), player.getXRot());
        player.setDeltaMovement(Vec3.ZERO);
        player.setKnownMovement(Vec3.ZERO);
        player.setData(PlayerAttachmentContent.NATURAL_ELEMENT, "FIRE");
        ManaData.setForTesting(player, INITIAL_MANA, INITIAL_MANA);
        test.assertTrue(!player.isCreative() && !player.getAbilities().instabuild && !player.hasPermissions(2),
                "ordinary connected survival visitor");
        return player;
    }

    private static void cleanup(GameTestHelper test, ServerPlayer player) {
        var server = test.getLevel().getServer();
        leases(test, player).forEach(effect -> PersistentEffectService.cancelCommitted(server, effect.effectId()));
        if (!player.isRemoved()) server.getPlayerList().remove(player);
    }

    private static List<String> sign(GameTestHelper test, BlockPos pos) {
        SignBlockEntity sign = test.getBlockEntity(pos);
        return List.of(0, 1, 2, 3).stream()
                .map(index -> sign.getFrontText().getMessage(index, false).getString()).toList();
    }

    private static Vec3 feet(GameTestHelper test, int lane) {
        return Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(lane, 2, 1)));
    }

    private static BlockPos window(int lane) { return new BlockPos(lane, 3, 4); }
    private static BlockPos end(int lane) { return new BlockPos(lane, 3, 6); }
    private static BlockPos stop(int lane) { return new BlockPos(lane, 3, 7); }
    private static Vector3 vector(Vec3 v) { return new Vector3(v.x, v.y, v.z); }
    private record Admission(CastQuote quote, AtomicReference<ResourceEscrow.Outcome> settled) {}
}
