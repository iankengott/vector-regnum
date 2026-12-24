package vectorregnum.neoforge.progression;

import java.util.Optional;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.saveddata.SavedData;
import vectorregnum.neoforge.progression.CarriedManaStockCodec.Provision;
import vectorregnum.neoforge.progression.CarriedManaStockCodec.Row;

/**
 * Dormant fixture adapter. Both ambient cells and the carried stock are one saved row.
 * A matching row proves format and accounting, not live permission, a real exchange,
 * any item role or an acknowledged disk flush.
 */
final class CarriedManaTrialSavedData extends SavedData {
    static final String ROW_TAG = "stock_row";

    private final Provision provision;
    // Never encoded. A complete, even revision-zero, disk image is evidence of
    // stock only. No inventory or world save can prove current live custody.
    private boolean liveIssue;
    private Complete current;

    private CarriedManaTrialSavedData(Provision provision, Complete current, boolean liveIssue) {
        this.liveIssue = liveIssue;
        this.provision = provision;
        this.current = current;
    }

    /** Explicit fixture bootstrap only. It never repairs a missing or bad saved row. */
    static Optional<CarriedManaTrialSavedData> initialFixture(Provision provision) {
        if (provision == null) return Optional.empty();
        return complete(provision, new Row(provision, 0, 0, provision.issuedQ(), 0))
                .map(opening -> new CarriedManaTrialSavedData(provision, opening, true));
    }

    /** The caller supplies independently attested immutable provisioning. */
    static Optional<CarriedManaTrialSavedData> restore(Provision provision, CompoundTag tag) {
        if (tag == null || tag.size() != 1 || !(tag.get(ROW_TAG) instanceof ByteArrayTag bytes)) {
            return Optional.empty();
        }
        return CarriedManaStockCodec.decode(provision, bytes.getAsByteArray())
                .flatMap(row -> complete(provision, row))
                .map(restored -> new CarriedManaTrialSavedData(provision, restored, false));
    }

    /**
     * Read-only loading seam for a future caller of DimensionDataStorage.get, never
     * computeIfAbsent. Missing data is not issuance; invalid payloads load inert.
     */
    static Factory<CarriedManaTrialSavedData> factory(Provision provision) {
        return new Factory<>(() -> new CarriedManaTrialSavedData(provision, null, false),
                (tag, registries) -> restore(provision, tag)
                        .orElseGet(() -> new CarriedManaTrialSavedData(provision, null, false)));
    }

    synchronized Optional<Row> current() {
        return current == null ? Optional.empty() : Optional.of(current.row());
    }

    /** Final for this issue. The conserved bytes and their dirty flag are unchanged. */
    synchronized void retire() {
        liveIssue = false;
    }

    synchronized boolean authorizes(Row row) {
        return liveIssue && current != null && current.row() == row;
    }

    /**
     * Validation for fixture rows only. A live caller would have to independently
     * attest both endpoints and derive the actual successor, not supply stock values.
     */
    synchronized boolean replaceExact(Row exactPrior, Row next) {
        if (!authorizes(exactPrior) || next == null
                || !exactPrior.hasSuccessorRevision() || next.revision() != exactPrior.revision() + 1) {
            return false;
        }
        Complete successor = complete(provision, next).orElse(null);
        if (successor == null) return false;
        current = successor;
        setDirty();
        return true;
    }

    @Override
    public synchronized CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        if (current == null) tag.remove(ROW_TAG);
        else tag.putByteArray(ROW_TAG, current.encoded().clone());
        return tag;
    }

    private static Optional<Complete> complete(Provision provision, Row row) {
        return CarriedManaStockCodec.encode(provision, row).map(bytes -> new Complete(row, bytes));
    }

    /** Entire snapshot stays private; callers can only obtain copied encoded bytes. */
    private record Complete(Row row, byte[] encoded) { }
}
