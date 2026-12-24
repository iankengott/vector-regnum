package vectorregnum.neoforge;

import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.core.presentation.PresentationParticleStyle;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;
import vectorregnum.neoforge.presentation.ServerTraces;
import vectorregnum.neoforge.presentation.WorldSignPayload;

/** Thermal exchange with a single exposed water or ice block on the plate. */
final class ThermalEnvironment {
    private ThermalEnvironment() {}

    /**
     * @param kind whether the block became ice or only got very cold
     * @param cold how far below the natural heat it is now, from 0 to 1, or 1 for a whole block of ice
     */
    static void frost(net.minecraft.server.level.ServerLevel world, BlockPos pos, WorldSignPayload.Kind kind, double cold, int heat) {
        var top = Vec3.atBottomCenterOf(pos.above());
        frost(world, ServerTraces.sign(world, kind, PresentationElement.ICE, top, Direction.UP, cold), top.add(0, kind == WorldSignPayload.Kind.FROZE ? .02 : .05, 0), heat);
    }

    /** @param heat what was taken out of the block. It leaves six ways */
    static void frost(net.minecraft.server.level.ServerLevel world, long id, Vec3 center, int heat) {
        for (int i = 0; i < 6; i++) {
            double angle = i * Math.PI / 3;
            Vec3 ray = new Vec3(Math.cos(angle), 0, Math.sin(angle)).scale(.43);
            ServerTraces.heatFlow(world, id, center, center.add(ray), new Vec3(0, .25, 0),
                    Math.max(1, heat / 6), i % 2, PresentationElement.ICE);
        }
    }

    static Energy.Cell react(ServerPlayer owner, BlockPos plate, Energy.Cell cell) {
        var world = owner.serverLevel();
        var pos = plate.above();
        var state = world.getBlockState(pos);
        var phase = Energy.Phase.at(cell.heat(), state.is(Blocks.WATER)
                && state.getFluidState().isSource(), state.is(Blocks.ICE));
        if (phase == Energy.Phase.NONE || !SpellSecurityPolicy.canModifyBlock(owner, pos, state)) return cell;
        if (phase == Energy.Phase.FREEZE) {
            var occupants = new ArrayList<Entity>();
            world.getEntities(EntityTypeTest.forClass(Entity.class), new AABB(pos), e -> true, occupants, 1);
            if (!occupants.isEmpty()) return cell;
        }
        if (phase == Energy.Phase.MELT && world.dimensionType().ultraWarm()) return cell;
        var product = switch (phase) {
            case FREEZE -> Blocks.ICE;
            case MELT -> Blocks.WATER;
            case EVAPORATE -> Blocks.AIR;
            default -> throw new IllegalStateException();
        };
        if (!world.setBlock(pos, product.defaultBlockState(), Block.UPDATE_ALL)) return cell;
        Vec3 center = Vec3.atCenterOf(pos);
        switch (phase) {
            case EVAPORATE -> {
                long id = ServerTraces.sign(world, WorldSignPayload.Kind.BOILED, PresentationElement.WATER, center, Direction.UP, 1);
                ServerTraces.motes(world, id, center, PresentationParticleStyle.CLOUD,
                        PresentationElement.WATER, .48F, .65F, 23);
                world.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, ThermalStorage.STEAM * vectorregnum.core.physics.Strike.loudness(-phase.heat), 1.4F);
            }
            case FREEZE -> {
                frost(world, pos, WorldSignPayload.Kind.FROZE, 1, Math.abs(phase.heat));
                world.playSound(null, pos, SoundEvents.GLASS_PLACE, SoundSource.BLOCKS, .55F * vectorregnum.core.physics.Strike.loudness(phase.heat), 1.6F);
            }
            case MELT -> {
                long id = ServerTraces.sign(world, WorldSignPayload.Kind.MELTED, PresentationElement.ICE, center, Direction.UP, 1);
                ServerTraces.motes(world, id, center.add(0, .48, 0), PresentationParticleStyle.MOTES,
                        PresentationElement.WATER, .32F, .4F, 16);
            }
            default -> { }
        }
        return cell.withHeat(cell.heat() + phase.heat);
    }
}
