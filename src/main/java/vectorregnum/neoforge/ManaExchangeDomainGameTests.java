package vectorregnum.neoforge;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.physics.Energy;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ProgressionContent;

@GameTestHolder(VectorRegnumMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ManaExchangeDomainGameTests {
    @GameTest(template = "empty", timeoutTicks = 35, batch = "reciprocal_mana_domain_isolated")
    public static void realDomainIsReadOnlyAndRechecksClaimOcclusionHeatAndExactNodeIdentity(GameTestHelper test) {
        var f = new Fixture(test);
        f.guard(() -> {
            f.setup();
            var valid = f.prepared();
            var initial = f.inputValues(4, Energy.AMBIENT);
            test.assertValueEqual(valid.inputs(), initial, "same authorized node and two actual materials");
            test.assertTrue(valid.stillValid(), "exact current world inputs can be revalidated");
            test.assertValueEqual(ManaData.available(f.caster), 0.0, "preparation creates no free mana");
            test.assertValueEqual(f.charge(), 4, "preparation does not debit a real node");
            test.assertTrue(ManaData.attunedSource(f.caster) == null, "preparation is not permission to draw or attune");

            // A real stone voxel obstructs only the neighboring receiver.
            f.set(f.wall, Blocks.STONE.defaultBlockState());
            var blocked = f.clip(Vec3.atCenterOf(f.receiver));
            test.assertTrue(blocked.getType() == HitResult.Type.BLOCK && blocked.getBlockPos().equals(f.wall),
                    "actual receipt line first touches the introduced receiver-only screen");
            f.blocked(valid, "hidden receiver");
            f.set(f.wall, Blocks.AIR.defaultBlockState());

            var permission = SpellGroundTrial.get(f.world);
            var owner = UUID.randomUUID();
            var key = MultiplayerLifecycleService.key(f.world, f.receiver);
            test.assertFalse(key.equals(MultiplayerLifecycleService.key(f.world, f.focus))
                    || key.equals(MultiplayerLifecycleService.key(f.world, f.node)),
                    "claim can change only the receiver column");
            var claimed = permission.ledger().claim(key, owner, "", ClaimLedger.Access.OWNER_ONLY);
            test.assertTrue(claimed.accepted() && permission.replace(claimed.ledger()), "real exclusive claim acquired");
            try {
                f.blocked(valid, "receiver claim while the actual focus is still visible");
            } finally {
                permission.replace(permission.ledger().release(key, owner, false).ledger());
            }

            f.set(f.receiver, Blocks.IRON_BLOCK.defaultBlockState());
            test.assertFalse(valid.stillValid(), "old draft cannot write to a changed solid state");
            test.assertValueEqual(f.prepared().inputs().receiver().material(), Energy.Material.IRON,
                    "new actual visible site is sampled independently");
            f.set(f.receiver, Blocks.COPPER_BLOCK.defaultBlockState());
            f.changeHeat(Energy.AMBIENT + 13);
            test.assertFalse(valid.stillValid(), "old snapshot invalidates if the real material heat changes");
            test.assertValueEqual(f.prepared().inputs(), f.inputValues(4, Energy.AMBIENT + 13),
                    "new draft observes exact current thermal cell without reusing old values");
            f.changeHeat(Energy.AMBIENT);

            // Existing node state and actor remain identical, but its actual
            // block entity is replaced. This differentiates identity from value.
            var previous = f.world.getChunkSource().getChunkNow(f.node.getX() >> 4, f.node.getZ() >> 4)
                    .getBlockEntities().get(f.node);
            var sameNode = f.nodeState();
            f.set(f.node, Blocks.AIR.defaultBlockState());
            f.set(f.node, sameNode);
            var replacement = f.world.getChunkSource().getChunkNow(f.node.getX() >> 4, f.node.getZ() >> 4)
                    .getBlockEntities().get(f.node);
            test.assertTrue(replacement != null && replacement != previous, "actual same-state node entity replacement");
            test.assertFalse(valid.stillValid(), "stale same-state original node identity cannot commit");
            var current = f.prepared();
            test.assertValueEqual(current.inputs(), initial, "equal numerical input from freshly authorized identity");
            test.assertTrue(current.stillValid(), "new node has independent current authority");

            f.set(f.node, sameNode.setValue(ManaCrystalNodeBlock.CHARGE, 3));
            test.assertFalse(current.stillValid(), "old exact charge no longer authorizes a later commit");
            var finalDraft = f.prepared();
            test.assertValueEqual(finalDraft.inputs(), f.inputValues(3, Energy.AMBIENT), "actual remaining finite reserve");
            var unloaded = f.focus.offset(100_000, 0, 0);
            test.assertTrue(f.world.getChunkSource().getChunkNow(unloaded.getX() >> 4, unloaded.getZ() >> 4) == null,
                    "far supplied probe is genuinely unavailable");
            test.assertTrue(ManaExchangeDomain.prepare(f.caster, unloaded, f.actualFocus(), Energy.Face.EAST).isEmpty()
                            && f.world.getChunkSource().getChunkNow(unloaded.getX() >> 4, unloaded.getZ() >> 4) == null,
                    "a missing coordinate is never acquired or loaded by preparation");
            test.assertTrue(ManaExchangeDomain.prepare(f.caster, f.node, f.actualFocus().withPosition(f.receiver),
                            Energy.Face.EAST).isEmpty(), "server's actually selected collider cannot be substituted");

            test.runAfterDelay(1, () -> f.guard(() -> {
                test.assertFalse(finalDraft.stillValid(), "candidate cannot be reused even one tick later");
                test.assertTrue(f.prepared().stillValid(), "unchanged authorized geometry permits a fresh read");
                test.assertValueEqual(f.charge(), 3, "no real charge consumed by any dry preparation");
                test.assertValueEqual(ManaData.available(f.caster), 0.0, "no hidden payer balance changes");
                test.assertValueEqual(CastingResourceService.activeCount(f.caster.getUUID()), 0, "no dry-read escrow");
                f.close();
                test.succeed();
            }));
        });
    }

    private static final class Fixture {
        final GameTestHelper test;
        final ServerLevel world;
        final BlockPos focus, receiver, node, wall;
        final ServerPlayer caster;
        final EmbeddedChannel channel;
        final Map<BlockPos, BlockState> saved = new LinkedHashMap<>();
        boolean heatChanged, closed;

        Fixture(GameTestHelper test) {
            this.test = test;
            world = test.getLevel();
            // The chunk edge can lie in another test's plot, so stay above every plot.
            var base = test.absolutePos(new BlockPos(2, 27, 2));
            focus = new BlockPos((base.getX() & ~15) + 15, base.getY(), (base.getZ() & ~15) + 6);
            receiver = focus.east();
            node = focus.offset(-2, 0, -2);
            wall = receiver.north();
            var id = UUID.randomUUID();
            var cookie = CommonListenerCookie.createInitial(
                    new GameProfile(id, "exchange" + id.toString().substring(0, 7)), false);
            var link = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(link);
            caster = new ServerPlayer(world.getServer(), world, cookie.gameProfile(), cookie.clientInformation());
            world.getServer().getPlayerList().placeNewPlayer(link, caster, cookie);
        }

        void setup() {
            for (int x = -3; x <= 2; x++) for (int y = 0; y <= 3; y++) for (int z = -4; z <= 1; z++) {
                var p = focus.offset(x, y, z);
                var chunk = world.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4);
                test.assertTrue(chunk != null, "disposable domain uses only already loaded columns: " + p);
                if (!chunk.getBlockState(p).isAir()) set(p, Blocks.AIR.defaultBlockState());
            }
            set(focus, Blocks.COPPER_BLOCK.defaultBlockState());
            set(receiver, Blocks.COPPER_BLOCK.defaultBlockState());
            set(node, ProgressionContent.manaCrystalNode().defaultBlockState()
                    .setValue(ManaCrystalNodeBlock.CHARGE, 4));
            caster.setGameMode(GameType.SURVIVAL);
            caster.setNoGravity(true);
            var feet = Vec3.atLowerCornerOf(focus.north(3)).add(.25, 0, .5);
            caster.setPos(feet);
            caster.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(focus));
            caster.connection.teleport(feet.x, feet.y, feet.z, caster.getYRot(), caster.getXRot());
            test.assertTrue(!caster.hasPermissions(2) && !caster.isCreative(), "current real ordinary survival actor");
            test.assertTrue(ManaData.available(caster) == 0 && ManaData.attunedSource(caster) == null,
                    "live reader has no funded reserve or source link");
        }

        BlockHitResult clip(Vec3 end) {
            var eye = caster.getEyePosition();
            test.assertTrue(InstrumentSight.allSightlineChunksLoaded(eye, end,
                    (x, z) -> world.getChunkSource().getChunkNow(x, z) != null), "real padded probe is loaded");
            return world.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, caster));
        }

        BlockHitResult actualFocus() {
            var eye = caster.getEyePosition();
            var end = eye.add(caster.getViewVector(1).scale(4.5));
            var hit = clip(end);
            test.assertTrue(hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(focus),
                    "the actual thermal focus remains the first aimed collider, got " + hit.getType()
                            + " at " + hit.getBlockPos());
            return hit;
        }

        ManaExchangeDomain.Draft prepared() {
            return ManaExchangeDomain.prepare(caster, node, actualFocus(), Energy.Face.EAST).orElseThrow(
                    () -> new AssertionError("actual loaded visible caster, finite node and straight copper route must prepare"));
        }

        void blocked(ManaExchangeDomain.Draft previous, String reason) {
            test.assertTrue(ManaExchangeDomain.prepare(caster, node, actualFocus(), Energy.Face.EAST).isEmpty()
                    && !previous.stillValid(), reason + " prevents both new and stale drafts");
        }

        ManaExchangeDomain.Inputs inputValues(int charges, int receiverHeat) {
            var cell = Energy.Cell.ambient(world.getGameTime());
            return new ManaExchangeDomain.Inputs(Energy.Face.EAST, new Energy.Contact(cell, Energy.Material.COPPER),
                    new Energy.Contact(cell.withHeat(receiverHeat), Energy.Material.COPPER), charges);
        }

        void changeHeat(int heat) {
            heatChanged = true;
            ThermalStorage.get(world).write(receiver, Blocks.COPPER_BLOCK.defaultBlockState(),
                    Energy.Cell.ambient(world.getGameTime()).withHeat(heat), caster);
        }

        BlockState nodeState() { return world.getBlockState(node); }
        int charge() { return nodeState().getValue(ManaCrystalNodeBlock.CHARGE); }

        void set(BlockPos pos, BlockState value) {
            var chunk = world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            test.assertTrue(chunk != null, "never force-load a changed test cell");
            if (!saved.containsKey(pos)) {
                test.assertTrue(chunk.getBlockEntity(pos) == null, "do not replace an unrelated preexisting entity");
                saved.put(pos, chunk.getBlockState(pos));
            }
            world.setBlockAndUpdate(pos, value);
        }

        void guard(Runnable action) {
            try {
                action.run();
            } catch (RuntimeException | Error failure) {
                close();
                throw failure;
            }
        }

        void close() {
            if (closed) return;
            closed = true;
            if (heatChanged) changeHeat(Energy.AMBIENT);
            world.getServer().getPlayerList().remove(caster);
            channel.finishAndReleaseAll();
            var positions = new ArrayList<>(saved.keySet());
            Collections.reverse(positions);
            for (var p : positions) world.setBlockAndUpdate(p, saved.get(p));
        }
    }
}
