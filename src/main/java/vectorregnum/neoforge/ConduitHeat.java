package vectorregnum.neoforge;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import vectorregnum.neoforge.progression.ManaConduitBlock;

/** Mana lost on a route warms the conduits it crossed, one heat per mana. */
public final class ConduitHeat {
    public static final int HEAT_PER_MANA = 1;
    /** Places in a dimension that heat nobody cast may take. */
    public static final int UNCAST_PLACES = ThermalStorage.UNCAST_LIMIT;

    private ConduitHeat() {}

    /**
     * Shares the loss evenly in whole units, starting at {@code turn} so that small losses do not
     * keep landing on the same conduits. A store beside its crystal has no conduit and warms itself.
     * What no conduit can take, because it is full, gone or unloaded, stays at the store as loose mana.
     *
     * @return how much became heat
     */
    public static int lose(ServerLevel world, List<BlockPos> conduits, BlockPos store, int lost, int turn) {
        if (lost <= 0) return 0;
        var heat = ThermalStorage.get(world);
        int units = lost * HEAT_PER_MANA, warmed = 0;
        if (conduits.isEmpty()) warmed = heat.warm(world, store, units);
        else {
            int count = conduits.size();
            for (int i = 0; i < count; i++) {
                int share = units / count + (Math.floorMod(i - turn, count) < units % count ? 1 : 0);
                var pos = conduits.get(i);
                if (share > 0 && world.hasChunkAt(pos) && world.getBlockState(pos).getBlock() instanceof ManaConduitBlock)
                    warmed += heat.warm(world, pos, share);
            }
        }
        heat.warmedByConduits(warmed / HEAT_PER_MANA);
        if (warmed < units) LooseMana.get(world).spill(Vec3.atCenterOf(store), (units - warmed) / (double) HEAT_PER_MANA);
        return warmed;
    }
}
