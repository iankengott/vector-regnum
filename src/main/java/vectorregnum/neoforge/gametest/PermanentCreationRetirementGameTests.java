package vectorregnum.neoforge.gametest;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.casting.ResourceEscrow;
import vectorregnum.core.semantic.CreationForm;
import vectorregnum.core.semantic.CreationMaterial;
import vectorregnum.core.semantic.CreationSpec;
import vectorregnum.core.semantic.LoweringContext;
import vectorregnum.core.semantic.SemanticInstruction;
import vectorregnum.core.semantic.SemanticOpcode;
import vectorregnum.core.semantic.SemanticProgram;
import vectorregnum.core.semantic.SemanticVmLowerer;
import vectorregnum.core.vm2.Program;
import vectorregnum.core.vm2.SourceLocation;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.NeoForgeVmService;
import vectorregnum.neoforge.TemporarySpellContent;
import vectorregnum.neoforge.effect.PersistentEffectService;

/** The loader-neutral legacy VM payload cannot bypass current world policy. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class PermanentCreationRetirementGameTests {
    private static final BlockPos TARGET = new BlockPos(6, 3, 3);
    private static final BlockPos FACE = TARGET.west();
    private static final List<BlockPos> CELLS = List.of(FACE, FACE.below(), FACE.north(), FACE.south());
    private static final double MANA = 5_000;

    @GameTest(template = "empty", batch = "permanent_creation_retired_isolated", timeoutTicks = 112)
    public void directOldPermanentProgramIsRejectedBeforeEscrowButTemporaryShapeWorks(GameTestHelper t) {
        var player = t.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        player.setNoGravity(true);
        var start = Vec3.atBottomCenterOf(t.absolutePos(new BlockPos(1, 2, 3)));
        player.moveTo(start.x, start.y, start.z, -90, 0);
        t.setBlock(TARGET, Blocks.STONE);
        CELLS.forEach(pos -> t.setBlock(pos, Blocks.AIR));
        player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(t.absolutePos(TARGET)));
        ManaData.setForTesting(player, MANA, MANA);
        var outcome = new AtomicReference<ResourceEscrow.Outcome>();
        var old = creation(true);
        var bounded = creation(false);
        var players = t.getLevel().getServer().getPlayerList();
        try {
            t.assertFalse(NeoForgeVmService.startAuthored(player, old, true, "Legacy permanent", outcome::set),
                    "old raw permanent instruction, with ordinary debit, refused before admission");
            t.assertFalse(NeoForgeVmService.startAuthored(player, old, false, "Uncharged permanent", outcome::set),
                    "uncharged runtime entry cannot bypass permanence policy");
            t.assertValueEqual(MANA, ManaData.available(player), "no debit");
            t.assertValueEqual(0.0, CastingResourceService.reservedMana(player.getUUID()), "no escrow");
            t.assertFalse(NeoForgeVmService.hasActiveSpell(player.getUUID()), "no active VM");
            t.assertTrue(outcome.get() == null, "no asynchronous effect or settlement was queued");
            assertEmpty(t);

            t.runAfterDelay(40, () -> {
                try {
                    assertEmpty(t);
                    t.assertValueEqual(0, PersistentEffectService.ownedBy(player).size(), "no permanent effect handles");
                    t.assertTrue(NeoForgeVmService.startAuthored(player, bounded, true,
                            "Temporary control", outcome::set), "same stone geometry remains legal when bounded");
                    t.assertTrue(ManaData.available(player) < MANA, "temporary control actually reserves mana");
                    t.runAfterDelay(55, () -> {
                        try {
                            t.assertValueEqual(ResourceEscrow.Outcome.SUCCESS, outcome.get(), "paid temporary cast succeeds");
                            for (BlockPos pos : CELLS) {
                                t.assertBlockPresent(TemporarySpellContent.createdForm(CreationMaterial.STONE), pos);
                            }
                            var effects = PersistentEffectService.ownedBy(player);
                            t.assertValueEqual(1, effects.size(), "temporary shape tracked once");
                            t.assertValueEqual(CELLS.size(), effects.getFirst().handles().size(), "every cell tracked");
                            PersistentEffectService.cancelCommitted(t.getLevel().getServer(), effects.getFirst().effectId());
                            assertEmpty(t);
                            t.assertBlockPresent(Blocks.STONE, TARGET);
                        } finally {
                            players.remove(player);
                        }
                        t.succeed();
                    });
                } catch (RuntimeException failure) {
                    players.remove(player);
                    throw failure;
                }
            });
        } catch (RuntimeException failure) {
            players.remove(player);
            throw failure;
        }
    }

    private static void assertEmpty(GameTestHelper t) {
        for (BlockPos pos : CELLS) t.assertBlockPresent(Blocks.AIR, pos);
    }

    private static Program creation(boolean permanent) {
        var spec = new CreationSpec(CreationMaterial.STONE, CreationForm.BARRIER, 4, 120, permanent);
        return SemanticVmLowerer.lowerChecked(new SemanticProgram(List.of(
                SemanticInstruction.creation(spec, SourceLocation.at(0, "CREATE_FORM")),
                SemanticInstruction.simple(SemanticOpcode.EXECUTE, SourceLocation.at(1, "EXECUTE")))),
                new LoweringContext("retirement-proof", 1, Map.of()));
    }
}
