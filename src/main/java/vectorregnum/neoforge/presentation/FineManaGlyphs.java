package vectorregnum.neoforge.presentation;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import vectorregnum.neoforge.ManaGogglesSight;

/** Fine-only static needles, each wholly inside one genuinely sampled block. */
final class FineManaGlyphs {
    static final int MAX_CANDIDATES = 14;
    static final int MAX_GLYPHS = 9;
    static final int MAX_QUADS_PER_GLYPH = 12;
    private static final double MIN_FLOW = .018; // Same near-neutral floor as the existing trace.
    private static final double EYE_CLEARANCE = .76;
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final Vec3 EAST = new Vec3(1, 0, 0);

    private FineManaGlyphs() { }

    record Needle(int index, BlockPos voxel, Vec3 center, Vec3 tail, Vec3 shoulder, Vec3 tip,
                  List<Vec3> spokes, double length, double density, double strength, double shaft,
                  double head) {
        Needle { spokes = List.copyOf(spokes); }

        Vec3 stem(int edge, boolean front) {
            return (front ? shoulder : tail).add(spokes.get(edge).scale(shaft * (front ? 1 : .52)));
        }

        Vec3 fin(int edge) {
            return shoulder.add(spokes.get(edge).scale(head));
        }
    }

    static int drawCap(double density, boolean soft) {
        return soft ? 5 : density < .7 ? 6 : MAX_GLYPHS;
    }

    static List<Needle> candidates(ManaGogglesSight.Snapshot frame, Vec3 eye, Vec3 aim) {
        if (frame.clear() || frame.mode() != ManaGogglesSight.Mode.FINE) return List.of();
        var fine = AmbientManaFlowGrid.Fidelity.FINE;
        if (!fine.sameGaze(frame.look(), aim)) return List.of();
        Vec3 focus = Vec3.atCenterOf(frame.origin());
        var indices = new ArrayList<Integer>();
        for (int i = 0; i < frame.cells().size(); i++) {
            var sample = frame.cells().get(i);
            if (!sample.visible() || sample.flow().lengthSqr() < MIN_FLOW * MIN_FLOW) continue;
            Vec3 center = Vec3.atCenterOf(frame.position(i));
            if (eligible(fine, eye, aim, frame.look(), center)) indices.add(i);
        }
        indices.sort(Comparator.comparingDouble((Integer i) -> Vec3.atCenterOf(frame.position(i)).distanceToSqr(focus))
                .thenComparingDouble(i -> Vec3.atCenterOf(frame.position(i)).distanceToSqr(eye))
                .thenComparingInt(Integer::intValue));

        var result = new ArrayList<Needle>();
        for (int i : indices) {
            var sample = frame.cells().get(i);
            BlockPos voxel = frame.position(i);
            Vec3 center = Vec3.atCenterOf(voxel);
            double strength = Math.min(1, sample.flow().length());
            double scale = Math.sqrt(strength);
            Vec3 direction = sample.flow().normalize();
            Vec3 right = direction.cross(Math.abs(direction.y) < .92 ? UP : EAST).normalize();
            Vec3 up = right.cross(direction);
            double length = .24 + .38 * scale;
            var needle = new Needle(i, voxel, center, center.subtract(direction.scale(.48 * length)),
                    center.add(direction.scale(.15 * length)), center.add(direction.scale(.52 * length)),
                    List.of(right, up, right.scale(-1), up.scale(-1)), length, sample.density(), strength,
                    .025 + .018 * scale, .091 + .048 * scale);
            if (!eligible(fine, eye, aim, frame.look(), needle.tail())
                    || !eligible(fine, eye, aim, frame.look(), needle.tip())) continue;
            boolean authorized = true;
            for (int edge = 0; edge < 4; edge++) {
                // The whole convex dart fits in this one authorized voxel and
                // both current and measured cones, including every body vertex.
                if (!eligible(fine, eye, aim, frame.look(), needle.stem(edge, false))
                        || !eligible(fine, eye, aim, frame.look(), needle.stem(edge, true))
                        || !eligible(fine, eye, aim, frame.look(), needle.fin(edge))) {
                    authorized = false;
                    break;
                }
            }
            if (authorized) {
                result.add(needle);
                if (result.size() >= MAX_CANDIDATES) break;
            }
        }
        return List.copyOf(result);
    }

    private static boolean eligible(AmbientManaFlowGrid.Fidelity fidelity, Vec3 eye, Vec3 aim, Vec3 sampledLook,
            Vec3 point) {
        return eye.distanceToSqr(point) > EYE_CLEARANCE * EYE_CLEARANCE
                && fidelity.supports(eye, aim, point) && fidelity.supports(eye, sampledLook, point);
    }
}
