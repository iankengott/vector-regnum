package vectorregnum.neoforge.automation;

import java.util.Map;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import vectorregnum.neoforge.CastingResourceService;
import vectorregnum.neoforge.LooseMana;

/**
 * Mana that relays have drawn from their linked sources but not spent. It is kept apart from the
 * relay's chunk so a refund still has a place to go when that chunk has unloaded. Mana held by a
 * running cast is saved here too, so a crash returns it to the relay.
 */
final class RelayPurses extends SavedData {
    private static final String FILE = "vector_regnum_relay_purses";
    private final Map<Long, Double> balances = new TreeMap<>();
    private ServerLevel world;

    static RelayPurses get(ServerLevel world) {
        var purses = world.getDataStorage().computeIfAbsent(
                new Factory<>(RelayPurses::new, RelayPurses::load), FILE);
        purses.world = world;
        return purses;
    }

    double balance(BlockPos pos) { return balances.getOrDefault(pos.asLong(), 0.0); }

    void add(BlockPos pos, double mana) {
        if (!Double.isFinite(mana) || mana < 0) throw new IllegalArgumentException("Invalid purse deposit");
        balances.merge(pos.asLong(), mana, Double::sum);
        prune(pos);
    }

    void take(BlockPos pos, double mana) {
        double left = balance(pos) - mana;
        if (!Double.isFinite(mana) || mana < 0 || left < -1.0e-9) throw new IllegalArgumentException("Invalid purse withdrawal");
        // The entry stays while a cast may still return mana to it.
        balances.put(pos.asLong(), Math.max(0, left));
        setDirty();
    }

    /** A broken relay lets go of what it held. */
    void spill(BlockPos pos) {
        double left = balance(pos);
        if (left > 0) LooseMana.get(world).spill(Vec3.atCenterOf(pos), left);
        balances.put(pos.asLong(), 0.0);
        prune(pos);
    }

    private void prune(BlockPos pos) {
        if (balance(pos) == 0 && held(pos.asLong()) == 0) balances.remove(pos.asLong());
        setDirty();
    }

    private double held(long pos) {
        return CastingResourceService.reservedMana(RelayOperator.id(world, BlockPos.of(pos)));
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var list = new ListTag();
        balances.forEach((pos, balance) -> {
            double total = balance + (world == null ? 0 : held(pos));
            if (total <= 0) return;
            var row = new CompoundTag();
            row.putLong("pos", pos);
            row.putDouble("mana", total);
            list.add(row);
        });
        tag.put("purses", list);
        return tag;
    }

    static RelayPurses load(CompoundTag tag, HolderLookup.Provider registries) {
        var purses = new RelayPurses();
        for (var entry : tag.getList("purses", Tag.TAG_COMPOUND)) {
            var row = (CompoundTag) entry;
            double mana = row.getDouble("mana");
            if (Double.isFinite(mana) && mana > 0) purses.balances.put(row.getLong("pos"), mana);
        }
        return purses;
    }
}
