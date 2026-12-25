package vectorregnum.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vectorregnum.neoforge.TimeField;

/** Plants grow by chance. In a time field each chance counts more often, or less. */
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class GrowthTimeMixin {
    @Shadow protected abstract BlockState asState();

    @Inject(method = "randomTick", at = @At("HEAD"), cancellable = true, require = 1)
    private void vector_regnum$ownTime(ServerLevel world, BlockPos pos, RandomSource random, CallbackInfo info) {
        if (TimeField.grown(asState(), world, pos, random)) info.cancel();
    }
}
