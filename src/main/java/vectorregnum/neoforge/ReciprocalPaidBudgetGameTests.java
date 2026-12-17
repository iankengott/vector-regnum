package vectorregnum.neoforge;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.ResourceEscrow.Outcome;
import vectorregnum.core.physics.LocalManaExchange;
import vectorregnum.core.physics.LocalManaExchange.Bank;
import vectorregnum.core.physics.LocalManaExchange.CellState;
import vectorregnum.core.physics.LocalManaExchange.Grid;
import vectorregnum.core.physics.LocalManaExchange.Snapshot;
import vectorregnum.core.physics.LocalManaExchange.Stores;
import vectorregnum.neoforge.CastingResourceService.PaidCastReceipt;
import vectorregnum.neoforge.CastingResourceService.Reservation;

@GameTestHolder(VectorRegnumMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ReciprocalPaidBudgetGameTests {
    private static final long Q = LocalManaExchange.QUANTA_PER_MANA;

    @GameTest(template = "empty", timeoutTicks = 25, batch = "reciprocal_budget_money_only_isolated")
    public static void realIssuedPaidBareReceiptIsNotAThermalOrLatticeWrite(GameTestHelper test) {
        var owner = join(test.getLevel());
        var other = join(test.getLevel());
        try {
            var actor = owner.player;
            test.assertTrue(!actor.hasPermissions(2) && !actor.isCreative(), "authenticated ordinary test payer");
            // Controlled starting balance, not proof of a natural node draw.
            // The reservation and actual terminal consumption are not mocked.
            ManaData.setForTesting(actor, 100, 100);
            double floor = CastingResourceService.policy().floors().upkeep();
            var opening = opening();
            var equalLooking = opening();

            var wrongMethod = reserve(actor, CastingMethod.SPELLBOOK, floor, true);
            test.assertTrue(ReciprocalPaidBudget.capture(actor, wrongMethod, opening, 4 * Q).isEmpty(),
                    "even real successful portable media is outside the funded BARE trial");
            CastingResourceService.settle(actor, wrongMethod, Outcome.POLICY_REJECTED);

            var paid = reserve(actor, CastingMethod.BARE, floor, true);
            var copy = new Reservation(paid.id(), paid.quote(), paid.castingTicks(), paid.funded(), paid.thermal());
            test.assertTrue(ReciprocalPaidBudget.capture(actor, copy, opening, 4 * Q).isEmpty()
                    && ReciprocalPaidBudget.capture(other.player, paid, opening, 4 * Q).isEmpty(),
                    "copied issued handle and unrelated actor are refused");
            var window = ReciprocalPaidBudget.capture(actor, paid, opening, 4 * Q).orElseThrow();
            test.assertValueEqual(ManaData.available(actor), 88 - floor, "only the normal escrow reserved real money");
            var proof = observe(actor, paid, Outcome.SUCCESS);
            test.assertTrue(proof != null && window.reconcile(opening, proof).isPresent(),
                    "actual successful exact reservation proves real money");
            test.assertTrue(window.reconcile(equalLooking, proof).isEmpty()
                    && window.reconcile(opening, null).isEmpty(), "old ledger identity and actual proof are mandatory");
            test.assertValueEqual(ManaData.available(actor), 88.0, "floor return and exact actual base spend");
            test.assertValueEqual(opening.at(Bank.CASTER), 100 * Q, "no projection or window installs a ledger");

            // A distinct live cast can produce a genuine but wrong monetary
            // receipt. This must not authorize the original window.
            ManaData.setForTesting(actor, 100, 100);
            var unrelated = reserve(actor, CastingMethod.BARE, floor, true);
            var unrelatedProof = observe(actor, unrelated, Outcome.SUCCESS);
            test.assertTrue(unrelatedProof != null && window.reconcile(opening, unrelatedProof).isEmpty(),
                    "same owner, tick, amount and quote cannot substitute an unrelated actual settlement");

            ManaData.setForTesting(actor, 100, 100);
            var rejected = reserve(actor, CastingMethod.BARE, floor, true);
            var refundWindow = ReciprocalPaidBudget.capture(actor, rejected, opening, 4 * Q).orElseThrow();
            test.assertTrue(observe(actor, rejected, Outcome.POLICY_REJECTED) == null
                    && refundWindow.reconcile(opening, proof).isEmpty(),
                    "refund publishes no payment proof and cannot inherit a previous one");
            test.assertValueEqual(ManaData.available(actor), 100.0, "rejected cast refunds only its real reserve");

            if (floor > 0) {
                var retainedUpkeep = reserve(actor, CastingMethod.BARE, floor, true);
                var upkeepWindow = ReciprocalPaidBudget.capture(actor, retainedUpkeep, opening, 4 * Q).orElseThrow();
                test.assertValueEqual(CastingResourceService.claimUpkeep(retainedUpkeep), floor,
                        "ordinary real retained upkeep for negative control");
                var retainedProof = observe(actor, retainedUpkeep, Outcome.SUCCESS);
                test.assertTrue(retainedProof != null && retainedProof.upkeepClaimed() == floor
                                && upkeepWindow.reconcile(opening, retainedProof).isEmpty(),
                        "actual paid BARE with continuing upkeep cannot project this trial");
            }
            ManaData.setForTesting(actor, 100, 88);
            test.runAfterDelay(1, () -> {
                try {
                    test.assertTrue(window.reconcile(opening, proof).isEmpty(), "monetary evidence expires on a later tick");
                    test.assertValueEqual(CastingResourceService.activeCount(actor.getUUID()), 0, "no open escrow left");
                    test.succeed();
                } finally {
                    other.close();
                    owner.close();
                }
            });
        } catch (RuntimeException | Error failure) {
            other.close();
            owner.close();
            throw failure;
        }
    }

    private static Reservation reserve(ServerPlayer payer, CastingMethod method, double upkeep, boolean funded) {
        return CastingResourceService.begin(payer, method, CastingResourceService.baseline(method, 12, 1, upkeep, 1),
                funded, false, ItemStack.EMPTY, 0, true).orElseThrow();
    }

    private static PaidCastReceipt observe(ServerPlayer actor, Reservation issued, Outcome outcome) {
        var found = new AtomicReference<PaidCastReceipt>();
        CastingResourceService.settleVmObserved(actor, issued, outcome, List.of(),
                TeachingLessons.Evidence.NONE, found::set);
        return found.get();
    }

    private static Snapshot opening() {
        var cell = new CellState(1024, 1024, LocalManaExchange.AMBIENT_MOBILITY_Q8);
        return new Snapshot(new Grid(2, 1, 1), List.of(cell, cell), new Stores(200 * Q, 100 * Q, 0, 0, 0));
    }

    private record Actor(ServerPlayer player, EmbeddedChannel link) {
        void close() {
            player.serverLevel().getServer().getPlayerList().remove(player);
            link.finishAndReleaseAll();
        }
    }

    private static Actor join(ServerLevel world) {
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(new GameProfile(id, "budget" + id.toString().substring(0, 8)),
                false);
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        var player = new ServerPlayer(world.getServer(), world, cookie.gameProfile(), cookie.clientInformation());
        world.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        player.setNoGravity(true);
        return new Actor(player, channel);
    }
}
