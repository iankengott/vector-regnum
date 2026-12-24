package vectorregnum.neoforge.effect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import vectorregnum.core.effect.PersistentEffectContract;
import vectorregnum.core.effect.PersistentEffectLedger;

class PersistentEffectSavedDataTest {
    @Test
    void legacyPlacementCanBeDetachedAndNeverReappearsOnReload() {
        String key = "b|1|2|3|vector_regnum:mage_light|";
        UUID id = UUID.randomUUID();
        var contract = PersistentEffectContract.active(id, UUID.randomUUID(), "legacy-light",
                "minecraft:overworld", 10, 50, 50, 20, 4, 23, List.of(key + 50));
        var original = new PersistentEffectSavedData(PersistentEffectLedger.EMPTY.register(contract).ledger());
        var legacy = original.save(new CompoundTag(), null);
        legacy.getList("effects", 10).getCompound(0).remove("owned_blocks");
        var loaded = PersistentEffectSavedData.load(legacy, null);
        assertEquals(id, loaded.placement(key));
        assertEquals(50L, loaded.deadline(key));
        loaded.detach(key);
        loaded.detach(key);
        var restarted = PersistentEffectSavedData.load(loaded.save(new CompoundTag(), null), null);
        assertNull(restarted.placement(key));
        assertEquals(contract, restarted.ledger().get(id));
    }

    @Test
    void sameSizeLedgerSwapReleasesOnlyTheOutgoingPlacements() {
        String key = "b|4|5|6|vector_regnum:oracle_signal|";
        var old = PersistentEffectContract.active(UUID.randomUUID(), UUID.randomUUID(), "pulse",
                "minecraft:overworld", 1, 80, 80, 10, 1, 5, List.of(key + 25));
        var next = PersistentEffectContract.active(UUID.randomUUID(), UUID.randomUUID(), "another",
                "minecraft:overworld", 2, 90, 90, 10, 1, 4, List.of(key + 44));
        var data = new PersistentEffectSavedData(PersistentEffectLedger.EMPTY.register(old).ledger());
        assertEquals(25L, data.deadline(key));
        assertThrows(IllegalStateException.class, () -> data.claim(key, next.effectId(), 44));
        assertEquals(old.effectId(), data.placement(key));
        data.replace(PersistentEffectLedger.EMPTY.register(next).ledger());
        assertEquals(next.effectId(), data.placement(key));
        var restarted = PersistentEffectSavedData.load(data.save(new CompoundTag(), null), null);
        assertEquals(44L, restarted.deadline(key));
        assertEquals(next.effectId(), restarted.placement(key));
        restarted.replace(PersistentEffectLedger.EMPTY);
        assertNull(restarted.placement(key));
    }

    @Test
    void failedRegistrationLeavesThePendingPlacementAvailableForRollback() {
        String key = "b|1|2|3|vector_regnum:mage_light|";
        UUID id = UUID.randomUUID();
        var contract = PersistentEffectContract.active(id, UUID.randomUUID(), "pending",
                "minecraft:overworld", 10, 50, 50, 20, 4, 23, List.of(key + 50));
        var data = new PersistentEffectSavedData();
        data.claim(key, id, 50);
        assertThrows(IllegalStateException.class, () -> PersistentEffectService.persistRegistration(data,
                data.ledger().register(contract).ledger(), () -> { throw new IllegalStateException("save failed"); }));
        assertNull(data.ledger().get(id));
        assertEquals(id, data.placement(key));
        assertNull(PersistentEffectSavedData.load(data.save(new CompoundTag(), null), null).placement(key));
    }

    @Test
    void emptyAndCollapseEmittedLedgersRoundTripAcrossRestart() {
        PersistentEffectSavedData original = new PersistentEffectSavedData();
        CompoundTag encoded = original.save(new CompoundTag(), null);
        PersistentEffectSavedData decoded = PersistentEffectSavedData.load(encoded, null);
        assertTrue(decoded.ledger().entries().isEmpty());

        PersistentEffectContract emitted = PersistentEffectContract.active(
                        UUID.randomUUID(), UUID.randomUUID(), "restart-test",
                        "minecraft:overworld", 10L, 50L, 50L, 20, 4.0, 23L,
                        List.of("b|1|2|3|vector_regnum:mage_light|50"))
                .withState(PersistentEffectContract.State.COLLAPSED)
                .withState(PersistentEffectContract.State.COLLAPSE_EMITTED);
        PersistentEffectSavedData durable = new PersistentEffectSavedData(
                PersistentEffectLedger.EMPTY.register(emitted).ledger());
        CompoundTag durableTag = durable.save(new CompoundTag(), null);
        PersistentEffectSavedData restarted = PersistentEffectSavedData.load(durableTag, null);
        assertEquals(emitted, restarted.ledger().get(emitted.effectId()));
    }

    @Test
    void failedRegistrationSaveRestoresAndPersistsThePreviousLedger() {
        PersistentEffectSavedData data = new PersistentEffectSavedData();
        PersistentEffectContract contract = PersistentEffectContract.active(
                UUID.randomUUID(), UUID.randomUUID(), "save-failure-test",
                "minecraft:overworld", 10L, 50L, 50L, 20, 4.0, 23L,
                List.of("b|1|2|3|vector_regnum:mage_light|50"));
        PersistentEffectLedger candidate = data.ledger().register(contract).ledger();
        AtomicInteger saves = new AtomicInteger();

        assertThrows(IllegalStateException.class, () ->
                PersistentEffectService.persistRegistration(data, candidate, () -> {
                    if (saves.getAndIncrement() == 0) {
                        throw new IllegalStateException("injected first-save failure");
                    }
                }));

        assertTrue(data.ledger().entries().isEmpty(),
                "a failed handoff must not leave a free in-memory contract");
        assertEquals(2, saves.get(),
                "the compensating save must durably restore the prior ledger");
    }
}
