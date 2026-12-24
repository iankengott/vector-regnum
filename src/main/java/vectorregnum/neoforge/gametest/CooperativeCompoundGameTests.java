package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.ritual.CooperativeRitual;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.effect.PersistentEffectService;
import vectorregnum.neoforge.ritual.CooperativeRitualSavedData;
import vectorregnum.neoforge.ritual.CooperativeRitualService;

/** The actual paid cooperative API with an ordinary authored compound semantic plan. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class CooperativeCompoundGameTests {
    private static final double FUNDS = 1000.0;

    @GameTest(template = "empty", timeoutTicks = 115, batch = "cooperative_compound_split")
    public void splitFundsOneCompoundEffectAndChargesBothApprovedContributors(GameTestHelper t) {
        compound(t, CooperativeRitual.Mode.SPLIT);
    }

    @GameTest(template = "empty", timeoutTicks = 115, batch = "cooperative_compound_replicate")
    public void replicateFundsOneRealCompoundEffectPerApprovedContributor(GameTestHelper t) {
        compound(t, CooperativeRitual.Mode.REPLICATE);
    }

    private static void compound(GameTestHelper t, CooperativeRitual.Mode mode) {
        var leader = player(t, new BlockPos(2, 2, 2));
        var second = player(t, new BlockPos(5, 2, 5));
        try {
            design(t, leader, false);
            var circle = CircleAuthoringService.session(leader).current();
            var baseline = CircleAuthoringService.cooperativeBaseline(leader, circle, mode == CooperativeRitual.Mode.SPLIT).orElseThrow();
            if (mode == CooperativeRitual.Mode.REPLICATE) {
                baseline = baseline.plus(CircleAuthoringService.cooperativeBaseline(second, circle, false).orElseThrow());
            }
            t.assertTrue(leader.getInventory().add(new ItemStack(Items.QUARTZ)), "ordinary survival supplies one offering");
            t.assertTrue(CastingResourceService.stageOffering(leader, 1), "stake the real ritual quartz");
            var quote = CastingResourceService.policy().quote(CastingMethod.RITUAL, baseline,
                    CastingResourceService.staged(leader));
            // Independent quote forces both parties to contribute even though the stable
            // allocator fills the leader's maximum before assigning the remainder.
            // The energy of the barrier is paid in full on top. No offering covers it.
            double mana = quote.finalCost().mana() + CircleAuthoringService.cooperativeStrike(leader, circle) * (mode == CooperativeRitual.Mode.REPLICATE ? 2 : 1);
            double share = mana / 2;
            double upkeepShare = quote.finalCost().upkeep() / 2;
            var lTerms = new CooperativeRitual.Terms(share, 1, upkeepShare);
            var rTerms = new CooperativeRitual.Terms(share + 10, 0, upkeepShare + 10);
            var ritual = CooperativeRitualService.create(leader, mode, lTerms).orElseThrow();
            var code = ritual.ritualId().toString().substring(0, 8);
            t.assertTrue(CooperativeRitualService.invite(leader, code, second, rTerms),
                    "leader supplies explicit terms to a distinct peer");
            t.assertTrue(!CooperativeRitualService.start(leader, code), "invitation cannot cast without both approvals");
            balance(t, leader, FUNDS, "the invitation took nothing from the leader");
            balance(t, second, FUNDS, "the invitation took nothing from the contributor");
            t.assertTrue(CooperativeRitualService.approve(leader, code), "leader approves the offered maximum");
            t.assertTrue(CooperativeRitualService.approve(second, code), "other player independently approves their maximum");
            balance(t, leader, FUNDS - share - upkeepShare, "leader reserved only their own approved amount");
            balance(t, second, FUNDS - rTerms.maxMana() - rTerms.maxUpkeep(), "other player's reservation is isolated");
            t.assertValueEqual(CooperativeRitual.State.READY, record(t, ritual).state(), "both approvals were persisted");

            // Change the working draft after consent: ritual must execute the earlier frozen
            // design, not the later draft (which is not valid for shared execution).
            design(t, leader, true);
            t.assertTrue(CooperativeRitualService.start(leader, code), "funded frozen circle launches after both approvals");
            t.assertValueEqual(CooperativeRitual.State.STARTED, record(t, ritual).state(), "typed compound VM queued");
            t.assertTrue(!vectorregnum.neoforge.TutorialProgress.reached(leader, "shared_ritual"), "a start is not a completed ritual");
            t.runAfterDelay(82, () -> {
                try {
                    var terminal = record(t, ritual);
                    t.assertValueEqual(CooperativeRitual.State.SUCCEEDED, terminal.state(), "whole compound ritual settled");
                    t.assertValueEqual(mode, terminal.mode(), "execution retained the approved mode");
                    double totalCharges = 0;
                    for (ServerPlayer p : List.of(leader, second)) {
                        var allocation = terminal.participant(p.getUUID());
                        t.assertValueEqual(CooperativeRitual.ParticipantStatus.CONSUMED, allocation.status(),
                                "one recorded settled slice per consent: " + p.getGameProfile().getName());
                        t.assertTrue(near(share, allocation.allocatedMana()), "the actual ledger charges each agreed mana slice");
                        double exact = allocation.allocatedMana() + allocation.allocatedUpkeep();
                        balance(t, p, FUNDS - exact, "no peer pays another member's recorded allocation");
                        t.assertValueEqual(0, CastingResourceService.ritualEscrows(p).escrows().size(),
                                "no duplicate player escrow after success");
                        t.assertTrue(vectorregnum.neoforge.TutorialProgress.reached(p, "shared_ritual"),
                                "everyone who paid finished the shared step");
                        totalCharges += exact;
                    }
                    t.assertTrue(near(totalCharges, mana + quote.finalCost().upkeep()),
                            "all verified debits sum to the independently computed approved quote");
                    t.assertValueEqual(0, leader.getInventory().countItem(Items.QUARTZ), "one quartz offering spent");
                    assertCompoundEffect(t, leader, ritual);
                    if (mode == CooperativeRitual.Mode.REPLICATE) {
                        assertCompoundEffect(t, second, ritual);
                    } else {
                        t.assertTrue(!second.hasEffect(MobEffects.SLOW_FALLING)
                                && !second.hasEffect(MobEffects.DAMAGE_RESISTANCE)
                                && !second.hasEffect(MobEffects.ABSORPTION),
                                "SPLIT consent funds one leader execution, not an unapproved copy");
                        t.assertValueEqual(0, PersistentEffectService.ownedBy(second).size(), "no second effect carrier");
                    }
                    t.assertTrue(!CooperativeRitualService.start(leader, code), "terminal ritual cannot be replayed");
                } finally {
                    remove(t, leader, second);
                }
                t.succeed();
            });
        } catch (RuntimeException | Error failure) {
            remove(t, leader, second);
            throw failure;
        }
    }

    @GameTest(template = "empty", timeoutTicks = 90, batch = "cooperative_disallowed_compound")
    public void incompatibleMutableActionsCannotCollectAnySharedCostOrPublishEitherEffect(GameTestHelper t) {
        var leader = player(t, new BlockPos(2, 2, 2));
        var second = player(t, new BlockPos(5, 2, 5));
        var target = t.spawn(EntityType.HUSK, new BlockPos(3, 2, 2));
        target.setNoAi(true);
        try {
            design(t, leader, true);
            var report = CircleAuthoringService.compile(leader);
            t.assertTrue(report.hasErrors(), "authoring rejects independent incompatible effects");
            t.assertTrue(report.vm2().diagnostics().stream().anyMatch(d -> d.code().equals("INVALID_SEMANTIC_SIGIL")),
                    "the failed composition is semantic, not an unsupported ENERGY or spatial plan");
            t.assertTrue(leader.getInventory().add(new ItemStack(Items.QUARTZ)), "real queued offering");
            t.assertTrue(CastingResourceService.stageOffering(leader, 1), "offer succeeds before ritual is attempted");
            for (CooperativeRitual.Mode mode : CooperativeRitual.Mode.values()) {
                t.assertTrue(CooperativeRitualService.create(leader, mode,
                                new CooperativeRitual.Terms(500, 1, 90)).isEmpty(),
                        "malformed plan cannot open a shared consent proposal in " + mode);
            }
            t.runAfterDelay(52, () -> {
                try {
                    balance(t, leader, FUNDS, "malformed plan took no leader debit");
                    balance(t, second, FUNDS, "malformed plan took no peer debit");
                    t.assertValueEqual(0, CastingResourceService.ritualEscrows(leader).escrows().size(), "no leader escrow leaked");
                    t.assertValueEqual(0, CastingResourceService.ritualEscrows(second).escrows().size(), "no peer escrow leaked");
                    t.assertTrue(!leader.hasEffect(MobEffects.SLOW_FALLING) && !target.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),
                            "neither mutable action from an invalid compound plan ran");
                    t.assertTrue(CooperativeRitualSavedData.get(t.getLevel().getServer()).ledger().entries().values().stream()
                            .noneMatch(r -> r.includes(leader.getUUID()) || r.includes(second.getUUID())),
                            "invalid plan has no persisted proposal, consent or allocated terms");
                    t.assertValueEqual(1, CastingResourceService.staged(leader).offeringUnits(), "queued quartz remains uncommitted");
                    CastingResourceService.clearStaged(leader);
                    t.assertValueEqual(1, leader.getInventory().countItem(Items.QUARTZ), "the exact unused offering remains returnable");
                } finally {
                    target.discard();
                    remove(t, leader, second);
                }
                t.succeed();
            });
        } catch (RuntimeException | Error failure) {
            target.discard();
            remove(t, leader, second);
            throw failure;
        }
    }

    private static void assertCompoundEffect(GameTestHelper t, ServerPlayer p, CooperativeRitual ritual) {
        double absorption = p.getAbsorptionAmount();
        t.assertTrue(p.hasEffect(MobEffects.SLOW_FALLING) && !p.hasEffect(MobEffects.DAMAGE_RESISTANCE)
                        && p.hasEffect(MobEffects.ABSORPTION) && absorption > 0,
                "real world caster received both featherfall and the barrier");
        var leases = PersistentEffectService.ownedBy(p);
        t.assertValueEqual(1, leases.size(), "one owned persistent lease for that cast's compound plan");
        var lease = leases.getFirst();
        t.assertValueEqual(2, lease.handles().size(), "both distinct continuing status modifications are recorded");
        t.assertValueEqual(PersistentEffectService.cooperativeEffectId(ritual.ritualId(), p.getUUID()), lease.effectId(),
                "effect was cast by the approved participant through the paid ritual");
    }

    private static CooperativeRitual record(GameTestHelper t, CooperativeRitual ritual) {
        return CooperativeRitualSavedData.get(t.getLevel().getServer()).ledger().get(ritual.ritualId());
    }

    private static void design(GameTestHelper t, ServerPlayer p, boolean malformed) {
        CircleAuthoringService.newCircle(p, malformed ? "incompatible_effects" : "compound_guarded_landing");
        var sigils = malformed
                ? List.of("VM_SEM_FILTER_HOSTILE", "VM_SEM_SET_DURATION", "VM_SEM_APPLY_FEATHERFALL",
                        "VM_SEM_APPLY_DAMAGE", "VM_SEM_APPLY_SLOW", "EXECUTE")
                : List.of("VM_SEM_SHAPE_BARRIER", "VM_SEM_SET_DURATION", "VM_SEM_APPLY_FEATHERFALL", "EXECUTE");
        for (int i = 0; i < sigils.size(); i++) {
            t.assertTrue(CircleAuthoringService.place(p, 0, i, sigils.get(i)), "survival authors " + sigils.get(i));
        }
        t.assertTrue(CircleAuthoringService.parameterize(p, 0, 1, "180"), "pay for a measurable continuing status");
    }

    private static ServerPlayer player(GameTestHelper t, BlockPos start) {
        var world = t.getLevel();
        var server = world.getServer();
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "pool" + id.toString().substring(0, 8)), false);
        var p = new ServerPlayer(server, world, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, p, cookie);
        p.setGameMode(GameType.SURVIVAL);
        t.assertTrue(!p.hasPermissions(2) && !p.isCreative(), "distinct connected survival contributor");
        var pos = Vec3.atBottomCenterOf(t.absolutePos(start));
        p.moveTo(pos.x, pos.y, pos.z, 0, 0);
        p.setNoGravity(true);
        p.setDeltaMovement(Vec3.ZERO);
        p.setKnownMovement(Vec3.ZERO);
        ManaData.setForTesting(p, FUNDS, FUNDS);
        return p;
    }

    private static void balance(GameTestHelper t, ServerPlayer p, double expected, String msg) {
        double actual = ManaData.available(p);
        t.assertTrue(near(expected, actual), msg + " (expected " + expected + ", got " + actual + ")");
    }

    private static boolean near(double a, double b) { return Math.abs(a - b) < 1e-6; }

    private static void remove(GameTestHelper t, ServerPlayer... players) {
        var server = t.getLevel().getServer();
        for (var p : players) {
            if (server.getPlayerList().getPlayer(p.getUUID()) == p) server.getPlayerList().remove(p);
        }
    }
}
