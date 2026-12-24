package vectorregnum.neoforge.wardrobe;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.common.asm.enumextension.EnumProxy;
import net.neoforged.neoforge.client.IArmPoseTransformer;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import vectorregnum.neoforge.presentation.ClientPresentationRuntime;

/** A wizard holds a staff out while a spell runs. The staffs lean outward for this angle. Client only. */
public final class StaffPose implements IClientItemExtensions {
    /** Named in META-INF/enumextensions.json. */
    public static final EnumProxy<HumanoidModel.ArmPose> RAISED = new EnumProxy<>(HumanoidModel.ArmPose.class, false,
            (IArmPoseTransformer) StaffPose::raise);

    private static void raise(HumanoidModel<?> model, LivingEntity entity, HumanoidArm arm) {
        var part = arm == HumanoidArm.RIGHT ? model.rightArm : model.leftArm;
        part.xRot = (float) Math.toRadians(-80);
        part.yRot = 0;
    }

    @Override
    public HumanoidModel.ArmPose getArmPose(LivingEntity holder, InteractionHand hand, ItemStack stack) {
        return ClientPresentationRuntime.casting(holder.getUUID()) ? RAISED.getValue() : null;
    }
}
