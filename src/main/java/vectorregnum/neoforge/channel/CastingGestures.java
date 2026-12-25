package vectorregnum.neoforge.channel;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import vectorregnum.core.casting.CastingType;
import vectorregnum.neoforge.presentation.CastStagePayload;
import vectorregnum.neoforge.presentation.ClientClock;
import vectorregnum.neoforge.presentation.ClientPresentationRuntime;

/**
 * How a caster moves while a spell gathers and leaves, in both views and with or without Veil. The timing is that
 * of the real wind-up, so whoever takes longer to cast is seen to take longer.
 */
public final class CastingGestures {
    private static final int MOST = 64, LINGERS = 6, LOWERS = 8, LOST = 100;
    private static final Map<UUID, Gesture> GESTURES = new HashMap<>();
    /** Where an empty right hand rests in front of the camera, the way its arm points and how far a snap rolls it. */
    private static final Vector3f PALM = new Vector3f(.735F, -.479F, -1.138F), ALONG = new Vector3f(.333F, .470F, -.818F).normalize();
    private static final float ROLL = 95 * Mth.DEG_TO_RAD;

    private static final class Gesture {
        long id, began, ended = -1;
        int ticks;
        float power;
        boolean snapped;
    }

    /**
     * @param up how far the arm is raised, 0..1
     * @param flick the snap itself, a short 0..1..0
     * @param struck how far the middle finger has slapped into the palm, 0..1
     * @param point how far the finger already points after the snap
     * @param push the moment the spell leaves, 0..1..0
     */
    record Pose(CastingType type, HumanoidArm arm, float up, float flick, float struck, float point, float push, float time, float power) {}

    private CastingGestures() {}

    public static void stage(CastStagePayload stage) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        long now = ClientClock.now();
        switch (stage.stage()) {
            case WIND_UP -> {
                var held = GESTURES.get(stage.caster());
                if (held == null && GESTURES.size() >= MOST) return;
                if (held == null || held.id != stage.instanceId()) {
                    held = new Gesture();
                    held.id = stage.instanceId();
                    held.began = now - stage.age();
                    held.snapped = stage.age() > 0;
                    GESTURES.put(stage.caster(), held);
                }
                held.ticks = Math.max(1, stage.ticks());
                held.power = stage.power();
            }
            case RELEASED, RETURNED, BROKEN -> {
                var held = GESTURES.get(stage.caster());
                if (held != null && held.id == stage.instanceId() && held.ended < 0) held.ended = now;
            }
            default -> {}
        }
    }

    /** Ticks into the wind-up at which the fingers snap. */
    public static double snap(int ticks) { return Math.min(5, ticks * .4); }

    /** The arm that casts: the one that holds what is needed, or else a free one. */
    public static HumanoidArm arm(LivingEntity caster, CastingType type) {
        var hand = type.needsItem() ? Channels.holding(caster, type)
                : caster.getMainHandItem().isEmpty() || !caster.getOffhandItem().isEmpty() ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        return hand == InteractionHand.OFF_HAND ? caster.getMainArm().getOpposite() : caster.getMainArm();
    }

    private static float smooth(double x) { float t = (float) Math.clamp(x, 0, 1); return t * t * (3 - 2 * t); }
    private static float bump(double x) { return x <= 0 || x >= 1 ? 0 : (float) Math.sin(Math.PI * x); }

    private static Pose pose(Player caster, float partial) {
        var held = GESTURES.get(caster.getUUID());
        if (held == null) return null;
        double t = ClientClock.now() - held.began + partial, after = held.ended < 0 ? 0 : ClientClock.now() - held.ended + partial;
        if (t < 0) return null;
        var type = Channels.of(caster).way();
        double snap = snap(held.ticks);
        float up = smooth(t / Math.min(5, held.ticks * .5)) * (1 - smooth((after - LINGERS) / LOWERS));
        boolean still = ClientPresentationRuntime.accessibility().reducedMotion();
        return new Pose(type, arm(caster, type), up, still ? 0 : bump((t - snap + 1) / 4), smooth((t - snap + .5) / 1.2), type == CastingType.FINGER ? smooth((t - snap - 1) / 3) : 0,
                still ? 0 : bump(after / 6), still ? 0 : (float) t, Math.min(1.5F, held.power));
    }

    /** How much mana passes through this arm right now, 0..1. */
    static float flow(Player caster, HumanoidArm arm, float partial) {
        var pose = GESTURES.isEmpty() ? null : pose(caster, partial);
        return pose == null || pose.arm != arm ? 0 : pose.up * Math.min(1, pose.power);
    }

    /** Called at the end of the model's own animation, so clothes and sleeves follow. */
    public static void thirdPerson(HumanoidModel<?> model, LivingEntity entity) {
        if (!(entity instanceof Player caster) || !caster.level().isClientSide) return;
        var client = Minecraft.getInstance();
        var pose = GESTURES.isEmpty() ? null : pose(caster, client.getTimer().getGameTimeDeltaPartialTick(false));
        if (model instanceof PlayerModel<?> player) Fingers.pose(player, caster, pose);
        // The arm in front of the camera is moved below.
        if (caster == client.player && client.options.getCameraType().isFirstPerson()) return;
        if (pose == null || pose.up <= 0) return;
        ModelPart part = pose.arm == HumanoidArm.RIGHT ? model.rightArm : model.leftArm;
        float side = pose.arm == HumanoidArm.RIGHT ? 1 : -1, pitch = model.head.xRot, yaw = model.head.yRot;
        float ahead = -Mth.HALF_PI + pitch, strain = Mth.sin(pose.time * 1.9F) * .025F * pose.power;
        float x, y, z;
        switch (pose.type) {
            case HAND -> { x = ahead + strain - .12F * pose.push; y = yaw - .08F * side; z = 0; }
            case FINGER -> {
                x = Mth.lerp(pose.point, -2.0F - .35F * pose.flick, ahead);
                y = Mth.lerp(pose.point, -.55F * side, yaw - .05F * side);
                z = Mth.lerp(pose.point, (.15F + .45F * pose.flick) * side, 0);
            }
            case ORB -> { x = -2.05F + .4F * pitch + .04F * Mth.sin(pose.time * .2F) + .3F * pose.push; y = -.12F * side + .5F * yaw; z = 0; }
            default -> { x = -.95F + .5F * pitch - .45F * pose.push + strain * .5F; y = .6F * yaw + .06F * Mth.sin(pose.time * .25F); z = .1F * side * (1 - pose.push); }
        }
        part.xRot = Mth.lerp(pose.up, part.xRot, x);
        part.yRot = Mth.lerp(pose.up, part.yRot, y);
        part.zRot = Mth.lerp(pose.up, part.zRot, z);
        if (pose.type == CastingType.HAND) part.z -= 1.5F * pose.push * pose.up;
    }

    /** Moves the hand in front of the camera. Returns whether it is the hand that casts. */
    public static boolean firstPerson(Player caster, InteractionHand hand, PoseStack stack, float partial) {
        var pose = GESTURES.isEmpty() ? null : pose(caster, partial);
        var arm = hand == InteractionHand.MAIN_HAND ? caster.getMainArm() : caster.getMainArm().getOpposite();
        if (pose == null || pose.up <= 0 || pose.arm != arm) return false;
        float side = arm == HumanoidArm.RIGHT ? 1 : -1, up = pose.up, strain = Mth.sin(pose.time * 1.9F) * .006F * pose.power;
        switch (pose.type) {
            case HAND -> stack.translate(side * (-.16F * up + strain), .14F * up, (-.26F - .14F * pose.push) * up);
            case FINGER -> {
                float raised = up * (1 - pose.point), points = up * pose.point;
                stack.translate(side * (-.20F * raised - .24F * points), .20F * raised + .12F * points - .05F * pose.flick, -.04F * raised - .34F * points);
                stack.mulPose(Axis.ZP.rotationDegrees(side * (10 * raised - 16 * pose.flick * up)));
                stack.mulPose(Axis.XP.rotationDegrees(8 * raised - 14 * pose.flick * up));
                // A bare hand rolls about its own arm, so its caster sees the finger against the thumb and not the back of the hand.
                if (caster.getItemInHand(hand).isEmpty()) {
                    stack.translate(side * PALM.x, PALM.y, PALM.z);
                    stack.mulPose(new Quaternionf().rotationAxis(side * ROLL * raised, side * ALONG.x, ALONG.y, ALONG.z));
                    stack.translate(side * -PALM.x, -PALM.y, -PALM.z);
                }
            }
            case ORB -> stack.translate(side * -.20F * up, (.26F + .012F * Mth.sin(pose.time * .2F) - .06F * pose.push) * up, (-.10F - .12F * pose.push) * up);
            case STAFF -> {
                stack.translate(side * (-.10F * up + strain), .05F * up, (-.06F - .16F * pose.push) * up);
                stack.mulPose(Axis.XP.rotationDegrees(-(7 + 13 * pose.push) * up));
                stack.mulPose(Axis.ZP.rotationDegrees(side * 5 * up));
            }
        }
        return true;
    }

    /** Where mana gathers, in blocks: ahead, to the side of the casting arm and up from the feet in body heights. */
    public static Vec3 reach(CastingType type) {
        return switch (type) {
            case HAND -> new Vec3(.95, .38, .82);
            case FINGER -> new Vec3(.92, .30, .84);
            case ORB -> new Vec3(.34, .40, 1.12);
            case STAFF -> new Vec3(.85, .42, 1.04);
        };
    }

    /** The same in front of the camera: ahead, to the side and up. */
    public static Vec3 seen(CastingType type) {
        return switch (type) {
            case HAND -> new Vec3(2.1, .82, -.24);
            case FINGER -> new Vec3(2.1, .62, -.34);
            case ORB -> new Vec3(1.9, .80, -.12);
            case STAFF -> new Vec3(2.1, 1.27, .06);
        };
    }

    public static void tick(ClientTickEvent.Post event) {
        var client = Minecraft.getInstance();
        if (client.level == null) GESTURES.clear();
        if (GESTURES.isEmpty()) return;
        long now = ClientClock.now();
        GESTURES.entrySet().removeIf(entry -> {
            var held = entry.getValue();
            return held.ended >= 0 ? now - held.ended > LINGERS + LOWERS : now - held.began > held.ticks + LOST || now < held.began;
        });
        GESTURES.forEach((id, held) -> {
            if (held.snapped || now - held.began < snap(held.ticks)) return;
            held.snapped = true;
            var caster = client.level.getPlayerByUUID(id);
            if (caster == null || Channels.of(caster).way() != CastingType.FINGER) return;
            double loud = ClientPresentationRuntime.accessibility().audioIntensity();
            if (loud > 0) client.level.playLocalSound(caster.getX(), caster.getEyeY(), caster.getZ(), SoundEvents.BAMBOO_HIT, SoundSource.PLAYERS,
                    (float) (.9 * loud), 1.9F, false);
            var look = caster.getViewVector(1);
            var at = caster.getEyePosition().add(look.scale(.8)).add(look.cross(new Vec3(0, 1, 0)).scale(arm(caster, CastingType.FINGER) == HumanoidArm.RIGHT ? .35 : -.35)).subtract(0, .25, 0);
            ClientPresentationRuntime.spark(client, at);
        });
    }
}
