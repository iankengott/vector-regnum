package vectorregnum.core.ritual;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vectorregnum.core.casting.CastingPolicy;
import vectorregnum.core.casting.ReagentKind;
import vectorregnum.core.casting.ReagentLoadout;
import vectorregnum.core.casting.ResourceEscrow;

class CooperativeRitualTest {
    private static final CastingPolicy POLICY = CastingPolicy.canonical();

    @Test
    void everyContributorApprovesOneExactBoundedCommitment() {
        UUID leader = UUID.randomUUID();
        UUID contributor = UUID.randomUUID();
        CooperativeRitual ritual = ritual(leader)
                .invite(contributor, "second", new CooperativeRitual.Terms(18.0, 2, 4.0));
        ReagentLoadout leaderLoadout = ReagentLoadout.of(ReagentKind.MANA, 1, 1, POLICY);
        ReagentLoadout secondLoadout = ReagentLoadout.of(ReagentKind.UPKEEP, 1, POLICY);

        CooperativeRitual firstApproval = ritual.reserve(leader, leaderLoadout);
        assertEquals(CooperativeRitual.State.OPEN, firstApproval.state());
        assertEquals(1, firstApproval.reservedCount());
        CooperativeRitual ready = firstApproval.reserve(contributor, secondLoadout);
        assertEquals(CooperativeRitual.State.READY, ready.state());
        assertEquals(2, ready.reservedCount());
        assertSame(ready, ready.reserve(contributor, secondLoadout),
                "an identical approval retry must be a no-op");
        assertThrows(IllegalStateException.class, () -> ready.reserve(contributor,
                ReagentLoadout.of(ReagentKind.MANA, 1, POLICY)));
    }

    @Test
    void deterministicAllocationNeverExceedsAnApprovedMaximum() {
        UUID leader = UUID.randomUUID();
        UUID contributor = UUID.randomUUID();
        CooperativeRitual ready = ritual(leader)
                .invite(contributor, "second", new CooperativeRitual.Terms(12.0, 1, 3.0))
                .reserve(leader, ReagentLoadout.empty().withOfferingUnits(1, POLICY))
                .reserve(contributor, ReagentLoadout.empty());

        Map<UUID, CooperativeRitual.Allocation> allocation = RitualCostAllocator.allocate(
                22.0, 5.0, ready.participants());
        assertEquals(new CooperativeRitual.Allocation(20.0, 4.0), allocation.get(leader));
        assertEquals(new CooperativeRitual.Allocation(2.0, 1.0), allocation.get(contributor));
        CooperativeRitual started = ready.start(allocation);
        assertEquals(CooperativeRitual.State.STARTED, started.state());
        CooperativeRitual splitCommitted = started.commitSplitUpkeep(2.5);
        assertEquals(2.5, splitCommitted.participants().stream()
                .mapToDouble(CooperativeRitual.Participant::allocatedUpkeep).sum());
        CooperativeRitual replicated = started.commitReplicateUpkeep(Map.of(
                leader, 1.5, contributor, 0.5));
        assertEquals(1.5, replicated.participant(leader).allocatedUpkeep());
        assertEquals(0.5, replicated.participant(contributor).allocatedUpkeep());
        assertThrows(IllegalArgumentException.class, () -> started.commitReplicateUpkeep(Map.of(
                leader, 1.5, contributor, 1.5)));
        assertThrows(IllegalArgumentException.class, () -> RitualCostAllocator.allocate(
                33.0, 5.0, ready.participants()));
    }

    @Test
    void onlyAllocatedPrincipalGathersAndItStaysRefundable() {
        var leader = UUID.randomUUID();
        var second = UUID.randomUUID();
        var ready = ritual(leader).invite(second, "second", new CooperativeRitual.Terms(12, 0, 3))
                .reserve(leader, ReagentLoadout.empty()).reserve(second, ReagentLoadout.empty());
        assertEquals(0, ready.gathering(second, 0, 10).perTick());
        var started = ready.start(RitualCostAllocator.allocate(22, 5, ready.participants()));
        assertEquals(new CooperativeRitual.Gathering(.1, 1.5, .5), started.gathering(second, 5, 20));
        for (int age = 0; age <= 270; age++) {
            var share = started.gathering(leader, age, 270);
            assertEquals(20, share.atSource() + share.atPage(), 1e-12);
            assertEquals(20.0 * age / 270, share.atPage(), 1e-12);
        }
        assertEquals(0, started.gathering(leader, 270, 270).perTick());
        var returned = started.settle(ResourceEscrow.Outcome.ENGINE_FAILURE);
        assertEquals(0, returned.gathering(leader, 1, 270).perTick());
        assertEquals(0, returned.participant(second).spentMana());
        assertThrows(IllegalArgumentException.class, () -> started.gathering(leader, 0, 0));
    }

    @Test
    void aBlockedJumpIsAnOutcomeOfItsOwn() {
        UUID leader = UUID.randomUUID();
        CooperativeRitual ready = ritual(leader)
                .invite(UUID.randomUUID(), "second", new CooperativeRitual.Terms(12.0, 0, 3.0));
        for (var one : ready.participants()) ready = ready.reserve(one.playerId(), ReagentLoadout.empty());
        CooperativeRitual waiting = ready;
        assertThrows(IllegalStateException.class, () -> waiting.settle(ResourceEscrow.Outcome.JUMP_BLOCKED),
                "a jump that never started cannot have lost anything");
        CooperativeRitual spilled = ready.start(RitualCostAllocator.allocate(22.0, 0.0, ready.participants()))
                .settle(ResourceEscrow.Outcome.JUMP_BLOCKED);
        assertEquals(CooperativeRitual.State.SPILLED, spilled.state());
        assertTrue(spilled.state().terminal());
        assertTrue(spilled.participants().stream().allMatch(value ->
                value.status() == CooperativeRitual.ParticipantStatus.SPILLED));
        assertEquals(22.0, spilled.participants().stream().mapToDouble(CooperativeRitual.Participant::allocatedMana).sum());
    }

    @Test
    void aSpentPartIsKeptWithinItsShare() {
        UUID leader = UUID.randomUUID();
        UUID contributor = UUID.randomUUID();
        CooperativeRitual ready = ritual(leader)
                .invite(contributor, "second", new CooperativeRitual.Terms(12.0, 0, 3.0))
                .reserve(leader, ReagentLoadout.empty().withOfferingUnits(1, POLICY))
                .reserve(contributor, ReagentLoadout.empty());
        assertThrows(IllegalStateException.class, () -> ready.spend(1));
        CooperativeRitual started = ready.start(RitualCostAllocator.allocate(22.0, 5.0, ready.participants()));
        assertSame(started, started.spend(0), "nothing spent changes nothing");
        CooperativeRitual over = started.spend(11).settle(ResourceEscrow.Outcome.OWNER_LIFECYCLE, "left");
        assertEquals(CooperativeRitual.State.CANCELLED, over.state());
        assertEquals(10.0, over.participant(leader).spentMana(), 1e-9, "half the pool is half of each share");
        assertEquals(1.0, over.participant(contributor).spentMana(), 1e-9);
        assertEquals(22.0, started.spend(50).participants().stream()
                .mapToDouble(CooperativeRitual.Participant::spentMana).sum(), 1e-9, "nobody pays more than their share");
    }

    @Test
    void preStartFailuresRefundWhileStartedFaultsConsume() {
        UUID leader = UUID.randomUUID();
        UUID contributor = UUID.randomUUID();
        CooperativeRitual ready = ritual(leader)
                .invite(contributor, "second", new CooperativeRitual.Terms(12.0, 0, 3.0))
                .reserve(leader, ReagentLoadout.empty().withOfferingUnits(1, POLICY))
                .reserve(contributor, ReagentLoadout.empty());
        CooperativeRitual cancelled = ready.settle(ResourceEscrow.Outcome.OWNER_LIFECYCLE,
                "second disconnected before start");
        assertEquals(CooperativeRitual.State.CANCELLED, cancelled.state());
        assertTrue(cancelled.participants().stream().allMatch(value ->
                value.status() == CooperativeRitual.ParticipantStatus.REFUNDED));

        CooperativeRitual started = ready.start(RitualCostAllocator.allocate(
                22.0, 5.0, ready.participants()));
        CooperativeRitual faulted = started.settle(ResourceEscrow.Outcome.GENUINE_SPELL_FAULT,
                "bounded VM fault");
        assertEquals(CooperativeRitual.State.FAULTED, faulted.state());
        assertTrue(faulted.participants().stream().allMatch(value ->
                value.status() == CooperativeRitual.ParticipantStatus.CONSUMED));
        assertEquals(ResourceEscrow.Outcome.OWNER_LIFECYCLE,
                CooperativeRitual.aggregateOutcomes(List.of(
                        ResourceEscrow.Outcome.SUCCESS,
                        ResourceEscrow.Outcome.OWNER_LIFECYCLE)),
                "one successful copy must not consume a different copy's refundable failure");
        assertEquals(ResourceEscrow.Outcome.GENUINE_SPELL_FAULT,
                CooperativeRitual.aggregateOutcomes(List.of(
                        ResourceEscrow.Outcome.ENGINE_FAILURE,
                        ResourceEscrow.Outcome.GENUINE_SPELL_FAULT)));
    }

    @Test
    void aggregateReagentsRetainTypesAndRequireGlobalCaps() {
        UUID leader = UUID.randomUUID();
        UUID contributor = UUID.randomUUID();
        CooperativeRitual ready = ritual(leader)
                .invite(contributor, "second", new CooperativeRitual.Terms(12.0, 2, 3.0))
                .reserve(leader, ReagentLoadout.of(ReagentKind.MANA, 1, 1, POLICY))
                .reserve(contributor, ReagentLoadout.of(ReagentKind.UPKEEP, 2, POLICY));
        ReagentLoadout aggregate = RitualCostAllocator.aggregate(ready.participants(), POLICY);
        assertEquals(1, aggregate.units(ReagentKind.MANA));
        assertEquals(2, aggregate.units(ReagentKind.UPKEEP));
        assertEquals(1, aggregate.offeringUnits());
    }

    private static CooperativeRitual ritual(UUID leader) {
        return CooperativeRitual.create(UUID.randomUUID(), leader, "leader", "test circle",
                "encoded-circle", CooperativeRitual.Mode.SPLIT, "minecraft:overworld",
                100L, 1_000L, new CooperativeRitual.Terms(20.0, 2, 4.0));
    }
}
