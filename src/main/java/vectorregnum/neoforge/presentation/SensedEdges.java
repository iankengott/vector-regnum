package vectorregnum.neoforge.presentation;

import net.minecraft.world.phys.AABB;

/** The twelve edges of a box as {ax, ay, az, bx, by, bz}. */
final class SensedEdges {
    private SensedEdges() {}

    static double[][] of(AABB box) {
        double[] x = {box.minX, box.maxX}, y = {box.minY, box.maxY}, z = {box.minZ, box.maxZ};
        var edges = new double[12][];
        for (int i = 0; i < 4; i++) {
            int p = i & 1, q = i >> 1;
            edges[i] = new double[]{x[0], y[p], z[q], x[1], y[p], z[q]};
            edges[4 + i] = new double[]{x[p], y[0], z[q], x[p], y[1], z[q]};
            edges[8 + i] = new double[]{x[p], y[q], z[0], x[p], y[q], z[1]};
        }
        return edges;
    }
}
