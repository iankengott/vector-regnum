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
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.physics.Optics;
import vectorregnum.core.vm2.Vector3;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.OpticalWorld;
import vectorregnum.neoforge.PlayerAttachmentContent;
import vectorregnum.neoforge.TemporarySpellContent;
import vectorregnum.neoforge.effect.PersistentEffectService;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class IronLightStationGameTests {
    // Vanilla templates begin one block above the GameTest structure-block origin.
    private static final BlockPos MARKER = new BlockPos(10, 1, 1);
    private static final BlockPos IRON = new BlockPos(10, 3, 4);
    private static final BlockPos REAR_STOP = new BlockPos(10, 3, 0);
    private static final BlockPos RETURN = new BlockPos(10, 3, 1);
    private static final BlockPos FAR_STOP = new BlockPos(10, 3, 7);
    private static final int BUDGET = 24;
    private static final double MANA = 5_000;

    @GameTest(template = "teaching/light_station", batch = "light_station_iron_return_isolated", timeoutTicks = 238)
    public void ironLaneReturnsAPaidBeamBehindTheOriginalEyeForExactly170Ticks(GameTestHelper t) {
        t.assertBlockPresent(Blocks.POLISHED_ANDESITE, MARKER);
        t.assertBlockPresent(Blocks.AIR, RETURN);
        assertUnchangedSurfaces(t);
        SignBlockEntity sign = t.getBlockEntity(new BlockPos(9, 2, 0));
        t.assertValueEqual(sign.getFrontText().getMessage(1, false).getString(), "Look behind.",
                "actual authored mirror clue");
        var visitor = join(t);
        var world = t.getLevel();
        Runnable close = () -> {
            var server = world.getServer();
            PersistentEffectService.ownedBy(visitor)
                    .forEach(effect -> PersistentEffectService.cancelCommitted(server, effect.effectId()));
            if (server.getPlayerList().getPlayer(visitor.getUUID()) == visitor) server.getPlayerList().remove(visitor);
        };
        step(close, () -> {
            var eye = visitor.getEyePosition();
            var aim = visitor.getViewVector(1);
            t.assertTrue(aim.z > .999 && Math.abs(aim.y) < .001, "ordinary caster faces straight down the southbound lane");
            t.assertValueEqual(visitor.blockPosition().below(), t.absolutePos(MARKER), "stood on the real marker");
            var optical = new OpticalWorld(visitor);
            var reflected = Optics.trace(vector(eye), vector(aim), BUDGET, optical);
            var endpoint = new BlockPos(reflected.x(), reflected.y(), reflected.z());
            t.assertValueEqual(reflected.stop(), Optics.Stop.OPAQUE, "return hit the real opaque rear stop");
            t.assertValueEqual(endpoint, t.absolutePos(RETURN), "same voxel as original eye at its backstop side");
            t.assertValueEqual(BlockPos.containing(eye), endpoint, "not a claim about a different return voxel");
            t.assertTrue(Vec3.atCenterOf(endpoint).z < eye.z, "lamp center is genuinely behind original eye");
            var last = reflected.segments().getLast();
            t.assertTrue(last.to().z() < last.from().z() && last.to().z() < eye.z
                            && Math.abs(last.to().z() - (t.absolutePos(REAR_STOP).getZ() + 1)) < 1e-6,
                    "backward leg crosses behind the eye and terminates on the rear stone face");
            t.assertValueEqual(reflected.remaining(), 17, "prepaid beam returns 17 units after one iron reflection");
            t.assertTrue(optical.validate(), "actual path was loaded, unchanged, and authorized");

            var design = new MagicCircle(1, "station-iron-return", "Iron lane experiment", 1, 8, List.of(
                    new PlacedSigil(new CircleCoordinate(0, 0), "VM_BEAM", List.of(CircleValue.number(BUDGET))),
                    new PlacedSigil(new CircleCoordinate(0, 1), "EXECUTE")));
            CircleAuthoringService.session(visitor).replaceDraft(design);
            CastQuote quote = CircleAuthoringService.quote(visitor, CastingMethod.BARE).orElseThrow();
            var outcome = new AtomicReference<ResourceEscrow.Outcome>();
            t.assertTrue(CircleAuthoringService.activateCircleAt(visitor, design, true, visitor.getEyePosition(),
                    CastingMethod.BARE, true, ItemStack.EMPTY, outcome::set), "ordinary paid survival cast admitted");
            t.assertValueEqual(CastingResourceService.activeCount(visitor.getUUID()), 1, "paid escrow opened once");
            assertPaid(t, visitor, quote);

            t.runAfterDelay(40, () -> step(close, () -> {
                t.assertValueEqual(outcome.get(), ResourceEscrow.Outcome.SUCCESS, "actual beam settled");
                t.assertValueEqual(CastingResourceService.activeCount(visitor.getUUID()), 0, "no pending VM escrow");
                assertPaid(t, visitor, quote);
                assertOnlyReturnLamp(t);
                var active = PersistentEffectService.ownedBy(visitor);
                t.assertValueEqual(active.size(), 1, "one real world lease");
                var lamp = active.getFirst();
                t.assertValueEqual(lamp.handles().size(), 1, "only the returned lamp is leased");
                t.assertValueEqual(lamp.naturalDeadlineTick() - lamp.startTick(), 170L,
                        "seventeen remaining energy units give exactly 170 ticks");
                t.runAfterDelay(lamp.naturalDeadlineTick() - world.getGameTime() - 2,
                        () -> step(close, () -> assertOnlyReturnLamp(t)));
                t.runAfterDelay(lamp.naturalDeadlineTick() - world.getGameTime() + 3, () -> {
                    try {
                        t.assertBlockPresent(Blocks.AIR, RETURN);
                        assertUnchangedSurfaces(t);
                    } finally {
                        close.run();
                    }
                    t.succeed();
                });
            }));
        });
    }

    private static void assertOnlyReturnLamp(GameTestHelper t) {
        t.assertBlockPresent(TemporarySpellContent.mageLight(), RETURN);
        for (int z : new int[]{2, 3, 5, 6, 8}) {
            t.assertBlockNotPresent(TemporarySpellContent.mageLight(), new BlockPos(10, 3, z));
        }
        assertUnchangedSurfaces(t);
    }

    private static void assertUnchangedSurfaces(GameTestHelper t) {
        t.assertBlockPresent(Blocks.IRON_BLOCK, IRON);
        t.assertBlockPresent(Blocks.QUARTZ_BRICKS, REAR_STOP);
        t.assertBlockPresent(Blocks.STONE_BRICKS, FAR_STOP);
    }

    private static void assertPaid(GameTestHelper t, ServerPlayer visitor, CastQuote quote) {
        double actual = MANA - ManaData.available(visitor);
        double expected = quote.finalCost().mana() + quote.finalCost().upkeep();
        t.assertTrue(actual > 0 && Math.abs(actual - expected) < 1e-6,
                "real mana and ongoing lamp upkeep match quote: " + actual + " vs " + expected);
    }

    private static Vector3 vector(Vec3 v) {
        return new Vector3(v.x, v.y, v.z);
    }

    private static ServerPlayer join(GameTestHelper t) {
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "mirror" + id.toString().substring(0, 8)), false);
        var world = t.getLevel();
        var p = new ServerPlayer(world.getServer(), world, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        world.getServer().getPlayerList().placeNewPlayer(connection, p, cookie);
        p.setGameMode(GameType.SURVIVAL);
        p.setNoGravity(true);
        var feet = Vec3.atBottomCenterOf(t.absolutePos(MARKER.above())).add(0, 0, .25);
        p.moveTo(feet.x, feet.y, feet.z, 0, 0);
        p.lookAt(EntityAnchorArgument.Anchor.EYES, p.getEyePosition().add(0, 0, 1));
        p.connection.teleport(feet.x, feet.y, feet.z, p.getYRot(), p.getXRot());
        p.setKnownMovement(Vec3.ZERO);
        p.setDeltaMovement(Vec3.ZERO);
        p.setData(PlayerAttachmentContent.NATURAL_ELEMENT, "FIRE");
        ManaData.setForTesting(p, MANA, MANA);
        t.assertTrue(!p.isCreative() && !p.getAbilities().instabuild && !p.hasPermissions(2), "ordinary visitor");
        return p;
    }

    private static void step(Runnable close, Runnable body) {
        try {
            body.run();
        } catch (RuntimeException | AssertionError failure) {
            close.run();
            throw failure;
        }
    }
}
