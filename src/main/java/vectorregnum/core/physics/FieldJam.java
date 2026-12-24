package vectorregnum.core.physics;

import java.util.ArrayList;
import java.util.List;
import vectorregnum.core.vm2.Vector3;

/**
 * Pushes that travel through mana, met by mana moving the other way. A field takes away at most the push
 * that is there, so it can hold a body still but never move it. Whatever it takes away it pays for.
 */
public final class FieldJam {
    private FieldJam() {}

    /**
     * One pushed body. {@code push} is the momentum its own fields would give it this tick, and
     * {@code flows} holds what each other field would give a body in the same place, zero where it has no say.
     */
    public record Body(Vector3 push, Vector3 velocity, double mass, List<Vector3> flows) {
        public Body {
            flows = List.copyOf(flows);
            if (!(mass > 0) || !Double.isFinite(push.length()) || !Double.isFinite(velocity.length()))
                throw new IllegalArgumentException("Invalid pushed body");
        }
    }

    /** Share of each body's push that arrives, and the work each field spent. */
    public record Result(List<Double> kept, List<Double> spent) {
        public Result { kept = List.copyOf(kept); spent = List.copyOf(spent); }
    }

    /** All bodies settle from the same instant, so the order of fields and bodies does not matter. */
    public static Result settle(List<Body> bodies, List<Double> budgets) {
        int fields = budgets.size();
        double[][] along = new double[bodies.size()][fields];
        double[] rate = new double[bodies.size()], wanted = new double[fields], spent = new double[fields];
        for (int b = 0; b < bodies.size(); b++) {
            var body = bodies.get(b);
            if (body.flows.size() != fields) throw new IllegalArgumentException("Every field needs one flow per body");
            double size = body.push.length();
            if (size < 1e-12) continue;
            var way = body.push.scaled(1 / size);
            // Never less than the work the push would have done, so stopping a push is no cheaper than making it.
            rate[b] = 32 * Math.max(0, dot(body.velocity, way)) + 32 * size / body.mass;
            for (int f = 0; f < fields; f++) {
                along[b][f] = dot(body.flows.get(f), way);
                wanted[f] += Math.abs(along[b][f]) * rate[b];
            }
        }
        var kept = new ArrayList<Double>(bodies.size());
        for (int b = 0; b < bodies.size(); b++) {
            double size = bodies.get(b).push.length(), against = 0, with = 0;
            for (int f = 0; f < fields; f++) {
                if (wanted[f] > budgets.get(f)) along[b][f] *= Math.max(0, budgets.get(f)) / wanted[f];
                if (along[b][f] < 0) against -= along[b][f];
                else with += along[b][f];
            }
            // A field that agrees with the push only holds off the ones against it. It adds nothing of its own.
            double held = Math.min(against, with), stopped = Math.min(size, against - held);
            kept.add(size < 1e-12 ? 1 : 1 - stopped / size);
            for (int f = 0; f < fields; f++) {
                if (along[b][f] < 0) spent[f] += rate[b] * -along[b][f] * (held + stopped) / against;
                else if (along[b][f] > 0) spent[f] += rate[b] * along[b][f] * held / with;
            }
        }
        var bill = new ArrayList<Double>(fields);
        for (double work : spent) bill.add(work);
        return new Result(kept, bill);
    }

    private static double dot(Vector3 a, Vector3 b) { return a.x() * b.x() + a.y() * b.y() + a.z() * b.z(); }
}
