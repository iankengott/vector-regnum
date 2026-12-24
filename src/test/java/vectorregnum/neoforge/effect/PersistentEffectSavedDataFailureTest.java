package vectorregnum.neoforge.effect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import vectorregnum.core.effect.PersistentEffectContract;
import vectorregnum.core.effect.PersistentEffectContract.State;
import vectorregnum.core.effect.PersistentEffectLedger;
import vectorregnum.core.effect.PersistentEffectLedger.Decision;
import vectorregnum.core.effect.PersistentEffectLedger.Reconciliation;

/** Pins the failure behaviour of the persistent-effect save file, including per-entry quarantine. */
class PersistentEffectSavedDataFailureTest {
    private static final String HANDLE = "b|1|2|3|vector_regnum:mage_light|624";

    @TempDir
    Path temporary;

    @BeforeAll
    static void detectVersion() {
        SharedConstants.tryDetectVersion();
    }

    private static PersistentEffectContract paid(UUID owner) {
        return PersistentEffectContract.active(UUID.randomUUID(), owner, "failure-test",
                "minecraft:overworld", 64L, 624L, 64L + 72_000L, 20, 30.0, 23L, List.of(HANDLE));
    }

    private static PersistentEffectSavedData dataOf(PersistentEffectContract... contracts) {
        PersistentEffectLedger ledger = PersistentEffectLedger.EMPTY;
        for (PersistentEffectContract contract : contracts) ledger = ledger.register(contract).ledger();
        return new PersistentEffectSavedData(ledger);
    }

    private static CompoundTag saved(PersistentEffectSavedData data) {
        return data.save(new CompoundTag(), null);
    }

    private static PersistentEffectSavedData reload(PersistentEffectLedger ledger) {
        return PersistentEffectSavedData.load(saved(new PersistentEffectSavedData(ledger)), null);
    }

    /** Applies a mutation to the saved entry for one effect id. */
    private static void mutate(CompoundTag tag, UUID id, Consumer<CompoundTag> change) {
        ListTag effects = tag.getList("effects", 10);
        for (int i = 0; i < effects.size(); i++) {
            if (effects.getCompound(i).getUUID("id").equals(id)) change.accept(effects.getCompound(i));
        }
    }

    private Path write(CompoundTag data, String name) throws IOException {
        CompoundTag root = new CompoundTag(); // Shape vanilla DimensionDataStorage writes.
        root.put("data", data);
        root.putInt("DataVersion", SharedConstants.getCurrentVersion().getDataVersion().getVersion());
        Path file = temporary.resolve(name);
        NbtIo.writeCompressed(root, file);
        return file;
    }

    @Test
    void diskRoundTripOfTwoOwnersLoadsEqualAndClean() throws Exception {
        PersistentEffectSavedData original = dataOf(paid(UUID.randomUUID()), paid(UUID.randomUUID()));
        Path file = write(saved(original), "effects.dat");
        CompoundTag root = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
        PersistentEffectSavedData loaded = PersistentEffectSavedData.load(root.getCompound("data"), null);
        assertEquals(2, loaded.ledger().entries().size());
        assertEquals(original.ledger(), loaded.ledger());
        assertFalse(loaded.isDirty());
    }

    @Test
    void truncatedCompressedFileFailsAtTheIoLayer() throws Exception {
        Path file = write(saved(dataOf(paid(UUID.randomUUID()))), "whole.dat");
        byte[] bytes = Files.readAllBytes(file);
        Path cut = temporary.resolve("cut.dat");
        Files.write(cut, Arrays.copyOf(bytes, bytes.length / 2));
        // NbtIo wraps the EOF in an unchecked ReportedNbtException. DimensionDataStorage
        // catches it, logs, and treats the data as absent, so a fresh empty ledger is
        // created. This pins only the read failure itself.
        var failure = assertThrows(net.minecraft.nbt.ReportedNbtException.class,
                () -> NbtIo.readCompressed(cut, NbtAccounter.unlimitedHeap()));
        assertTrue(failure.getCause() instanceof java.io.EOFException, "truncation surfaces as end of file");
    }

    @Test
    void invalidStateQuarantinesOnlyThatEntry() {
        PersistentEffectContract good = paid(UUID.randomUUID());
        PersistentEffectContract bad = paid(UUID.randomUUID());
        CompoundTag tag = saved(dataOf(good, bad));
        mutate(tag, bad.effectId(), entry -> entry.putString("state", "NOT_A_STATE"));
        assertKeptAndQuarantined(tag, good, 1);
    }

    @Test
    void negativeRevisionQuarantinesOnlyThatEntry() {
        PersistentEffectContract good = paid(UUID.randomUUID());
        PersistentEffectContract bad = paid(UUID.randomUUID());
        CompoundTag tag = saved(dataOf(good, bad));
        mutate(tag, bad.effectId(), entry -> entry.putLong("revision", -1L));
        assertKeptAndQuarantined(tag, good, 1);
    }

    @Test
    void duplicateEffectIdKeepsTheFirstAndQuarantinesTheCopy() {
        PersistentEffectContract good = paid(UUID.randomUUID());
        CompoundTag tag = saved(dataOf(good));
        ListTag effects = tag.getList("effects", 10);
        effects.add(effects.getCompound(0).copy());
        assertKeptAndQuarantined(tag, good, 1);
    }

    @Test
    void futureRootSchemaLoadsNothingButPreservesTheFile() {
        CompoundTag tag = saved(dataOf(paid(UUID.randomUUID())));
        tag.putInt("schema", PersistentEffectContract.CURRENT_SCHEMA + 1);
        assertRootPreserved(tag);
    }

    @Test
    void missingEffectsListLoadsNothingButPreservesTheFile() {
        CompoundTag tag = saved(dataOf(paid(UUID.randomUUID())));
        tag.remove("effects");
        assertRootPreserved(tag);
    }

    @Test
    void quarantineSurvivesLaterSavesAndNeverActs() {
        PersistentEffectContract good = paid(UUID.randomUUID());
        PersistentEffectContract bad = paid(UUID.randomUUID());
        CompoundTag tag = saved(dataOf(good, bad));
        mutate(tag, bad.effectId(), entry -> entry.putString("state", "NOT_A_STATE"));
        PersistentEffectSavedData first = PersistentEffectSavedData.load(tag, null);
        PersistentEffectSavedData second = PersistentEffectSavedData.load(saved(first), null);
        assertEquals(first.ledger(), second.ledger());
        assertEquals(1, second.quarantinedCount());
        assertFalse(second.isDirty(), "reloading an already-quarantined file is clean");
        assertTrue(second.ledger().get(bad.effectId()) == null, "a quarantined record never acts");
    }

    @Test
    void quarantineIsBounded() {
        PersistentEffectContract good = paid(UUID.randomUUID());
        CompoundTag tag = saved(dataOf(good));
        ListTag effects = tag.getList("effects", 10);
        for (int i = 0; i < PersistentEffectSavedData.QUARANTINE_CAP + 5; i++) {
            CompoundTag junk = effects.getCompound(0).copy();
            junk.putUUID("id", UUID.randomUUID());
            junk.putString("state", "NOT_A_STATE");
            effects.add(junk);
        }
        assertKeptAndQuarantined(tag, good, PersistentEffectSavedData.QUARANTINE_CAP);
    }

    private static void assertKeptAndQuarantined(CompoundTag tag, PersistentEffectContract good, int quarantined) {
        PersistentEffectSavedData loaded = PersistentEffectSavedData.load(tag, null);
        assertEquals(1, loaded.ledger().entries().size(), "the valid neighbour is kept");
        assertEquals(good, loaded.ledger().get(good.effectId()));
        assertEquals(quarantined, loaded.quarantinedCount());
        assertTrue(loaded.isDirty(), "the quarantine is written back");
    }

    private static void assertRootPreserved(CompoundTag tag) {
        PersistentEffectSavedData loaded = PersistentEffectSavedData.load(tag, null);
        assertTrue(loaded.ledger().entries().isEmpty(), "an unreadable root loads no contracts");
        assertEquals(1, loaded.quarantinedCount());
        CompoundTag written = saved(loaded);
        assertEquals(tag, written.getList("quarantine", 10).getCompound(0).getCompound("root"),
                "the original root is preserved, not overwritten");
    }

    @Test
    void underfundedActiveRecordSurvivesReloadAndCollapsesUnpaidWithoutDebit() {
        long next = 64L;
        PersistentEffectContract underfunded = new PersistentEffectContract(
                PersistentEffectContract.CURRENT_SCHEMA, UUID.randomUUID(), UUID.randomUUID(),
                "underfunded", "minecraft:overworld", 0L, 64L, 624L, 64L + 72_000L, 20, next,
                1.5, 0.0, 23L, State.ACTIVE, List.of(HANDLE));
        PersistentEffectLedger loaded = reload(dataOf(underfunded).ledger()).ledger();
        assertEquals(underfunded, loaded.get(underfunded.effectId()));

        Reconciliation early = loaded.reconcile(underfunded.effectId(), next - 1L, true);
        assertEquals(Decision.ACTIVE, early.decision());
        assertEquals(0.0, early.upkeepDebited());
        Reconciliation due = loaded.reconcile(underfunded.effectId(), next, true);
        assertEquals(Decision.COLLAPSE_UNPAID, due.decision());
        assertEquals(0.0, due.upkeepDebited());
        assertEquals(State.COLLAPSED, due.contract().state());
    }

    @Test
    void paidScheduleDoesNotChargeAgainAfterReload() {
        PersistentEffectContract contract = paid(UUID.randomUUID());
        UUID id = contract.effectId();
        double installment = contract.upkeepPerInterval();
        Reconciliation first = dataOf(contract).ledger().reconcile(id, 64L, true);
        assertEquals(Decision.UPKEEP_PAID, first.decision());
        assertEquals(installment, first.upkeepDebited(), 1.0e-12);

        PersistentEffectLedger reloaded = reload(first.ledger()).ledger();
        assertEquals(first.ledger(), reloaded);
        Reconciliation replay = reloaded.reconcile(id, 64L, true);
        assertEquals(Decision.ACTIVE, replay.decision());
        assertEquals(0.0, replay.upkeepDebited());
        assertEquals(first.contract(), replay.contract());
        assertEquals(0.0, reloaded.reconcile(id, 70L, true).upkeepDebited());

        Reconciliation second = reloaded.reconcile(id, 84L, true);
        assertEquals(Decision.UPKEEP_PAID, second.decision());
        assertEquals(installment, second.upkeepDebited(), 1.0e-12);
        assertEquals(first.contract().revision() + 1L, second.contract().revision());
        assertEquals(104L, second.contract().nextUpkeepTick());
    }
}
