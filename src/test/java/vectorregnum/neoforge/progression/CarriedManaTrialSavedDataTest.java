package vectorregnum.neoforge.progression;

import static org.junit.jupiter.api.Assertions.*;
import static vectorregnum.neoforge.progression.CarriedManaTrialSavedData.ROW_TAG;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import org.junit.jupiter.api.Test;
import vectorregnum.neoforge.progression.CarriedManaStockCodec.Cell;
import vectorregnum.neoforge.progression.CarriedManaStockCodec.Provision;
import vectorregnum.neoforge.progression.CarriedManaStockCodec.Row;

/** Complete in-memory NBT records, not disk or game restart durability. */
final class CarriedManaTrialSavedDataTest {
    private static final UUID OWNER = new UUID(11, 12);
    private static final UUID TOKEN = new UUID(13, 14);
    private static final UUID BOOTSTRAP = new UUID(15, 16);
    private static final Cell FIRST = new Cell(4, 97, 11);
    private static final Cell SECOND = new Cell(5, 97, 11);
    private static final long ISSUED_Q = 640;
    private static final HolderLookup.Provider REGISTRIES = HolderLookup.Provider.create(Stream.empty());

    @Test
    void retirementPreservesStockButRejectsTheExactNextWrite() {
        var p = provision();
        var data = CarriedManaTrialSavedData.initialFixture(p).orElseThrow();
        var row = data.current().orElseThrow();
        var saved = data.save(new CompoundTag(), REGISTRIES);
        assertTrue(data.authorizes(row));
        data.retire();
        data.retire();
        assertFalse(data.authorizes(row));
        assertFalse(data.replaceExact(row, new Row(p, 1, 160, 480, 0)));
        assertSame(row, data.current().orElseThrow());
        assertEquals(saved, data.save(new CompoundTag(), REGISTRIES));
        assertFalse(data.isDirty());
        var restored = CarriedManaTrialSavedData.restore(p, saved).orElseThrow();
        assertFalse(restored.authorizes(restored.current().orElseThrow()));
    }

    @Test
    void replacementNeedsExactCurrentRowAndInstallsAllThreeBalancesTogether() {
        var p = provision();
        var data = CarriedManaTrialSavedData.initialFixture(p).orElseThrow();
        var opening = data.current().orElseThrow();
        assertRow(opening, 0, 0, ISSUED_Q, 0);
        assertFalse(data.isDirty());

        var clone = new Row(provision(), 0, 0, ISSUED_Q, 0);
        var drawn = new Row(provision(), 1, 160, 480, 0);
        assertEquals(opening, clone);
        assertNotSame(opening, clone);
        assertFalse(data.replaceExact(clone, drawn));
        assertFalse(data.replaceExact(opening, new Row(p, 2, 160, 480, 0)));
        assertFalse(data.replaceExact(opening, new Row(p, 1, 160, 481, 0)));
        assertFalse(data.replaceExact(opening, new Row(p, 1, p.carrierCapacityQ() + 1, 127, 0)));
        assertSame(opening, data.current().orElseThrow());
        assertFalse(data.isDirty());

        assertTrue(data.replaceExact(opening, drawn));
        var installed = data.current().orElseThrow();
        assertRow(installed, 1, 160, 480, 0);
        assertTrue(data.isDirty());
        data.setDirty(false);
        var moved = new Row(p, 2, 96, 480, 64);
        assertFalse(data.replaceExact(opening, moved));
        assertSame(installed, data.current().orElseThrow());
        assertFalse(data.isDirty());
        assertTrue(data.replaceExact(installed, moved));
        assertRow(data.current().orElseThrow(), 2, 96, 480, 64);
        assertTrue(data.isDirty());
    }

    @Test
    void independentOldAndNewNbtBytesRestoreCompleteEmptyAndMovedStates() throws IOException {
        var p = provision();
        var data = CarriedManaTrialSavedData.initialFixture(p).orElseThrow();
        var original = data.current().orElseThrow();
        var oldBytes = writeNbt(save(data));
        assertTrue(data.replaceExact(original, new Row(p, 1, 160, 480, 0)));
        assertTrue(data.replaceExact(data.current().orElseThrow(), new Row(p, 2, 96, 480, 64)));
        var newBytes = writeNbt(save(data));
        assertFalse(Arrays.equals(oldBytes, newBytes));

        var independentlyExpected = provision();
        assertEquals(p, independentlyExpected);
        assertNotSame(p, independentlyExpected);
        var factory = CarriedManaTrialSavedData.factory(independentlyExpected);
        var afterMove = factory.deserializer().apply(readNbt(newBytes), REGISTRIES);
        var beforeMove = factory.deserializer().apply(readNbt(oldBytes), REGISTRIES);
        assertRow(afterMove.current().orElseThrow(), 2, 96, 480, 64);
        assertRow(beforeMove.current().orElseThrow(), 0, 0, 640, 0);
        assertFalse(afterMove.isDirty());
        assertFalse(beforeMove.isDirty());
        assertFalse(beforeMove.replaceExact(original, new Row(p, 1, 160, 480, 0)),
                "independent restoration does not share even the value-identical opening capability");
        assertArrayEquals(oldBytes, writeNbt(save(beforeMove)));
        assertArrayEquals(newBytes, writeNbt(save(afterMove)));
    }

    @Test
    void missingWrongTypeTruncatedCorruptAndExtraFieldsStayInertWithoutIssuance() {
        var p = provision();
        var live = CarriedManaTrialSavedData.initialFixture(p).orElseThrow();
        var baseline = live.current().orElseThrow();
        var exported = save(live);
        byte[] goodBytes = exported.getByteArray(ROW_TAG).clone();
        var wrongType = new CompoundTag();
        wrongType.putString(ROW_TAG, "not a stock row");
        var truncated = new CompoundTag();
        truncated.putByteArray(ROW_TAG, Arrays.copyOf(goodBytes, goodBytes.length - 1));
        var corrupt = save(live);
        corrupt.getByteArray(ROW_TAG)[goodBytes.length - 1] ^= 1;
        var extra = save(live);
        extra.putBoolean("unexpected", true);
        var factory = CarriedManaTrialSavedData.factory(p);

        assertInert(factory.constructor().get(), baseline);
        for (var invalid : new CompoundTag[]{new CompoundTag(), wrongType, truncated, corrupt, extra}) {
            assertTrue(CarriedManaTrialSavedData.restore(p, invalid).isEmpty());
            assertInert(factory.deserializer().apply(invalid, REGISTRIES), baseline);
        }
        assertSame(baseline, live.current().orElseThrow());
        assertArrayEquals(goodBytes, save(live).getByteArray(ROW_TAG),
                "mutating an emitted byte tag cannot affect its current wrapper");
        assertRow(live.current().orElseThrow(), 0, 0, ISSUED_Q, 0);
    }

    @Test
    void neitherRestoreNorReplacementAcceptsAChangeToIndependentProvision() {
        var p = provision();
        var data = CarriedManaTrialSavedData.initialFixture(p).orElseThrow();
        var installed = data.current().orElseThrow();
        var original = save(data);
        for (var wrong : new Provision[]{
                provision(new UUID(31, 32), TOKEN, 512, 96),
                provision(OWNER, new UUID(33, 34), 512, 96),
                provision(OWNER, TOKEN, 513, 96),
                provision(OWNER, TOKEN, 512, 97)}) {
            assertTrue(CarriedManaTrialSavedData.restore(wrong, original).isEmpty());
            assertInert(CarriedManaTrialSavedData.factory(wrong).deserializer().apply(original, REGISTRIES), installed);
            assertFalse(data.replaceExact(installed, new Row(wrong, 1, 160, 480, 0)));
        }
        assertSame(installed, data.current().orElseThrow());
        assertFalse(data.isDirty());
        assertArrayEquals(original.getByteArray(ROW_TAG), save(data).getByteArray(ROW_TAG));
    }

    private static Provision provision() { return provision(OWNER, TOKEN, 512, 96); }

    private static Provision provision(UUID owner, UUID token, long carrierCapacity, long carrierReference) {
        return new Provision(owner, token, BOOTSTRAP, "minecraft:overworld", FIRST, SECOND,
                carrierCapacity, 768, 512, carrierReference, 320, 15, ISSUED_Q);
    }

    private static CompoundTag save(CarriedManaTrialSavedData data) {
        return data.save(new CompoundTag(), REGISTRIES);
    }

    private static byte[] writeNbt(CompoundTag tag) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(bytes)) {
            NbtIo.write(tag, out);
        }
        return bytes.toByteArray();
    }

    private static CompoundTag readNbt(byte[] bytes) throws IOException {
        try (var in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            return NbtIo.read(in);
        }
    }

    private static void assertInert(CarriedManaTrialSavedData data, Row old) {
        assertTrue(data.current().isEmpty());
        assertFalse(data.isDirty());
        assertFalse(data.replaceExact(old, new Row(old.provision(), 1, 160, 480, 0)));
        assertTrue(data.current().isEmpty());
        assertFalse(data.isDirty());
        assertFalse(save(data).contains(ROW_TAG));
    }

    private static void assertRow(Row row, long revision, long holder, long first, long second) {
        assertEquals(revision, row.revision());
        assertEquals(holder, row.carrierQ());
        assertEquals(first, row.firstQ());
        assertEquals(second, row.secondQ());
        assertEquals(ISSUED_Q, row.carrierQ() + row.firstQ() + row.secondQ());
    }
}
