package vectorregnum.neoforge.progression;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import vectorregnum.neoforge.LooseMana;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;

/**
 * Draws from one loaded crystal node or reservoir at a distance. The inverse-square share that does
 * not arrive becomes loose mana or heat, as it does for a player's own remote draw.
 */
public final class RemoteManaDraw {
    private RemoteManaDraw() { }

    /** An empty problem means at least the requested mana arrived. */
    public record Result(double received, String problem) {
        private static Result refuse(String problem) { return new Result(0, problem); }
    }

    public static boolean isSource(ServerLevel world, BlockPos pos) {
        return world.hasChunkAt(pos) && (world.getBlockState(pos).is(ProgressionContent.manaCrystalNode())
                || world.getBlockEntity(pos) instanceof ManaReservoirBlockEntity);
    }

    /** All or nothing: an insufficient source is left alone. */
    public static Result draw(ServerPlayer drawer, BlockPos source, Vec3 at, ManaAffinity channel, double needed) {
        var world = drawer.serverLevel();
        if (!world.hasChunkAt(source)) return Result.refuse("linked mana source is in an unloaded area");
        var state = world.getBlockState(source);
        if (!isSource(world, source)) return Result.refuse("linked mana source is gone");
        if (!SpellSecurityPolicy.canModifyBlock(drawer, source, state)) return Result.refuse("linked mana source is protected");
        double distance = at.distanceTo(Vec3.atCenterOf(source));
        if (world.getBlockEntity(source) instanceof ManaReservoirBlockEntity cell) {
            double compatibility = ManaDrawRules.compatibility(cell.affinity(), channel);
            if (ManaDrawRules.offeredMana(ManaReservoirBlockEntity.INPUT_PER_PULL, distance, cell.affinity(), channel) <= 0)
                return Result.refuse("linked mana source is too far away");
            double share = compatibility / Math.pow(Math.max(1, distance), 2);
            double issued = Math.ceil(needed / share - 1.0e-9);
            if (issued > cell.stored()) return Result.refuse("linked reservoir is too low");
            cell.withdraw((int) issued);
            double received = issued * share;
            LooseMana.loseDraw(world, source, at, issued, compatibility, distance, received, received);
            return new Result(received, "");
        }
        var affinity = state.getValue(ManaCrystalNodeBlock.AFFINITY);
        int offered = ManaDrawRules.offeredMana(ManaCrystalNodeBlock.MANA_PER_CHARGE, distance, affinity, channel);
        if (offered <= 0) return Result.refuse("linked mana source is too far away");
        int charges = state.getValue(ManaCrystalNodeBlock.CHARGE);
        double count = Math.ceil(needed / offered - 1.0e-9);
        if (count > charges) return Result.refuse("linked crystal is too low");
        if (!world.setBlock(source, state.setValue(ManaCrystalNodeBlock.CHARGE, charges - (int) count), Block.UPDATE_ALL))
            return Result.refuse("linked crystal could not be drawn");
        double received = offered * count;
        LooseMana.loseDraw(world, source, at, ManaCrystalNodeBlock.MANA_PER_CHARGE * count,
                ManaDrawRules.compatibility(affinity, channel), distance, received, received);
        return new Result(received, "");
    }
}
