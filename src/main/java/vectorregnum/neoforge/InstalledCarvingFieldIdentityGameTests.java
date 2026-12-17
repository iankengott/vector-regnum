package vectorregnum.neoforge;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.circle.SpellArtifact;
import vectorregnum.core.circle.SpellArtifactPersistence;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class InstalledCarvingFieldIdentityGameTests {
    private static final BlockPos DEVICE = new BlockPos(5, 3, 3);
    private static final BlockPos SUPPORT = DEVICE.below();
    private static final BlockPos BESIDE = new BlockPos(3, 2, 3);
    private static final BlockPos FAR = new BlockPos(0, 2, 1);
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;
    private static final String PAYLOAD = "vector_regnum_artifact";
    private static final double MANA = 5_000;

    @GameTest(template = "empty", timeoutTicks = 125, batch = "tablet_sustained_identity_isolated")
    public void paidTabletFieldDoesNotSurviveIdenticalPhysicalReplacement(GameTestHelper t) {
        run(t, false);
    }

    @GameTest(template = "empty", timeoutTicks = 125, batch = "engraving_sustained_identity_isolated")
    public void paidEngravingFieldDoesNotSurviveIdenticalPhysicalReplacement(GameTestHelper t) {
        run(t, true);
    }

    private static void run(GameTestHelper t, boolean engraving) {
        var world = t.getLevel();
        var owner = join(t);
        t.setBlock(SUPPORT, Blocks.COPPER_BLOCK);
        t.setBlock(DEVICE, Blocks.AIR);
        var body = t.spawn(EntityType.PIG, DEVICE.above());
        body.setNoGravity(true);
        body.setNoAi(true);
        var atRest = Vec3.atBottomCenterOf(t.absolutePos(DEVICE.above())).add(0, .03, 0);
        t.onEachTick(() -> {
            if (body.isAlive()) {
                body.setPos(atRest);
                body.setDeltaMovement(Vec3.ZERO);
            }
        });
        Runnable cleanup = () -> {
            body.discard();
            world.getServer().getPlayerList().remove(owner);
        };
        step(cleanup, () -> {
            var shape = new MagicCircle(1, "identity-field", "Carved field", 1, 8, List.of(
                    energy(0, "BODY", 3), energy(1, "ANCHOR", 1), energy(2, "FIELD_RADIUS", 6),
                    energy(3, "FIELD_PROFILE", 3), energy(4, "AXIS", 6), energy(5, "THRUST", 75),
                    new PlacedSigil(new CircleCoordinate(0, 6), "EXECUTE")));
            var ready = engraving ? SpellArtifact.engraving("placed-field", shape) : SpellArtifact.tablet("placed-field", shape);
            owner.setItemInHand(HAND, CircleAuthoringService.createArtifactStack(ready));
            t.assertTrue(click(t, owner, SUPPORT, Direction.UP).consumesAction(), "placed a physical bound item");
            t.assertTrue(owner.getMainHandItem().isEmpty(), "placed item consumed by survival use");
            SpellTabletBlockEntity original = t.getBlockEntity(DEVICE);
            t.assertValueEqual(artifact(t, original), ready, "physical placement conveyed ready payload");
            t.assertTrue(click(t, owner, DEVICE, Direction.WEST).consumesAction(), "ordinary click activated original");
            t.assertTrue(ManaData.available(owner) < MANA, "original activation immediately reserved mana");
            Vec3 center = Vec3.atBottomCenterOf(t.absolutePos(DEVICE));

            t.runAfterDelay(48, () -> step(cleanup, () -> {
                var settled = artifact(t, original);
                t.assertValueEqual(settled.successfulActivations(), 1L, "original activation already settled once");
                t.assertValueEqual(CastingResourceService.activeCount(owner.getUUID()), 0, "not a wind-up or active escrow");
                double firstPaid = ManaData.available(owner);
                t.assertTrue(firstPaid < MANA, "original activation consumed payment");
                assertFields(t, owner, center, 1);

                move(t, owner, FAR);
                t.assertFalse(original.mayActivate(owner), "the owner moved beyond new-click reach");
                t.runAfterDelay(5, () -> step(cleanup, () -> {
                    assertFields(t, owner, center, 1); // A settled, authorized source is not tethered to input reach.
                    var saved = original.saveWithFullMetadata(world.registryAccess());
                    var state = original.getBlockState();
                    t.setBlock(DEVICE, Blocks.AIR);
                    t.setBlock(DEVICE, state);
                    SpellTabletBlockEntity replacement = t.getBlockEntity(DEVICE);
                    replacement.loadWithComponents(saved.copy(), world.registryAccess());
                    t.assertTrue(replacement != original && replacement.getBlockState() == state,
                            "same interned block state and position with a different block entity");
                    t.assertValueEqual(artifact(t, replacement), settled, "exact persisted carving restored");
                    t.runAfterDelay(5, () -> step(cleanup, () -> {
                        assertFields(t, owner, center, 0);
                        t.assertValueEqual(ManaData.available(owner), firstPaid, "committed work was not refunded");
                        t.assertValueEqual(artifact(t, replacement), settled, "stale field changed no replacement data");
                        move(t, owner, BESIDE);
                        t.assertTrue(click(t, owner, DEVICE, Direction.WEST).consumesAction(),
                                "new physical medium accepts a fresh ordinary activation");
                        t.assertTrue(ManaData.available(owner) < firstPaid, "fresh activation independently paid");
                        t.runAfterDelay(48, () -> {
                            try {
                                assertFields(t, owner, center, 1);
                                t.assertValueEqual(artifact(t, replacement),
                                        settled.recordSuccessfulActivation().artifact(), "only one new success counted");
                                t.assertTrue(ManaData.available(owner) < firstPaid, "both paid casts remained paid");
                            } finally {
                                cleanup.run();
                            }
                            t.succeed();
                        });
                    }));
                }));
            }));
        });
    }

    private static void assertFields(GameTestHelper t, ServerPlayer owner, Vec3 center, int count) {
        var fields = MotionCast.visibleFields(owner).stream().filter(field -> field.center().equals(center)
                && field.direction().x > .99 && field.strength() > 0).toList();
        t.assertValueEqual(fields.size(), count, "number of valid funded fields from this exact carving");
    }

    private static SpellArtifact artifact(GameTestHelper t, SpellTabletBlockEntity tablet) {
        return SpellArtifactPersistence.decode(tablet.saveWithFullMetadata(t.getLevel().registryAccess()).getString(PAYLOAD));
    }

    private static InteractionResult click(GameTestHelper t, ServerPlayer p, BlockPos local, Direction side) {
        BlockPos pos = t.absolutePos(local);
        var hit = Vec3.atCenterOf(pos).add(Vec3.atLowerCornerOf(side.getNormal()).scale(.5));
        return p.gameMode.useItemOn(p, t.getLevel(), p.getItemInHand(HAND), HAND,
                new BlockHitResult(hit, side, pos, false));
    }

    private static PlacedSigil energy(int slot, String op, int n) {
        return new PlacedSigil(new CircleCoordinate(0, slot), "VM_" + op, List.of(CircleValue.number(n)));
    }

    private static ServerPlayer join(GameTestHelper t) {
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "carving" + id.toString().substring(0, 8)), false);
        var world = t.getLevel();
        var p = new ServerPlayer(world.getServer(), world, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        world.getServer().getPlayerList().placeNewPlayer(connection, p, cookie);
        p.setGameMode(GameType.SURVIVAL);
        p.setNoGravity(true);
        move(t, p, BESIDE);
        p.setData(PlayerAttachmentContent.NATURAL_ELEMENT, "FIRE");
        ManaData.setForTesting(p, MANA, MANA);
        t.assertTrue(!p.isCreative() && !p.getAbilities().instabuild && !p.hasPermissions(2), "ordinary paid survival caster");
        return p;
    }

    private static void move(GameTestHelper t, ServerPlayer p, BlockPos local) {
        var point = Vec3.atBottomCenterOf(t.absolutePos(local));
        p.moveTo(point.x, point.y, point.z, -90, 0);
        p.setDeltaMovement(Vec3.ZERO);
        p.setKnownMovement(Vec3.ZERO);
    }

    private static void step(Runnable cleanup, Runnable behavior) {
        try {
            behavior.run();
        } catch (RuntimeException | AssertionError failure) {
            cleanup.run();
            throw failure;
        }
    }
}
