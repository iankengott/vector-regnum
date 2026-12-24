package vectorregnum.neoforge.effect;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import org.slf4j.Logger;
import vectorregnum.core.effect.PersistentEffectContract;
import vectorregnum.core.effect.PersistentEffectLedger;

/** Per-dimension durable ownership, upkeep, and cleanup state for continuing magic. */
public final class PersistentEffectSavedData extends SavedData {
    public static final String FILE_ID = "vector_regnum_persistent_effects";
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String SCHEMA = "schema";
    private static final String EFFECTS = "effects";
    private static final String QUARANTINE = "quarantine";
    /** Raw records set aside on load. They never act; they only survive for diagnosis. */
    public static final int QUARANTINE_CAP = 64;
    private PersistentEffectLedger ledger;
    private final ListTag quarantine;
    // A block can be replaced between two ledger ticks, including during a
    // neighbour callback. Invalidate the placement independently of the
    // immutable ledger so a later write of that snapshot cannot resurrect it.
    private record Placement(UUID effect, long deadline) {}
    private final Map<String, Placement> placements = new LinkedHashMap<>();
    private static final String OWNED_BLOCKS = "owned_blocks";

    private static String blockKey(String handle) {
        if (!handle.startsWith("b|")) return null;
        // Legacy handles omit the deadline. Both spellings have the
        // same first five fields (kind, x, y, z and registry ID).
        int separator = 0;
        for (int field = 0; field < 5; field++) {
            separator = handle.indexOf('|', separator + 1);
            if (separator < 0) return field == 4 ? handle + '|' : null;
        }
        return handle.substring(0, separator + 1);
    }

    void claim(String key, UUID effect, long deadline) {
        Placement previous = placements.putIfAbsent(key, new Placement(effect, deadline));
        if (previous == null) setDirty();
        else if (!previous.effect().equals(effect))
            throw new IllegalStateException("temporary block is already leased");
    }

    long deadline(String key) {
        Placement current = placements.get(key);
        return current == null ? -1 : current.deadline();
    }

    void detach(String key) {
        if (placements.remove(key) != null) setDirty();
    }

    UUID placement(String key) {
        Placement current = placements.get(key);
        return current == null ? null : current.effect();
    }

    private void restorePlacements(PersistentEffectContract contract, CompoundTag tag) {
        if (contract.state() == PersistentEffectContract.State.CLEANED) return;
        // Legacy saves predate placement tracking. Once loaded, their next
        // removal is observed just like a new cast. An explicit empty list
        // means the contract has already lost all its blocks.
        boolean legacy = tag == null || !tag.contains(OWNED_BLOCKS);
        byte[] owned = legacy ? new byte[0] : tag.getByteArray(OWNED_BLOCKS);
        for (int i = 0; i < contract.handles().size(); i++) {
            String handle = contract.handles().get(i);
            String key = blockKey(handle);
            if (key == null || (!legacy && (owned.length != contract.handles().size() || owned[i] != 1))) continue;
            long deadline = contract.effectiveDeadlineTick();
            if (handle.length() > key.length()) {
                try {
                    deadline = Long.parseLong(handle.substring(key.length()));
                } catch (NumberFormatException malformed) {
                    continue; // Never grant ownership to an invalid handle.
                }
            }
            if (deadline > contract.startTick() && deadline <= contract.effectiveDeadlineTick())
                placements.putIfAbsent(key, new Placement(contract.effectId(), deadline));
        }
    }

    public PersistentEffectSavedData() {
        this(PersistentEffectLedger.EMPTY);
    }

    public PersistentEffectSavedData(PersistentEffectLedger ledger) {
        this(ledger, new ListTag());
        this.ledger.entries().values().forEach(contract -> restorePlacements(contract, null));
    }

    private PersistentEffectSavedData(PersistentEffectLedger ledger, ListTag quarantine) {
        this.ledger = ledger == null ? PersistentEffectLedger.EMPTY : ledger;
        this.quarantine = quarantine;
    }

    /** Number of raw records preserved because they could not be loaded. */
    public int quarantinedCount() {
        return quarantine.size();
    }

    public static SavedData.Factory<PersistentEffectSavedData> factory() {
        return new SavedData.Factory<>(PersistentEffectSavedData::new,
                PersistentEffectSavedData::load);
    }

    public static PersistentEffectSavedData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(factory(), FILE_ID);
    }

    public PersistentEffectLedger ledger() {
        return ledger;
    }

    /** Equal replacement is a no-op, so retries do not dirty the save again. */
    public boolean replace(PersistentEffectLedger replacement) {
        PersistentEffectLedger normalized = replacement == null
                ? PersistentEffectLedger.EMPTY : replacement;
        return replace(normalized, true);
    }

    // A failed save hands cleanup back to the pending batch. Keep its
    // placements until rollback so it can still remove its own blocks.
    void undoRegistration(PersistentEffectLedger previous) {
        ledger = previous;
        setDirty();
    }

    // Batches already bound their own successful placements. Never grant a
    // staged or detached block a second lease at registration time.
    boolean replaceTracked(PersistentEffectLedger normalized) {
        return replace(normalized, false);
    }

    private boolean replace(PersistentEffectLedger normalized, boolean importNew) {
        if (ledger.equals(normalized)) return false;
        if (!normalized.entries().keySet().equals(ledger.entries().keySet())) {
            // A quarantined record or unloaded cancellation can disappear
            // without a world callback. Never detach the new occupant.
            for (var previous : ledger.entries().values()) {
                if (normalized.get(previous.effectId()) != null) continue;
                for (String handle : previous.handles()) {
                    String key = blockKey(handle);
                    if (key != null && previous.effectId().equals(placement(key))) placements.remove(key);
                }
            }
            if (importNew) {
                for (var entry : normalized.entries().values()) {
                    if (ledger.get(entry.effectId()) == null) restorePlacements(entry, null);
                }
            }
        }
        ledger = normalized;
        setDirty();
        return true;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt(SCHEMA, PersistentEffectContract.CURRENT_SCHEMA);
        ListTag effects = new ListTag();
        ledger.entries().values().stream()
                .sorted(java.util.Comparator.comparing(PersistentEffectContract::effectId))
                .map(this::encodeContract)
                .forEach(effects::add);
        tag.put(EFFECTS, effects);
        if (!quarantine.isEmpty()) tag.put(QUARANTINE, quarantine.copy());
        return tag;
    }

    /**
     * Loads valid contracts and sets malformed records aside. One bad entry,
     * a duplicate ID or an entry past the world cap is quarantined on its own,
     * so valid neighbours keep their upkeep and cleanup. An unreadable root (a
     * newer schema or a missing list) loads no contracts but is preserved in
     * quarantine instead of being overwritten. Quarantined records never act.
     */
    public static PersistentEffectSavedData load(CompoundTag tag,
            HolderLookup.Provider registries) {
        ListTag quarantine = new ListTag();
        if (tag.get(QUARANTINE) instanceof ListTag kept && kept.getElementType() == Tag.TAG_COMPOUND) {
            for (Tag element : kept) addQuarantine(quarantine, (CompoundTag) element.copy());
        }
        Map<UUID, PersistentEffectContract> contracts = new LinkedHashMap<>();
        Map<UUID, CompoundTag> records = new LinkedHashMap<>();
        boolean dirty = false;
        try {
            int schema = requireInt(tag, SCHEMA);
            if (schema < 1 || schema > PersistentEffectContract.CURRENT_SCHEMA) {
                throw new IllegalArgumentException("unsupported persistent-effect file schema " + schema);
            }
            Tag encoded = tag.get(EFFECTS);
            if (!(encoded instanceof ListTag effects)
                    || (!effects.isEmpty() && effects.getElementType() != Tag.TAG_COMPOUND)) {
                throw new IllegalArgumentException("persistent-effect payload is not a compound list");
            }
            int index = 0;
            for (Tag element : effects) {
                try {
                    if (!(element instanceof CompoundTag entry)) {
                        throw new IllegalArgumentException("persistent-effect entry is not a compound");
                    }
                    PersistentEffectContract contract = decodeContract(entry);
                    if (contracts.containsKey(contract.effectId())) {
                        throw new IllegalArgumentException("duplicate persistent-effect id");
                    }
                    if (contracts.size() >= PersistentEffectLedger.MAX_WORLD_EFFECTS) {
                        throw new IllegalArgumentException("persistent-effect entry exceeds the world cap");
                    }
                    contracts.put(contract.effectId(), contract);
                    records.put(contract.effectId(), entry);
                } catch (RuntimeException exception) {
                    LOGGER.warn("Quarantining persistent-effect entry {}: {}", index, exception.getMessage());
                    addQuarantine(quarantine, wrap(exception, "entry", element));
                    dirty = true;
                }
                index++;
            }
            if (schema != PersistentEffectContract.CURRENT_SCHEMA) dirty = true;
        } catch (RuntimeException exception) {
            LOGGER.warn("Persistent-effect file unreadable; preserving it in quarantine", exception);
            CompoundTag root = tag.copy();
            root.remove(QUARANTINE);
            addQuarantine(quarantine, wrap(exception, "root", root));
            contracts.clear();
            dirty = true;
        }
        PersistentEffectSavedData data = new PersistentEffectSavedData(
                contracts.isEmpty() ? PersistentEffectLedger.EMPTY : new PersistentEffectLedger(contracts),
                quarantine);
        contracts.values().forEach(contract -> data.restorePlacements(contract, records.get(contract.effectId())));
        if (dirty) data.setDirty();
        return data;
    }

    private static CompoundTag wrap(RuntimeException reason, String key, Tag raw) {
        CompoundTag wrapped = new CompoundTag();
        String message = String.valueOf(reason.getMessage());
        wrapped.putString("reason", message.length() > 256 ? message.substring(0, 256) : message);
        wrapped.put(key, raw.copy());
        return wrapped;
    }

    private static void addQuarantine(ListTag quarantine, CompoundTag record) {
        if (quarantine.size() < QUARANTINE_CAP) quarantine.add(record);
        else LOGGER.warn("Persistent-effect quarantine is full; dropping one more malformed record");
    }

    private CompoundTag encodeContract(PersistentEffectContract contract) {
        CompoundTag tag = new CompoundTag();
        tag.putInt(SCHEMA, contract.schema());
        tag.putUUID("id", contract.effectId());
        tag.putUUID("owner", contract.ownerId());
        tag.putString("program", contract.programHash());
        tag.putString("dimension", contract.dimension());
        tag.putLong("revision", contract.revision());
        tag.putLong("start", contract.startTick());
        tag.putLong("natural_deadline", contract.naturalDeadlineTick());
        tag.putLong("hard_deadline", contract.hardDeadlineTick());
        tag.putInt("upkeep_interval", contract.upkeepIntervalTicks());
        tag.putLong("next_upkeep", contract.nextUpkeepTick());
        tag.putDouble("upkeep_per_interval", contract.upkeepPerInterval());
        tag.putDouble("prepaid_upkeep", contract.prepaidUpkeep());
        tag.putLong("collapse_seed", contract.collapseSeed());
        tag.putString("state", contract.state().name());
        ListTag handles = new ListTag();
        contract.handles().stream().map(StringTag::valueOf).forEach(handles::add);
        tag.put("handles", handles);
        byte[] owned = new byte[handles.size()];
        for (int i = 0; i < owned.length; i++) {
            String key = blockKey(contract.handles().get(i));
            if (key != null && contract.effectId().equals(placement(key))) owned[i] = 1;
        }
        tag.putByteArray(OWNED_BLOCKS, owned);
        return tag;
    }

    private static PersistentEffectContract decodeContract(CompoundTag tag) {
        if (!tag.hasUUID("id") || !tag.hasUUID("owner")) {
            throw new IllegalArgumentException("persistent-effect owner or id is missing");
        }
        List<String> handles = new ArrayList<>();
        Tag encodedHandles = tag.get("handles");
        if (!(encodedHandles instanceof ListTag list)
                || list.getElementType() != Tag.TAG_STRING
                || list.size() > PersistentEffectContract.MAX_HANDLES) {
            throw new IllegalArgumentException("persistent-effect handles are malformed");
        }
        for (Tag handle : list) handles.add(handle.getAsString());
        return new PersistentEffectContract(
                requireInt(tag, SCHEMA), tag.getUUID("id"), tag.getUUID("owner"),
                requireString(tag, "program"), requireString(tag, "dimension"),
                requireLong(tag, "revision"), requireLong(tag, "start"),
                requireLong(tag, "natural_deadline"), requireLong(tag, "hard_deadline"),
                requireInt(tag, "upkeep_interval"), requireLong(tag, "next_upkeep"),
                requireDouble(tag, "upkeep_per_interval"),
                requireDouble(tag, "prepaid_upkeep"), requireLong(tag, "collapse_seed"),
                PersistentEffectContract.State.valueOf(requireString(tag, "state")), handles);
    }

    private static int requireInt(CompoundTag tag, String key) {
        if (!tag.contains(key, Tag.TAG_INT)) throw new IllegalArgumentException("missing int " + key);
        return tag.getInt(key);
    }

    private static long requireLong(CompoundTag tag, String key) {
        if (!tag.contains(key, Tag.TAG_LONG)) throw new IllegalArgumentException("missing long " + key);
        return tag.getLong(key);
    }

    private static double requireDouble(CompoundTag tag, String key) {
        if (!tag.contains(key, Tag.TAG_DOUBLE)) throw new IllegalArgumentException("missing double " + key);
        return tag.getDouble(key);
    }

    private static String requireString(CompoundTag tag, String key) {
        if (!tag.contains(key, Tag.TAG_STRING)) throw new IllegalArgumentException("missing string " + key);
        return tag.getString(key);
    }
}
