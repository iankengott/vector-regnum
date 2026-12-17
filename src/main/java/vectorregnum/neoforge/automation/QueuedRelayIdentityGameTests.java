package vectorregnum.neoforge.automation;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.automation.AutomationDataFrame;
import vectorregnum.core.automation.AutomationEndpoint;
import vectorregnum.core.automation.AutomationRule;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.physics.Energy;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.ThermalStorage;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class QueuedRelayIdentityGameTests {
    private static final BlockPos RELAY = new BlockPos(3, 3, 3);
    private static final BlockPos SUPPORT = RELAY.below();
    private static final int COOLDOWN = 40;
    private static final double INITIAL_MANA = 5_000;
    private static final AutomationRule RULE = new AutomationRule(AutomationRule.TriggerMode.RISING_EDGE, 1, COOLDOWN);

    @GameTest(template = "empty", timeoutTicks = 105, batch = "queued_reprogrammed_relay_isolated")
    public void queuedRemoteCannotCastTheOwnersReprogrammedDesign(GameTestHelper test) {
        queueThenChange(test, false);
    }

    @GameTest(template = "empty", timeoutTicks = 105, batch = "queued_replaced_relay_isolated")
    public void queuedRemoteCannotTargetAnIdenticallyRebuiltRelay(GameTestHelper test) {
        queueThenChange(test, true);
    }

    @GameTest(template = "empty", timeoutTicks = 115, batch = "queued_foreign_data_isolated")
    public void offlineForeignFramesCannotWriteRelayStateButOwnerFramesResolveAtDispatch(GameTestHelper test) {
        var owner = connectSurvival(test);
        try {
            test.setBlock(SUPPORT, Blocks.COPPER_BLOCK);
            test.setBlock(RELAY, AutomationContent.automationRelay());
            var world = test.getLevel();
            var pos = test.absolutePos(RELAY);
            var endpoint = new AutomationEndpoint(world.dimension().location().toString(), pos.getX(), pos.getY(), pos.getZ());
            test.assertTrue(!owner.isCreative() && !owner.hasPermissions(2)
                    && SpellSecurityPolicy.canModifyBlock(owner, pos, world.getBlockState(pos)),
                    "a connected ordinary survival player owns the genuine endpoint");
            ManaData.setForTesting(owner, INITIAL_MANA, INITIAL_MANA);
            AutomationRelayBlockEntity original = test.getBlockEntity(RELAY);
            test.assertTrue(original.configure(owner, heater(32), RULE), "configured original relay");
            var offline = UUID.randomUUID();
            test.assertTrue(world.getServer().getPlayerList().getPlayer(offline) == null && !offline.equals(owner.getUUID()),
                    "a different payer UUID has no online player");
            var untouched = persisted(test, original);
            submitFrame(test, offline, endpoint, 15, 1001);

            test.runAfterDelay(4, () -> checkOrClose(test, owner, () -> {
                assertNoCast(test, owner);
                test.assertValueEqual(persisted(test, original), untouched,
                        "foreign offline frame did not write status, input, counters or cooldown");

                // This other foreign frame waits on the endpoint while its
                // block entity is synchronously replaced by the same owner.
                long submissionTick = world.getGameTime();
                submitFrame(test, offline, endpoint, 14, 1002);
                var replacement = replaceForData(test, owner, original, 64);
                test.assertValueEqual(world.getGameTime(), submissionTick, "replacement happened before dequeue");
                var unchanged = persisted(test, replacement);
                test.runAfterDelay(4, () -> checkOrClose(test, owner, () -> {
                    assertNoCast(test, owner);
                    test.assertValueEqual(persisted(test, replacement), unchanged,
                            "foreign offline frame did not mutate the newly configured relay either");

                    // A matching owner's bridge frame intentionally has no
                    // snapshot identity and resolves the new program at dequeue.
                    long genuineTick = world.getGameTime();
                    submitFrame(test, owner.getUUID(), endpoint, 5, 2001);
                    var live = replaceForData(test, owner, replacement, 128);
                    test.assertValueEqual(world.getGameTime(), genuineTick, "genuine frame predates the live program");
                    test.assertValueEqual(live.acceptedActivations(), 0L, "no synchronous bridge admission");
                    test.runAfterDelay(7, () -> checkOrClose(test, owner, () -> {
                        test.assertValueEqual(live.acceptedActivations(), 1L, "genuine frame was admitted at dispatch");
                        submitFrame(test, owner.getUUID(), endpoint, 11, 2002);
                    }));
                    test.runAfterDelay(COOLDOWN + 6, () -> checkOrClose(test, owner, () -> {
                        assertDataSettlement(test, owner, live, 1, 128, 5, 2001);
                        submitFrame(test, owner.getUUID(), endpoint, 7, 2003);
                    }));
                    test.runAfterDelay(COOLDOWN + 49, () -> {
                        try {
                            assertDataSettlement(test, owner, live, 2, 256, 7, 2003);
                        } finally {
                            close(test, owner);
                        }
                        test.succeed();
                    });
                }));
            }));
        } catch (RuntimeException | AssertionError failure) {
            close(test, owner);
            throw failure;
        }
    }

    private static void submitFrame(GameTestHelper test, UUID payer, AutomationEndpoint endpoint, int power, long marker) {
        var frame = new AutomationDataFrame(power, test.getLevel().getGameTime(), Map.of("probe.marker", marker));
        test.assertTrue(AutomationService.submitData(payer, endpoint, frame),
                "normal bridge ingress accepts an immutable frame; authorization is checked at dequeue");
    }

    private static AutomationRelayBlockEntity replaceForData(GameTestHelper test, ServerPlayer owner,
            AutomationRelayBlockEntity oldRelay, int heat) {
        var state = test.getBlockState(RELAY);
        test.setBlock(RELAY, Blocks.AIR);
        test.setBlock(RELAY, state);
        AutomationRelayBlockEntity replacement = test.getBlockEntity(RELAY);
        test.assertTrue(replacement != oldRelay && replacement.configure(owner, heater(heat), RULE),
                "new block entity and replacement program at the same installed endpoint");
        return replacement;
    }

    private static void assertDataSettlement(GameTestHelper test, ServerPlayer owner, AutomationRelayBlockEntity relay,
            long count, int heatGain, int power, long marker) {
        test.assertValueEqual(relay.acceptedActivations(), count, "bridge admissions obey the existing cooldown");
        test.assertValueEqual(relay.successfulActivations(), count, "only admitted bridge casts settled");
        test.assertValueEqual(heat(test), Energy.AMBIENT + heatGain, "only the program at dispatch warmed the plate");
        test.assertValueEqual(relay.comparatorOutput(), power, "only the latest admitted bridge input updates the comparator");
        test.assertValueEqual(persisted(test, relay).getCompound("last_data").getLong("probe.marker"), marker,
                "foreign or cooldown-dropped bridge data never replaces the admitted frame");
        test.assertTrue(ManaData.available(owner) < INITIAL_MANA, "the genuine owner paid for the work");
        test.assertValueEqual(CastingResourceService.activeCount(owner.getUUID()), 0, "no reservation lingered");
    }

    private static void queueThenChange(GameTestHelper test, boolean rebuild) {
        var owner = connectSurvival(test);
        try {
            test.setBlock(SUPPORT, Blocks.COPPER_BLOCK);
            test.setBlock(RELAY, AutomationContent.automationRelay());
            var position = test.absolutePos(RELAY);
            var world = test.getLevel();
            test.assertTrue(!owner.isCreative() && !owner.hasPermissions(2)
                    && SpellSecurityPolicy.canModifyBlock(owner, position, world.getBlockState(position)),
                    "connected ordinary survival owner may use the new relay");
            ManaData.setForTesting(owner, INITIAL_MANA, INITIAL_MANA);
            test.assertValueEqual(Energy.AMBIENT, heat(test), "unchanged copper comparison baseline");

            AutomationRelayBlockEntity original = test.getBlockEntity(RELAY);
            var oldDesign = heater(64);
            test.assertTrue(original.configure(owner, oldDesign, RULE), "normal same-owner programming");
            long queuedAt = world.getGameTime();
            test.assertTrue(original.requestRemote(owner), "old relay genuinely accepted the remote request");
            test.assertValueEqual(1L, original.acceptedActivations(), "one queued old-generation request");
            assertNoCast(test, owner);

            AutomationRelayBlockEntity current = original;
            var oldBlock = world.getBlockState(position);
            int newHeat = 128;
            if (rebuild) {
                test.setBlock(RELAY, Blocks.AIR);
                test.setBlock(RELAY, oldBlock);
                current = test.getBlockEntity(RELAY);
                test.assertTrue(current != original && world.getBlockState(position) == oldBlock,
                        "separate block entity at the same location and block state");
                newHeat = 64; // The program is identical too; only the installed entity changed.
            }
            var live = current;
            int expectedHeat = Energy.AMBIENT + newHeat;
            test.assertTrue(live.configure(owner, rebuild ? oldDesign : heater(newHeat), RULE),
                    "the live relay has the same authorized owner");
            test.assertValueEqual(queuedAt, world.getGameTime(), "change is synchronous, before server dequeue");

            long admissions = rebuild ? 0L : 1L;
            test.assertValueEqual(admissions, live.acceptedActivations(), "new relay did not inherit old admissions");
            var programmed = persisted(test, live);
            test.runAfterDelay(3, () -> checkOrClose(test, owner, () -> {
                assertNoCast(test, owner);
                test.assertValueEqual(programmed, persisted(test, live),
                        "stale dequeue touched no outcome, bridge data, counter or cooldown");
            }));
            test.runAfterDelay(COOLDOWN + 3, () -> checkOrClose(test, owner, () -> {
                assertNoCast(test, owner);
                test.assertValueEqual(programmed, persisted(test, live),
                        "stale request never settles later against the current program");
                test.assertTrue(live.requestRemote(owner), "a deliberate new request works after normal cooldown");
                test.assertValueEqual(admissions + 1, live.acceptedActivations(),
                        "only the deliberate new request was admitted by the live relay");
            }));
            test.runAfterDelay(COOLDOWN + 47, () -> {
                try {
                    test.assertValueEqual(admissions + 1, live.acceptedActivations(),
                            "no delayed duplicate admission");
                    test.assertValueEqual(1L, live.successfulActivations(),
                            "exactly the deliberate request settled");
                    test.assertValueEqual(expectedHeat, heat(test),
                            "only the deliberate request ran the current design");
                    test.assertTrue(ManaData.available(owner) < INITIAL_MANA, "the fresh settled cast spent mana");
                    test.assertValueEqual(0, CastingResourceService.activeCount(owner.getUUID()),
                            "fresh cast has no lingering reservation");
                    test.assertValueEqual(1L, persisted(test, live).getCompound("last_data").getLong("remote.request"),
                            "positive control really drained the normal remote queue");
                } finally {
                    close(test, owner);
                }
                test.succeed();
            });
        } catch (RuntimeException | AssertionError failure) {
            close(test, owner);
            throw failure;
        }
    }

    private static ServerPlayer connectSurvival(GameTestHelper test) {
        var world = test.getLevel();
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "relay" + id.toString().substring(0, 7)), false);
        var owner = new ServerPlayer(world.getServer(), world, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        world.getServer().getPlayerList().placeNewPlayer(connection, owner, cookie);
        owner.setGameMode(GameType.SURVIVAL);
        var start = Vec3.atBottomCenterOf(test.absolutePos(RELAY.north(2)));
        owner.moveTo(start.x, start.y, start.z, 0, 0);
        owner.setNoGravity(true);
        return owner;
    }

    private static MagicCircle heater(int heat) {
        return new MagicCircle(1, "relay_heater", "Relay heater", 1, 8, List.of(
                new PlacedSigil(new CircleCoordinate(0, 0), "VM_HEAT", List.of(CircleValue.number(heat))),
                new PlacedSigil(new CircleCoordinate(0, 1), "VM_INSULATE", List.of(CircleValue.number(120))),
                new PlacedSigil(new CircleCoordinate(0, 2), "EXECUTE")));
    }

    private static CompoundTag persisted(GameTestHelper test, AutomationRelayBlockEntity relay) {
        return relay.saveWithoutMetadata(test.getLevel().registryAccess());
    }

    private static int heat(GameTestHelper test) {
        var world = test.getLevel();
        var pos = test.absolutePos(SUPPORT);
        return ThermalStorage.get(world).read(pos, world.getBlockState(pos), world.getGameTime()).heat();
    }

    private static void assertNoCast(GameTestHelper test, ServerPlayer owner) {
        test.assertValueEqual(INITIAL_MANA, ManaData.available(owner), "no mana may be reserved by a stale command");
        test.assertValueEqual(0, CastingResourceService.activeCount(owner.getUUID()), "no escrow was opened");
        test.assertValueEqual(Energy.AMBIENT, heat(test), "neither design delivered stale heat");
    }

    private static void checkOrClose(GameTestHelper test, ServerPlayer owner, Runnable checks) {
        try {
            checks.run();
        } catch (RuntimeException | AssertionError failure) {
            close(test, owner);
            throw failure;
        }
    }

    private static void close(GameTestHelper test, ServerPlayer owner) {
        test.getLevel().getServer().getPlayerList().remove(owner);
    }
}
