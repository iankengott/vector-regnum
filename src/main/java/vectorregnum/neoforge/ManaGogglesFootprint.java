package vectorregnum.neoforge;

import java.util.List;
import java.util.Objects;
import java.util.function.BiFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.physics.AmbientManaField.Scale;

/** Fixed world-axis lattice layouts. The gaze restricts visibility, never rotates transmitted coordinates. */
public final class ManaGogglesFootprint {
    public static final int MAX_CELLS = 147;

    private static final Shape REGIONAL = new Shape(7, 3, 8, 4);
    private static final Shape FORWARD = new Shape(5, 3, 3, 2);
    private static final Shape FOCAL = new Shape(5, 5, 1, 1);
    private static final double MIDDLE_COS = StrictMath.cos(StrictMath.toRadians(63));
    private static final double FINE_COS = StrictMath.cos(StrictMath.toRadians(34));
    private static final List<BlockPos> COARSE_OFFSETS = List.of(BlockPos.ZERO,
            new BlockPos(0,0,-2), new BlockPos(2,0,0), new BlockPos(0,0,2), new BlockPos(-2,0,0));

    private ManaGogglesFootprint() {}

    public record Shape(int side, int layers, int horizontalStep, int verticalStep) {
        public Shape {
            if (side < 1 || side > 7 || layers < 1 || layers > 5 || side % 2 == 0 || layers % 2 == 0
                    || horizontalStep < 1 || horizontalStep > 8 || verticalStep < 1 || verticalStep > 4
                    || side * side * layers > MAX_CELLS) throw new IllegalArgumentException("invalid mana footprint");
        }

        public int size() { return side * side * layers; }
        public int centerIndex() { return size() / 2; }

        /** y outer, then z, with x fastest. Positions name actual block centers, not rays. */
        public BlockPos position(BlockPos center, int index) {
            Objects.requireNonNull(center);
            if (index < 0 || index >= size()) throw new IndexOutOfBoundsException(index);
            return center.offset((index % side - side / 2) * horizontalStep,
                    (index / (side * side) - layers / 2) * verticalStep,
                    (index / side % side - side / 2) * horizontalStep);
        }

        public boolean contains(BlockPos center, BlockPos cell) {
            if (center == null || cell == null) return false;
            long x = (long) cell.getX() - center.getX();
            long y = (long) cell.getY() - center.getY();
            long z = (long) cell.getZ() - center.getZ();
            return Math.abs(x) <= (side / 2) * horizontalStep
                    && Math.abs(y) <= (layers / 2) * verticalStep
                    && Math.abs(z) <= (side / 2) * horizontalStep
                    && x % horizontalStep == 0 && y % verticalStep == 0 && z % horizontalStep == 0;
        }
    }

    public static Shape shape(Scale scale) {
        return switch (scale) { case COARSE -> REGIONAL; case MIDDLE -> FORWARD; case FINE -> FOCAL; };
    }

    public static double focalDistance(Scale scale) {
        return switch (scale) { case COARSE -> 0; case MIDDLE -> 2.5; case FINE -> 4; };
    }

    record GoggleRay(boolean available, Vec3 hit) {
        static final GoggleRay UNKNOWN = new GoggleRay(false,null);
        static final GoggleRay CLEAR = new GoggleRay(true,null);
    }

    /** Quarter-block bounded prefix; callers supply real permission/collider results. */
    static Vec3 focalPrefix(Scale scale, Vec3 eye, Vec3 look, BiFunction<Vec3,Vec3,GoggleRay> trace) {
        double range = focalDistance(scale);
        Vec3 last = eye;
        int steps = (int) Math.ceil(range * 4);
        for (int part = 1; part <= steps; part++) {
            Vec3 next = eye.add(look.scale(range * part / steps));
            var segment = trace.apply(last,next);
            if (!segment.available) break;
            if (segment.hit != null) {
                double distance = segment.hit.subtract(eye).dot(look);
                last = eye.add(look.scale(Math.clamp(distance - .015,0,range)));
                break;
            }
            last = next;
        }
        return last;
    }

    /** Equal-weight near-neighbor regional stencil: center plus the four horizontal compass offsets. */
    public static List<BlockPos> coarseOffsets() { return COARSE_OFFSETS; }

    /** Shape admission only. World authorization and actual blockage are separate. */
    public static boolean coneAllows(Scale scale, Vec3 eye, Vec3 direction, Vec3 cellCenter) {
        if (scale == null || eye == null || cellCenter == null) return false;
        Vec3 delta = cellCenter.subtract(eye);
        double distance = delta.lengthSqr();
        if (!Double.isFinite(distance)) return false;
        if (scale == Scale.COARSE) return true;
        double aimSqr = direction == null ? 0 : direction.lengthSqr();
        if (!Double.isFinite(aimSqr) || aimSqr < 1.0e-8) return false;
        double range = scale == Scale.FINE ? 7 : 12;
        if (distance < 1.0e-8 || distance > range * range) return false;
        double cosine = delta.dot(direction) / Math.sqrt(distance * aimSqr);
        return cosine >= (scale == Scale.FINE ? FINE_COS : MIDDLE_COS);
    }
}
