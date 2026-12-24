package vectorregnum.mixin;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vectorregnum.neoforge.channel.CastingGestures;

/** An empty hand has no item that could pose the arm, so bare-handed casters need this. */
@Mixin(HumanoidModel.class)
public abstract class CastingPoseMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void vector_regnum$cast(LivingEntity entity, float limbSwing, float limbSwingAmount, float age, float yaw, float pitch, CallbackInfo info) {
        CastingGestures.thirdPerson((HumanoidModel<?>) (Object) this, entity);
    }
}
