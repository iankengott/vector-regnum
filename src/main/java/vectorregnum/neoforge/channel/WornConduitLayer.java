package vectorregnum.neoforge.channel;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import vectorregnum.core.casting.CastingType;
import vectorregnum.neoforge.progression.AlloyItem;

/** Gloves and rings on a player's hands. Gloves are painted on the sleeve every player model already has. */
public final class WornConduitLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private static final ResourceLocation GLOVES = ResourceLocation.fromNamespaceAndPath("vector_regnum", "textures/entity/casting_gloves.png");
    private static final ResourceLocation RING = ResourceLocation.fromNamespaceAndPath("vector_regnum", "textures/entity/casting_ring.png");

    private WornConduitLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) { super(parent); }

    public static void add(EntityRenderersEvent.AddLayers event) {
        for (var skin : event.getSkins()) if (event.getSkin(skin) instanceof PlayerRenderer renderer) {
            Fingers.give(renderer.getModel(), skin == net.minecraft.client.resources.PlayerSkin.Model.SLIM);
            renderer.addLayer(new WornConduitLayer(renderer));
        }
    }

    @Override
    public void render(PoseStack stack, MultiBufferSource buffers, int light, AbstractClientPlayer player, float limbSwing, float limbSwingAmount,
            float partial, float age, float yaw, float pitch) {
        if (player.isInvisible() || Channels.of(player).worn().isEmpty()) return;
        draw(stack, buffers, light, player, getParentModel().rightSleeve, getParentModel().rightArm, HumanoidArm.RIGHT);
        draw(stack, buffers, light, player, getParentModel().leftSleeve, getParentModel().leftArm, HumanoidArm.LEFT);
    }

    /** Gloves come in pairs. A ring sits on the hand that casts. */
    public static void draw(PoseStack stack, MultiBufferSource buffers, int light, AbstractClientPlayer player, ModelPart sleeve, ModelPart arm, HumanoidArm side) {
        var worn = Channels.of(player).worn();
        boolean ring = worn.getItem() instanceof CastingRingItem;
        if (worn.isEmpty() || ring && side != CastingGestures.arm(player, CastingType.FINGER) || !(worn.getItem() instanceof WornConduit)) return;
        if (worn.getItem() instanceof CastingRingItem rings && WornRings.draw(stack, buffers, light, arm, side, rings.linked(), AlloyItem.color(worn),
                CastingGestures.flow(player, side, Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false)))) return;
        // An arm without fingers, from a pack that shapes it otherwise, wears its ring as a stripe.
        boolean shown = sleeve.visible;
        // Players may hide their sleeves, and a first-person arm is posed alone.
        sleeve.visible = true;
        sleeve.copyFrom(arm);
        sleeve.render(stack, buffers.getBuffer(RenderType.entityCutoutNoCull(ring ? RING : GLOVES)), light, OverlayTexture.NO_OVERLAY, ring ? AlloyItem.color(worn) : -1);
        sleeve.visible = shown;
    }
}
