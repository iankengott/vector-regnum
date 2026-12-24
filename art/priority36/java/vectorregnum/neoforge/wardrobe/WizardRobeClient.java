package vectorregnum.neoforge.wardrobe;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

/** Dresses a player in the generated robes. Call both methods from the mod bus on the client. */
public final class WizardRobeClient {
    private static final Map<String, HumanoidModel<LivingEntity>> BAKED = new HashMap<>();

    private WizardRobeClient() {}

    private static ModelLayerLocation layer(String piece) {
        return new ModelLayerLocation(ResourceLocation.fromNamespaceAndPath("vector_regnum", piece), "main");
    }

    public static void registerLayers(EntityRenderersEvent.RegisterLayerDefinitions event) {
        BAKED.clear();
        WizardRobeLayers.ALL.forEach((piece, shape) -> event.registerLayerDefinition(layer(piece), shape));
    }

    /** Layers are baked again on a resource reload, so the models made from the old ones are dropped. */
    public static void forgetModels(EntityRenderersEvent.AddLayers event) {
        BAKED.clear();
    }

    /** Give each ArmorItem its set: "starfall", "rootbound" or "emberglass". */
    public static void registerItems(RegisterClientExtensionsEvent event, String set, Item... pieces) {
        event.registerItem(new IClientItemExtensions() {
            @Override
            public HumanoidModel<?> getHumanoidArmorModel(LivingEntity wearer, ItemStack stack, EquipmentSlot slot, HumanoidModel<?> original) {
                String piece = set + "_" + slot.getName();
                if (!WizardRobeLayers.ALL.containsKey(piece)) return original;
                return BAKED.computeIfAbsent(piece, key -> new HumanoidModel<>(Minecraft.getInstance().getEntityModels().bakeLayer(layer(key))));
            }
        }, pieces);
    }
}
