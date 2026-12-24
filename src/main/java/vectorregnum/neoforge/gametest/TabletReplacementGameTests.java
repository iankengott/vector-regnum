package vectorregnum.neoforge.gametest;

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
import vectorregnum.core.physics.Energy;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.NeoForgeVmService;
import vectorregnum.neoforge.PlayerAttachmentContent;
import vectorregnum.neoforge.SpellMediaContent;
import vectorregnum.neoforge.SpellTabletBlockEntity;
import vectorregnum.neoforge.ThermalStorage;

/** Checks exact placed-medium identity, not only identical data or coordinates. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class TabletReplacementGameTests {
    private static final BlockPos TABLET = new BlockPos(5, 3, 3);
    private static final BlockPos SUPPORT = TABLET.below();
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;
    private static final double MANA = 5_000;
    private static final int HEAT = 32;
    private static final String PAYLOAD = "vector_regnum_artifact";

    @GameTest(template = "empty", batch = "tablet_exact_replacement_isolated", timeoutTicks = 100)
    public void identicalInstalledTabletReplacementCannotInheritPaidWindup(GameTestHelper t) {
        var world = t.getLevel();
        var owner = join(t);
        Runnable close = () -> world.getServer().getPlayerList().remove(owner);
        step(close, () -> {
            t.setBlock(SUPPORT, Blocks.AMETHYST_BLOCK);
            t.setBlock(SUPPORT.below(), Blocks.OBSIDIAN);
            t.setBlock(TABLET, Blocks.AIR);
            var circle = new MagicCircle(1, "tablet-identity-trial", "Installed heat trial", 1, 8, List.of(
                    new PlacedSigil(new CircleCoordinate(0, 0), "VM_HEAT", List.of(CircleValue.number(HEAT))),
                    new PlacedSigil(new CircleCoordinate(0, 1), "EXECUTE")));
            var ready = SpellArtifact.tablet("one-installation", circle);
            owner.setItemInHand(HAND, CircleAuthoringService.createArtifactStack(ready));
            t.assertTrue(click(t, owner, SUPPORT, Direction.UP).consumesAction(), "ordinary item placement creates carving");
            t.assertTrue(owner.getMainHandItem().isEmpty(), "placement consumed the actual tablet item");
            t.assertBlockPresent(SpellMediaContent.carvedTablet(), TABLET);
            SpellTabletBlockEntity original = t.getBlockEntity(TABLET);
            t.assertValueEqual(decoded(t, original), ready, "physical placement installed the complete ready item data");
            t.assertTrue(original.mayActivate(owner), "live survival player is permitted to use this carving");

            owner.setItemInHand(HAND, new net.minecraft.world.item.ItemStack(vectorregnum.neoforge.VectorRegnumContent.RESONANCE_LENS.get()));
            var shape = t.getBlockState(TABLET).getShape(world, t.absolutePos(TABLET)).bounds().getCenter();
            owner.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, Vec3.atLowerCornerOf(t.absolutePos(TABLET)).add(shape));
            t.assertTrue(click(t, owner, TABLET, Direction.WEST).consumesAction(), "the lens reads the carving");
            t.assertTrue(ManaData.available(owner) == MANA, "and does not cast it");
            long gates = vectorregnum.neoforge.ResonanceLensItem.gates(owner, t.absolutePos(TABLET));
            com.mojang.logging.LogUtils.getLogger().info("QUANTUM_SIGILS heat={} gates={}", HEAT, gates);
            t.assertTrue(gates > 1_024 && gates < 1_024 * MANA, "a carving is made of thousands of quantum sigils: " + gates);
            t.assertTrue(vectorregnum.neoforge.ResonanceLensItem.gates(owner, t.absolutePos(SUPPORT)) == 0, "plain stone has none");
            owner.setItemInHand(HAND, net.minecraft.world.item.ItemStack.EMPTY);
            owner.setYRot(-90);
            owner.setXRot(0);
            t.assertTrue(click(t, owner, TABLET, Direction.WEST).consumesAction(), "ordinary block click starts casting");
            t.assertTrue(ManaData.available(owner) < MANA, "original reserves real mana");
            t.assertValueEqual(heat(t), Energy.AMBIENT, "admission did not publish heat");

            t.runAfterDelay(2, () -> step(close, () -> {
                // Preserve genuine installed world data byte-for-byte. Removing the
                // old block first guarantees a replacement BE at the same address.
                var installedNbt = original.saveWithFullMetadata(world.registryAccess());
                String payload = installedNbt.getString(PAYLOAD);
                var installed = SpellArtifactPersistence.decode(payload);
                t.assertValueEqual(installed.state(), SpellArtifact.State.INSTALLED, "snapshot of an installed medium");
                t.assertValueEqual(installed.successfulActivations(), 0L, "still winding up");
                t.assertTrue(CastingResourceService.reservedMana(owner.getUUID()) > 0,
                        "replacement occurs while original escrow is live");
                var originalState = original.getBlockState();
                t.setBlock(TABLET, Blocks.AIR);
                t.setBlock(TABLET, originalState);
                SpellTabletBlockEntity replacement = t.getBlockEntity(TABLET);
                replacement.loadWithComponents(installedNbt.copy(), world.registryAccess());
                t.assertTrue(original != replacement, "a new block entity now owns the same position");
                t.assertFalse(original.mayActivate(owner), "detached original no longer authorizes the cast");
                t.assertTrue(replacement.mayActivate(owner), "identical replacement is valid for fresh casts");
                t.assertValueEqual(payload(t, replacement), payload, "no payload, owner, anchor or state changed");

                t.runAfterDelay(4, () -> step(close, () -> assertDenied(t, owner, replacement, payload)));
                t.runAfterDelay(40, () -> step(close, () -> {
                    assertDenied(t, owner, replacement, payload);
                    t.assertTrue(click(t, owner, TABLET, Direction.WEST).consumesAction(),
                            "legitimate new click starts its own independent cast");
                    t.assertTrue(ManaData.available(owner) < MANA, "new activation independently funded");
                    t.runAfterDelay(35, () -> {
                        try {
                            t.assertValueEqual(heat(t), Energy.AMBIENT + HEAT, "the replacement can cast once when paid");
                            t.assertValueEqual(decoded(t, replacement), installed.recordSuccessfulActivation().artifact(),
                                    "only the independent replacement cast counted");
                            t.assertTrue(ManaData.available(owner) < MANA, "no duplicate or late refund was credited");
                        } finally {
                            close.run();
                        }
                        t.succeed();
                    });
                }));
            }));
        });
    }

    @GameTest(template = "empty", batch = "tablet_in_place_save_load_isolated", timeoutTicks = 100)
    public void changedInstalledSaveOnSameBlockEntityInvalidatesOriginalPaidPlan(GameTestHelper t) {
        var world = t.getLevel();
        var owner = join(t);
        Runnable close = () -> world.getServer().getPlayerList().remove(owner);
        step(close, () -> {
            t.setBlock(SUPPORT, Blocks.AMETHYST_BLOCK);
            t.setBlock(SUPPORT.below(), Blocks.OBSIDIAN);
            t.setBlock(TABLET, Blocks.AIR);

            // Produce the alternate installed record through normal physical
            // placement and use. No test-written NBT keys or fake anchor edits.
            ManaData.setForTesting(owner, MANA, 0);
            int revisedHeat = 16;
            var candidate = place(t, owner, "alternate-tablet", revisedHeat);
            t.assertTrue(click(t, owner, TABLET, Direction.WEST).consumesAction(), "ordinary use installs alternate carving");
            var alternate = decoded(t, candidate);
            t.assertValueEqual(alternate.state(), SpellArtifact.State.INSTALLED, "actual alternate installed record");
            t.assertValueEqual(alternate.successfulActivations(), 0L, "unfunded fixture installed but did not cast");
            t.assertValueEqual(CastingResourceService.activeCount(owner.getUUID()), 0, "no alternate wind-up yet");
            t.assertValueEqual(heat(t), Energy.AMBIENT, "unfunded alternate never executed");
            var alternateSave = candidate.saveWithFullMetadata(world.registryAccess());
            String alternatePayload = alternateSave.getString(PAYLOAD);

            t.setBlock(TABLET, Blocks.AIR);
            var original = place(t, owner, "original-tablet", HEAT);
            ManaData.setForTesting(owner, MANA, MANA);
            t.assertTrue(click(t, owner, TABLET, Direction.WEST).consumesAction(), "paid original casting began");
            t.assertTrue(ManaData.available(owner) < MANA, "original reserves the ordinary cost");
            t.runAfterDelay(2, () -> step(close, () -> {
                var prior = decoded(t, original);
                t.assertValueEqual(prior.installedAt(), alternate.installedAt(), "same lawful world address");
                t.assertTrue(!prior.circle().equals(alternate.circle()), "different independent program revision");
                t.assertTrue(CastingResourceService.reservedMana(owner.getUUID()) > 0, "original is still pending");

                // Simulate a world-state restore on the already loaded block
                // entity: only its persisted artifact changes, not position or state.
                original.loadWithComponents(alternateSave.copy(), world.registryAccess());
                SpellTabletBlockEntity loaded = t.getBlockEntity(TABLET);
                t.assertTrue(loaded == original && original.mayActivate(owner), "same exact loaded and reachable tablet");
                t.assertValueEqual(payload(t, loaded), alternatePayload, "alternate production save loaded intact");

                t.runAfterDelay(4, () -> step(close, () -> assertDenied(t, owner, loaded, alternatePayload)));
                t.runAfterDelay(40, () -> step(close, () -> {
                    assertDenied(t, owner, loaded, alternatePayload);
                    t.assertTrue(click(t, owner, TABLET, Direction.WEST).consumesAction(),
                            "fresh click activates the restored program independently");
                    t.assertTrue(ManaData.available(owner) < MANA, "restored program reserves a new payment");
                    t.runAfterDelay(35, () -> {
                        try {
                            t.assertValueEqual(heat(t), Energy.AMBIENT + revisedHeat,
                                    "only alternate heat publishes, not stale original heat");
                            t.assertValueEqual(decoded(t, loaded), alternate.recordSuccessfulActivation().artifact(),
                                    "only the new cast changes the alternate success counter");
                            t.assertTrue(ManaData.available(owner) < MANA, "new cast stayed paid");
                        } finally {
                            close.run();
                        }
                        t.succeed();
                    });
                }));
            }));
        });
    }

    private static SpellTabletBlockEntity place(GameTestHelper t, ServerPlayer owner, String id, int heat) {
        var circle = new MagicCircle(1, id, "Restored carving", 1, 8, List.of(
                new PlacedSigil(new CircleCoordinate(0, 0), "VM_HEAT", List.of(CircleValue.number(heat))),
                new PlacedSigil(new CircleCoordinate(0, 1), "EXECUTE")));
        var ready = SpellArtifact.tablet(id, circle);
        owner.setItemInHand(HAND, CircleAuthoringService.createArtifactStack(ready));
        t.assertTrue(click(t, owner, SUPPORT, Direction.UP).consumesAction(), "placed real bound item");
        t.assertTrue(owner.getMainHandItem().isEmpty(), "the tablet item was consumed by survival placement");
        SpellTabletBlockEntity placed = t.getBlockEntity(TABLET);
        t.assertValueEqual(decoded(t, placed), ready, "physical placement conveyed its ready design");
        return placed;
    }

    private static void assertDenied(GameTestHelper t, ServerPlayer owner, SpellTabletBlockEntity replacement,
            String installed) {
        t.assertValueEqual(heat(t), Energy.AMBIENT, "aborted original never publishes heat");
        t.assertValueEqual(ManaData.available(owner), MANA, "original escrow refunded exactly once");
        t.assertValueEqual(CastingResourceService.reservedMana(owner.getUUID()), 0.0, "no lingering reservations");
        t.assertFalse(NeoForgeVmService.hasActiveSpell(owner.getUUID()), "orphaned original VM canceled");
        t.assertValueEqual(payload(t, replacement), installed, "replacement counters and payload untouched");
    }

    private static InteractionResult click(GameTestHelper t, ServerPlayer p, BlockPos local, Direction side) {
        BlockPos pos = t.absolutePos(local);
        var hit = Vec3.atCenterOf(pos).add(Vec3.atLowerCornerOf(side.getNormal()).scale(.5));
        return p.gameMode.useItemOn(p, t.getLevel(), p.getItemInHand(HAND), HAND,
                new BlockHitResult(hit, side, pos, false));
    }

    private static String payload(GameTestHelper t, SpellTabletBlockEntity tablet) {
        return tablet.saveWithFullMetadata(t.getLevel().registryAccess()).getString(PAYLOAD);
    }

    private static SpellArtifact decoded(GameTestHelper t, SpellTabletBlockEntity tablet) {
        return SpellArtifactPersistence.decode(payload(t, tablet));
    }

    private static int heat(GameTestHelper t) {
        var world = t.getLevel();
        BlockPos pos = t.absolutePos(SUPPORT);
        return ThermalStorage.get(world).read(pos, world.getBlockState(pos), world.getGameTime()).heat();
    }

    private static ServerPlayer join(GameTestHelper t) {
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "tablet" + id.toString().substring(0, 8)), false);
        var world = t.getLevel();
        var p = new ServerPlayer(world.getServer(), world, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        world.getServer().getPlayerList().placeNewPlayer(connection, p, cookie);
        p.setGameMode(GameType.SURVIVAL);
        p.setNoGravity(true);
        var start = Vec3.atBottomCenterOf(t.absolutePos(new BlockPos(3, 2, 3)));
        p.moveTo(start.x, start.y, start.z, -90, 0);
        p.setDeltaMovement(Vec3.ZERO);
        p.setData(PlayerAttachmentContent.NATURAL_ELEMENT, "FIRE");
        ManaData.setForTesting(p, MANA, MANA);
        t.assertTrue(!p.isCreative() && !p.getAbilities().instabuild && !p.hasPermissions(2), "real nonoperator owner");
        return p;
    }

    private static void step(Runnable close, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException | AssertionError failure) {
            close.run();
            throw failure;
        }
    }
}
