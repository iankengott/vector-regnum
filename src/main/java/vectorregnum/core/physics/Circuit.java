package vectorregnum.core.physics;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.List;

/**
 * A steady current through a small network. What goes into the source finds every way to the ground at once, each as
 * much as it lets through, and leaves the square of the current times the resistance in every part. Two parts meet in
 * the middle of their shared face, so half of each lies between their centres.
 */
public final class Circuit {
    public static final int MAX_PARTS = 256;
    /** Less than this share is only rounding. An open end takes nothing at all. */
    private static final double NOISE = 1e-12;

    private Circuit() {}

    /** @param shares what each part takes of the energy, together 1, or all 0 when nothing flows
     *  @param resistance from the middle of the source to the ground, endless when there is no way */
    public record Result(double[] shares, double resistance) {
        public boolean flows() { return resistance < Double.POSITIVE_INFINITY; }
    }

    /** Two ways one after the other. */
    static double series(double a, double b) { return a > 0 && b > 0 ? a * b / (a + b) : 0; }

    /**
     * @param conductance of each part from face to face
     * @param ground what the earth behind a part passes, 0 where there is none
     * @param links pairs of parts that touch
     */
    public static Result solve(double[] conductance, double[] ground, List<int[]> links, int source) {
        int count = conductance.length;
        if (count < 1 || count > MAX_PARTS || ground.length != count || source < 0 || source >= count) throw new IllegalArgumentException("invalid circuit");
        for (int i = 0; i < count; i++) if (!(conductance[i] >= 0) || !(ground[i] >= 0) || !Double.isFinite(conductance[i] + ground[i])) throw new IllegalArgumentException("invalid part");
        var through = new double[count][count];
        for (var link : links) {
            if (link[0] == link[1]) throw new IllegalArgumentException("a part cannot touch itself");
            through[link[0]][link[1]] = through[link[1]][link[0]] = series(2 * conductance[link[0]], 2 * conductance[link[1]]);
        }
        var nothing = new Result(new double[count], Double.POSITIVE_INFINITY);
        if (conductance[source] == 0) return nothing;

        // Only what the source reaches. In this order neighbours have close numbers, which keeps the rows short.
        var order = new int[count];
        var place = new int[count];
        Arrays.fill(place, -1);
        int size = 0;
        var next = new ArrayDeque<Integer>();
        next.add(source);
        place[source] = 0;
        boolean grounded = false;
        while (!next.isEmpty()) {
            int at = next.remove();
            order[size++] = at;
            grounded |= ground[at] > 0;
            for (int other = 0; other < count; other++) if (place[other] < 0 && through[at][other] > 0) {
                place[other] = size + next.size();
                next.add(other);
            }
        }
        if (!grounded) return nothing;

        // Currents at each part add up to nothing, except for the one unit that goes in at the source (Cholesky).
        var rows = new double[size][];
        var first = new int[size];
        var volts = new double[size];
        volts[0] = 1;
        for (int i = 0; i < size; i++) {
            var row = rows[i] = new double[i + 1];
            first[i] = i;
            double all = series(2 * conductance[order[i]], ground[order[i]]);
            for (int j = 0; j < size; j++) {
                double link = through[order[i]][order[j]];
                all += link;
                if (j < i && link > 0) {
                    row[j] = -link;
                    first[i] = Math.min(first[i], j);
                }
            }
            row[i] = all;
            for (int j = first[i]; j <= i; j++) {
                double sum = row[j];
                for (int k = Math.max(first[i], first[j]); k < j; k++) sum -= row[k] * rows[j][k];
                row[j] = j < i ? sum / rows[j][j] : Math.sqrt(sum);
            }
            double sum = volts[i];
            for (int k = first[i]; k < i; k++) sum -= row[k] * volts[k];
            volts[i] = sum / row[i];
        }
        for (int i = size - 1; i >= 0; i--) {
            volts[i] /= rows[i][i];
            for (int k = first[i]; k < i; k++) volts[k] -= rows[i][k] * volts[i];
        }

        var shares = new double[count];
        double total = 0;
        for (int i = 0; i < size; i++) {
            int part = order[i];
            double down = volts[i] * series(2 * conductance[part], ground[part]);
            shares[part] += down * volts[i];
            for (int j = 0; j < size; j++) {
                double current = (volts[i] - volts[j]) * through[part][order[j]];
                shares[part] += current * current / (2 * conductance[part]);
            }
            total += shares[part];
        }
        double kept = 0;
        for (int i = 0; i < count; i++) {
            if (shares[i] < NOISE * total) shares[i] = 0;
            kept += shares[i];
        }
        for (int i = 0; i < count; i++) shares[i] /= kept;
        return new Result(shares, volts[0]);
    }
}
