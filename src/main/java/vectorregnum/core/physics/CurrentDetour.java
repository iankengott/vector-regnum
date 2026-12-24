package vectorregnum.core.physics;

/**
 * How a steady current goes around things that block it. The undisturbed current has no sources or
 * sinks, so whatever a wall holds back must pass somewhere else. This finds the pressure that keeps
 * every cube balanced, and returns the current that then crosses each face.
 *
 * <p>The grid is a box of cubes. Outside it the current is taken as undisturbed.
 */
public final class CurrentDetour {
    private static final int MAX_ITERATIONS = 160;
    private static final double TOLERANCE = 1e-6;

    /** A box of cubes with one value on every face, including the faces on its boundary. */
    public static final class Faces {
        public final int nx, ny, nz;
        private final double[][] values = new double[3][];

        public Faces(int nx, int ny, int nz) {
            if (nx < 1 || ny < 1 || nz < 1 || (long) nx * ny * nz > 32_768)
                throw new IllegalArgumentException("Invalid detour box");
            this.nx = nx;
            this.ny = ny;
            this.nz = nz;
            values[0] = new double[(nx + 1) * ny * nz];
            values[1] = new double[nx * (ny + 1) * nz];
            values[2] = new double[nx * ny * (nz + 1)];
        }

        /** The face on the low side of cube (x, y, z) along an axis. One past the last cube is the far boundary. */
        public double at(int axis, int x, int y, int z) { return values[axis][index(axis, x, y, z)]; }

        public void set(int axis, int x, int y, int z, double value) {
            if (!Double.isFinite(value)) throw new IllegalArgumentException("Face value must be finite");
            values[axis][index(axis, x, y, z)] = value;
        }

        private int index(int axis, int x, int y, int z) {
            int sx = nx + (axis == 0 ? 1 : 0), sy = ny + (axis == 1 ? 1 : 0), sz = nz + (axis == 2 ? 1 : 0);
            if (x < 0 || y < 0 || z < 0 || x >= sx || y >= sy || z >= sz) throw new IndexOutOfBoundsException();
            return (y * sz + z) * sx + x;
        }

        private boolean sameBox(Faces other) { return nx == other.nx && ny == other.ny && nz == other.nz; }
    }

    private CurrentDetour() {}

    /**
     * @param free the undisturbed current across each face
     * @param open share of each face the current can cross, from 0 to 1
     */
    public static Faces solve(Faces free, Faces open) {
        if (!free.sameBox(open)) throw new IllegalArgumentException("Boxes differ");
        int nx = free.nx, ny = free.ny, nz = free.nz, n = nx * ny * nz;
        double[] rhs = new double[n], diagonal = new double[n];
        each(nx, ny, nz, (i, x, y, z) -> {
            for (int axis = 0; axis < 3; axis++) {
                int hx = x + (axis == 0 ? 1 : 0), hy = y + (axis == 1 ? 1 : 0), hz = z + (axis == 2 ? 1 : 0);
                double low = share(open.at(axis, x, y, z)), high = share(open.at(axis, hx, hy, hz));
                diagonal[i] += low + high;
                rhs[i] += low * free.at(axis, x, y, z) - high * free.at(axis, hx, hy, hz);
            }
        });
        double[] pressure = conjugateGradient(nx, ny, nz, open, diagonal, rhs);
        var through = new Faces(nx, ny, nz);
        for (int axis = 0; axis < 3; axis++) {
            int ax = axis == 0 ? 1 : 0, ay = axis == 1 ? 1 : 0, az = axis == 2 ? 1 : 0;
            for (int y = 0; y < ny + ay; y++) for (int z = 0; z < nz + az; z++) for (int x = 0; x < nx + ax; x++) {
                double before = x - ax < 0 || y - ay < 0 || z - az < 0 ? 0 : pressure[cube(nx, nz, x - ax, y - ay, z - az)];
                double after = x >= nx || y >= ny || z >= nz ? 0 : pressure[cube(nx, nz, x, y, z)];
                through.set(axis, x, y, z, share(open.at(axis, x, y, z)) * (free.at(axis, x, y, z) + before - after));
            }
        }
        return through;
    }

    /** Net outflow of the least balanced cube. Zero means nothing appears or disappears. */
    public static double worstImbalance(Faces flow) {
        double[] worst = {0};
        each(flow.nx, flow.ny, flow.nz, (i, x, y, z) -> worst[0] = Math.max(worst[0], Math.abs(
                flow.at(0, x + 1, y, z) - flow.at(0, x, y, z) + flow.at(1, x, y + 1, z) - flow.at(1, x, y, z)
                        + flow.at(2, x, y, z + 1) - flow.at(2, x, y, z))));
        return worst[0];
    }

    private static double[] conjugateGradient(int nx, int ny, int nz, Faces open, double[] diagonal, double[] rhs) {
        int n = rhs.length;
        double[] p = new double[n], r = rhs.clone(), d = new double[n], q = new double[n];
        double rho = 0;
        for (int i = 0; i < n; i++) {
            d[i] = scaled(r[i], diagonal[i]);
            rho += r[i] * d[i];
        }
        for (int step = 0; step < MAX_ITERATIONS && rho > TOLERANCE * TOLERANCE; step++) {
            double[] in = d, out = q;
            each(nx, ny, nz, (i, x, y, z) -> {
                double sum = diagonal[i] * in[i];
                if (x > 0) sum -= share(open.at(0, x, y, z)) * in[i - 1];
                if (x < nx - 1) sum -= share(open.at(0, x + 1, y, z)) * in[i + 1];
                if (z > 0) sum -= share(open.at(2, x, y, z)) * in[i - nx];
                if (z < nz - 1) sum -= share(open.at(2, x, y, z + 1)) * in[i + nx];
                if (y > 0) sum -= share(open.at(1, x, y, z)) * in[i - nx * nz];
                if (y < ny - 1) sum -= share(open.at(1, x, y + 1, z)) * in[i + nx * nz];
                out[i] = sum;
            });
            double curvature = 0;
            for (int i = 0; i < n; i++) curvature += d[i] * q[i];
            // Only a sealed pocket with a constant pressure has no curvature, and it moves nothing.
            if (!(curvature > 0)) break;
            double length = rho / curvature, next = 0;
            for (int i = 0; i < n; i++) {
                p[i] += length * d[i];
                r[i] -= length * q[i];
                next += r[i] * scaled(r[i], diagonal[i]);
            }
            double turn = next / rho;
            for (int i = 0; i < n; i++) d[i] = scaled(r[i], diagonal[i]) + turn * d[i];
            rho = next;
        }
        return p;
    }

    private interface Visit { void at(int index, int x, int y, int z); }

    private static void each(int nx, int ny, int nz, Visit visit) {
        int i = 0;
        for (int y = 0; y < ny; y++) for (int z = 0; z < nz; z++) for (int x = 0; x < nx; x++) visit.at(i++, x, y, z);
    }

    private static int cube(int nx, int nz, int x, int y, int z) { return (y * nz + z) * nx + x; }
    /** A cube with every face shut has no pressure of its own. */
    private static double scaled(double value, double diagonal) { return diagonal > 0 ? value / diagonal : 0; }
    private static double share(double open) { return Math.clamp(open, 0, 1); }
}
