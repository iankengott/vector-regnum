package vectorregnum.core.circle;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntUnaryOperator;

/**
 * A complete circle drawn inside one position of another. Opened out, the two make exactly the
 * program they would make written on one ring, so nesting neither adds nor hides any work.
 */
public final class NestedCircle {
    public static final String TYPE = "VM_CIRCLE";
    /** Every stroke on the page counts, however deep it is drawn. A flat page can hold this many. */
    public static final int MAX_STROKES = 1_024;
    /** Smallest position that can still be drawn, as a share of the page radius. Provisional. */
    public static final double FINEST_STROKE = 1.0 / 256;

    private NestedCircle() { }

    /** The circle drawn at this position, or null for an ordinary sigil. */
    public static MagicCircle in(PlacedSigil sigil) {
        return sigil.parameters().size() == 1
                && sigil.parameters().getFirst() instanceof CircleValue.DesignValue design ? design.circle() : null;
    }

    public static boolean nests(MagicCircle circle) { return nests(circle.sigils()); }

    private static boolean nests(List<PlacedSigil> sigils) {
        return sigils.stream().anyMatch(sigil -> sigil.type().equals(TYPE) || in(sigil) != null);
    }

    public static int strokes(MagicCircle circle) { return strokes(circle.sigils()); }

    private static int strokes(List<PlacedSigil> sigils) {
        long total = 0;
        for (var sigil : sigils) {
            var inner = in(sigil);
            total += 1 + (inner == null ? 0 : strokes(inner));
        }
        return (int) Math.min(total, Integer.MAX_VALUE);
    }

    /** Room at one position: the gap to the next ring or the next slot, whichever is tighter. */
    static double room(int rings, int slots, int ring) {
        double radius = 1 - (double) ring / rings;
        return Math.min(1.0 / rings, 2 * Math.PI * radius / slots);
    }

    /** The tightest occupied position anywhere on the page, as a share of the page radius. */
    public static double finest(MagicCircle circle) {
        return finest(circle.ringCount(), circle.slotsPerRing(), circle.sigils());
    }

    private static double finest(int rings, int slots, List<PlacedSigil> sigils) {
        double finest = 1;
        for (var sigil : sigils) {
            double room = room(rings, slots, sigil.coordinate().ring());
            var inner = in(sigil);
            finest = Math.min(finest, inner == null ? room : room / 2 * finest(inner));
        }
        return finest;
    }

    static void requireRoom(int rings, int slots, List<PlacedSigil> sigils) {
        if (sigils.stream().noneMatch(sigil -> sigil.parameters().stream().anyMatch(CircleValue.DesignValue.class::isInstance))) return;
        for (var sigil : sigils) {
            if (!sigil.type().equals(TYPE) && sigil.parameters().stream().anyMatch(CircleValue.DesignValue.class::isInstance)) {
                throw new IllegalArgumentException("only a nested circle can hold a design");
            }
        }
        if (strokes(sigils) > MAX_STROKES) {
            throw new IllegalArgumentException("This page would need more than " + MAX_STROKES + " strokes. Split the spell over more pages.");
        }
        if (finest(rings, slots, sigils) < FINEST_STROKE) {
            throw new IllegalArgumentException("The strokes inside would be too fine to draw. Nest fewer levels or split the spell over more pages.");
        }
    }

    /** One program in execution order. {@code start[i]} is where the page's own position i begins. */
    record Opened(List<PlacedSigil> order, int[] start) { }

    static final class Fault extends RuntimeException {
        final String code;
        final CircleCoordinate at;

        Fault(String code, String message, CircleCoordinate at) {
            super(message, null, false, false);
            this.code = code;
            this.at = at;
        }
    }

    static Opened open(MagicCircle circle) {
        var own = circle.executionOrder();
        var start = new int[own.size() + 1];
        if (!nests(circle)) {
            for (int i = 0; i < start.length; i++) start[i] = i;
            return new Opened(own, start);
        }
        var inside = new ArrayList<List<PlacedSigil>>();
        for (int i = 0; i < own.size(); i++) {
            var sigil = own.get(i);
            List<PlacedSigil> steps = null;
            if (sigil.type().equals(TYPE)) {
                var design = in(sigil);
                if (design == null) throw new Fault("EMPTY_NESTED_CIRCLE",
                        "Hold a spellbook or scroll, then place Nested Circle to draw its design here", sigil.coordinate());
                try {
                    steps = open(design).order();
                } catch (Fault fault) {
                    throw new Fault(fault.code, "Inside " + design.name() + ": " + fault.getMessage(), sigil.coordinate());
                }
                if (steps.isEmpty() || !steps.getLast().type().equals("EXECUTE")) throw new Fault("UNFINISHED_NESTED_CIRCLE",
                        design.name() + " must be a complete circle that ends with EXECUTE", sigil.coordinate());
            }
            inside.add(steps);
            // The inner EXECUTE hands control back to the page around it, so it is not a step of its own.
            start[i + 1] = start[i] + (steps == null ? 1 : steps.size() - 1);
        }
        var order = new ArrayList<PlacedSigil>(start[own.size()]);
        for (int i = 0; i < own.size(); i++) {
            var sigil = own.get(i);
            var steps = inside.get(i);
            if (steps == null) {
                order.add(moved(sigil, sigil.coordinate(), own.size(), at -> start[at], null, order.size()));
                continue;
            }
            int from = start[i];
            var labels = new HashMap<String, String>();
            for (var step : steps.subList(0, steps.size() - 1)) {
                order.add(moved(step, sigil.coordinate(), steps.size(), at -> from + at, labels, order.size()));
            }
        }
        return new Opened(List.copyOf(order), start);
    }

    /**
     * Point a jump at the same sigil it was drawn to, wherever that now sits. Loop and branch labels
     * inside a nested circle belong to that copy, so one component can be drawn twice. Variables are
     * shared across the whole page.
     */
    private static PlacedSigil moved(PlacedSigil sigil, CircleCoordinate at, int size, IntUnaryOperator place,
            Map<String, String> labels, int position) {
        int label = -1, first = -1, last = -1;
        switch (sigil.type()) {
            case "VM_JUMP", "VM_JUMP_IF_FALSE", "VM_LOOP" -> first = last = 0;
            case "VM_ITERATOR_BEGIN", "VM_ITERATOR_NEXT" -> { label = 0; first = last = 1; }
            case "VM_FORK" -> { label = 0; first = 1; last = 2; }
            case "VM_CANCEL_BRANCH" -> label = 0;
            default -> { }
        }
        if (label < 0 && first < 0) return new PlacedSigil(at, sigil.type(), sigil.parameters());
        var values = new ArrayList<>(sigil.parameters());
        if (labels != null && label >= 0 && label < values.size() && values.get(label) instanceof CircleValue.TextValue name) {
            values.set(label, CircleValue.text(labels.computeIfAbsent(name.value(), ignored -> "mark_" + position)));
        }
        for (int i = first; first >= 0 && i <= last && i < values.size(); i++) {
            if (!(values.get(i) instanceof CircleValue.NumberValue number)) continue;
            double target = number.value().doubleValue();
            if (target != Math.rint(target) || target < 0 || target >= size) throw new Fault("TARGET_OUT_OF_RANGE",
                    sigil.type() + " must point to a sigil of its own circle", at);
            values.set(i, CircleValue.number(place.applyAsInt((int) target)));
        }
        return new PlacedSigil(at, sigil.type(), values);
    }
}
