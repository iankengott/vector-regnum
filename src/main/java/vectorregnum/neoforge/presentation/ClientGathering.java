package vectorregnum.neoforge.presentation;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import vectorregnum.core.casting.CastingType;
import vectorregnum.neoforge.channel.CastingGestures;
import vectorregnum.neoforge.channel.Channels;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.core.presentation.PresentationQuality;

/** Refreshed by the actual wind-up, so no client timer can keep an interrupted cast pouring. */
public final class ClientGathering {
    private static final class Stream {
        RitualFlowPayload flow;
        final long began;
        long fresh, posed = -1;
        Vec3 head;

        Stream(RitualFlowPayload flow, long now) {
            this.flow = flow;
            began = fresh = now;
        }
    }
    private static final List<Stream> streams = new ArrayList<>();
    private static ClientLevel level;
    private static final int LIMIT = 32, LIFE = 2 * RitualFlowPayload.REFRESH;

    private ClientGathering() {}

    static void clear() { streams.clear(); level = null; }

    static void accept(RitualFlowPayload flow) {
        var world = Minecraft.getInstance().level;
        if (level != world) clear();
        if (world == null) return;
        level = world;
        long now = ClientClock.now();
        for (int i = 0; i < streams.size(); i++) {
            var old = streams.get(i);
            if (old.flow.id() == flow.id()) {
                old.flow = flow;
                old.fresh = now;
                return;
            }
        }
        if (NearestFirst.room(streams, LIMIT, NearestFirst.distance(flow.page()), s -> NearestFirst.distance(s.flow.page())))
            streams.add(new Stream(flow, now));
    }

    /** Sample the animated arm before the shared player model is posed for the next player.
     * The alloy staff's inset is centred at (8, 13.2, 8) in item pixels. Use the held item's
     * third-person transform, including handedness, after the same grip as ItemInHandLayer. */
    public static void pose(AbstractClientPlayer player, PlayerModel<AbstractClientPlayer> model, float partial) {
        if (streams.isEmpty() || level != player.level()) return;
        for (var s : streams) {
            if (s.flow.source() != player.getId()) continue;
            var hand = Channels.holding(player, CastingType.STAFF);
            if (hand == null || Channels.of(player).way() != CastingType.STAFF) return;
            var side = CastingGestures.arm(player, CastingType.STAFF);
            boolean left = side == HumanoidArm.LEFT;
            var stack = new PoseStack();
            stack.mulPose(Axis.YP.rotationDegrees(180 - Mth.rotLerp(partial, player.yBodyRotO, player.yBodyRot)));
            float scale = .9375F * player.getScale();
            stack.scale(-scale, -scale, scale);
            stack.translate(0, -1.501, 0);
            model.translateToHand(side, stack);
            stack.mulPose(Axis.XP.rotationDegrees(-90));
            stack.mulPose(Axis.YP.rotationDegrees(180));
            stack.translate((left ? -1 : 1) / 16.0, .125, -.625);
            var item = Minecraft.getInstance().getItemRenderer().getModel(player.getItemInHand(hand), level, player, player.getId());
            var view = left ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
            item.applyTransform(view, stack, left);
            var tip = stack.last().pose().transformPosition(new Vector3f(0, 5.2F / 16, 0));
            s.head = player.getPosition(partial).add(new Vec3(tip));
            s.posed = ClientClock.now();
        }
    }

    private static Vec3 source(Stream s) {
        var flow = s.flow;
        var hand = s.head != null && ClientClock.now() - s.posed <= 1 ? s.head
                : ClientCasts.handOf(flow.source(), flow.page().subtract(flow.from()));
        return hand != null && hand.distanceToSqr(flow.from()) <= 16 ? hand : flow.from();
    }

    static void tick(Minecraft client) {
        if (level != client.level) { clear(); return; }
        long now = ClientClock.now();
        streams.removeIf(s -> now - s.fresh >= LIFE);
        if (streams.isEmpty() || ClientDrawnEffects.available()) return;
        var settings = ClientPresentationRuntime.accessibility();
        if (settings.effectiveParticleDensity() <= 0) return;
        boolean still = settings.reducedMotion() || settings.photosensitive() || settings.quality() == PresentationQuality.MINIMAL;
        int budget = 64;
        for (var s : streams) {
            var flow = s.flow;
            if ((now + flow.id()) % RitualFlowPayload.REFRESH != 0) continue;
            var from = source(s);
            double length = from.distanceTo(flow.page());
            if (length < .1) continue;
            int count = (int) Math.clamp(Math.ceil(length * LinkForms.streamWidth(flow.flow())
                    * settings.effectiveParticleDensity() * 5), 1, still ? 3 : 18);
            double shift = still ? 0 : (now - s.began) * LinkForms.streamSpeed(flow.flow()) / 20 * count / length % 1;
            for (int i = 0; i <= count; i++) {
                if (budget-- <= 0) return;
                var at = i == 0 ? from : from.lerp(flow.page(), (i - 1 + shift + .5) % count / count);
                ClientPresentationRuntime.strand(client, at, i == 0 && flow.stock() > 0 && !still);
            }
        }
    }

    static void collect(List<Shown> shown, Vec3 eye, double partial) {
        if (streams.isEmpty() || level != Minecraft.getInstance().level) return;
        var settings = ClientPresentationRuntime.accessibility();
        boolean still = settings.reducedMotion() || settings.photosensitive();
        var ink = CastForms.ink(PresentationElement.ARCANE, SettledImpactPayload.Medium.AIR);
        for (var s : streams) {
            var flow = s.flow;
            double now = ClientClock.now() + partial;
            double fade = Math.clamp((LIFE - (now - s.fresh)) / RitualFlowPayload.REFRESH, 0, 1);
            double brightness = fade * (settings.photosensitive() ? .4 : 1);
            var from = source(s);
            var axis = flow.page().subtract(from);
            if (axis.lengthSqr() < .01) continue;
            double t = still ? 0 : (now - s.began) / 20;
            shown.add(Shown.along(eye, from, flow.page(), 1, (out, detail) ->
                    LinkForms.gather(out.at(from.subtract(eye), ink, brightness, still ? 0 : detail),
                            axis, flow.flow(), flow.stock(), t, still)));
        }
    }
}
