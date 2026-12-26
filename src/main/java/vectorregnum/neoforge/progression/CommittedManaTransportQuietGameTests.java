package vectorregnum.neoforge.progression;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Full/closed and reopened controls for authoritative first-chunk transport evidence. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class CommittedManaTransportQuietGameTests {
    private static final BlockPos VIAL = new BlockPos(3, 2, 3);
    private static final BlockPos INLET = VIAL.east();
    private static final BlockPos BEND = INLET.south();
    private static final BlockPos NODE = BEND.east();

    @GameTest(template = "empty", timeoutTicks = 200, batch = "committed_mana_transport_quiet_isolated")
    public void fullOrDisconnectedReceiverStaysQuietUntilExactRouteReopens(GameTestHelper test) {
        var level = test.getLevel();
        var pos = test.absolutePos(VIAL);
        var vialState = ProgressionContent.crystalVial().defaultBlockState()
                .setValue(ManaReservoirBlock.AFFINITY, ManaAffinity.ARCANE);
        test.setBlock(VIAL, vialState);
        test.setBlock(INLET, ProgressionContent.rawCrystalConduit());
        test.setBlock(BEND, ProgressionContent.rawCrystalConduit());
        test.setBlock(NODE, ProgressionContent.manaCrystalNode().defaultBlockState()
                .setValue(ManaCrystalNodeBlock.CHARGE, 8)
                .setValue(ManaCrystalNodeBlock.AFFINITY, ManaAffinity.ARCANE)
                .setValue(ManaCrystalNodeBlock.NATURAL, false));
        var original = receiver(test);
        test.assertValueEqual(original.stored(), 0, "real initial vial is not prefilled by fixture data");
        test.assertValueEqual(original.capacity(), 200, "ordinary Crystal Vial capacity");
        assertReachable(test, true);

        test.runAfterDelay(50, () -> {
            assertQuiet(test, original, 160, 6,
                    "two matching finite charges delivered 80 each; the crystal is now less full than the vial");
            // Different affinity does not mean incompatible. This real lower-yield
            // transfer fits in the last 40, and leaves too little room for another charge.
            test.setBlock(NODE, test.getBlockState(NODE).setValue(ManaCrystalNodeBlock.CHARGE, 8).setValue(ManaCrystalNodeBlock.AFFINITY, ManaAffinity.FIRE));
        });
        test.runAfterDelay(110, () -> {
            int expectedAfterMismatch = 160 + ManaReservoirBlockEntity.expectedDelivery(100,
                    ManaAffinity.FIRE, ManaAffinity.ARCANE, 3, ManaTransportRules.ConduitTier.RAW_CRYSTAL);
            test.assertTrue(receiver(test) == original, "the actual same vial filled through the route");
            test.assertTrue(expectedAfterMismatch > 160 && expectedAfterMismatch <= original.capacity(),
                    "lower-yield charge fit inside the remaining 40");
            assertReachable(test, true);
            assertQuiet(test, original, expectedAfterMismatch, 7,
                    "capped receiver emits no evidence and leaves a finite reachable charge untouched");
            test.setBlock(BEND, Blocks.AIR);
            test.setBlock(VIAL, Blocks.AIR);
            test.setBlock(VIAL, vialState);
            test.setBlock(NODE, test.getBlockState(NODE).setValue(ManaCrystalNodeBlock.GROWTH_STAGE, 0)
                    .setValue(ManaCrystalNodeBlock.CHARGE, 1).setValue(ManaCrystalNodeBlock.AFFINITY, ManaAffinity.ARCANE));
            test.assertTrue(receiver(test) != original, "real empty replacement isolates the disconnected control");
        });
        test.runAfterDelay(120, () -> {
            var reopened = receiver(test);
            assertReachable(test, false);
            assertQuiet(test, reopened, 0, 1, "a capacious matching receiver cannot publish through a broken bend");
            test.setBlock(BEND, ProgressionContent.rawCrystalConduit());
            assertReachable(test, true);
            // The production block ticker runs synchronously once so its explicitly
            // tick-local receipt and actual source/receiver changes can be read together.
            // Nothing beside the store changed, so it would look again within its wait.
            reopened.wake();
            ManaReservoirBlockEntity.tick(level, pos, test.getBlockState(VIAL), reopened);
            var current = reopened.committedTransport().orElseThrow();
            var path = List.of(test.absolutePos(NODE), test.absolutePos(BEND), test.absolutePos(INLET), pos);
            test.assertValueEqual(charge(test), 0, "reopened route consumes exactly the remaining charge");
            test.assertValueEqual(reopened.stored(), 10, "same tick stores the first step");
            test.assertValueEqual(current, new CommittedManaTransport(level.getGameTime(), path, Direction.WEST,
                    100, 13, 10, 3), "receipt matches actual debit, delivery, dissipation and exact turned path");
            boolean immutable = false;
            try {
                current.sourceToReceiver().add(pos);
            } catch (UnsupportedOperationException refused) {
                immutable = true;
            }
            test.assertTrue(immutable, "the returned transport path cannot be modified by a consumer");
            test.runAfterDelay(35, () -> {
                assertQuiet(test, reopened, 80, 0, "ordinary later cached chunks finish without a fresh route receipt");
                test.assertValueEqual(current.sourceToReceiver(), path, "historical receipt retains exact immutable path");
                test.succeed();
            });
        });
    }

    private static void assertReachable(GameTestHelper test, boolean expected) {
        var source = ManaReservoirBlockEntity.findSource(test.getLevel(), test.absolutePos(VIAL),
                ManaTransportRules.ConduitTier.RAW_CRYSTAL);
        test.assertValueEqual(source.map(ManaNetworkSearch.Found::position).stream().toList(),
                expected ? List.of(test.absolutePos(NODE)) : List.<BlockPos>of(),
                "physical source reachability through currently loaded raw conduits");
    }

    private static void assertQuiet(GameTestHelper test, ManaReservoirBlockEntity receiver,
            int stored, int charges, String stage) {
        test.assertValueEqual(receiver.stored(), stored, stage + ": reservoir amount");
        test.assertValueEqual(charge(test), charges, stage + ": remaining finite charge");
        test.assertTrue(receiver.committedTransport().isEmpty(), stage + ": no current transport receipt");
    }

    private static ManaReservoirBlockEntity receiver(GameTestHelper test) {
        return test.getBlockEntity(VIAL);
    }

    private static int charge(GameTestHelper test) {
        return test.getBlockState(NODE).getValue(ManaCrystalNodeBlock.CHARGE);
    }
}
