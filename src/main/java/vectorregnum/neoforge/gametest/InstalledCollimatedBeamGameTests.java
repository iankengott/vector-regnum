package vectorregnum.neoforge.gametest;

import java.util.List;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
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
import vectorregnum.core.effect.PersistentEffectContract;
import vectorregnum.core.physics.Energy;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.TemporarySpellContent;
import vectorregnum.neoforge.ThermalStorage;
import vectorregnum.neoforge.automation.AutomationContent;
import vectorregnum.neoforge.automation.AutomationRelayBlockEntity;
import vectorregnum.neoforge.effect.PersistentEffectSavedData;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class InstalledCollimatedBeamGameTests {
    private static final BlockPos RELAY = new BlockPos(3, 2, 3);
    private static final BlockPos SUPPORT = RELAY.below();
    private static final BlockPos SIGNAL = RELAY.west();
    private static final BlockPos OUTLET = RELAY.above();
    private static final BlockPos WINDOW = RELAY.above(2);
    private static final BlockPos ENDPOINT = RELAY.above(3);
    private static final BlockPos STOP = RELAY.above(4);

    @GameTest(template = "empty", timeoutTicks = 75, batch = "installed_collimation_isolated")
    public void paidRedstoneRelayReroutesRadiationVerticallyExactlyOnce(GameTestHelper t) {
        Fixture f = fixture(t, false);
        t.runAfterDelay(45, () -> {
            try {
                t.assertValueEqual(1L, f.relay.acceptedActivations(), "only one redstone activation");
                t.assertValueEqual(1L, f.relay.successfulActivations(), "the installed program paid and completed");
                t.assertValueEqual(0, CastingResourceService.activeCount(f.owner.getUUID()), "casting escrow settled");
                t.assertTrue(ManaData.available(f.owner) < 5_000, "the actual survival relay consumed mana");
                t.assertTrue(f.owner.getViewVector(1).x > .99, "owner still looks east, not up");
                t.assertValueEqual(280, f.heat(), "64 heat gained, 40 used once for the radiant beam");
                t.assertBlockPresent(Blocks.AIR, OUTLET);
                t.assertBlockPresent(Blocks.GLASS, WINDOW);
                t.assertBlockPresent(TemporarySpellContent.mageLight(), ENDPOINT);
                t.assertBlockPresent(Blocks.STONE, STOP);
                var leases = f.leases();
                t.assertValueEqual(1, leases.size(), "one optical lease, not an additional outlet lamp");
                var lease = leases.getFirst();
                t.assertValueEqual(1, lease.handles().size(), "lease owns only the redirected light block");
                t.assertValueEqual(170L, lease.naturalDeadlineTick() - lease.startTick(),
                        "37 radiant units arrive, stone keeps 20 as heat and the rest buys 170 ticks");
            } finally {
                f.close();
            }
            t.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 75, batch = "installed_collimation_blocked_isolated")
    public void solidBlockAtRelayOutletRefundsTheWholeCollimatedCast(GameTestHelper t) {
        Fixture f = fixture(t, true);
        t.runAfterDelay(45, () -> {
            try {
                t.assertValueEqual(1L, f.relay.acceptedActivations(), "real relay accepted one redstone request");
                t.assertValueEqual(0L, f.relay.successfulActivations(), "an opaque origin cannot emit a beam");
                t.assertValueEqual(0, CastingResourceService.activeCount(f.owner.getUUID()), "failed escrow settled");
                t.assertValueEqual(5_000.0, ManaData.available(f.owner), "whole reservation returned");
                t.assertValueEqual(Energy.AMBIENT, f.heat(), "blocked outlet committed no heat");
                t.assertTrue(f.leases().isEmpty(), "no fallback or remote light was leased");
                t.assertBlockPresent(Blocks.STONE, OUTLET);
                t.assertBlockPresent(Blocks.GLASS, WINDOW);
                t.assertBlockPresent(Blocks.AIR, ENDPOINT);
            } finally {
                f.close();
            }
            t.succeed();
        });
    }

    private static Fixture fixture(GameTestHelper test, boolean blocked) {
        var owner = test.makeMockServerPlayerInLevel();
        owner.setGameMode(GameType.SURVIVAL);
        owner.setNoGravity(true);
        var start = Vec3.atBottomCenterOf(test.absolutePos(RELAY.north(2)));
        owner.moveTo(start.x, start.y, start.z, -90, 0);
        owner.lookAt(EntityAnchorArgument.Anchor.EYES, owner.getEyePosition().add(1, 0, 0));
        ManaData.setForTesting(owner, 5_000, 5_000);
        test.setBlock(SUPPORT, Blocks.COPPER_BLOCK);
        test.setBlock(RELAY, AutomationContent.automationRelay());
        test.setBlock(OUTLET, blocked ? Blocks.STONE : Blocks.AIR);
        test.setBlock(WINDOW, Blocks.GLASS);
        test.setBlock(ENDPOINT, Blocks.AIR);
        test.setBlock(STOP, Blocks.STONE);
        AutomationRelayBlockEntity relay = test.getBlockEntity(RELAY);
        var circle = new MagicCircle(1, "installed_collimate", "Installed collimation", 1, 8, List.of(
                step(0, "HEAT", 64), step(1, "RADIATE", 40), step(2, "COLLIMATE", 1),
                step(3, "INSULATE", 120), new PlacedSigil(new CircleCoordinate(0, 4), "EXECUTE")));
        test.assertTrue(relay.configure(owner, circle, new AutomationRule(
                AutomationRule.TriggerMode.WHILE_HIGH, 1, 100)), "relay accepts the paid circle");
        test.setBlock(SIGNAL, Blocks.REDSTONE_BLOCK);
        return new Fixture(test, owner, relay);
    }

    private record Fixture(GameTestHelper test, ServerPlayer owner, AutomationRelayBlockEntity relay) {
        int heat() {
            var level = test.getLevel();
            var support = test.absolutePos(SUPPORT);
            return ThermalStorage.get(level).read(support, level.getBlockState(support), level.getGameTime()).heat();
        }

        List<PersistentEffectContract> leases() {
            return PersistentEffectSavedData.get(test.getLevel()).ledger().entries().values().stream()
                    .filter(effect -> effect.ownerId().equals(owner.getUUID())).toList();
        }

        void close() {
            test.setBlock(SIGNAL, Blocks.AIR);
            test.getLevel().getServer().getPlayerList().remove(owner);
        }
    }

    private static PlacedSigil step(int slot, String operation, int amount) {
        return new PlacedSigil(new CircleCoordinate(0, slot), "VM_" + operation,
                List.of(CircleValue.number(amount)));
    }
}
