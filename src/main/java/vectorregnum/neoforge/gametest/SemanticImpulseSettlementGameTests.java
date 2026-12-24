package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.ResourceEscrow;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.semantic.SemanticCostModel;
import vectorregnum.core.semantic.SemanticInstruction;
import vectorregnum.core.semantic.SemanticOpcode;
import vectorregnum.core.semantic.SemanticValue;
import vectorregnum.core.vm2.Instruction;
import vectorregnum.core.vm2.Program;
import vectorregnum.core.vm2.SourceLocation;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.NeoForgeVmService;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class SemanticImpulseSettlementGameTests {
    private static final double FUNDS = 5000.0;

    @GameTest(template = "empty", timeoutTicks = 65, batch = "semantic_impulse_batch_settlement")
    public void paidImpulseAppliesToItsBoundedSelectionBeforeTheParentReportsSuccess(GameTestHelper t) {
        var p = player(t);
        List<Husk> targets = List.of(
                t.spawn(EntityType.HUSK, new BlockPos(2, 4, 2)),
                t.spawn(EntityType.HUSK, new BlockPos(2, 4, 5)),
                t.spawn(EntityType.HUSK, new BlockPos(5, 4, 2)),
                t.spawn(EntityType.HUSK, new BlockPos(5, 4, 5)),
                t.spawn(EntityType.HUSK, new BlockPos(6, 4, 4)));
        for (var target : targets) {
            target.setNoAi(true);
            target.setNoGravity(true);
            target.setDeltaMovement(Vec3.ZERO);
        }
        var design = new MagicCircle(MagicCircle.CURRENT_SCHEMA_VERSION, "paid_impulse_batch",
                "Paid impulse batch", 1, 8, List.of(
                sigil(0, "VM_SEM_FILTER_HOSTILE"),
                sigil(1, "VM_SEM_SET_TARGET_LIMIT", new CircleValue.NumberValue("5")),
                sigil(2, "VM_SEM_APPLY_IMPULSE", new CircleValue.TextValue("direction"),
                        new CircleValue.TextValue("down")),
                sigil(3, "VM_SEM_APPLY_DAMAGE"),
                sigil(4, "EXECUTE")));
        var recorded = new AtomicReference<Settlement>();
        t.assertTrue(CircleAuthoringService.activateCircleAt(p, design, true, p.getEyePosition(),
                CastingMethod.BARE, true, ItemStack.EMPTY,
                outcome -> recorded.set(new Settlement(outcome,
                        targets.stream().map(mob -> mob.getDeltaMovement().y).toList(),
                        targets.stream().map(mob -> mob.getMaxHealth() - mob.getHealth()).toList()))),
                "paid survivor may author and initiate the supported paired spell");
        t.assertTrue(ManaData.available(p) < FUNDS, "normal real mana was reserved");
        t.runAfterDelay(45, () -> {
            try {
                var outcome = recorded.get();
                t.assertTrue(outcome != null, "parent reported a terminal result");
                t.assertValueEqual(ResourceEscrow.Outcome.SUCCESS, outcome.outcome(), "real paired VM succeeded");
                t.assertTrue(outcome.downwardVelocity().stream().allMatch(y -> y < -.20),
                        "all five selected targets already moved on parent settlement, not only spare child slots: "
                                + outcome.downwardVelocity());
                t.assertTrue(outcome.damage().stream().allMatch(h -> h > 0),
                        "the one allowed second action also completed before settlement: " + outcome.damage());
                t.assertValueEqual(0, CastingResourceService.activeCount(p.getUUID()), "no extra media or escrow");
                t.assertTrue(!NeoForgeVmService.hasActiveSpell(p.getUUID()), "no delayed orphan child spells");
                t.assertTrue(ManaData.available(p) < FUNDS, "successful parent remains paid");
            } finally {
                targets.forEach(Husk::discard);
                remove(t, p);
            }
            t.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 65, batch = "semantic_impulse_refusal_settlement")
    public void mixedLowLevelProgramCannotLeaveAStatusBeforeTheImpulseIsRefused(GameTestHelper t) {
        var p = player(t);
        var prior = p.position();
        // Persisted/lowered entry, not the editor: demonstrates the runtime itself prevents
        // a prior mutation, even if the source bypassed the editor's normal composition bounds.
        var program = new Program(List.of(
                semantic(0, SemanticOpcode.SET_DURATION, Map.of("ticks", new SemanticValue.NumberValue(120))),
                semantic(1, SemanticOpcode.APPLY_FEATHERFALL, Map.of()),
                semantic(2, SemanticOpcode.APPLY_IMPULSE, Map.of("target", new SemanticValue.TextValue("caster"))),
                semantic(3, SemanticOpcode.APPLY_IMPULSE, Map.of("target", new SemanticValue.TextValue("caster"))),
                Instruction.halt(SourceLocation.at(4, "EXECUTE"))));
        var outcome = new AtomicReference<ResourceEscrow.Outcome>();
        boolean admitted = NeoForgeVmService.startAuthored(p, program, true, "Unsafe status-impulse fixture",
                outcome::set);
        t.runAfterDelay(45, () -> {
            try {
                if (admitted) {
                    t.assertValueEqual(ResourceEscrow.Outcome.POLICY_REJECTED, outcome.get(),
                            "the admitted legacy program reached the guarded semantic boundary");
                }
                t.assertTrue(!p.hasEffect(MobEffects.SLOW_FALLING), "refusal cannot leave the earlier durable status");
                t.assertTrue(p.position().distanceToSqr(prior) < 1e-8 && p.getDeltaMovement().lengthSqr() < 1e-8,
                        "refusal cannot leave an impulse");
                t.assertValueEqual(FUNDS, ManaData.available(p), "refusal returns any paid escrow completely");
                t.assertValueEqual(0, CastingResourceService.activeCount(p.getUUID()), "no stuck reservation");
            } finally {
                remove(t, p);
            }
            t.succeed();
        });
    }

    private record Settlement(ResourceEscrow.Outcome outcome, List<Double> downwardVelocity, List<Float> damage) {}

    private static PlacedSigil sigil(int slot, String id, CircleValue... values) {
        return new PlacedSigil(new CircleCoordinate(0, slot), id, List.of(values));
    }

    private static Instruction semantic(int index, SemanticOpcode opcode, Map<String, SemanticValue> values) {
        var instruction = new SemanticInstruction(opcode, values, SourceLocation.at(index, opcode.name()));
        return Instruction.semantic(instruction, SemanticCostModel.cost(instruction));
    }

    private static ServerPlayer player(GameTestHelper t) {
        var world = t.getLevel();
        var server = world.getServer();
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "impulse" + id.toString().substring(0, 8)), false);
        var p = new ServerPlayer(server, world, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, p, cookie);
        p.setGameMode(GameType.SURVIVAL);
        t.assertTrue(!p.hasPermissions(2) && !p.isCreative(), "connected ordinary survival caster");
        var start = Vec3.atBottomCenterOf(t.absolutePos(new BlockPos(4, 4, 4)));
        p.moveTo(start.x, start.y, start.z, 0, 0);
        p.setDeltaMovement(Vec3.ZERO);
        p.setKnownMovement(Vec3.ZERO);
        p.setNoGravity(true);
        ManaData.setForTesting(p, FUNDS, FUNDS);
        return p;
    }

    private static void remove(GameTestHelper t, ServerPlayer p) {
        t.getLevel().getServer().getPlayerList().remove(p);
    }
}
