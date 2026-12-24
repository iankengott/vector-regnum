package vectorregnum.neoforge.progression;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Optional;
import java.util.UUID;
import java.util.zip.CRC32C;
import vectorregnum.neoforge.progression.CarriedManaCustody.Mark;

/**
 * One forward-only custody mark per balance, in a directory the caller keeps outside the world.
 * It holds no stock. A missing or damaged file reads as absent, which custody treats as a refusal.
 * Single writer: the server thread. Nothing opens this in ordinary play yet.
 */
final class CarriedManaJournal {
    private static final int MAGIC = 0x564D4A31; // VMJ1
    private static final int BYTES = Integer.BYTES + 6 * Long.BYTES + Integer.BYTES;
    private final Path directory;

    CarriedManaJournal(Path directory) {
        this.directory = directory;
    }

    Optional<Mark> read(UUID token) throws IOException {
        var file = file(token);
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) != BYTES) return Optional.empty();
        var bytes = Files.readAllBytes(file);
        if (bytes.length != BYTES) return Optional.empty();
        var in = ByteBuffer.wrap(bytes);
        if (in.getInt(BYTES - Integer.BYTES) != checksum(bytes) || in.getInt() != MAGIC) return Optional.empty();
        var savedToken = new UUID(in.getLong(), in.getLong());
        var owner = new UUID(in.getLong(), in.getLong());
        long generation = in.getLong(), revision = in.getLong();
        return savedToken.equals(token) && generation >= 1 && revision >= 0
                ? Optional.of(new Mark(savedToken, owner, generation, revision)) : Optional.empty();
    }

    /** First issue only. Any existing file, even an unreadable one, blocks a second issue. */
    boolean issue(Mark first) throws IOException {
        if (Files.exists(file(first.token()), LinkOption.NOFOLLOW_LINKS)) return false;
        write(first);
        return true;
    }

    /** Returns only after the mark is on disk. Refuses to repeat, rewind or change owner. */
    boolean advance(Mark next) throws IOException {
        var current = read(next.token()).orElse(null);
        if (current == null || !current.owner().equals(next.owner()) || next.generation() < current.generation()
                || next.revision() < current.revision() || next.equals(current)) return false;
        write(next);
        return true;
    }

    private void write(Mark mark) throws IOException {
        Files.createDirectories(directory);
        var out = ByteBuffer.allocate(BYTES).putInt(MAGIC)
                .putLong(mark.token().getMostSignificantBits()).putLong(mark.token().getLeastSignificantBits())
                .putLong(mark.owner().getMostSignificantBits()).putLong(mark.owner().getLeastSignificantBits())
                .putLong(mark.generation()).putLong(mark.revision());
        out.putInt(checksum(out.array())).flip();
        var target = file(mark.token());
        var pending = target.resolveSibling(target.getFileName() + ".tmp");
        try (var channel = FileChannel.open(pending, StandardOpenOption.CREATE, StandardOpenOption.WRITE,
                StandardOpenOption.TRUNCATE_EXISTING)) {
            while (out.hasRemaining()) channel.write(out);
            channel.force(true);
        }
        // No fallback: without an atomic replacement a crash could leave half a mark.
        Files.move(pending, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        try (var folder = FileChannel.open(directory, StandardOpenOption.READ)) {
            folder.force(true);
        } catch (IOException unsupported) {
            // Windows cannot sync a directory. Losing the rename there only makes the journal look stale.
        }
    }

    private Path file(UUID token) {
        return directory.resolve(token + ".mark");
    }

    private static int checksum(byte[] bytes) {
        var crc = new CRC32C();
        crc.update(bytes, 0, BYTES - Integer.BYTES);
        return (int) crc.getValue();
    }
}
