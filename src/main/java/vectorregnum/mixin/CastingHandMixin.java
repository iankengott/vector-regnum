package vectorregnum.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vectorregnum.neoforge.channel.CastingGestures;

/** Moves the hand in front of the camera while a spell gathers. The matching pop keeps the other hand where it is. */
@Mixin(ItemInHandRenderer.class)
public abstract class CastingHandMixin {
    @Shadow
    private void renderPlayerArm(PoseStack stack, MultiBufferSource buffers, int light, float equipped, float swing, HumanoidArm side) {}

    @Inject(method = "renderArmWithItem", at = @At("HEAD"))
    private void vector_regnum$raise(AbstractClientPlayer player, float partial, float pitch, InteractionHand hand, float swing, ItemStack item,
            float equipped, PoseStack stack, MultiBufferSource buffers, int light, CallbackInfo info) {
        stack.pushPose();
        // Vanilla never draws an empty second hand, but this one may be the hand that casts.
        if (CastingGestures.firstPerson(player, hand, stack, partial) && hand == InteractionHand.OFF_HAND && item.isEmpty() && !player.isInvisible())
            renderPlayerArm(stack, buffers, light, 0, 0, player.getMainArm().getOpposite());
    }

    @Inject(method = "renderArmWithItem", at = @At("RETURN"))
    private void vector_regnum$lower(AbstractClientPlayer player, float partial, float pitch, InteractionHand hand, float swing, ItemStack item,
            float equipped, PoseStack stack, MultiBufferSource buffers, int light, CallbackInfo info) {
        stack.popPose();
    }
}
