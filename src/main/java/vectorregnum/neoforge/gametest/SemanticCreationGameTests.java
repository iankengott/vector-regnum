package vectorregnum.neoforge.gametest;

import static vectorregnum.core.circle.CircleValue.number;
import static vectorregnum.core.circle.CircleValue.text;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.ResourceEscrow;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.semantic.CreationMaterial;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.TemporarySpellContent;
import vectorregnum.neoforge.effect.PersistentEffectService;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;

/** Exercises the paid player-authored route, not the development creation shortcut. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class SemanticCreationGameTests {
    private static final BlockPos TARGET = new BlockPos(6, 3, 3);
    private static final BlockPos ANCHOR = TARGET.west();
    private static final BlockPos OBSTACLE = ANCHOR.south();
    private static final List<BlockPos> CELLS = List.of(ANCHOR, ANCHOR.below(), ANCHOR.north(),
            ANCHOR.south(), ANCHOR.above());

    @GameTest(template = "empty", timeoutTicks = 195, batch = "semantic_creation_atomic_isolated")
    public void authoredCreationContourRejectsPartialShapeAndCancelsExactlyOnce(GameTestHelper t) {
        var player = t.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        player.setNoGravity(true);
        var start = t.absolutePos(new BlockPos(1, 2, 3));
        player.moveTo(start.getX() + .5, start.getY(), start.getZ() + .5, -90, 0);
        t.setBlock(TARGET, Blocks.STONE);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(t.absolutePos(TARGET)));
        ManaData.setForTesting(player, 5_000, 5_000);
        var outcomes = new ArrayList<ResourceEscrow.Outcome>(3);
        CELLS.forEach(pos -> t.setBlock(pos, Blocks.AIR));
        t.setBlock(OBSTACLE, Blocks.GLASS);
        cast(t, player, outcomes);
        t.runAfterDelay(54, () -> {
            t.assertValueEqual(List.of(ResourceEscrow.Outcome.POLICY_REJECTED), outcomes,
                    "one failed settlement when an occupied cell interrupts the planned shape");
            t.assertTrue(t.getBlockState(OBSTACLE).is(Blocks.GLASS), "the occupied block is preserved");
            assertOtherCellsEmpty(t, OBSTACLE);
            assertRefund(t, player);
            t.setBlock(OBSTACLE, Blocks.AIR);
        });

        var claims = SpellGroundTrial.get(t.getLevel());
        var claimKey = MultiplayerLifecycleService.key(t.getLevel(), t.absolutePos(ANCHOR));
        var claimOwner = UUID.randomUUID();
        t.runAfterDelay(56, () -> {
            var added = claims.ledger().claim(claimKey, claimOwner, "", ClaimLedger.Access.OWNER_ONLY);
            t.assertTrue(added.accepted() && claims.replace(added.ledger()), "foreign claim established");
            try {
                cast(t, player, outcomes);
            } catch (RuntimeException failure) {
                claims.replace(claims.ledger().release(claimKey, claimOwner, false).ledger());
                throw failure;
            }
        });
        t.runAfterDelay(110, () -> {
            var released = claims.ledger().release(claimKey, claimOwner, false);
            t.assertTrue(released.accepted() && claims.replace(released.ledger()), "isolated claim cleaned up");
            t.assertValueEqual(List.of(ResourceEscrow.Outcome.POLICY_REJECTED,
                            ResourceEscrow.Outcome.POLICY_REJECTED), outcomes,
                    "protected geometry also fails exactly once");
            assertOtherCellsEmpty(t, null);
            assertRefund(t, player);
        });
        t.runAfterDelay(112, () -> cast(t, player, outcomes));
        t.runAfterDelay(170, () -> {
            try {
                t.assertValueEqual(List.of(ResourceEscrow.Outcome.POLICY_REJECTED,
                        ResourceEscrow.Outcome.POLICY_REJECTED, ResourceEscrow.Outcome.SUCCESS), outcomes,
                        "the same authored program succeeds once when the full shape is permitted");
                for (BlockPos pos : CELLS) {
                    t.assertTrue(t.getBlockState(pos).is(TemporarySpellContent.createdForm(CreationMaterial.ICE)),
                            "the exact authored barrier cell was created: " + pos);
                }
                var contracts = PersistentEffectService.ownedBy(player);
                t.assertValueEqual(1, contracts.size(), "one durable batch for the shape and cosmetic contour");
                t.assertValueEqual(CELLS.size(), contracts.getFirst().handles().size(),
                        "exactly one tracked placement for each shape cell");
                double balance = ManaData.available(player);
                t.assertTrue(balance < 5_000, "the successful shape was paid for");
                var id = contracts.getFirst().effectId();
                PersistentEffectService.cancelCommitted(t.getLevel().getServer(), id);
                PersistentEffectService.cancelCommitted(t.getLevel().getServer(), id);
                assertOtherCellsEmpty(t, null);
                t.assertTrue(t.getBlockState(TARGET).is(Blocks.STONE), "cancellation never removes the anchor");
                t.assertValueEqual(0, PersistentEffectService.ownedBy(player).size(), "no residual handles");
                t.assertValueEqual(balance, ManaData.available(player), "repeated cancellation grants no mana");
            } finally {
                t.getLevel().getServer().getPlayerList().remove(player);
            }
            t.succeed();
        });
    }

    private static void assertRefund(GameTestHelper t, ServerPlayer player) {
        t.assertValueEqual(5_000.0, ManaData.available(player), "the rejected cast fully refunds once");
        t.assertValueEqual(0, PersistentEffectService.ownedBy(player).size(), "no partial durable handles");
    }

    private static void assertOtherCellsEmpty(GameTestHelper t, BlockPos exception) {
        for (BlockPos pos : CELLS) {
            if (!pos.equals(exception)) t.assertTrue(t.getBlockState(pos).isAir(), "untouched shape cell " + pos);
        }
    }

    private static void cast(GameTestHelper t, ServerPlayer player, List<ResourceEscrow.Outcome> outcomes) {
        var circle = new MagicCircle(1, "editable-shape", "Editable shape", 1, 8, List.of(
                sigil(0, "VM_SEM_CREATE_FORM", text("ice"), text("barrier"), number(5), number(180)),
                sigil(1, "VM_SEM_SET_DURATION", number(36)),
                sigil(2, "VM_SEM_RENDER", text("telegraph")),
                sigil(3, "EXECUTE")));
        t.assertTrue(CircleAuthoringService.activateCircleAt(player, circle, true, player.getEyePosition(),
                CastingMethod.BARE, true, ItemStack.EMPTY, outcomes::add), "authored paid shape admitted");
    }

    private static PlacedSigil sigil(int slot, String id, CircleValue... values) {
        return new PlacedSigil(new CircleCoordinate(0, slot), id, List.of(values));
    }
}
