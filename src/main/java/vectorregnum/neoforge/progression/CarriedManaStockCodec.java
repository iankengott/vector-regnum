package vectorregnum.neoforge.progression;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.zip.CRC32C;
import vectorregnum.core.physics.LocalManaExchange;

/**
 * Detached fixture persistence format, not an inventory, world-cell or authentication API.
 * All quantities are whole quanta. The row contains all three physical stocks; identity
 * and position fields are references only. CRC-32C detects corruption, not forgery.
 */
final class CarriedManaStockCodec {
    private static final int MAGIC = 0x564D5331; // VMS1
    private static final int VERSION = 1;
    private static final int DIMENSION_BYTES = 64;
    private static final int HORIZONTAL_LIMIT = 29_999_984;
    private static final int MIN_Y = -2_048;
    private static final int MAX_Y = 2_047;
    static final long MAX_CAPACITY_Q = LocalManaExchange.MAX_CELL_QUANTA;
    private static final Pattern DIMENSION = Pattern.compile("[a-z0-9_.-]+:[a-z0-9/_.-]+");
    private static final UUID ZERO_ID = new UUID(0, 0);

    // Big-endian magic, version, dimension length and zero-padded ASCII dimension;
    // three UUIDs, two ordered XYZ cells, revision, issue/capacity/reference/stock longs, CRC.
    static final int ROW_BYTES = Integer.BYTES + 2 + DIMENSION_BYTES + 6 * Long.BYTES
            + 6 * Integer.BYTES + 11 * Long.BYTES + Integer.BYTES;

    private CarriedManaStockCodec() { }

    record Cell(int x, int y, int z) {
        boolean bounded() {
            return x >= -HORIZONTAL_LIMIT && x <= HORIZONTAL_LIMIT
                    && z >= -HORIZONTAL_LIMIT && z <= HORIZONTAL_LIMIT
                    && y >= MIN_Y && y <= MAX_Y;
        }

        boolean adjacent(Cell other) {
            return Math.abs((long) x - other.x) + Math.abs((long) y - other.y)
                    + Math.abs((long) z - other.z) == 1L;
        }
    }

    /** Must come from independent fixture provisioning, never adopted from the decoded row. */
    record Provision(UUID owner, UUID token, UUID bootstrap, String dimension,
                     Cell first, Cell second, long carrierCapacityQ, long firstCapacityQ,
                     long secondCapacityQ, long carrierReferenceQ, long firstReferenceQ,
                     long secondReferenceQ, long issuedQ) {
        Provision {
            if (!usableId(owner) || !usableId(token) || !usableId(bootstrap)
                    || owner.equals(token) || owner.equals(bootstrap) || token.equals(bootstrap)
                    || !validDimension(dimension)
                    || first == null || second == null || !first.bounded() || !second.bounded()
                    || !first.adjacent(second)
                    || !capacity(carrierCapacityQ) || !capacity(firstCapacityQ) || !capacity(secondCapacityQ)
                    || !stock(carrierReferenceQ, carrierCapacityQ) || !stock(firstReferenceQ, firstCapacityQ)
                    || !stock(secondReferenceQ, secondCapacityQ)
                    || issuedQ <= 0 || issuedQ > firstCapacityQ) {
                throw new IllegalArgumentException("Invalid carried-mana fixture provision");
            }
        }
    }

    record Row(Provision provision, long revision, long carrierQ, long firstQ, long secondQ) {
        // A complete max-revision row may be read; there is no successor revision.
        boolean hasSuccessorRevision() {
            return revision >= 0 && revision < Long.MAX_VALUE;
        }
    }

    static Optional<byte[]> encode(Provision provision, Row row) {
        if (!valid(provision, row)) return Optional.empty();
        byte[] dim = provision.dimension().getBytes(StandardCharsets.US_ASCII);
        ByteBuffer out = ByteBuffer.allocate(ROW_BYTES);
        out.putInt(MAGIC).put((byte) VERSION).put((byte) dim.length).put(dim);
        out.position(out.position() + DIMENSION_BYTES - dim.length);
        putId(out, provision.owner());
        putId(out, provision.token());
        putId(out, provision.bootstrap());
        putCell(out, provision.first());
        putCell(out, provision.second());
        out.putLong(row.revision()).putLong(provision.issuedQ())
                .putLong(provision.carrierCapacityQ()).putLong(provision.firstCapacityQ())
                .putLong(provision.secondCapacityQ())
                .putLong(provision.carrierReferenceQ()).putLong(provision.firstReferenceQ())
                .putLong(provision.secondReferenceQ())
                .putLong(row.carrierQ()).putLong(row.firstQ()).putLong(row.secondQ());
        out.putInt(checksum(out.array()));
        return Optional.of(out.array());
    }

    static Optional<Row> decode(Provision expected, byte[] bytes) {
        if (expected == null || bytes == null || bytes.length != ROW_BYTES) return Optional.empty();
        byte[] stable = bytes.clone();
        ByteBuffer in = ByteBuffer.wrap(stable);
        if (in.getInt(ROW_BYTES - Integer.BYTES) != checksum(stable)
                || in.getInt() != MAGIC || Byte.toUnsignedInt(in.get()) != VERSION) return Optional.empty();
        int dimensionLength = Byte.toUnsignedInt(in.get());
        byte[] expectedDimension = expected.dimension().getBytes(StandardCharsets.US_ASCII);
        if (dimensionLength != expectedDimension.length) return Optional.empty();
        for (int i = 0; i < DIMENSION_BYTES; i++) {
            byte expectedByte = i < dimensionLength ? expectedDimension[i] : (byte) 0;
            if (in.get() != expectedByte) return Optional.empty();
        }
        if (!expected.owner().equals(getId(in)) || !expected.token().equals(getId(in))
                || !expected.bootstrap().equals(getId(in))
                || !expected.first().equals(getCell(in)) || !expected.second().equals(getCell(in))) {
            return Optional.empty();
        }
        long revision = in.getLong();
        if (in.getLong() != expected.issuedQ() || in.getLong() != expected.carrierCapacityQ()
                || in.getLong() != expected.firstCapacityQ() || in.getLong() != expected.secondCapacityQ()
                || in.getLong() != expected.carrierReferenceQ() || in.getLong() != expected.firstReferenceQ()
                || in.getLong() != expected.secondReferenceQ()) {
            return Optional.empty();
        }
        Row row = new Row(expected, revision, in.getLong(), in.getLong(), in.getLong());
        return valid(expected, row) ? Optional.of(row) : Optional.empty();
    }

    private static boolean valid(Provision expected, Row row) {
        if (expected == null || row == null || !expected.equals(row.provision()) || row.revision() < 0
                || !stock(row.carrierQ(), expected.carrierCapacityQ())
                || !stock(row.firstQ(), expected.firstCapacityQ())
                || !stock(row.secondQ(), expected.secondCapacityQ())
                || row.carrierQ() + row.firstQ() + row.secondQ() != expected.issuedQ()) return false;
        return row.revision() != 0
                || row.carrierQ() == 0 && row.firstQ() == expected.issuedQ() && row.secondQ() == 0;
    }

    private static boolean capacity(long value) {
        return value > 0 && value <= MAX_CAPACITY_Q;
    }

    private static boolean stock(long value, long cap) {
        return value >= 0 && value <= cap;
    }

    private static boolean usableId(UUID id) {
        return id != null && !id.equals(ZERO_ID);
    }

    private static boolean validDimension(String id) {
        return id != null && id.length() <= DIMENSION_BYTES && DIMENSION.matcher(id).matches();
    }

    private static void putId(ByteBuffer out, UUID id) {
        out.putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits());
    }

    private static UUID getId(ByteBuffer in) {
        return new UUID(in.getLong(), in.getLong());
    }

    private static void putCell(ByteBuffer out, Cell cell) {
        out.putInt(cell.x()).putInt(cell.y()).putInt(cell.z());
    }

    private static Cell getCell(ByteBuffer in) {
        return new Cell(in.getInt(), in.getInt(), in.getInt());
    }

    private static int checksum(byte[] bytes) {
        CRC32C crc = new CRC32C();
        crc.update(bytes, 0, bytes.length - Integer.BYTES);
        return (int) crc.getValue();
    }
}
