package vectorregnum.neoforge.presentation;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Whoever jumps is at the far end at once. The game would slide them there over three ticks, through everything in
 * between, so the client puts them down as soon as it hears where they are.
 */
final class ClientJumps {
    /** The new place follows the news of the jump within a few ticks. */
    private static final int PATIENCE = 10, MOST = 32;
    /** How far they may have walked on by then. */
    private static final double NEAR = 3;

    private record Jump(int entity, Vec3 to, long until) {}

    private static final List<Jump> JUMPS = new ArrayList<>();
    private static ClientLevel level;

    private ClientJumps() {}

    static void clear() {
        JUMPS.clear();
        level = null;
    }

    static void start(SpellLinkPayload sent) {
        if (sent.kind() != SpellLinkPayload.Kind.JUMP) return;
        var now = Minecraft.getInstance().level;
        if (now != level) clear();
        level = now;
        var end = sent.ends().getFirst();
        if (level == null || JUMPS.size() >= MOST) return;
        JUMPS.removeIf(old -> old.entity == end.entity());
        JUMPS.add(new Jump(end.entity(), end.at(), ClientClock.now() + PATIENCE));
    }

    static void tick(Minecraft client) {
        if (client.level != level) { clear(); return; }
        // Your own body is moved by the server at once.
        JUMPS.removeIf(jump -> ClientClock.now() > jump.until || !(level.getEntity(jump.entity) instanceof LivingEntity body)
                || body == client.player || landed(body, jump.to));
    }

    private static boolean landed(LivingEntity body, Vec3 to) {
        var target = new Vec3(body.lerpTargetX(), body.lerpTargetY(), body.lerpTargetZ());
        if (target.distanceToSqr(to) > NEAR * NEAR) return false;
        body.setPos(target);
        body.setOldPosAndRot();
        // The slide has moved their legs too.
        body.walkAnimation.setSpeed(0);
        return true;
    }
}
