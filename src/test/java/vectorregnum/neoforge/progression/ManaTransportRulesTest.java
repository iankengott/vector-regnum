package vectorregnum.neoforge.progression;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ManaTransportRulesTest {
    @Test
    void transferRespectsThroughputAndAccountsForEveryUnit() {
        var source = new ManaReservoir(ManaReservoir.Tier.RUNED_CELL, ManaAffinity.FIRE, 500);
        var target = new ManaReservoir(ManaReservoir.Tier.RUNED_CELL, ManaAffinity.FIRE, 0);

        var result = ManaTransportRules.transfer(source, target, 300, 12,
                ManaTransportRules.ConduitTier.RUNED);

        assertEquals(95, result.delivered());
        assertEquals(5, result.dissipated());
        assertEquals(400, result.source().stored());
        assertEquals(95, result.destination().stored());
        assertEquals(source.stored() + target.stored(),
                result.source().stored() + result.destination().stored() + result.dissipated());
    }

    @Test
    void affinityAndDestinationCapacityBoundExtraction() {
        var source = new ManaReservoir(ManaReservoir.Tier.RUNED_CELL, ManaAffinity.FIRE, 500);
        var target = new ManaReservoir(ManaReservoir.Tier.CRYSTAL_VIAL, ManaAffinity.ICE, 195);

        var result = ManaTransportRules.transfer(source, target, 100, 4,
                ManaTransportRules.ConduitTier.RESONANT);

        int efficiencyBp = (int) Math.floor(10_000
                * ManaDrawRules.compatibility(ManaAffinity.FIRE, ManaAffinity.ICE));
        int expectedExtracted = (target.space() * 10_000 + efficiencyBp - 1) / efficiencyBp;
        int expectedDelivered = expectedExtracted * efficiencyBp / 10_000;
        int expectedDissipated = expectedExtracted - expectedDelivered;

        assertEquals(expectedDelivered, result.delivered());
        assertEquals(expectedDissipated, result.dissipated());
        assertEquals(target.stored() + expectedDelivered, result.destination().stored());
        assertEquals(source.stored() + target.stored(),
                result.source().stored() + result.destination().stored() + result.dissipated());
    }

    @Test
    void outOfRangeTransferIsAStableNoOp() {
        var source = new ManaReservoir(ManaReservoir.Tier.CRYSTAL_VIAL,
                ManaAffinity.ARCANE, 100);
        var target = new ManaReservoir(ManaReservoir.Tier.CRYSTAL_VIAL,
                ManaAffinity.ARCANE, 0);
        var result = ManaTransportRules.transfer(source, target, 50, 9,
                ManaTransportRules.ConduitTier.RAW_CRYSTAL);

        assertEquals(source, result.source());
        assertEquals(target, result.destination());
        assertEquals(0, result.extracted());
    }

    @Test
    void aFullerSourcePushesHarderButDeliversTheSame() {
        for (var tier : ManaTransportRules.ConduitTier.values()) for (var channel : ManaAffinity.values()) {
            int full = -1, last = 0;
            for (int level = 8; level >= 1; level--) {
                var pending = new ManaReservoir(ManaReservoir.Tier.CRYSTAL_VIAL, ManaAffinity.FIRE, 100);
                var target = new ManaReservoir(ManaReservoir.Tier.RUNED_CELL, channel, 0);
                int ticks = 0, lost = 0;
                while (pending.stored() > 0) {
                    var step = ManaTransportRules.flow(pending, target, 100, 1, tier, level / 8.0);
                    if (step.extracted() == 0) break;
                    pending = step.source();
                    target = step.destination();
                    lost += step.dissipated();
                    ticks++;
                }
                assertEquals(100, pending.stored() + target.stored() + lost, "every unit counted");
                if (full < 0) full = target.stored();
                assertEquals(full, target.stored(), tier + " to " + channel + " at " + level);
                org.junit.jupiter.api.Assertions.assertTrue(ticks >= last, "a weaker source is never faster");
                last = ticks;
            }
        }
    }
}
