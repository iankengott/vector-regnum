package vectorregnum.mixin;

import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vectorregnum.neoforge.TimeField;

/** The game has no event for the tick of a furnace, so this is where a time field holds one back or hurries it. */
@Mixin(targets = "net.minecraft.world.level.chunk.LevelChunk$BoundTickingBlockEntity")
public abstract class BlockEntityTimeMixin {
    @Shadow @Final private BlockEntity blockEntity;
    @Unique private boolean vector_regnum$hurried;

    @Shadow public abstract void tick();

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true, require = 1)
    private void vector_regnum$ownTime(CallbackInfo info) {
        if (vector_regnum$hurried) return;
        int due = TimeField.due(blockEntity);
        if (due == 0) {
            info.cancel();
            return;
        }
        vector_regnum$hurried = true;
        try {
            for (int i = 1; i < due; i++) tick();
        } finally {
            vector_regnum$hurried = false;
        }
    }
}
