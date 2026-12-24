package vectorregnum.neoforge.progression;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Real tiles and an ordinary passive transfer; no player, packet, or fabricated route data. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class CommittedManaTransportGameTests {
    private static final BlockPos RECEIVER = new BlockPos(3, 2, 3);
    private static final BlockPos INLET = RECEIVER.east();
    private static final BlockPos BEND = INLET.south();
    private static final BlockPos SOURCE = BEND.east();

    @GameTest(template = "empty", timeoutTicks = 60, batch = "committed_mana_transport")
    public void onlyTheFreshDebitedChunkPublishesTheExactTurnedRoute(GameTestHelper t) {
        install(t, true);
        var level = t.getLevel();
        var receiverPos = t.absolutePos(RECEIVER);
        var original = receiver(t);
        // Call the registered production tick synchronously on the real loaded
        // receiver so we can inspect the intentionally tick-local receipt immediately.
        ManaReservoirBlockEntity.tick(level, receiverPos, t.getBlockState(RECEIVER), original);
        t.assertValueEqual(original.stored(), 10, "one step at half the raw rate delivered");
        t.assertValueEqual(t.getBlockState(SOURCE).getValue(ManaCrystalNodeBlock.CHARGE), 0,
                "actual node debited one whole finite charge");
        long firstTick = level.getGameTime();
        var first = original.committedTransport().orElseThrow();
        t.assertValueEqual(first, new CommittedManaTransport(firstTick,
                List.of(t.absolutePos(SOURCE), t.absolutePos(BEND), t.absolutePos(INLET), receiverPos),
                Direction.WEST, 100, 13, 10, 3),
                "current committed receipt matches real selected path and establishes its exact first 13-unit step");
        t.assertValueEqual(first.extracted(), first.delivered() + first.dissipated(), "first chunk conserves input");

        var saved = original.saveWithFullMetadata(level.registryAccess());
        t.assertValueEqual(saved.getInt("pending_input"), 87, "existing save owns remaining pending input");
        t.setBlock(BEND, Blocks.AIR);
        t.assertTrue(original.committedTransport().isEmpty(), "breaking the exact path invalidates even this tick's witness");

        // Normal block entity restoration preserves old pending accounting but
        // must not recreate the vanished route or make it look like fresh flow.
        var state = t.getBlockState(RECEIVER);
        t.setBlock(RECEIVER, Blocks.AIR);
        t.setBlock(RECEIVER, state);
        var restored = receiver(t);
        t.assertTrue(restored != original, "actual loaded receiver identity changed");
        restored.loadWithComponents(saved, level.registryAccess());
        t.assertTrue(restored.committedTransport().isEmpty() && original.committedTransport().isEmpty(),
                "nothing derives a public transport receipt from saved pending data or a detached receiver");
        t.assertValueEqual(restored.stored(), 10, "same first credited chunk restored");

        t.runAfterDelay(1, () -> t.assertTrue(restored.committedTransport().isEmpty(),
                "normal following tick cannot promote the buffered remainder into a live path"));
        t.runAfterDelay(30, () -> {
            t.assertValueEqual(restored.stored(), 80, "the later steps complete the same total delivery");
            t.assertValueEqual(t.getBlockState(SOURCE).getValue(ManaCrystalNodeBlock.CHARGE), 0,
                    "one debit covers the 80 delivered and the 20 lost");
            t.assertValueEqual(restored.saveWithFullMetadata(level.registryAccess()).getInt("pending_input"), 0,
                    "no stranded or duplicated remaining input");
            t.assertBlockPresent(Blocks.AIR, BEND);
            t.assertTrue(restored.committedTransport().isEmpty(), "no stale audio/visual witness after completion");
            t.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 30, batch = "committed_mana_transport_blocked")
    public void missingFreshLegDoesNotDebitOrPublish(GameTestHelper t) {
        install(t, false);
        t.runAfterDelay(6, () -> {
            var receiver = receiver(t);
            t.assertTrue(receiver.committedTransport().isEmpty(), "no fabricated path through the missing conduit");
            t.assertValueEqual(receiver.stored(), 0, "ordinary ticks cannot supply the disconnected receiver");
            t.assertValueEqual(t.getBlockState(SOURCE).getValue(ManaCrystalNodeBlock.CHARGE), 1,
                    "blocked route never debits the node");
            t.succeed();
        });
    }

    private static void install(GameTestHelper test, boolean complete) {
        test.setBlock(RECEIVER, ProgressionContent.crystalVial());
        test.setBlock(INLET, ProgressionContent.rawCrystalConduit());
        test.setBlock(BEND, complete ? ProgressionContent.rawCrystalConduit() : Blocks.AIR);
        test.setBlock(SOURCE, ProgressionContent.manaCrystalNode().defaultBlockState()
                .setValue(ManaCrystalNodeBlock.GROWTH_STAGE, 0).setValue(ManaCrystalNodeBlock.CHARGE, 1)
                .setValue(ManaCrystalNodeBlock.AFFINITY, ManaAffinity.ARCANE)
                .setValue(ManaCrystalNodeBlock.NATURAL, false));
    }

    private static ManaReservoirBlockEntity receiver(GameTestHelper t) { return t.getBlockEntity(RECEIVER); }
}
