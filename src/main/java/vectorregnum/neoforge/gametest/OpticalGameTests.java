package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.physics.Optics;
import vectorregnum.core.physics.Optics.Material;
import vectorregnum.core.vm2.Vector3;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.OpticalWorld;
import vectorregnum.neoforge.TemporarySpellContent;
import vectorregnum.neoforge.effect.PersistentEffectSavedData;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class OpticalGameTests {
    private static final BlockPos SAMPLE = new BlockPos(3, 3, 3);

    private static ServerPlayer player(GameTestHelper t) {
        var p = t.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        var start = t.absolutePos(new BlockPos(1, 2, 3));
        p.moveTo(start.getX() + .5, start.getY(), start.getZ() + .5, -90, 0);
        return p;
    }

    private static Material sample(OpticalWorld world, BlockPos pos) {
        return world.sample(pos.getX(), pos.getY(), pos.getZ());
    }

    private static void remove(GameTestHelper t, ServerPlayer p) {
        t.getLevel().getServer().getPlayerList().remove(p);
    }

    @GameTest(template = "empty")
    public void opticalMaterialsAndChangedPath(GameTestHelper t) {
        var p = player(t);
        try {
            var pos = t.absolutePos(SAMPLE);
            t.setBlock(SAMPLE.north(), Blocks.GLASS);
            t.setBlock(SAMPLE.south(), Blocks.TINTED_GLASS);
            t.setBlock(SAMPLE.east(), Blocks.IRON_BLOCK);
            t.setBlock(SAMPLE.west(), Blocks.WATER);
            var world = new OpticalWorld(p);
            t.assertValueEqual(Material.AIR, sample(world, pos), "empty path");
            t.assertValueEqual(Material.GLASS, sample(world, pos.north()), "clear glass transmits");
            t.assertValueEqual(Material.OPAQUE, sample(world, pos.south()), "tinted glass blocks");
            t.assertValueEqual(Material.MIRROR, sample(world, pos.east()), "iron reflects");
            t.assertValueEqual(Material.WATER, sample(world, pos.west()), "water refracts");
            t.assertTrue(world.validate(), "unchanged path can settle");
            t.setBlock(SAMPLE.north(), Blocks.STONE);
            t.assertTrue(!world.validate(), "wall added after tracing invalidates the cast");
            t.assertValueEqual(Material.OPAQUE, sample(new OpticalWorld(p), pos.north()), "retrace sees the new wall");
        } finally {
            remove(t, p);
        }
        t.succeed();
    }

    @GameTest(template = "empty")
    public void changedClaimInvalidatesOpticalPath(GameTestHelper t) {
        var p = player(t);
        var data = SpellGroundTrial.get(t.getLevel());
        var original = data.ledger();
        var pos = t.absolutePos(SAMPLE);
        var key = MultiplayerLifecycleService.key(t.getLevel(), pos);
        try {
            t.setBlock(SAMPLE, Blocks.GLASS);
            var world = new OpticalWorld(p);
            t.assertValueEqual(Material.GLASS, sample(world, pos), "unclaimed material is visible");
            var claim = original.claim(key, UUID.randomUUID(), "", ClaimLedger.Access.OWNER_ONLY);
            t.assertTrue(data.replace(claim.ledger()), "exclusive claim established");
            t.assertTrue(!world.validate(), "new protection prevents settling a traced cast");
            var denied = new OpticalWorld(p);
            t.assertValueEqual(Material.BLOCKED, sample(denied, pos), "protected material is not disclosed");
            t.assertTrue(!denied.validate(), "blocked sampling cannot settle");
        } finally {
            data.replace(original);
            remove(t, p);
        }
        t.succeed();
    }

    @GameTest(template = "empty")
    public void beamThroughGlassLosesEnergyAndStopsAtStone(GameTestHelper t) {
        var p = player(t);
        try {
            t.setBlock(SAMPLE, Blocks.GLASS);
            t.setBlock(SAMPLE.east(3), Blocks.STONE);
            var eye = p.getEyePosition();
            var origin = new Vector3(eye.x, eye.y, eye.z);
            var east = new Vector3(1, 0, 0);
            var world = new OpticalWorld(p);
            var trace = Optics.trace(origin, east, 20, world::sample);
            var end = t.absolutePos(SAMPLE.east(2));
            t.assertValueEqual(Optics.Stop.OPAQUE, trace.stop(), "opaque backstop");
            t.assertValueEqual(end, new BlockPos(trace.x(), trace.y(), trace.z()), "stopped before the wall");
            t.assertValueEqual(15, trace.remaining(), "three air entries and one glass entry");
            t.assertTrue(world.validate(), "trace only read allowed cells");
            t.assertValueEqual(trace, Optics.trace(origin, east, 20, new OpticalWorld(p)::sample),
                    "unchanged world reproduces the entire optical path");
            t.setBlock(SAMPLE, Blocks.STONE);
            var blocked = Optics.trace(origin, east, 20, new OpticalWorld(p)::sample);
            t.assertValueEqual(t.absolutePos(SAMPLE.west()), new BlockPos(blocked.x(), blocked.y(), blocked.z()),
                    "replacing the window moves the endpoint to the near face");
        } finally {
            remove(t, p);
        }
        t.succeed();
    }

    private static boolean beam(GameTestHelper t, ServerPlayer p) {
        t.setBlock(SAMPLE, Blocks.GLASS);
        t.setBlock(SAMPLE.east(3), Blocks.STONE);
        return startBeam(p);
    }

    private static boolean startBeam(ServerPlayer p) {
        var circle = new MagicCircle(1, "optics", "Optics", 1, 8, List.of(
                new PlacedSigil(new CircleCoordinate(0, 0), "VM_BEAM",
                        List.of(new CircleValue.NumberValue("40"))),
                new PlacedSigil(new CircleCoordinate(0, 1), "EXECUTE")));
        return CircleAuthoringService.activateCircleAt(p, circle, true, p.getEyePosition());
    }

    @GameTest(template = "empty", timeoutTicks = 410, batch = "optical_paid_isolated")
    public void paidBeamLightsNearFaceAndExpires(GameTestHelper t) {
        var p = player(t);
        // The ray uses the live eye and gaze when the spell resolves, after wind-up.
        p.setNoGravity(true);
        p.setDeltaMovement(Vec3.ZERO);
        p.setKnownMovement(Vec3.ZERO);
        p.lookAt(EntityAnchorArgument.Anchor.EYES, p.getEyePosition().add(1, 0, 0));
        var castEye = p.getEyePosition();
        var castAim = p.getViewVector(1);
        t.assertValueEqual(t.absolutePos(new BlockPos(1, 3, 3)), BlockPos.containing(castEye),
                "fixture eyes are on the same row as the window");
        ManaData.setForTesting(p, 5000, 5000);
        t.assertTrue(beam(t, p), "the authored beam was admitted");
        var endpoint = SAMPLE.east(2);
        t.runAfterDelay(35, () -> {
            t.assertTrue(ManaData.available(p) < 5000, "the caster paid for the beam");
            t.assertBlockPresent(Blocks.GLASS, SAMPLE);
            if (!t.getLevel().getBlockState(t.absolutePos(endpoint)).is(TemporarySpellContent.mageLight())) {
                t.fail(paidBeamDiagnostic(t, p, endpoint, castEye, castAim));
            }
            t.assertBlockPresent(TemporarySpellContent.mageLight(), endpoint);
            t.assertBlockPresent(Blocks.STONE, SAMPLE.east(3));
            t.assertBlockNotPresent(TemporarySpellContent.mageLight(), SAMPLE.east(4));
            t.assertTrue(t.getLevel().getBlockTicks().hasScheduledTick(
                    t.absolutePos(endpoint), TemporarySpellContent.mageLight()), "expiry scheduled in the world");
        });
        // 35 of 40 units arrive; stone keeps 19 as heat and 16 light the cell for 160 ticks.
        t.runAfterDelay(140, () -> t.assertBlockPresent(TemporarySpellContent.mageLight(), endpoint));
        t.runAfterDelay(205, () -> {
            try {
                t.assertBlockPresent(Blocks.AIR, endpoint);
                t.assertBlockPresent(Blocks.STONE, SAMPLE.east(3));
            } finally {
                remove(t, p);
            }
            t.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 250, batch = "optical_filter_paid_isolated")
    public void stainedWindowsComposeAndShortenThePaidEndpointLight(GameTestHelper t) {
        var p = player(t);
        p.setNoGravity(true);
        p.setDeltaMovement(Vec3.ZERO);
        p.setKnownMovement(Vec3.ZERO);
        p.lookAt(EntityAnchorArgument.Anchor.EYES, p.getEyePosition().add(1, 0, 0));
        var eye = p.getEyePosition();
        var aim = p.getViewVector(1);
        var start = new Vector3(eye.x, eye.y, eye.z);
        var direction = new Vector3(aim.x, aim.y, aim.z);
        var endpoint = SAMPLE.east(2);
        t.setBlock(SAMPLE, Blocks.GLASS);
        t.setBlock(SAMPLE.east(), Blocks.GLASS);
        t.setBlock(SAMPLE.east(3), Blocks.SNOW_BLOCK); // white: every unit scatters
        var clear = Optics.trace(start, direction, 40, new OpticalWorld(p)::sample);
        t.assertValueEqual(34, clear.remaining(), "two clear panes use only normal entry loss");

        t.setBlock(SAMPLE, Blocks.RED_STAINED_GLASS);
        t.setBlock(SAMPLE.east(), Blocks.BLUE_STAINED_GLASS);
        var filtered = Optics.trace(start, direction, 40, new OpticalWorld(p)::sample);
        t.assertValueEqual(17, filtered.remaining(), "the two filters compose and leave 17 units");
        t.assertValueEqual(t.absolutePos(endpoint), new BlockPos(filtered.x(), filtered.y(), filtered.z()),
                "the filter attenuates without changing the index or endpoint");
        ManaData.setForTesting(p, 5000, 5000);
        t.assertTrue(startBeam(p), "the authored beam through dyed panes was admitted");

        t.runAfterDelay(35, () -> {
            t.assertTrue(ManaData.available(p) < 5000, "the caster paid for the filtered beam");
            t.assertBlockPresent(Blocks.RED_STAINED_GLASS, SAMPLE);
            t.assertBlockPresent(Blocks.BLUE_STAINED_GLASS, SAMPLE.east());
            if (!t.getLevel().getBlockState(t.absolutePos(endpoint)).is(TemporarySpellContent.mageLight())) {
                t.fail(paidBeamDiagnostic(t, p, endpoint, eye, aim));
            }
        });
        t.runAfterDelay(145, () -> t.assertBlockPresent(TemporarySpellContent.mageLight(), endpoint));
        t.runAfterDelay(225, () -> {
            try { t.assertBlockPresent(Blocks.AIR, endpoint); }
            finally { remove(t, p); }
            t.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 330, batch = "optical_pane_geometry_isolated")
    public void dryThinPanedWindowChargesOnlyActualContactsAndLightsOnPayment(GameTestHelper t) {
        var p = player(t);
        p.setNoGravity(true);
        p.setDeltaMovement(Vec3.ZERO);
        p.setKnownMovement(Vec3.ZERO);
        var eye = p.getEyePosition();
        p.lookAt(EntityAnchorArgument.Anchor.EYES, eye.add(1, 0, 0));
        var aim = p.getViewVector(1);
        var start = new Vector3(eye.x, eye.y, eye.z);
        var offCenter = new Vector3(eye.x, eye.y, eye.z - .3);
        var direction = new Vector3(aim.x, aim.y, aim.z);
        var endpoint = SAMPLE.east(2);
        var wall = SAMPLE.east(3);
        t.setBlock(wall, Blocks.SNOW_BLOCK); // white: every unit scatters
        t.setBlock(SAMPLE, Blocks.GLASS_PANE);
        var clear = Optics.trace(start, direction, 40, new OpticalWorld(p));
        t.assertValueEqual(35, clear.remaining(), "hit clear glass pays the same two units as full glass");
        t.setBlock(SAMPLE, Blocks.RED_STAINED_GLASS_PANE);
        var miss = Optics.trace(offCenter, direction, 40, new OpticalWorld(p));
        t.assertValueEqual(36, miss.remaining(), "crossing an empty part of the pane cell costs air only");

        // Block state stores the connected arm. The same offset ray now meets
        // that actual extension while retaining the unchanged backstop.
        t.setBlock(SAMPLE.north(), Blocks.STONE);
        var pane = t.getBlockState(SAMPLE);
        t.assertTrue(pane.getValue(BlockStateProperties.NORTH), "neighbor extends the pane to the north");
        var arm = Optics.trace(offCenter, direction, 40, new OpticalWorld(p));
        t.assertValueEqual(25, arm.remaining(), "the same offset ray is attenuated by the connected arm");
        t.setBlock(SAMPLE, pane.setValue(BlockStateProperties.WATERLOGGED, true));
        var flooded = Optics.trace(offCenter, direction, 40, new OpticalWorld(p));
        t.assertValueEqual(t.absolutePos(SAMPLE.west()), new BlockPos(flooded.x(), flooded.y(), flooded.z()),
                "waterlogged pane remains opaque rather than opening a bypass");
        t.setBlock(SAMPLE, pane);
        var dyed = Optics.trace(start, direction, 40, new OpticalWorld(p));
        t.assertValueEqual(25, dyed.remaining(), "clear geometric contact with a stained pane costs dye loss");
        t.assertValueEqual(Optics.Stop.OPAQUE, dyed.stop(), "full wall keeps blocking the outgoing trace");
        t.assertValueEqual(t.absolutePos(endpoint), new BlockPos(dyed.x(), dyed.y(), dyed.z()),
                "hit and miss preserve straight direction and stop before the backstop");
        ManaData.setForTesting(p, 5000, 5000);
        t.assertTrue(startBeam(p), "the authorized thin-pane route reserved actual mana");

        t.runAfterDelay(35, () -> {
            t.assertTrue(ManaData.available(p) < 5000, "the real thin pane beam paid for its light");
            if (!t.getLevel().getBlockState(t.absolutePos(endpoint)).is(TemporarySpellContent.mageLight()))
                t.fail(paidBeamDiagnostic(t, p, endpoint, eye, aim));
            t.assertBlockPresent(Blocks.RED_STAINED_GLASS_PANE, SAMPLE);
            t.assertBlockPresent(Blocks.SNOW_BLOCK, wall);
        });
        t.runAfterDelay(210, () -> t.assertBlockPresent(TemporarySpellContent.mageLight(), endpoint));
        t.runAfterDelay(305, () -> {
            try {
                t.assertBlockPresent(Blocks.AIR, endpoint);
                t.assertBlockPresent(Blocks.SNOW_BLOCK, wall);
                t.assertBlockNotPresent(TemporarySpellContent.mageLight(), wall.east());
            } finally {
                remove(t, p);
            }
            t.succeed();
        });
    }

    private static String paidBeamDiagnostic(GameTestHelper t, ServerPlayer p, BlockPos endpoint,
            Vec3 castEye, Vec3 castAim) {
        var level = t.getLevel();
        List<BlockPos> lights = new ArrayList<>();
        for (var local : BlockPos.betweenClosed(new BlockPos(0, 2, 2), new BlockPos(7, 4, 4))) {
            if (level.getBlockState(t.absolutePos(local)).is(TemporarySpellContent.mageLight())) {
                lights.add(local.immutable());
            }
        }
        var handles = PersistentEffectSavedData.get(level).ledger().entries().values().stream()
                .filter(effect -> effect.ownerId().equals(p.getUUID())).map(effect -> effect.handles()).toList();
        BlockPos absolute = t.absolutePos(endpoint);
        return "expected mage light at local " + endpoint + " (world " + absolute + "), found "
                + level.getBlockState(absolute) + "; cast eye/aim " + castEye + " / " + castAim
                + "; current eye/aim " + p.getEyePosition() + " / " + p.getViewVector(1)
                + "; nearby local lights " + lights + "; caster effect handles " + handles;
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public void emptyReserveCannotLightAWindow(GameTestHelper t) {
        var p = player(t);
        ManaData.setForTesting(p, 5000, 0);
        beam(t, p);
        t.runAfterDelay(35, () -> {
            try {
                t.assertBlockPresent(Blocks.AIR, SAMPLE.east(2));
                t.assertBlockPresent(Blocks.GLASS, SAMPLE);
                t.assertBlockPresent(Blocks.STONE, SAMPLE.east(3));
            } finally {
                remove(t, p);
            }
            t.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "optical_claim_isolated")
    public void claimedBeamCannotSpendOrPublish(GameTestHelper t) {
        var world = t.getLevel();
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "claimray" + id.toString().substring(0, 7)), false);
        var p = new ServerPlayer(world.getServer(), world, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        world.getServer().getPlayerList().placeNewPlayer(connection, p, cookie);
        p.setGameMode(GameType.SURVIVAL);
        p.setNoGravity(true);
        p.setDeltaMovement(Vec3.ZERO);
        p.setKnownMovement(Vec3.ZERO);

        // Keep the entire ray inside the fixture. Reaching back to the chunk
        // border can cross ordinary terrain outside the test structure.
        var window = t.absolutePos(SAMPLE);
        p.moveTo(window.getX() - .5, window.getY() + .5 - p.getEyeHeight(), window.getZ() + .5, -90, 0);
        var eye = p.getEyePosition();
        p.lookAt(EntityAnchorArgument.Anchor.EYES, eye.add(1, 0, 0));
        // Replace the outstanding login teleport as well: this embedded
        // client does not acknowledge it during the cast wind-up.
        p.connection.teleport(p.getX(), p.getY(), p.getZ(), p.getYRot(), p.getXRot());
        var aim = p.getViewVector(1);
        var origin = new Vector3(eye.x, eye.y, eye.z);
        var direction = new Vector3(aim.x, aim.y, aim.z);
        var key = MultiplayerLifecycleService.key(world, window);
        var data = SpellGroundTrial.get(world);
        var claimant = UUID.randomUUID();
        boolean[] claimed = {false};
        Runnable cleanup = () -> {
            if (claimed[0]) data.replace(data.ledger().release(key, claimant, false).ledger());
            remove(t, p);
        };
        try {
            t.assertTrue(!p.isCreative() && !p.hasPermissions(2), "claim test never uses an operator bypass");
            t.assertValueEqual(BlockPos.containing(eye), window.west(), "the live eye starts just west of the glass");
            ManaData.setForTesting(p, 5000, 5000);
            t.setBlock(SAMPLE.west(), Blocks.AIR);
            t.setBlock(SAMPLE, Blocks.GLASS);
            t.setBlock(SAMPLE.east(), Blocks.AIR);
            t.setBlock(SAMPLE.east(2), Blocks.AIR);
            t.setBlock(SAMPLE.east(3), Blocks.STONE);
            var clear = Optics.trace(origin, direction, 40, new OpticalWorld(p));
            t.assertValueEqual(clear.stop(), Optics.Stop.OPAQUE, "unclaimed ray really reaches the stone backstop");
            t.assertValueEqual(new BlockPos(clear.x(), clear.y(), clear.z()), t.absolutePos(SAMPLE.east(2)),
                    "unclaimed ray would light the expected endpoint");

            var claim = data.ledger().claim(key, claimant, "", ClaimLedger.Access.OWNER_ONLY);
            t.assertTrue(claim.accepted() && data.replace(claim.ledger()), "private fixture claim");
            claimed[0] = true;
            var denied = Optics.trace(origin, direction, 40, new OpticalWorld(p));
            t.assertValueEqual(denied.stop(), Optics.Stop.BLOCKED, "claim blocks the same ray before the window");
            t.assertValueEqual(denied.remaining(), 0, "a denied path cannot deliver any energy");
            t.assertTrue(startBeam(p) && ManaData.available(p) < 5000, "real claim-bound beam reserved mana");

            t.runAfterDelay(42, () -> {
                try {
                    t.assertTrue(p.getEyePosition().distanceTo(eye) < .01 && p.getViewVector(1).x > .99,
                            "wind-up did not move the live eye or aim");
                    t.assertValueEqual(ManaData.available(p), 5000.0, "protected cast costs nothing");
                    t.assertValueEqual(CastingResourceService.activeCount(p.getUUID()), 0, "protected cast left no escrow");
                    t.assertBlockPresent(Blocks.AIR, SAMPLE.west());
                    t.assertBlockPresent(Blocks.GLASS, SAMPLE);
                    t.assertBlockPresent(Blocks.AIR, SAMPLE.east(2));
                    t.assertBlockPresent(Blocks.STONE, SAMPLE.east(3));
                    t.assertBlockPresent(Blocks.AIR, SAMPLE.east(4));
                    t.assertTrue(PersistentEffectSavedData.get(world).ledger().entries().values().stream()
                            .noneMatch(effect -> effect.ownerId().equals(id)), "route left no optical lease");
                } finally {
                    cleanup.run();
                }
                t.succeed();
            });
        } catch (RuntimeException | AssertionError failure) {
            cleanup.run();
            throw failure;
        }
    }
}
