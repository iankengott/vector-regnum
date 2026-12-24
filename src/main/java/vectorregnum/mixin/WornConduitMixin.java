package vectorregnum.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vectorregnum.neoforge.channel.WornConduitLayer;

/** Render layers are skipped for the arm in front of the camera, so gloves and rings are drawn on it here. */
@Mixin(PlayerRenderer.class)
public abstract class WornConduitMixin {
    @Inject(method = "renderHand", at = @At("TAIL"))
    private void vector_regnum$worn(PoseStack stack, MultiBufferSource buffers, int light, AbstractClientPlayer player, ModelPart arm, ModelPart sleeve, CallbackInfo info) {
        var model = ((PlayerRenderer) (Object) this).getModel();
        WornConduitLayer.draw(stack, buffers, light, player, sleeve, arm, arm == model.rightArm ? HumanoidArm.RIGHT : HumanoidArm.LEFT);
    }
}
