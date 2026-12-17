package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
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
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.casting.ResourceEscrow;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.semantic.SemanticCostModel;
import vectorregnum.core.semantic.SemanticInstruction;
import vectorregnum.core.semantic.SemanticOpcode;
import vectorregnum.core.semantic.SemanticValue;
import vectorregnum.core.vm2.Instruction;
import vectorregnum.core.vm2.Program;
import vectorregnum.core.vm2.SourceLocation;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.NeoForgeVmService;
import vectorregnum.neoforge.ThermalStorage;
import vectorregnum.neoforge.effect.PersistentEffectService;

/** Live VM admission must enforce geometry even when no editor compiler saw the program. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class NativeGeometryAdmissionGameTests {
    private static final BlockPos FOCUS = new BlockPos(4, 3, 3);
    private static final double FUNDS = 5000;

    @GameTest(template = "empty", timeoutTicks = 70, batch = "raw_width_skip_admission")
    public void rawJumpOverChannelWidthCannotReserveOrPublishUnrestrictedHeat(GameTestHelper t) {
        var p = setup(t);
        t.setBlock(FOCUS.east(), Blocks.COPPER_BLOCK);
        t.setBlock(FOCUS.east(2), Blocks.COPPER_BLOCK);
        var program = new Program(List.of(
                energy(0, Energy.Op.HEAT, 128),
                Instruction.jump(3, SourceLocation.at(1, "VM_JUMP")),
                energy(2, Energy.Op.CHANNEL_WIDTH, 2),
                energy(3, Energy.Op.LINK, 6),
                energy(4, Energy.Op.SPAN, 2),
                energy(5, Energy.Op.PUMP, 128),
                Instruction.halt(SourceLocation.at(6, "EXECUTE"))));
        refused(t, p, program, "raw branch skips the channel aperture", List.of(FOCUS, FOCUS.east(), FOCUS.east(2)));
    }

    @GameTest(template = "empty", timeoutTicks = 70, batch = "raw_profile_skip_admission")
    public void rawJumpOverFieldProfileCannotPublishDefaultFieldInstead(GameTestHelper t) {
        var p = setup(t);
        var program = new Program(List.of(
                energy(0, Energy.Op.BODY, 1),
                energy(1, Energy.Op.ANCHOR, 1),
                energy(2, Energy.Op.FIELD_RADIUS, 8),
                Instruction.jump(5, SourceLocation.at(3, "VM_JUMP")),
                energy(4, Energy.Op.FIELD_PROFILE, 2),
                energy(5, Energy.Op.AXIS, 2),
                energy(6, Energy.Op.THRUST, 40),
                Instruction.halt(SourceLocation.at(7, "EXECUTE"))));
        refused(t, p, program, "raw branch skips the compiled quadratic falloff", List.of(FOCUS));
    }

    @GameTest(template = "empty", timeoutTicks = 70, batch = "raw_ordinary_jump_admission")
    public void validNonGeometryJumpStillRunsItsPaidThermalPath(GameTestHelper t) {
        var p = setup(t);
        var program = new Program(List.of(
                energy(0, Energy.Op.HEAT, 16),
                Instruction.jump(3, SourceLocation.at(1, "VM_JUMP")),
                energy(2, Energy.Op.HEAT, 80),
                energy(3, Energy.Op.INSULATE, 100),
                Instruction.halt(SourceLocation.at(4, "EXECUTE"))));
        var outcome = new AtomicReference<ResourceEscrow.Outcome>();
        try {
            t.assertTrue(NeoForgeVmService.startAuthored(p, program, true, "raw ordinary heat branch", outcome::set),
                    "ordinary control flow remains available without geometry modifiers");
            t.assertTrue(ManaData.available(p) < FUNDS, "actual engine reserved paid mana");
            t.assertValueEqual(1, CastingResourceService.activeCount(p.getUUID()), "one normal paid escrow");
            t.runAfterDelay(45, () -> {
                try {
                    t.assertValueEqual(ResourceEscrow.Outcome.SUCCESS, outcome.get(), "valid raw path settled");
                    t.assertValueEqual(Energy.AMBIENT + 16, heat(t, FOCUS), "only the taken branch heated the real focus");
                    t.assertTrue(ManaData.available(p) < FUNDS, "successful ordinary path remained paid");
                    t.assertValueEqual(0, CastingResourceService.activeCount(p.getUUID()), "normal escrow settled");
                } finally {
                    remove(t, p);
                }
                t.succeed();
            });
        } catch (RuntimeException | Error failure) {
            remove(t, p);
            throw failure;
        }
    }

    private static void refused(GameTestHelper t, ServerPlayer p, Program program, String label,
            List<BlockPos> copperCells) {
        try {
            Vec3 before = p.position();
            var terminal = new AtomicReference<ResourceEscrow.Outcome>();
            t.assertTrue(!NeoForgeVmService.startAuthored(p, program, true, label, terminal::set),
                    "common VM admission rejected " + label);
            nothingStarted(t, p, terminal);
            t.runAfterDelay(45, () -> {
                try {
                    nothingStarted(t, p, terminal);
                    t.assertTrue(PersistentEffectService.ownedBy(p).isEmpty(), "no persistent effect escaped");
                    t.assertTrue(p.position().distanceToSqr(before) < 1e-8 && p.getDeltaMovement().lengthSqr() < 1e-8,
                            "no authored force escaped onto the motionless survivor");
                    for (BlockPos local : copperCells) {
                        t.assertBlockPresent(Blocks.COPPER_BLOCK, local);
                        t.assertValueEqual(Energy.AMBIENT, heat(t, local), "no heat was staged or transferred at " + local);
                    }
                } finally {
                    remove(t, p);
                }
                t.succeed();
            });
        } catch (RuntimeException | Error failure) {
            remove(t, p);
            throw failure;
        }
    }

    private static void nothingStarted(GameTestHelper t, ServerPlayer p,
            AtomicReference<ResourceEscrow.Outcome> terminal) {
        t.assertValueEqual(FUNDS, ManaData.available(p), "no resources were debited");
        t.assertValueEqual(0, CastingResourceService.activeCount(p.getUUID()), "no resource reservation was admitted");
        t.assertTrue(!NeoForgeVmService.hasActiveSpell(p.getUUID()), "no active VM escaped admission");
        t.assertTrue(terminal.get() == null, "no callback from a VM that was never started");
    }

    private static int heat(GameTestHelper t, BlockPos local) {
        var world = t.getLevel();
        var pos = t.absolutePos(local);
        return ThermalStorage.get(world).read(pos, world.getBlockState(pos), world.getGameTime()).heat();
    }

    private static Instruction energy(int index, Energy.Op op, int amount) {
        var step = new SemanticInstruction(SemanticOpcode.ENERGY,
                Map.of("operation", new SemanticValue.TextValue(op.name()),
                        "amount", new SemanticValue.NumberValue(amount)),
                SourceLocation.at(index, "VM_" + op.name()));
        return Instruction.semantic(step, SemanticCostModel.cost(step));
    }

    private static ServerPlayer setup(GameTestHelper t) {
        var world = t.getLevel();
        var server = world.getServer();
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "geom" + id.toString().substring(0, 8)), false);
        var p = new ServerPlayer(server, world, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, p, cookie);
        p.setGameMode(GameType.SURVIVAL);
        t.assertTrue(!p.hasPermissions(2) && !p.isCreative(), "connected ordinary survival caster");
        var pos = Vec3.atBottomCenterOf(t.absolutePos(new BlockPos(1, 2, 3)));
        p.moveTo(pos.x, pos.y, pos.z, -90, 0);
        p.setNoGravity(true);
        p.setDeltaMovement(Vec3.ZERO);
        p.setKnownMovement(Vec3.ZERO);
        t.setBlock(FOCUS, Blocks.COPPER_BLOCK);
        p.lookAt(EntityAnchorArgument.Anchor.EYES, p.getEyePosition().add(1, 0, 0));
        ManaData.setForTesting(p, FUNDS, FUNDS);
        return p;
    }

    private static void remove(GameTestHelper t, ServerPlayer p) {
        t.getLevel().getServer().getPlayerList().remove(p);
    }
}
