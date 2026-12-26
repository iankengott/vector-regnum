package vectorregnum.core.physics;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import vectorregnum.core.vm2.Vector3;

/** A single prepaid ray. World lookup must never load chunks or disclose protected cells. */
public final class Optics {
    public static final int MAX_ENERGY = 256, MAX_STEPS = 64, RANGE = 24;
    private static final double EPS = 1e-8;
    /** Mana in a block at which light gets through one block of it with 1/e left. Provisional. */
    public static final double MANA_DEPTH = 32;

    private Optics() {}

    public enum Material {
        AIR(1, 1, 4), WATER(4.0 / 3, 2, 4), ICE(1.31, 2, 4), GLASS(1.5, 2, 4),
        FILTERED_GLASS(1.5, 2, 3), MIRROR(0, 0, 0), OPAQUE(0, 0, 0), BLOCKED(0, 0, 0);

        private final double index;
        private final int entryCost, transmissionQuarters;

        Material(double index, int entryCost, int transmissionQuarters) {
            this.index = index;
            this.entryCost = entryCost;
            this.transmissionQuarters = transmissionQuarters;
        }

        private int transmitted(int units) {
            return Math.max(0, units - entryCost) * transmissionQuarters / 4;
        }
    }

    @FunctionalInterface
    public interface World {
        Material at(int x, int y, int z);

        /** Optional thin plate in an already-authorized air cell. No additional world reads. */
        default PanelContact panel(int x, int y, int z, Vector3 from, Vector3 to) { return null; }

        /** Loose mana in an already-authorized cell. */
        default double mana(int x, int y, int z) { return 0; }
    }

    /** Position along a positive-length segment, in [0,1). Glass panes act as straight-through plates. */
    public record PanelContact(double fraction, Material material) {
        public PanelContact {
            if (!(fraction >= 0 && fraction < 1)
                    || material != Material.GLASS && material != Material.FILTERED_GLASS)
                throw new IllegalArgumentException("Invalid optical plate contact");
        }
    }

    /**
     * First positive-length overlap with a closed axis-aligned box, as a segment fraction.
     * A single point is not a crossing; a ray along a face counts if it stays in contact,
     * so the seams of a pane assembled from multiple boxes cannot create artificial gaps.
     */
    public static double boxEntry(Vector3 from, Vector3 to, Vector3 min, Vector3 max) {
        if (from.equals(to)) return Double.POSITIVE_INFINITY;
        double enter = 0, exit = 1;
        double[] start = {from.x(), from.y(), from.z()};
        double[] end = {to.x(), to.y(), to.z()};
        double[] low = {min.x(), min.y(), min.z()};
        double[] high = {max.x(), max.y(), max.z()};
        for (int axis = 0; axis < 3; axis++) {
            double delta = end[axis] - start[axis];
            if (delta == 0) {
                if (start[axis] < low[axis] || start[axis] > high[axis]) return Double.POSITIVE_INFINITY;
                continue;
            }
            double near = (low[axis] - start[axis]) / delta;
            double far = (high[axis] - start[axis]) / delta;
            enter = Math.max(enter, Math.min(near, far));
            exit = Math.min(exit, Math.max(near, far));
            if (exit <= enter) return Double.POSITIVE_INFINITY;
        }
        return enter;
    }

    public enum Stop { RANGE, OPAQUE, BLOCKED, EXHAUSTED, LIMIT }

    public record Segment(Vector3 from, Vector3 to, int energy, Material material) {}

    public record Voxel(int x, int y, int z) {}

    /** Light that the loose mana in one cell took up. */
    public record Dimmed(Voxel at, int units) {}

    /**
     * The share of light that passes this much mana. Mana shines with the cube of its density, so each
     * unit of it with the square, and it takes up light by the same measure: a haze is clear and a ball is not.
     */
    public static double passing(double mana, double blocks) {
        return Math.exp(-blocks * mana * mana / (MANA_DEPTH * MANA_DEPTH));
    }

    /** The mana that would take up as much light as this mana together with something else that dims it by {@code more} a block. */
    public static double shaded(double mana, double more) { return more <= 0 ? mana : Math.sqrt(mana * mana + more * MANA_DEPTH * MANA_DEPTH); }

    /** x,y,z identify the last traversed voxel. The wall it met face on, if any, is {@code struck}.
     * A blocked origin has no segments; BLOCKED and LIMIT cannot deliver energy. */
    public record Trace(List<Segment> segments, int x, int y, int z, int remaining, int lost, Stop stop,
            Voxel struck, List<Dimmed> dimmed) {
        public Trace { segments = List.copyOf(segments); dimmed = List.copyOf(dimmed); }
        public Trace(List<Segment> segments, int x, int y, int z, int remaining, int lost, Stop stop) {
            this(segments, x, y, z, remaining, lost, stop, null, List.of());
        }
    }

    /**
     * The part of the light reaching an opaque surface that becomes heat in it. The rest scatters and is seen.
     * A black surface keeps nearly all of it and a white one none.
     */
    public static int absorbed(int units, int rgb) {
        double brightness = (.3 * (rgb >> 16 & 255) + .59 * (rgb >> 8 & 255) + .11 * (rgb & 255)) / 255;
        return (int) Math.floor(units * (1 - brightness) + EPS);
    }

    /**
     * Trace in absolute block coordinates. Air costs one unit, transmissive
     * materials apply their entry cost and transmission fraction, and reflections
     * cost three. No discarded energy is recovered. Range and crossing count
     * are independently bounded. Loose mana on the way takes up light too.
     */
    public static Trace trace(Vector3 origin, Vector3 direction, int energy, World world) {
        if (energy < 1 || energy > MAX_ENERGY || !(direction.length() > 1e-12)
                || !Double.isFinite(direction.length())) throw new IllegalArgumentException("Invalid optical input");
        var segments = new ArrayList<Segment>();
        Vector3 p = origin, d = direction.normalized();
        int x = cell(p.x()), y = cell(p.y()), z = cell(p.z());
        Material medium = Objects.requireNonNull(world.at(x, y, z));
        if (medium.index == 0)
            return new Trace(segments, x, y, z, 0, energy, medium == Material.BLOCKED ? Stop.BLOCKED : Stop.OPAQUE);

        int left = energy;
        double distance = RANGE;
        boolean paidAirEntry = false;
        Stop stop = Stop.LIMIT;
        Voxel struck = null;
        var dimmed = new ArrayList<Dimmed>();
        double dim = 0;
        for (int i = 0; i < MAX_STEPS; i++) {
            double tx = crossing(p.x(), d.x(), x);
            double ty = crossing(p.y(), d.y(), y);
            double tz = crossing(p.z(), d.z(), z);
            double t = Math.min(tx, Math.min(ty, tz));
            double travel = Math.min(distance, t);
            Vector3 end = p.plus(d.scaled(travel));
            if (travel > 0) {
                var panel = medium == Material.AIR ? world.panel(x, y, z, p, end) : null;
                if (panel != null) {
                    var contact = p.plus(d.scaled(travel * panel.fraction));
                    if (panel.fraction > 0) segments.add(new Segment(p, contact, left, medium));
                    // Count the already paid air entry toward the glass fee. An origin
                    // or same-cell return has no prepaid air entry for this transit.
                    int fee = panel.material.entryCost - (paidAirEntry ? Material.AIR.entryCost : 0);
                    left = Math.max(0, left - fee) * panel.material.transmissionQuarters / 4;
                    if (left == 0) { stop = Stop.EXHAUSTED; break; }
                    p = contact;
                }
                segments.add(new Segment(p, end, left, medium));
            }
            double mana = travel > 0 ? world.mana(x, y, z) : 0;
            if (mana > 0) {
                // Parts of a unit add up along the way, so a long haze counts and a trace of one does not.
                dim += (left - dim) * (1 - passing(mana, travel));
                int taken = Math.min(left, (int) (dim + EPS));
                dim = Math.max(0, dim - taken);
                left -= taken;
                if (taken > 0) dimmed.add(new Dimmed(new Voxel(x, y, z), taken));
                if (left == 0) { stop = Stop.EXHAUSTED; break; }
            }
            if (t >= distance) { stop = Stop.RANGE; break; }
            p = end;
            distance -= travel;

            // An edge or corner is not a gap between two solid cells. Check
            // every touched side voxel first, then resolve faces in XYZ order.
            int dx = tx <= t + EPS ? (int) Math.signum(d.x()) : 0;
            int dy = ty <= t + EPS ? (int) Math.signum(d.y()) : 0;
            int dz = tz <= t + EPS ? (int) Math.signum(d.z()) : 0;
            if (Math.abs(dx) + Math.abs(dy) + Math.abs(dz) > 1) {
                Stop guard = corner(world, x, y, z, dx, dy, dz);
                if (guard != null) { stop = guard; break; }
            }
            if (dx != 0) { dy = 0; dz = 0; }
            else if (dy != 0) dz = 0;
            Material next = Objects.requireNonNull(world.at(x + dx, y + dy, z + dz));
            if (next == Material.BLOCKED) { stop = Stop.BLOCKED; break; }
            if (next == Material.OPAQUE) {
                stop = Stop.OPAQUE;
                struck = new Voxel(x + dx, y + dy, z + dz);
                break;
            }

            // Decompose the unit vector into its normal and tangential parts.
            // Snell's law scales only the tangent. No transmitted solution means
            // total internal reflection; neither that nor a mirror changes cells.
            Vector3 normal = new Vector3(dx, dy, dz);
            double cosine = d.x() * dx + d.y() * dy + d.z() * dz;
            double ratio = next == Material.MIRROR ? 1 : medium.index / next.index;
            double normalSquared = 1 - ratio * ratio * Math.max(0, 1 - cosine * cosine);
            boolean differentIndex = next.index != medium.index;
            boolean bounce = next == Material.MIRROR || (differentIndex && normalSquared <= 0);
            left = bounce ? Math.max(0, left - 3) : next.transmitted(left);
            if (left == 0) { stop = Stop.EXHAUSTED; break; }
            paidAirEntry = !bounce && next == Material.AIR;
            if (bounce) {
                d = d.minus(normal.scaled(2 * cosine));
            } else {
                if (differentIndex) {
                    d = d.scaled(ratio).plus(normal.scaled(Math.sqrt(normalSquared) - ratio * cosine)).normalized();
                }
                medium = next;
                x += dx;
                y += dy;
                z += dz;
            }
        }
        if (stop == Stop.BLOCKED || stop == Stop.LIMIT) left = 0;
        return new Trace(segments, x, y, z, left, energy - left, stop, struck, dimmed);
    }

    private static int cell(double coordinate) {
        if (Math.abs(coordinate) > 30_000_000) throw new IllegalArgumentException("Ray outside world bounds");
        return (int) Math.floor(coordinate);
    }

    private static double crossing(double coordinate, double speed, int cell) {
        if (speed == 0) return Double.POSITIVE_INFINITY;
        return Math.max(0, ((speed > 0 ? cell + 1 : cell) - coordinate) / speed);
    }

    private static Stop corner(World world, int x, int y, int z, int dx, int dy, int dz) {
        int mask = (dx == 0 ? 0 : 1) | (dy == 0 ? 0 : 2) | (dz == 0 ? 0 : 4);
        for (int side = (mask - 1) & mask; side != 0; side = (side - 1) & mask) {
            Material m = world.at(x + ((side & 1) == 0 ? 0 : dx),
                    y + ((side & 2) == 0 ? 0 : dy), z + ((side & 4) == 0 ? 0 : dz));
            if (m == Material.BLOCKED) return Stop.BLOCKED;
            if (m.index == 0) return Stop.OPAQUE;
        }
        return null;
    }
}
