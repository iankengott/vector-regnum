package vectorregnum.neoforge.presentation;

import java.util.Collection;
import java.util.function.Consumer;
import java.util.function.ToDoubleFunction;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/** What a client can show at once is limited. When it is too much, the farthest goes, so a crowd never hides what is close. */
final class NearestFirst {
    private NearestFirst() { }

    /**
     * Makes room for one more. Of equally far ones the oldest goes. Returns false when everything held is
     * closer than the new one, which is then left out.
     */
    static <T> boolean room(Collection<T> held, int limit, double distance, ToDoubleFunction<T> distanceOf, Consumer<T> dropped) {
        while (held.size() >= limit) {
            T farthest = null;
            double most = -1;
            for (T one : held) {
                double here = distanceOf.applyAsDouble(one);
                if (here > most) {
                    most = here;
                    farthest = one;
                }
            }
            if (farthest == null || most < distance) return false;
            for (var iterator = held.iterator(); iterator.hasNext();) if (iterator.next() == farthest) {
                iterator.remove();
                break;
            }
            dropped.accept(farthest);
        }
        return true;
    }

    static <T> boolean room(Collection<T> held, int limit, double distance, ToDoubleFunction<T> distanceOf) {
        return room(held, limit, distance, distanceOf, gone -> { });
    }

    /** Squared distance from where the player looks. */
    static double distance(Vec3 point) {
        return Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceToSqr(point);
    }
}
