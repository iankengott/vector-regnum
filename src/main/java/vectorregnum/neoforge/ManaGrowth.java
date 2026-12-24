package vectorregnum.neoforge;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.level.block.CropGrowEvent;
import vectorregnum.core.physics.HeatBand;

/**
 * A crop standing in loose mana may take some up and grow on a random tick that would otherwise have
 * done nothing. The mana is spent, so a field fed by a current runs dry when the current is dammed.
 * Without loose mana, crops keep their vanilla rate. In cold soil they wait until it is warm again.
 */
public final class ManaGrowth {
    /** Mana one growth stage uses. Provisional balance. */
    static final int MANA_PER_STAGE = 1;
    private static ServerLevel feedingWorld;
    private static BlockPos feeding;

    private ManaGrowth() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void beforeGrowth(CropGrowEvent.Pre event) {
        feeding = null;
        feedingWorld = null;
        if (event.getResult() != CropGrowEvent.Pre.Result.DEFAULT || !(event.getLevel() instanceof ServerLevel world)
                || !event.getState().is(BlockTags.CROPS)) return;
        if (cold(world, event.getPos().below()) || cold(world, event.getPos().below(2))) {
            event.setResult(CropGrowEvent.Pre.Result.DO_NOT_GROW);
            return;
        }
        var at = Vec3.atCenterOf(event.getPos());
        var loose = LooseMana.get(world);
        if (loose.at(at) < MANA_PER_STAGE || world.random.nextDouble() >= loose.potential(at)) return;
        event.setResult(CropGrowEvent.Pre.Result.GROW);
        feedingWorld = world;
        feeding = event.getPos().immutable();
    }

    /** Farmland itself holds no heat reading, so the block under it counts as soil too. */
    private static boolean cold(ServerLevel world, BlockPos soil) {
        return ThermalStorage.get(world).read(soil, world.getBlockState(soil), world.getGameTime()).heat() <= HeatBand.COLD_SOIL;
    }

    /** Pay only for growth that happened. A stem with no room for its fruit, for example, uses nothing. */
    @SubscribeEvent
    public static void afterGrowth(CropGrowEvent.Post event) {
        if (feeding == null || event.getLevel() != feedingWorld || !event.getPos().equals(feeding)) return;
        LooseMana.get(feedingWorld).take(Vec3.atCenterOf(feeding), MANA_PER_STAGE);
        feeding = null;
        feedingWorld = null;
    }
}
