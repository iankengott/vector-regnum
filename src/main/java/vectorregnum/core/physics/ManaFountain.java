package vectorregnum.core.physics;

import java.util.Arrays;

/**
 * Bare mana sent one way through the open, as a pile of layers one block thick. A circle lets it out over its whole width.
 * Currents that run the same way draw together, so a strong flow closes to a narrow core a little way out, and keeps the
 * turn it had around the rim, which gets faster as it narrows. In the core it is dense, and dense mana burns by
 * {@link ManaCascade}. Nothing here knows how large a flow was meant to be. No Minecraft dependencies.
 */
public final class ManaFountain {
    /** Blocks a tick. */
    public static final double SPEED = 1;
    /** Speed around the axis at the rim, and the most it can get to. */
    public static final double SPIN = .3, MOST_SPIN = 1;
    public static final int LAYERS = 160;
    /** Energy of motion in each mana that is sent off, by the law of all motion. */
    public static final double MOTION = 16 * ManaDrag.MASS * (SPEED * SPEED + SPIN * SPIN / 2);
    /** Flow for each square block of the rim's square at which it closes to half its width. Provisional. */
    public static final double PINCH = 4;
    /** Share of the rim's width over which it closes. */
    private static final double CLOSES = 1 / 6.0;
    /** A layer with less mana than this comes apart. */
    private static final double THIN = .5;

    private final double rim;
    private final double[] mana = new double[LAYERS], motion = new double[LAYERS], core = new double[LAYERS], purity = new double[LAYERS];

    public ManaFountain(double rim) {
        if (!(rim >= .5 && rim <= 24)) throw new IllegalArgumentException("Impossible fountain");
        this.rim = rim;
        Arrays.fill(core, rim);
        Arrays.fill(purity, 1);
    }

    /** What became of the mana in one tick. {@code left} came apart at layer {@code top}, with the motion it still had as heat. */
    public record Tick(ManaCascade.Split[] lost, double left, double cooled, int top) {
        public double light() { return Arrays.stream(lost).mapToDouble(ManaCascade.Split::light).sum(); }
        public double heat() { return Arrays.stream(lost).mapToDouble(ManaCascade.Split::heat).sum(); }
        public double charge() { return Arrays.stream(lost).mapToDouble(ManaCascade.Split::charge).sum(); }
        public double space() { return Arrays.stream(lost).mapToDouble(ManaCascade.Split::space).sum(); }
        public double total() { return light() + heat() + charge() + space() + left + cooled; }
    }

    /** How wide the core of such a flow gets, in blocks. */
    public static double core(double rim, double flow) { return rim / (1 + flow / (PINCH * rim * rim)); }

    /**
     * One tick. All of it moves on by a layer, and what is poured in now becomes the first.
     *
     * @param poured mana for the first layer, with the work to send it off
     * @param open layers with room above the circle. What gets farther comes apart there
     */
    public Tick tick(double poured, double pure, int open) {
        if (!(poured >= 0) || !(pure > 0 && pure <= 1) || open < 1) throw new IllegalArgumentException("Impossible flow");
        int most = Math.min(open, LAYERS);
        double left = 0, cooled = 0;
        int top = 0;
        for (int i = LAYERS - 1; i >= 0; i--) {
            if (mana[i] == 0 && motion[i] == 0) continue;
            if (i + 1 < most && mana[i] >= THIN) continue;
            left += mana[i];
            cooled += motion[i];
            top = Math.max(top, i);
            mana[i] = motion[i] = 0;
        }
        for (var one : new double[][]{mana, motion, core, purity}) System.arraycopy(one, 0, one, 1, LAYERS - 1);
        mana[0] = poured / (1 + MOTION);
        motion[0] = poured - mana[0];
        core[0] = core(rim, poured);
        purity[0] = pure;
        var lost = new ManaCascade.Split[LAYERS];
        for (int i = 0; i < LAYERS; i++) {
            if (mana[i] == 0) { lost[i] = ManaCascade.Split.NONE; continue; }
            double dense = density(i), burned = Math.min(mana[i], mana[i] * FineMana.burn(dense, 1 / 20.0) / dense), slowed = motion[i] * burned / mana[i];
            var split = ManaCascade.split(burned, dense, purity[i]);
            // Mana that is gone moves no more. That is heat too.
            lost[i] = new ManaCascade.Split(split.light(), split.heat() + slowed, split.charge(), split.space());
            mana[i] -= burned;
            motion[i] -= slowed;
        }
        return new Tick(lost, left, cooled, top);
    }

    /** Work done on something in a layer. The motion there pays first, then the mana itself. Returns what could be paid. */
    public double work(int layer, double wanted) {
        double paid = Math.min(Math.max(0, wanted), motion[layer] + mana[layer]), moving = Math.min(paid, motion[layer]);
        motion[layer] -= moving;
        mana[layer] = Math.max(0, mana[layer] - (paid - moving));
        return paid;
    }

    /** Heat that something braked by this flow, or braking it, gives back to it as motion. */
    public void give(int layer, double energy) { motion[layer] += Math.max(0, energy); }

    public double rim() { return rim; }
    public double mana(int layer) { return mana[layer]; }
    public double total() { return Arrays.stream(mana).sum() + Arrays.stream(motion).sum(); }
    public boolean isEmpty() { return Arrays.stream(mana).allMatch(one -> one == 0) && Arrays.stream(motion).allMatch(one -> one == 0); }

    /** How wide it is there, in blocks from the axis. */
    public double radius(int layer) { return core[layer] + (rim - core[layer]) * Math.exp(-layer / (rim * CLOSES)); }

    /** Mana in one block of the flow. */
    public double density(int layer) { return mana[layer] / (Math.PI * Math.pow(radius(layer), 2) * SPEED); }

    /** Blocks a tick toward the axis at the edge of this layer. */
    public double closing(int layer) { return (rim - core[layer]) / (rim * CLOSES) * Math.exp(-layer / (rim * CLOSES)) * SPEED; }

    /** Blocks a tick around the axis at the edge of this layer. What turns keeps its turn when it is drawn in. */
    public double spin(int layer) { return Math.min(MOST_SPIN, SPIN * rim / radius(layer)); }

    /** One past the highest layer with mana in it. */
    public int height() {
        for (int i = LAYERS - 1; i >= 0; i--) if (mana[i] > 0) return i + 1;
        return 0;
    }
}
