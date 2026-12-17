package vectorregnum.neoforge.progression;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.UUID;
import java.util.zip.CRC32C;
import org.junit.jupiter.api.Test;
import vectorregnum.neoforge.progression.CarriedManaStockCodec.Cell;
import vectorregnum.neoforge.progression.CarriedManaStockCodec.Provision;
import vectorregnum.neoforge.progression.CarriedManaStockCodec.Row;

class CarriedManaStockCodecTest {
    private static final UUID OWNER = new UUID(1, 2), TOKEN = new UUID(3, 4), BOOTSTRAP = new UUID(5, 6);
    private static final String DIMENSION = "minecraft:overworld";
    private static final Cell FIRST = new Cell(-4, 97, 11), SECOND = new Cell(-3, 97, 11);
    private static final long ISSUED = 640;
    private static final long CARRIER_REF = 96, FIRST_REF = 320, SECOND_REF = 15;
    private static final int FIRST_START = 118, SECOND_START = 130, REVISION_START = 142;
    private static final int ISSUED_START = 150, CAPACITY_START = 158;
    private static final int REFERENCE_START = 182, STOCK_START = 206;

    private static Provision provision() {
        return new Provision(OWNER, TOKEN, BOOTSTRAP, DIMENSION, FIRST, SECOND, 512, 768, 512, CARRIER_REF, FIRST_REF, SECOND_REF, ISSUED);
    }

    @Test
    void completeOldAndNewSnapshotsIndependentlyPreserveDepositedStockAndTotal() {
        var p = provision();
        var opening = new Row(p, 0, 0, ISSUED, 0);
        var drawn = new Row(p, 7, 160, 480, 0);
        var depositedAfterContactMove = new Row(p, 8, 96, 480, 64);
        for (var row : new Row[] {opening, drawn, depositedAfterContactMove}) {
            byte[] bytes = encode(p, row);
            assertEquals(234, bytes.length);
            assertEquals(row, CarriedManaStockCodec.decode(provision(), bytes).orElseThrow());
            var decoded = CarriedManaStockCodec.decode(p, bytes).orElseThrow();
            assertArrayEquals(bytes, encode(provision(), decoded));
            assertEquals(ISSUED, decoded.carrierQ() + decoded.firstQ() + decoded.secondQ());
        }
        assertArrayEquals(encode(p, drawn), encode(provision(), drawn)); // Metadata is value-matched.
        assertNotSame(p, provision());
    }

    @Test
    void rowMustMatchSeparatelyProvisionedOwnerTokenBootstrapWorldAndBothCells() {
        var p = provision();
        var row = new Row(p, 1, 64, 576, 0);
        var bytes = encode(p, row);
        Provision[] mismatches = {
                new Provision(new UUID(31, 32), TOKEN, BOOTSTRAP, DIMENSION, FIRST, SECOND, 512, 768, 512, CARRIER_REF, FIRST_REF, SECOND_REF, ISSUED),
                new Provision(OWNER, new UUID(33, 34), BOOTSTRAP, DIMENSION, FIRST, SECOND, 512, 768, 512, CARRIER_REF, FIRST_REF, SECOND_REF, ISSUED),
                new Provision(OWNER, TOKEN, new UUID(35, 36), DIMENSION, FIRST, SECOND, 512, 768, 512, CARRIER_REF, FIRST_REF, SECOND_REF, ISSUED),
                new Provision(OWNER, TOKEN, BOOTSTRAP, "minecraft:the_nether", FIRST, SECOND, 512, 768, 512, CARRIER_REF, FIRST_REF, SECOND_REF, ISSUED),
                new Provision(OWNER, TOKEN, BOOTSTRAP, DIMENSION,
                        SECOND, new Cell(-2, 97, 11), 512, 768, 512, CARRIER_REF, FIRST_REF, SECOND_REF, ISSUED),
                new Provision(OWNER, TOKEN, BOOTSTRAP, DIMENSION, FIRST, SECOND, 512, 768, 512, CARRIER_REF, FIRST_REF, SECOND_REF, 641),
                new Provision(OWNER, TOKEN, BOOTSTRAP, DIMENSION, FIRST, SECOND, 513, 768, 512, CARRIER_REF, FIRST_REF, SECOND_REF, ISSUED)
        };
        for (var unsupported : mismatches) {
            assertTrue(CarriedManaStockCodec.decode(unsupported, bytes).isEmpty());
            assertTrue(CarriedManaStockCodec.encode(unsupported, row).isEmpty());
        }
        assertTrue(CarriedManaStockCodec.decode(null, bytes).isEmpty());
    }

    @Test
    void missingTruncatedCorruptTrailingOrNoncanonicalMetadataIsNotDefaulted() {
        var p = provision();
        var bytes = encode(p, new Row(p, 0, 0, ISSUED, 0));
        assertTrue(CarriedManaStockCodec.decode(p, null).isEmpty());
        assertTrue(CarriedManaStockCodec.decode(p, new byte[0]).isEmpty());
        assertTrue(CarriedManaStockCodec.decode(p, Arrays.copyOf(bytes, bytes.length - 1)).isEmpty());
        assertTrue(CarriedManaStockCodec.decode(p, Arrays.copyOf(bytes, bytes.length + 1)).isEmpty());
        byte[] corrupted = bytes.clone();
        corrupted[STOCK_START] ^= 1; // Keep checksum stale.
        assertTrue(CarriedManaStockCodec.decode(p, corrupted).isEmpty());
        assertInvalid(p, repaired(bytes, b -> b.putInt(0, 0)));
        assertInvalid(p, repaired(bytes, b -> b.put(4, (byte) 2)));
        assertInvalid(p, repaired(bytes, b -> b.put(5, (byte) 255)));
        assertInvalid(p, repaired(bytes, b -> b.put(6, (byte) 0xff)));
        assertInvalid(p, repaired(bytes, b -> b.put(6 + DIMENSION.length(), (byte) 1)));
        assertInvalid(p, repaired(bytes, b -> b.putLong(ISSUED_START, ISSUED + 1)));
        assertInvalid(p, repaired(bytes, b -> b.putLong(CAPACITY_START, -1)));
        assertTrue(CarriedManaStockCodec.encode(p, null).isEmpty());
    }

    @Test
    void potentialReferencesAreNotStocksAndCannotChangeAcrossLoad() {
        var p = provision();
        var row = new Row(p, 0, 0, ISSUED, 0);
        var bytes = encode(p, row);
        var restored = CarriedManaStockCodec.decode(provision(), bytes).orElseThrow();
        assertEquals(CARRIER_REF, restored.provision().carrierReferenceQ());
        assertEquals(FIRST_REF, restored.provision().firstReferenceQ());
        assertEquals(SECOND_REF, restored.provision().secondReferenceQ());
        assertEquals(ISSUED, restored.carrierQ() + restored.firstQ() + restored.secondQ());
        for (int index = 0; index < 3; index++) {
            int offset = REFERENCE_START + index * Long.BYTES;
            assertInvalid(p, repaired(bytes, b -> b.putLong(offset, b.getLong(offset) + 1)));
        }
        var wrongReference = new Provision(OWNER, TOKEN, BOOTSTRAP, DIMENSION, FIRST, SECOND,
                512, 768, 512, CARRIER_REF, FIRST_REF - 1, SECOND_REF, ISSUED);
        assertInvalid(wrongReference, bytes);
        assertThrows(IllegalArgumentException.class, () -> new Provision(OWNER, TOKEN, BOOTSTRAP,
                DIMENSION, FIRST, SECOND, 512, 768, 512, -1, FIRST_REF, SECOND_REF, ISSUED));
        assertThrows(IllegalArgumentException.class, () -> new Provision(OWNER, TOKEN, BOOTSTRAP,
                DIMENSION, FIRST, SECOND, 512, 768, 512, CARRIER_REF, FIRST_REF, 513, ISSUED));
        assertEquals(vectorregnum.core.physics.LocalManaExchange.MAX_CELL_QUANTA,
                CarriedManaStockCodec.MAX_CAPACITY_Q);
    }

    @Test
    void coordinatesAreOrderedDistinctCardinalNeighborsAndBounded() {
        assertThrows(IllegalArgumentException.class, () -> withCells(FIRST, FIRST));
        assertThrows(IllegalArgumentException.class, () -> withCells(FIRST, new Cell(-3, 98, 11)));
        assertThrows(IllegalArgumentException.class, () -> withCells(
                new Cell(Integer.MAX_VALUE, 97, 11), new Cell(Integer.MAX_VALUE - 1, 97, 11)));
        assertThrows(IllegalArgumentException.class, () -> withCells(
                new Cell(-4, 2_048, 11), new Cell(-3, 2_048, 11)));
        assertThrows(IllegalArgumentException.class, () -> new Provision(OWNER, TOKEN, BOOTSTRAP,
                "Minecraft:overworld", FIRST, SECOND, 512, 768, 512, CARRIER_REF, FIRST_REF, SECOND_REF, ISSUED));
        assertThrows(IllegalArgumentException.class, () -> new Provision(OWNER, TOKEN, BOOTSTRAP,
                "x:" + "a".repeat(63), FIRST, SECOND, 512, 768, 512, CARRIER_REF, FIRST_REF, SECOND_REF, ISSUED));

        var p = provision();
        var bytes = encode(p, new Row(p, 0, 0, ISSUED, 0));
        assertInvalid(p, repaired(bytes, b -> b.putInt(SECOND_START, FIRST.x())));
        assertInvalid(p, repaired(bytes, b -> b.putInt(FIRST_START, Integer.MAX_VALUE)));
        assertInvalid(p, repaired(bytes, b -> b.putInt(SECOND_START + Integer.BYTES, FIRST.y() + 1)));
        assertDoesNotThrow(() -> withCells(FIRST, new Cell(-4, 98, 11)));
    }

    @Test
    void invalidStockBaselineAndRevisionCannotDecodeEvenWithCorrectChecksum() {
        var p = provision();
        var bytes = encode(p, new Row(p, 1, 64, 512, 64));
        assertInvalid(p, repaired(bytes, b -> b.putLong(REVISION_START, 0)));
        assertInvalid(p, repaired(bytes, b -> b.putLong(REVISION_START, Long.MIN_VALUE)));
        assertInvalid(p, repaired(bytes, b -> b.putLong(STOCK_START, Long.MAX_VALUE)));
        assertInvalid(p, repaired(bytes, b -> b.putLong(STOCK_START + 2 * Long.BYTES, 65)));
        assertInvalid(p, repaired(bytes, b -> b.putLong(STOCK_START, -1)));
        assertTrue(CarriedManaStockCodec.encode(p, new Row(p, 0, 1, ISSUED - 1, 0)).isEmpty());
        assertTrue(CarriedManaStockCodec.encode(p, new Row(p, 0, 0, ISSUED - 1, 1)).isEmpty());
        assertTrue(CarriedManaStockCodec.encode(p, new Row(p, 1, 513, ISSUED - 513, 0)).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> new Provision(OWNER, TOKEN, BOOTSTRAP,
                DIMENSION, FIRST, SECOND, 512, 768, 512, CARRIER_REF, FIRST_REF, SECOND_REF, 0));
        assertThrows(IllegalArgumentException.class, () -> new Provision(OWNER, TOKEN, BOOTSTRAP,
                DIMENSION, FIRST, SECOND, CarriedManaStockCodec.MAX_CAPACITY_Q + 1, 768, 512, CARRIER_REF, FIRST_REF, SECOND_REF, ISSUED));
        assertTrue(new Row(p, Long.MAX_VALUE - 1, 64, 512, 64).hasSuccessorRevision());
        var exhausted = new Row(p, Long.MAX_VALUE, 64, 512, 64);
        assertEquals(exhausted, CarriedManaStockCodec.decode(p, encode(p, exhausted)).orElseThrow());
        assertFalse(exhausted.hasSuccessorRevision());
    }

    private static byte[] encode(Provision provision, Row row) {
        return CarriedManaStockCodec.encode(provision, row).orElseThrow();
    }

    private static void assertInvalid(Provision provision, byte[] bytes) {
        assertTrue(CarriedManaStockCodec.decode(provision, bytes).isEmpty());
    }

    private static Provision withCells(Cell first, Cell second) {
        return new Provision(OWNER, TOKEN, BOOTSTRAP, DIMENSION, first, second, 512, 768, 512, CARRIER_REF, FIRST_REF, SECOND_REF, ISSUED);
    }

    private static byte[] repaired(byte[] source, java.util.function.Consumer<ByteBuffer> change) {
        byte[] changed = source.clone();
        ByteBuffer target = ByteBuffer.wrap(changed);
        change.accept(target);
        CRC32C crc = new CRC32C();
        crc.update(changed, 0, changed.length - Integer.BYTES);
        target.putInt(changed.length - Integer.BYTES, (int) crc.getValue());
        return changed;
    }
}
