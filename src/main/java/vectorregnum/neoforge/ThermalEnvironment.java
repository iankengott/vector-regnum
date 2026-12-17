package vectorregnum.neoforge;

import java.util.ArrayList;
import net.minecraft.core.BlockPos;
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

/** Thermal exchange with a single exposed water or ice block on the plate. */
final class ThermalEnvironment {
    private ThermalEnvironment() {}

    static void frost(net.minecraft.server.level.ServerLevel world, Vec3 center) {
        for (int i = 0; i < 6; i++) {
            double angle = i * Math.PI / 3;
            Vec3 ray = new Vec3(Math.cos(angle), 0, Math.sin(angle)).scale(.43);
            ServerTraces.heatFlow(world, center, center.add(ray), new Vec3(0, .25, 0),
                    52, i % 2, PresentationElement.ICE);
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
                ServerTraces.motes(world, center, PresentationParticleStyle.CLOUD,
                        PresentationElement.WATER, .48F, .65F, 23);
                world.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, .4F, 1.4F);
            }
            case FREEZE -> {
                frost(world, center.add(0, .52, 0));
                world.playSound(null, pos, SoundEvents.GLASS_PLACE, SoundSource.BLOCKS, .45F, 1.6F);
            }
            case MELT -> ServerTraces.motes(world, center.add(0, .48, 0), PresentationParticleStyle.MOTES,
                    PresentationElement.WATER, .32F, .4F, 16);
            default -> { }
        }
        return cell.withHeat(cell.heat() + phase.heat);
    }
}
