package vectorregnum.core.physics;

import java.util.List;
import java.util.Objects;
import vectorregnum.core.vm2.Vector3;

/**
 * Continuous ambient observations, not stored mana or authority to acquire resources.
 * The server supplies privately separated world salt and only currently observable local sources.
 */
public final class AmbientManaField {
    public static final int MAX_LOCAL_SOURCES = 16;
    public static final double MAX_COORDINATE = 30_000_000;
    public static final double MIDDLE_SOURCE_RADIUS = 12;
    public static final double FINE_SOURCE_RADIUS = 5;
    private static final int MAX_DIMENSION_LENGTH = 256;
    private static final double TAU = 2 * StrictMath.PI;
    private static final long STEP = 0x9e3779b97f4a7c15L;

    private AmbientManaField() {}

    /** Each better scale retains the coarser layout and resolves more structure. */
    public enum Scale { COARSE, MIDDLE, FINE }

    public record Sample(double density, Vector3 flow) {
        public Sample {
            Objects.requireNonNull(flow, "ambient flow");
            if (!(density >= 0 && density <= 1) || flow.length() > 1 + 1e-12)
                throw new IllegalArgumentException("Invalid ambient sample");
        }
    }

    public record LocalSource(Vector3 origin, double chargeFraction) {
        public LocalSource {
            validatePosition(origin);
            if (!(chargeFraction >= 0 && chargeFraction <= 1))
                throw new IllegalArgumentException("Invalid observed charge fraction");
        }
    }

    public static Sample sample(long privateSalt, String dimension, Vector3 position, Scale fidelity,
            List<LocalSource> visibleSources) {
        Objects.requireNonNull(fidelity, "observation scale");
        Objects.requireNonNull(visibleSources, "observable sources");
        validatePosition(position);
        if (dimension == null || dimension.isBlank() || dimension.length() > MAX_DIMENSION_LENGTH)
            throw new IllegalArgumentException("Invalid ambient dimension");
        if (visibleSources.size() > MAX_LOCAL_SOURCES)
            throw new IllegalArgumentException("Too many observable sources");

        long seed = dimensionKey(privateSalt, dimension);
        Band coarse = band(seed, position, 576, .275, .42);
        double density = .5 + coarse.density;
        Vector3 flow = coarse.flow;
        if (fidelity != Scale.COARSE) {
            Band middle = band(seed + 11 * STEP, position, 84, .105, .21);
            Band local = local(position, visibleSources, MIDDLE_SOURCE_RADIUS, .035, .0375);
            density += middle.density + local.density;
            flow = flow.plus(middle.flow).plus(local.flow);
        }
        if (fidelity == Scale.FINE) {
            Band fine = band(seed + 29 * STEP, position, 17, .045, .095);
            Band local = local(position, visibleSources, FINE_SOURCE_RADIUS, .025, .025);
            density += fine.density + local.density;
            flow = flow.plus(fine.flow).plus(local.flow);
        }
        return new Sample(Math.clamp(density, 0, 1), flow.scaled(1 / Math.max(1, flow.length())));
    }

    private record Band(double density, Vector3 flow) {}

    /**
     * Two analytic streamfunctions per scale: one bent horizontal ley band,
     * one smaller vertical circulation in the (along-band, height) plane.
     * Samples report derivative vectors, not phase offsets used as directions.
     */
    private static Band band(long seed, Vector3 p, double period, double densityWeight, double flowWeight) {
        double angle = phase(seed);
        double c = StrictMath.cos(angle), s = StrictMath.sin(angle);
        double u = c * p.x() + s * p.z(), v = -s * p.x() + c * p.z();
        double k = TAU / period;
        double bend = .38 * k * v + .19 * k * p.y() + phase(seed + STEP);
        double ley = k * u + .76 * StrictMath.sin(bend) + phase(seed + 2 * STEP);
        double ripple = .72 * k * u + .58 * k * p.y() + phase(seed + 3 * STEP);
        double bandStrength = StrictMath.cos(ley);
        double rise = StrictMath.cos(ripple);
        // For streamfunction f in (u,v), vector = (d f/dv, -d f/du).
        // Scale derivatives by 1/k so changing period alone does not force faster flow.
        double uFlow = .76 * .38 * StrictMath.cos(bend) * bandStrength + .16 * .58 * rise;
        double vFlow = -bandStrength;
        double yFlow = -.16 * .72 * rise;
        return new Band(densityWeight * (.80 * bandStrength + .20 * rise),
                new Vector3(flowWeight * (c * uFlow - s * vFlow), flowWeight * yFlow,
                        flowWeight * (s * uFlow + c * vFlow)));
    }

    /**
     * Cubic compact density bumps; the signed flow uses their inward gradient.
     * Both observations and their first derivatives vanish at the support edge.
     * Saturation makes one busy visible cluster no noisier than the global bound.
     */
    private static Band local(Vector3 at, List<LocalSource> sources, double radius,
            double densityWeight, double flowWeight) {
        double level = 0, weightSum = 0, x = 0, y = 0, z = 0;
        for (LocalSource source : sources) {
            Objects.requireNonNull(source, "observable source");
            double dx = (source.origin.x() - at.x()) / radius;
            double dy = (source.origin.y() - at.y()) / radius;
            double dz = (source.origin.z() - at.z()) / radius;
            double support = 1 - dx * dx - dy * dy - dz * dz;
            if (support <= 0) continue;
            double slope = source.chargeFraction * support * support;
            level += slope * support;
            weightSum += slope;
            x += dx * slope;
            y += dy * slope;
            z += dz * slope;
        }
        double scale = flowWeight / (1 + weightSum);
        return new Band(densityWeight * level / (1 + level), new Vector3(x * scale, y * scale, z * scale));
    }

    private static void validatePosition(Vector3 p) {
        Objects.requireNonNull(p, "ambient position");
        if (Math.abs(p.x()) > MAX_COORDINATE || Math.abs(p.y()) > MAX_COORDINATE
                || Math.abs(p.z()) > MAX_COORDINATE)
            throw new IllegalArgumentException("Ambient position outside world bounds");
    }

    private static long dimensionKey(long privateSalt, String dimension) {
        long key = 0xcbf29ce484222325L;
        for (int i = 0; i < dimension.length(); i++) key = (key ^ dimension.charAt(i)) * 0x100000001b3L;
        return mix(privateSalt ^ key);
    }

    private static double phase(long key) {
        return TAU * ((mix(key) >>> 11) * 0x1.0p-53);
    }

    private static long mix(long key) {
        key = (key ^ (key >>> 30)) * 0xbf58476d1ce4e5b9L;
        key = (key ^ (key >>> 27)) * 0x94d049bb133111ebL;
        return key ^ (key >>> 31);
    }
}
