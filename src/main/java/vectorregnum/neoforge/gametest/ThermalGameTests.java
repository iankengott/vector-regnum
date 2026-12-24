package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.automation.AutomationRule;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.PlayerAttachmentContent;
import vectorregnum.neoforge.ThermalStorage;
import vectorregnum.neoforge.automation.AutomationContent;
import vectorregnum.neoforge.automation.AutomationRelayBlockEntity;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class ThermalGameTests {
    private static final BlockPos RELAY = new BlockPos(3, 3, 3);
    private static final BlockPos CORE = RELAY.below();

    private record Rig(GameTestHelper test, ServerPlayer owner, AutomationRelayBlockEntity relay) {
        int heat(BlockPos local) {
            var level = test.getLevel();
            var pos = test.absolutePos(local);
            return ThermalStorage.get(level).read(pos, level.getBlockState(pos), level.getGameTime()).heat();
        }
        void off() { test.setBlock(RELAY.above(), Blocks.AIR); }
        void finish() {
            off();
            test.getLevel().getServer().getPlayerList().remove(owner);
            test.succeed();
        }
    }

    private static Rig build(GameTestHelper test, int interval, String... steps) {
        var owner = test.makeMockServerPlayerInLevel();
        owner.setGameMode(GameType.SURVIVAL);
        ManaData.setForTesting(owner, 5000, 5000);
        // The caster's own element changes the price, so it must not be left to chance.
        owner.setData(PlayerAttachmentContent.NATURAL_ELEMENT, "ICE");
        test.setBlock(CORE, Blocks.COPPER_BLOCK);
        test.setBlock(RELAY, AutomationContent.automationRelay());
        AutomationRelayBlockEntity relay = test.getBlockEntity(RELAY);
        List<PlacedSigil> sigils = new ArrayList<>();
        for (String step : steps) {
            var fields = step.split(" ");
            sigils.add(new PlacedSigil(new CircleCoordinate(0, sigils.size()), "VM_" + fields[0],
                    List.of(new CircleValue.NumberValue(fields[1]))));
        }
        sigils.add(new PlacedSigil(new CircleCoordinate(0, sigils.size()), "EXECUTE"));
        var circle = new MagicCircle(1, "laboratory", "Laboratory", 1, 8, sigils);
        test.assertTrue(relay.configure(owner, circle, new AutomationRule(
                AutomationRule.TriggerMode.WHILE_HIGH, 1, interval)), "program accepted");
        test.setBlock(RELAY.above(), Blocks.REDSTONE_BLOCK);
        return new Rig(test, owner, relay);
    }

    private static void basin(GameTestHelper test) {
        test.setBlock(CORE.west(), Blocks.COPPER_BLOCK);
        for (Direction face : List.of(Direction.NORTH, Direction.SOUTH, Direction.WEST)) {
            test.setBlock(RELAY.west().relative(face), Blocks.GLASS);
        }
        test.setBlock(RELAY.west(), Blocks.WATER);
    }

    /** Ground that takes no heat from the cold side, and more metal to carry it off on the hot side. */
    private static void insulate(GameTestHelper test) {
        for (var under : List.of(CORE, CORE.west(), CORE.west(2), CORE.west().north(), CORE.west().south()))
            test.setBlock(under.equals(CORE) || under.equals(CORE.west()) ? under.below() : under, Blocks.OBSIDIAN);
        for (var fin : List.of(CORE.east(2), CORE.east().north(), CORE.east().south(), CORE.east().below())) test.setBlock(fin, Blocks.COPPER_BLOCK);
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public void poweredRefrigeratorFreezesWaterAndStopsWithoutPower(GameTestHelper test) {
        var rig = build(test, 30, "LINK 6", "ABOVE 156", "PUMP 256", "LINK 5", "CONDUCT 48");
        test.setBlock(CORE.east(), Blocks.COPPER_BLOCK);
        basin(test);
        insulate(test);
        test.runAfterDelay(24, () -> {
            test.assertTrue(rig.heat(CORE.west()) < 235, "first pulse cooled the plate: " + rig.heat(CORE.west()) + "/" + rig.heat(CORE)
                    + "/" + rig.heat(CORE.east()) + " after " + rig.relay.successfulActivations() + " of " + rig.relay.acceptedActivations());
            test.assertTrue(rig.heat(CORE.east()) > 350, "pump work warmed the sink");
            test.assertBlockPresent(Blocks.WATER, RELAY.west());
        });
        // Each pulse moves less than the one before, and the water and the air warm the plate in between.
        long[] frozen = {-1, 0};
        test.onEachTick(() -> {
            if (frozen[0] >= 0) {
                if (test.getTick() == frozen[0] + 50) {
                    test.assertValueEqual(frozen[1], rig.relay.acceptedActivations(), "cut power stopped the relay");
                    test.assertBlockPresent(Blocks.ICE, RELAY.west());
                    rig.finish();
                }
                return;
            }
            if (test.getLevel().getBlockState(test.absolutePos(RELAY.west())).is(Blocks.WATER)) return;
            test.assertBlockPresent(Blocks.ICE, RELAY.west());
            test.assertTrue(rig.heat(CORE.west()) >= 196, "freezing returned latent heat");
            long pulses = rig.relay.successfulActivations();
            test.assertTrue(pulses >= 5 && pulses <= 10, "it took " + pulses + " paid pulses");
            rig.off();
            frozen[0] = test.getTick();
            frozen[1] = rig.relay.acceptedActivations();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 115)
    public void thermostatHoldsWithoutOvershooting(GameTestHelper test) {
        var rig = build(test, 24, "BELOW 300", "HEAT 22");
        test.setBlock(CORE.below(), Blocks.OBSIDIAN);
        test.runAfterDelay(94, () -> {
            test.assertTrue(rig.relay.successfulActivations() >= 4, "relay kept evaluating the threshold");
            test.assertValueEqual(300, rig.heat(CORE), "two heating pulses, then no overshoot");
            rig.finish();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 242, batch = "thermal_lost_sink_isolated")
    public void lostSinkCannotProvideFreeCooling(GameTestHelper test) {
        var world = test.getLevel();
        var server = world.getServer();
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "sink" + id.toString().substring(0, 8)), false);
        var owner = new ServerPlayer(server, world, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, owner, cookie);
        owner.setGameMode(GameType.SURVIVAL);
        test.assertTrue(!owner.isCreative() && !owner.hasPermissions(2), "connected non-op survival payer");
        var at = Vec3.atBottomCenterOf(test.absolutePos(RELAY.west(2)));
        owner.moveTo(at.x, at.y, at.z, 0, 0);
        owner.setNoGravity(true);
        owner.setDeltaMovement(Vec3.ZERO);
        owner.setKnownMovement(Vec3.ZERO);
        ManaData.setForTesting(owner, 5000, 5000);

        var sink = CORE.east();
        // Consecutive test structures can reuse world positions. Leave changed,
        // near-inert blocks in place for longer than one ThermalStorage visit.
        test.setBlock(RELAY, Blocks.AIR);
        test.setBlock(RELAY.above(), Blocks.AIR);
        test.setBlock(CORE, Blocks.OBSIDIAN);
        test.setBlock(sink, Blocks.OBSIDIAN);
        test.runAfterDelay(120, () -> {
            try {
                test.setBlock(CORE, Blocks.COPPER_BLOCK);
                test.setBlock(sink, Blocks.COPPER_BLOCK);
                test.setBlock(RELAY, AutomationContent.automationRelay());
                AutomationRelayBlockEntity relay = test.getBlockEntity(RELAY);
                var rig = new Rig(test, owner, relay);
                test.assertValueEqual(rig.heat(CORE), 256, "initial source baseline");
                test.assertValueEqual(rig.heat(sink), 256, "initial sink baseline");
                var circle = new MagicCircle(1, "test_lost_sink", "Lost sink", 1, 8, List.of(
                        new PlacedSigil(new CircleCoordinate(0, 0), "VM_LINK", List.of(new CircleValue.NumberValue("6"))),
                        new PlacedSigil(new CircleCoordinate(0, 1), "VM_PUMP", List.of(new CircleValue.NumberValue("64"))),
                        new PlacedSigil(new CircleCoordinate(0, 2), "VM_INSULATE", List.of(new CircleValue.NumberValue("200"))),
                        new PlacedSigil(new CircleCoordinate(0, 3), "EXECUTE")));
                test.assertTrue(relay.configure(owner, circle, new AutomationRule(
                        AutomationRule.TriggerMode.WHILE_HIGH, 1, 55)), "real relay programmed before applying continuous power");
                test.setBlock(RELAY.above(), Blocks.REDSTONE_BLOCK);
                test.runAfterDelay(34, () -> {
                    try {
                        test.assertValueEqual(relay.acceptedActivations(), 1L, "first powered evaluation entered the real relay queue");
                        test.assertValueEqual(relay.successfulActivations(), 1L, "original paid pump settled");
                        test.assertValueEqual(CastingResourceService.activeCount(owner.getUUID()), 0, "original escrow settled");
                        double afterFirst = ManaData.available(owner);
                        test.assertTrue(afterFirst < 5000, "successful first pump did real paid work");
                        test.assertValueEqual(rig.heat(CORE), 200, "first pulse worked");
                        test.assertTrue(rig.heat(sink) > 300, "real sink received work and transferred heat");
                        test.setBlock(sink, Blocks.AIR);
                        test.runAfterDelay(44, () -> {
                            try {
                                test.assertValueEqual(relay.acceptedActivations(), 2L, "held redstone caused the second periodic evaluation");
                                test.assertValueEqual(relay.successfulActivations(), 1L, "missing sink rejected");
                                test.assertValueEqual(rig.heat(CORE), 200, "no additional cooling");
                                test.assertTrue(Math.abs(afterFirst - ManaData.available(owner)) < 1e-6,
                                        "rejected second pulse refunded its real reservation");
                            } finally {
                                rig.off();
                                server.getPlayerList().remove(owner);
                            }
                            test.succeed();
                        });
                    } catch (RuntimeException | Error failure) {
                        rig.off();
                        server.getPlayerList().remove(owner);
                        throw failure;
                    }
                });
            } catch (RuntimeException | Error failure) {
                test.setBlock(RELAY.above(), Blocks.AIR);
                server.getPlayerList().remove(owner);
                throw failure;
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = 190)
    public void storedHeatSpreadsWithoutAnotherCast(GameTestHelper test) {
        var rig = build(test, 200, "HEAT 200");
        test.setBlock(CORE.west(), Blocks.COPPER_BLOCK);
        test.setBlock(CORE.east(), Blocks.OBSIDIAN);
        test.runAfterDelay(35, () -> {
            rig.off();
            test.assertValueEqual(256, rig.heat(CORE.west()), "no instantaneous diffusion");
        });
        test.runAfterDelay(145, () -> {
            test.assertTrue(rig.heat(CORE.west()) > 256, "adjacent copper warmed");
            test.assertValueEqual(256, rig.heat(CORE.east()), "obsidian did not conduct");
            test.assertValueEqual(1L, rig.relay.successfulActivations(), "one cast only");
            rig.finish();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 180)
    public void heatRisesFromAnExposedPlate(GameTestHelper test) {
        var rig = build(test, 200, "HEAT 256", "LINK 5", "CONDUCT 128");
        test.setBlock(CORE.west(), Blocks.COPPER_BLOCK);
        test.runAfterDelay(40, rig::off);
        test.runAfterDelay(145, () -> {
            int air = rig.heat(RELAY.west());
            test.assertTrue(air > 264, "air above warmed, measured " + air);
            test.assertTrue(air > rig.heat(CORE.west().below()), "more heat rises than sinks");
            rig.finish();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 165)
    public void thermalInsulationSuppressesPassiveTransfer(GameTestHelper test) {
        var rig = build(test, 200, "HEAT 128", "INSULATE 200");
        test.setBlock(CORE.west(), Blocks.COPPER_BLOCK);
        test.runAfterDelay(40, rig::off);
        test.runAfterDelay(140, () -> {
            test.assertValueEqual(384, rig.heat(CORE), "insulation prevents cooling");
            test.assertValueEqual(256, rig.heat(CORE.west()), "insulation prevents passive transfer");
            rig.finish();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public void invalidBendRejectsWithoutCommittingHeat(GameTestHelper test) {
        var rig = build(test, 200, "HEAT 128", "LINK 6", "TURN 5", "CONDUCT 32");
        test.runAfterDelay(45, () -> {
            test.assertValueEqual(0L, rig.relay.successfulActivations(), "loop rejected");
            test.assertValueEqual(256, rig.heat(CORE), "loop cannot store heat");
            test.assertValueEqual(5000.0, ManaData.available(rig.owner), "loop refunded");
            rig.finish();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 235, batch = "thermal_empty_reserve_isolated")
    public void noManaNoHeating(GameTestHelper test) {
        var world = test.getLevel();
        var server = world.getServer();
        var relayPos = test.absolutePos(RELAY);
        var corePos = test.absolutePos(CORE);
        var powerPos = relayPos.above();
        var claimKey = MultiplayerLifecycleService.key(world, relayPos);
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "cold" + id.toString().substring(0, 8)), false);
        var owner = new ServerPlayer(server, world, cookie.gameProfile(), cookie.clientInformation());
        var link = new Connection(PacketFlow.SERVERBOUND);
        var transport = new EmbeddedChannel(link);

        class Fixture {
            final java.util.Map<BlockPos, net.minecraft.world.level.block.state.BlockState> original =
                    new java.util.LinkedHashMap<>();
            boolean closed;

            void checkAuthority(String phase) {
                var assigned = MultiplayerLifecycleService.claims(world).at(claimKey);
                var chunk = world.getChunkSource().getChunkNow(relayPos.getX() >> 4, relayPos.getZ() >> 4);
                test.assertTrue(chunk != null && server.getPlayerList().getPlayer(id) == owner
                                && owner.serverLevel() == world && owner.isAlive() && !owner.isRemoved()
                                && !owner.isSpectator() && !owner.isCreative() && !owner.hasPermissions(2)
                                && !owner.hasDisconnected() && assigned.isEmpty()
                                && world.mayInteract(owner, relayPos),
                        phase + ": exact connected non-op, loaded unclaimed relay site and current world permission; "
                                + "claim key=" + claimKey.stableId() + ", present=" + assigned.isPresent());
                if (chunk == null) throw new IllegalStateException("empty-reserve fixture chunk unavailable");
                test.assertTrue(SpellSecurityPolicy.canModifyBlock(owner, relayPos, chunk.getBlockState(relayPos))
                                && SpellSecurityPolicy.canModifyBlock(owner, corePos, chunk.getBlockState(corePos))
                                && SpellSecurityPolicy.canModifyBlock(owner, powerPos, chunk.getBlockState(powerPos)),
                        phase + ": actual relay, copper core and power position independently permit owner");
            }

            void stage() {
                var chunk = world.getChunkSource().getChunkNow(relayPos.getX() >> 4, relayPos.getZ() >> 4);
                if (chunk == null) throw new IllegalStateException("empty-reserve fixture chunk unavailable");
                for (var pos : List.of(powerPos, relayPos, corePos)) {
                    var existing = chunk.getBlockState(pos);
                    test.assertTrue(existing.isAir() && chunk.getBlockEntities().get(pos) == null,
                            "isolated fixture never overwrites an existing block or device: " + pos);
                    original.put(pos, existing);
                }
                test.assertTrue(world.setBlockAndUpdate(corePos, Blocks.OBSIDIAN.defaultBlockState()),
                        "inert placeholder precedes fresh copper");
                // A prior batch can leave stale thermal storage at the same copper
                // address even after its blocks were cleared. Wait a full visit.
                test.runAfterDelay(120, () -> guard(this::power));
            }

            void power() {
                checkAuthority("before programming");
                test.assertTrue(world.getBlockState(corePos).is(Blocks.OBSIDIAN)
                                && world.getBlockState(relayPos).isAir() && world.getBlockState(powerPos).isAir(),
                        "the isolated fixture remained untouched during thermal reset");
                test.assertTrue(world.setBlockAndUpdate(corePos, Blocks.COPPER_BLOCK.defaultBlockState())
                                && world.setBlockAndUpdate(relayPos, AutomationContent.automationRelay().defaultBlockState()),
                        "placed actual copper and fresh relay");
                var chunk = world.getChunkSource().getChunkNow(relayPos.getX() >> 4, relayPos.getZ() >> 4);
                if (chunk == null || !(chunk.getBlockEntities().get(relayPos) instanceof AutomationRelayBlockEntity relay))
                    throw new IllegalStateException("actual newly placed relay block entity unavailable");
                var rig = new Rig(test, owner, relay);
                test.assertTrue(relay.getLevel() == world && relay.getBlockPos().equals(relayPos)
                                && !relay.isRemoved() && !relay.configured() && relay.owner().isEmpty()
                                && relay.acceptedActivations() == 0 && relay.successfulActivations() == 0,
                        "exact current loaded relay is newly placed and ownerless");
                test.assertValueEqual(rig.heat(CORE), 256, "actual unpowered copper begins ambient");
                test.assertValueEqual(world.getBestNeighborSignal(relayPos), 0, "no incidental redstone input");
                test.assertValueEqual(CastingResourceService.activeCount(id), 0, "no existing escrow at setup");
                test.assertValueEqual(ManaData.available(owner), 0.0, "zero actual reserve before programming");
                var circle = new MagicCircle(1, "empty_reserve_heater", "Empty reserve heater", 1, 8, List.of(
                        new PlacedSigil(new CircleCoordinate(0, 0), "VM_HEAT", List.of(new CircleValue.NumberValue("256"))),
                        new PlacedSigil(new CircleCoordinate(0, 1), "EXECUTE")));
                test.assertTrue(relay.configure(owner, circle, new AutomationRule(
                                AutomationRule.TriggerMode.WHILE_HIGH, 1, 40))
                                && relay.owner().filter(id::equals).isPresent() && relay.sendAuthorizedStatus(owner),
                        "authorized unpowered relay accepts ordinary heater and grants private status to real owner");
                test.assertTrue(world.setBlockAndUpdate(powerPos, Blocks.REDSTONE_BLOCK.defaultBlockState())
                                && world.getBestNeighborSignal(relayPos) == 15,
                        "normal physical redstone block powers the relay after empty-reserve checks");

                test.runAfterDelay(75, () -> guard(() -> {
                    try {
                        checkAuthority("during empty-reserve assertions");
                        var actual = relay.saveWithFullMetadata(world.registryAccess()).getString("last_outcome");
                        test.assertTrue(relay.acceptedActivations() >= 2, "held redstone keeps polling; last result: " + actual);
                        test.assertValueEqual(relay.successfulActivations(), 0L, "no free casts");
                        test.assertValueEqual(actual, "cast rejected before escrow", "the real heater is rejected before escrow");
                        test.assertValueEqual(rig.heat(CORE), 256, "no heat from an empty reserve");
                        test.assertValueEqual(ManaData.available(owner), 0.0, "no hidden top-up, debit, or credit");
                        test.assertValueEqual(CastingResourceService.activeCount(id), 0, "no hold remains on the empty purse");
                    } finally { close(); }
                    test.succeed();
                }));
            }

            void guard(Runnable action) {
                try { action.run(); }
                catch (RuntimeException | Error failure) { close(); throw failure; }
            }

            void close() {
                if (closed) return;
                closed = true;
                try {
                    // Remove power first, then the owned relay, then the isolated core.
                    for (var e : original.entrySet()) {
                        var pos = e.getKey();
                        var current = world.getBlockState(pos);
                        if (pos.equals(powerPos) && current.is(Blocks.REDSTONE_BLOCK)
                                || pos.equals(relayPos) && current.is(AutomationContent.automationRelay())
                                || pos.equals(corePos) && (current.is(Blocks.OBSIDIAN) || current.is(Blocks.COPPER_BLOCK)))
                            world.setBlockAndUpdate(pos, e.getValue());
                    }
                } finally {
                    try {
                        if (server.getPlayerList().getPlayer(id) == owner) server.getPlayerList().remove(owner);
                    } finally { transport.finishAndReleaseAll(); }
                }
            }
        }

        var fixture = new Fixture();
        fixture.guard(() -> {
            server.getPlayerList().placeNewPlayer(link, owner, cookie);
            owner.setGameMode(GameType.SURVIVAL);
            var feet = Vec3.atBottomCenterOf(test.absolutePos(RELAY.west(2)));
            owner.setNoGravity(true);
            owner.moveTo(feet.x, feet.y, feet.z, -90, 0);
            owner.connection.teleport(feet.x, feet.y, feet.z, -90, 0);
            owner.setKnownMovement(Vec3.ZERO);
            owner.setDeltaMovement(Vec3.ZERO);
            test.assertValueEqual(ManaData.available(owner), 0.0, "new connected payer actually begins with zero mana");
            ManaData.setForTesting(owner, 5000, 0); // Unfunded test purse; only enlarge capacity, never credit mana.
            fixture.checkAuthority("before touching any fixture block");
            fixture.stage();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 245)
    public void thermostatResumesAfterCooling(GameTestHelper test) {
        var rig = build(test, 48, "BELOW 280", "HEAT 40");
        test.runAfterDelay(92, () -> {
            int steady = rig.heat(CORE);
            test.assertTrue(steady > 288 && steady <= 296, "heater did not add more heat above the threshold");
        });
        test.runAfterDelay(137, () -> {
            int cooled = rig.heat(CORE);
            test.assertTrue(cooled < 280, "air drew heat away, measured " + cooled);
        });
        test.runAfterDelay(179, () -> {
            test.assertTrue(rig.heat(CORE) >= 280, "relay heated the core after it cooled");
            rig.finish();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 180)
    public void offlineOwnerStopsEnvironmentalExchange(GameTestHelper test) {
        var rig = build(test, 35, "HEAT 128");
        test.setBlock(CORE.west(), Blocks.COPPER_BLOCK);
        test.runAfterDelay(28, () -> test.getLevel().getServer().getPlayerList().remove(rig.owner));
        test.runAfterDelay(150, () -> {
            test.assertValueEqual(1L, rig.relay.successfulActivations(), "offline relay cannot keep heating");
            test.assertValueEqual(256, rig.heat(CORE.west()), "no unattended spread");
            test.assertTrue(rig.heat(CORE) < 384, "natural cooling continues");
            rig.off();
            test.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 330)
    public void coldPlateCannotFreezeAnOccupiedSource(GameTestHelper test) {
        var rig = build(test, 30, "LINK 6", "PUMP 256", "LINK 5", "CONDUCT 48");
        test.setBlock(CORE.east(), Blocks.COPPER_BLOCK);
        basin(test);
        insulate(test);
        var occupant = test.spawn(net.minecraft.world.entity.EntityType.ARMOR_STAND, RELAY.west());
        occupant.setNoGravity(true);
        test.runAfterDelay(290, () -> {
            test.assertTrue(rig.heat(CORE.west()) <= 160, "plate cold enough: " + rig.heat(CORE.west()) + "/" + rig.heat(CORE) + "/" + rig.heat(CORE.east()) + " after " + rig.relay.successfulActivations());
            test.assertBlockPresent(Blocks.WATER, RELAY.west());
            occupant.discard();
            rig.finish();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 80)
    public void thermalScheduleAndOwnerSurviveSerialization(GameTestHelper test) {
        var rig = build(test, 100, "HEAT 128", "INSULATE 240");
        test.runAfterDelay(40, () -> {
            var level = test.getLevel();
            var pos = test.absolutePos(CORE);
            var saved = ThermalStorage.get(level).save(new net.minecraft.nbt.CompoundTag(), level.registryAccess());
            var restored = ThermalStorage.load(saved, level.registryAccess());
            test.assertValueEqual(384, restored.read(pos, level.getBlockState(pos),
                    level.getGameTime() + 120).heat(), "insulation survived reload");
            var entries = restored.save(new net.minecraft.nbt.CompoundTag(), level.registryAccess())
                    .getList("sites", net.minecraft.nbt.Tag.TAG_COMPOUND);
            int matching = 0;
            for (int i = 0; i < entries.size(); i++) {
                var row = entries.getCompound(i);
                if (row.getLong("pos") != pos.asLong()) continue;
                test.assertValueEqual(rig.owner.getUUID(), row.getUUID("owner"), "owner persisted");
                test.assertTrue(row.getLong("due") > level.getGameTime(), "next visit persisted");
                matching++;
            }
            test.assertValueEqual(1, matching, "exactly one scheduled site");
            rig.finish();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 120, batch = "thermal_plate_identity_isolated")
    public void replacementDoesNotInheritAColdPlate(GameTestHelper test) {
        var rig = build(test, 200, "LINK 6", "PUMP 80", "INSULATE 120");
        test.setBlock(CORE.east(), Blocks.COPPER_BLOCK);
        test.assertValueEqual(256, rig.heat(CORE), "known ambient copper before redstone ticks");
        test.assertValueEqual(256, rig.heat(CORE.east()), "known ambient sink before redstone ticks");
        test.runAfterDelay(65, () -> {
            int cold = rig.heat(CORE);
            int sink = rig.heat(CORE.east());
            String readings = "plate " + cold + ", sink " + sink + ", accepted "
                    + rig.relay.acceptedActivations() + ", successful " + rig.relay.successfulActivations();
            test.assertTrue(rig.relay.acceptedActivations() == 1 && rig.relay.successfulActivations() == 1
                    && ManaData.available(rig.owner) < 5_000, "one settled paid pump: " + readings);
            test.assertTrue(cold < 200, "chilled copper: " + readings);
            test.assertValueEqual(194, cold, "20 of work took exactly 62 from the held copper");
            test.assertTrue(sink >= 334 && sink <= 338, "sink retained the moved heat and waste: " + readings);

            test.setBlock(CORE, Blocks.IRON_BLOCK);
            var level = test.getLevel();
            var position = test.absolutePos(CORE);
            var replacement = ThermalStorage.get(level).read(
                    position, level.getBlockState(position), level.getGameTime());
            test.assertValueEqual(256, replacement.heat(), "new material starts at ambient");
            test.assertValueEqual(0L, replacement.insulatedUntil(), "replacement did not inherit the old insulation");
            test.assertValueEqual(sink, rig.heat(CORE.east()), "changing the plate did not change the sink");
            rig.finish();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 75)
    public void bentGoldPathDeliversHeatAroundAir(GameTestHelper test) {
        var rig = build(test, 150, "HEAT 256", "LINK 6", "TURN 4", "CONDUCT 128");
        test.setBlock(CORE.east(), Blocks.GOLD_BLOCK);
        test.setBlock(CORE.east().south(), Blocks.COPPER_BLOCK);
        test.runAfterDelay(35, () -> {
            test.assertTrue(rig.heat(CORE.east().south()) >= 378, "gold bend delivered 124 heat before drift");
            test.assertTrue(rig.heat(CORE.east()) <= 260, "low-loss elbow");
            rig.finish();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 180, batch = "thermal_melt_boil_isolated")
    public void heatMeltsIceThenBoilsSourceWater(GameTestHelper test) {
        var world=test.getLevel();
        var players=world.getServer().getPlayerList();
        var aperture=RELAY.west();
        var plate=CORE.west();
        var feet=RELAY.south(2);
        List<BlockPos> fixture=List.of(RELAY,RELAY.above(),CORE,plate,plate.below(),aperture,
                aperture.north(),aperture.south(),aperture.west(),feet,feet.below());
        var claims=MultiplayerLifecycleService.claims(world);
        for (var local : fixture) {
            var pos=test.absolutePos(local);
            var chunk=world.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
            test.assertTrue(chunk!=null,"melt/boil fixture was already loaded at "+pos);
            test.assertTrue(claims.at(MultiplayerLifecycleService.key(world,pos)).isEmpty(),
                    "melt/boil fixture must be unclaimed at "+pos);
            test.assertTrue(chunk.getBlockEntities().get(pos)==null,
                    "melt/boil fixture cannot overwrite an existing block entity at "+pos);
        }

        var id=UUID.randomUUID();
        var cookie=CommonListenerCookie.createInitial(
                new GameProfile(id,"phase"+id.toString().substring(0,8)),false);
        var owner=new ServerPlayer(world.getServer(),world,cookie.gameProfile(),cookie.clientInformation());
        var connection=new Connection(PacketFlow.SERVERBOUND);
        var channel=new EmbeddedChannel(connection);
        players.placeNewPlayer(connection,owner,cookie);
        final boolean[] cleaned={false};
        Runnable cleanup=()->{
            if (cleaned[0]) return;
            cleaned[0]=true;
            test.setBlock(RELAY.above(),Blocks.AIR);
            if (players.getPlayer(id)==owner) players.remove(owner);
            channel.finishAndReleaseAll();
        };
        boolean scheduled=false;
        try {
            owner.setGameMode(GameType.SURVIVAL);
            var at=Vec3.atBottomCenterOf(test.absolutePos(feet));
            var absoluteRelay=test.absolutePos(RELAY);
            owner.moveTo(at.x,at.y,at.z,0,0);
            owner.lookAt(EntityAnchorArgument.Anchor.EYES,Vec3.atCenterOf(absoluteRelay));
            owner.connection.teleport(at.x,at.y,at.z,owner.getYRot(),owner.getXRot());
            owner.setNoGravity(true);
            owner.setDeltaMovement(Vec3.ZERO);
            owner.setKnownMovement(Vec3.ZERO);
            ManaData.setForTesting(owner,5000,5000);
            test.assertTrue(AutomationRelayBlockEntity.isDiagnosticRecipient(owner,world)
                            && owner.connection!=null && !owner.isCreative() && !owner.hasPermissions(2),
                    "load/actor preflight: exact connected live nonoperator survival owner");
            for (var local : fixture) {
                var pos=test.absolutePos(local);
                test.assertTrue(world.mayInteract(owner,pos)
                                && SpellSecurityPolicy.canModifyBlock(owner,pos,world.getBlockState(pos)),
                        "world/claim permission did not authorize actual fixture site "+pos);
            }
            test.setBlock(feet.below(),Blocks.STONE);
            test.setBlock(RELAY.above(),Blocks.AIR);
            test.setBlock(CORE,Blocks.COPPER_BLOCK);
            test.setBlock(plate,Blocks.COPPER_BLOCK);
            test.setBlock(plate.below(),Blocks.OBSIDIAN);
            for (var wall : List.of(aperture.north(),aperture.south(),aperture.west()))
                test.setBlock(wall,Blocks.GLASS);
            test.setBlock(aperture,Blocks.ICE);
            test.setBlock(RELAY,AutomationContent.automationRelay());
            AutomationRelayBlockEntity relay=test.getBlockEntity(RELAY);
            var chunk=world.getChunkSource().getChunkNow(absoluteRelay.getX()>>4,absoluteRelay.getZ()>>4);
            test.assertTrue(world.getWorldBorder().isWithinBounds(absoluteRelay)
                            && chunk!=null && chunk.getBlockEntities().get(absoluteRelay)==relay
                            && chunk.getBlockState(absoluteRelay).is(AutomationContent.automationRelay())
                            && relay.getLevel()==world && !relay.isRemoved(),
                    "identity preflight: exact currently loaded relay at "+absoluteRelay);
            test.assertTrue(relay.owner().isEmpty() && !relay.configured()
                            && relay.acceptedActivations()==0 && relay.successfulActivations()==0,
                    "fresh relay does not borrow an earlier or foreign owner/program");
            test.assertTrue(SpellSecurityPolicy.canModifyBlock(owner,absoluteRelay,relay.getBlockState()),
                    "current exact relay passes world and claim permissions");

            var rig=new Rig(test,owner,relay);
            test.assertValueEqual(rig.heat(CORE),256,"exact ambient source before power");
            test.assertValueEqual(rig.heat(plate),256,"exact ambient ice plate before power");
            var circle=new MagicCircle(1,"laboratory","Laboratory",1,8,List.of(
                    new PlacedSigil(new CircleCoordinate(0,0),"VM_HEAT",List.of(new CircleValue.NumberValue("128"))),
                    new PlacedSigil(new CircleCoordinate(0,1),"VM_LINK",List.of(new CircleValue.NumberValue("5"))),
                    new PlacedSigil(new CircleCoordinate(0,2),"VM_PUMP",List.of(new CircleValue.NumberValue("128"))),
                    new PlacedSigil(new CircleCoordinate(0,3),"EXECUTE")));
            test.assertTrue(relay.configure(owner,circle,new AutomationRule(AutomationRule.TriggerMode.WHILE_HIGH,1,30))
                            && relay.owner().filter(id::equals).isPresent(),
                    "real relay accepts exact native program for its authenticated owner");
            test.assertTrue(world.getBestNeighborSignal(absoluteRelay)==0 && relay.acceptedActivations()==0
                            && CastingResourceService.activeCount(id)==0 && ManaData.available(owner)==5000,
                    "complete, owned ice basin is still unpowered and uncharged");
            test.setBlock(RELAY.above(),Blocks.REDSTONE_BLOCK);
            test.assertValueEqual(world.getBestNeighborSignal(absoluteRelay),15,"actual adjacent redstone powers the relay");
            double[] paidAfterMelt={5000};
            test.runAfterDelay(25,()->{
                try {
                    var actualHeat=rig.heat(plate);
                    var actual=world.getBlockState(test.absolutePos(aperture));
                    String seen="accepted="+relay.acceptedActivations()+", successful="+relay.successfulActivations()
                            +", outcome="+relay.saveWithFullMetadata(world.registryAccess()).getString("last_outcome")
                            +", heat="+actualHeat+", contents="+actual;
                    test.assertTrue(relay.acceptedActivations()==1 && relay.successfulActivations()==1
                                    && CastingResourceService.activeCount(id)==0 && ManaData.available(owner)<5000,
                            "first real paid pump settles before the melt check: "+seen);
                    paidAfterMelt[0]=ManaData.available(owner);
                    test.assertBlockPresent(Blocks.WATER,aperture);
                    test.assertTrue(actual.getFluidState().isSource(),"melt produced real source water: "+seen);
                    test.assertValueEqual(actualHeat,336,"256 plus 128 and 16 of work, minus 64 melting");
                } catch (RuntimeException | Error failure) {
                    cleanup.run();
                    throw failure;
                }
            });
            test.runAfterDelay(115,()->{
                try {
                    var actualHeat=rig.heat(plate);
                    var actual=world.getBlockState(test.absolutePos(aperture));
                    String seen="accepted="+relay.acceptedActivations()+", successful="+relay.successfulActivations()
                            +", outcome="+relay.saveWithFullMetadata(world.registryAccess()).getString("last_outcome")
                            +", heat="+actualHeat+", contents="+actual;
                    test.assertTrue(relay.acceptedActivations()==4 && relay.successfulActivations()==4
                                    && CastingResourceService.activeCount(id)==0
                                    && ManaData.available(owner)<paidAfterMelt[0],
                            "ongoing real redstone completes four paid pumps: "+seen);
                    test.assertBlockPresent(Blocks.AIR,aperture);
                    test.assertTrue(actualHeat>=350 && actualHeat<=375,"about 685 minus 320 vaporization: "+actualHeat);
                } finally { cleanup.run(); }
                test.succeed();
            });
            scheduled=true;
        } finally {
            if (!scheduled) cleanup.run();
        }
    }
}
