package vectorregnum.neoforge.progression;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.neoforged.neoforge.common.IOUtilities;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import vectorregnum.neoforge.progression.CarriedManaStockCodec.Cell;
import vectorregnum.neoforge.progression.CarriedManaStockCodec.Provision;
import vectorregnum.neoforge.progression.CarriedManaStockCodec.Row;

/** Exercises complete files, not crash injection, acknowledged fsync or the last queued tick. */
@Isolated("SavedData uses one NeoForge I/O queue")
@Timeout(40)
class CarriedManaSavedDataDiskTest {
    private static final String ID = "carried_mana_detached_fixture";
    private static final long ISSUED = 640;
    private static final long NBT_QUOTA = 16_384;
    private static final Provision PROVISION = new Provision(new UUID(1, 2), new UUID(3, 4),
            new UUID(5, 6), "minecraft:overworld", new Cell(-4, 97, 11), new Cell(-3, 97, 11),
            512, 768, 512, 96, 320, 15, ISSUED);

    @TempDir
    Path temporary;

    @BeforeAll
    static void detectVersion() {
        // Only the file wrapper needs DataVersion. This does not create a world or server.
        SharedConstants.tryDetectVersion();
    }

    @Test
    void independentlyReloadsRealOldAndNewCompleteStockFiles() throws Exception {
        Path liveDirectory = Files.createDirectory(temporary.resolve("live"));
        Path oldDirectory = Files.createDirectory(temporary.resolve("preserved"));
        var writer = storage(liveDirectory);
        var data = CarriedManaTrialSavedData.initialFixture(PROVISION).orElseThrow();
        Row old = data.current().orElseThrow();
        assertFalse(data.isDirty());
        writer.set(ID, data);
        data.setDirty(); // Explicitly persist this fixture's opening image, not ordinary loading.
        writer.save();
        awaitEarlierIo();
        assertComplete(liveDirectory, old);
        Files.copy(file(liveDirectory), file(oldDirectory));

        Row next = new Row(PROVISION, 1, 96, 480, 64);
        assertTrue(data.replaceExact(old, next));
        assertTrue(data.isDirty());
        writer.save();
        awaitEarlierIo();

        assertComplete(oldDirectory, old);
        assertComplete(liveDirectory, next);
        assertEquals(0, old.secondQ());
        assertEquals(64, next.secondQ());
        awaitEarlierIo(); // Reload can itself queue temporary-file cleanup.
    }

    @Test
    void readingAnAbsentFileNeverCreatesOneEvenIfStorageIsSaved() throws Exception {
        Path directory = Files.createDirectory(temporary.resolve("absent"));
        var reader = storage(directory);
        assertFalse(Files.exists(file(directory)));
        assertNull(reader.get(CarriedManaTrialSavedData.factory(PROVISION), ID));
        reader.save();
        awaitEarlierIo();
        assertTrue(Files.notExists(file(directory)));
        assertNull(storage(directory).get(CarriedManaTrialSavedData.factory(PROVISION), ID));
    }

    @Test
    void validOuterNbtWithCorruptStockIsInertAndNeverRewrittenByLoading() throws Exception {
        Path directory = Files.createDirectory(temporary.resolve("invalid"));
        byte[] invalid = encoded(new Row(PROVISION, 0, 0, ISSUED, 0));
        invalid[invalid.length - 1] ^= 1; // Damage the row CRC, not the outer Minecraft NBT.
        var seedWriter = storage(directory);
        SavedData corruptFixture = new SavedData() {
            @Override
            public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
                tag.putByteArray(CarriedManaTrialSavedData.ROW_TAG, invalid.clone());
                return tag;
            }
        };
        seedWriter.set(ID, corruptFixture);
        corruptFixture.setDirty();
        seedWriter.save();
        awaitEarlierIo();
        assertArrayEquals(invalid, persistedRow(directory));
        byte[] originalFile = Files.readAllBytes(file(directory));

        var reader = storage(directory);
        var rejected = reader.get(CarriedManaTrialSavedData.factory(PROVISION), ID);
        assertNotNull(rejected); // NeoForge parsed the outer document; the adapter rejected the row.
        assertTrue(rejected.current().isEmpty());
        assertFalse(rejected.isDirty());
        reader.save();
        awaitEarlierIo();
        assertArrayEquals(originalFile, Files.readAllBytes(file(directory)));
        var reopened = storage(directory).get(CarriedManaTrialSavedData.factory(PROVISION), ID);
        assertNotNull(reopened);
        assertTrue(reopened.current().isEmpty());
        awaitEarlierIo();
    }

    private static DimensionDataStorage storage(Path directory) {
        // The factory has a null DataFixTypes; our fixture does not request a transform.
        return new DimensionDataStorage(directory.toFile(), DataFixers.getDataFixer(), RegistryAccess.EMPTY);
    }

    private static Path file(Path directory) {
        return directory.resolve(ID + ".dat");
    }

    private static void awaitEarlierIo() throws Exception {
        CompletableFuture<Void> sentinel = new CompletableFuture<>();
        IOUtilities.withIOWorker(() -> sentinel.complete(null));
        // Queue passage is not write success: SavedData can log and swallow I/O errors.
        sentinel.get(8, TimeUnit.SECONDS);
    }

    private static byte[] encoded(Row row) {
        return CarriedManaStockCodec.encode(PROVISION, row).orElseThrow();
    }

    private static void assertComplete(Path directory, Row expected) throws Exception {
        assertArrayEquals(encoded(expected), persistedRow(directory));
        var data = storage(directory).get(CarriedManaTrialSavedData.factory(PROVISION), ID);
        assertNotNull(data);
        Row actual = data.current().orElseThrow();
        assertEquals(expected, actual);
        assertFalse(data.authorizes(actual), "disk reload restores balances without live custody");
        Row successor = new Row(PROVISION, actual.revision() + 1, actual.carrierQ() + 1,
                actual.firstQ() - 1, actual.secondQ());
        assertTrue(CarriedManaStockCodec.encode(PROVISION, successor).isPresent());
        assertFalse(data.replaceExact(actual, successor), "even an exact reloaded prior cannot advance");
        assertSame(actual, data.current().orElseThrow());
        assertEquals(ISSUED, actual.carrierQ() + actual.firstQ() + actual.secondQ());
        assertFalse(data.isDirty());
    }

    private static byte[] persistedRow(Path directory) throws Exception {
        Path path = file(directory);
        assertTrue(Files.isRegularFile(path));
        assertTrue(Files.size(path) <= 4_096);
        CompoundTag outer = NbtIo.readCompressed(path, NbtAccounter.create(NBT_QUOTA));
        assertEquals(SharedConstants.getCurrentVersion().getDataVersion().getVersion(), outer.getInt("DataVersion"));
        CompoundTag data = assertInstanceOf(CompoundTag.class, outer.get("data"));
        assertEquals(1, data.size());
        ByteArrayTag row = assertInstanceOf(ByteArrayTag.class, data.get(CarriedManaTrialSavedData.ROW_TAG));
        return row.getAsByteArray();
    }
}
