package vectorregnum.core.physics;

import java.util.List;

/**
 * A place with its own rate of time. What is inside does whatever it does anyway, only sooner or later. No Minecraft
 * dependencies.
 *
 * <p>Holding a volume V at rate r takes power in proportion to V·(ln r)². So twice as fast costs as much as half as fast,
 * the ordinary rate costs nothing, and all of that work comes loose as mana where it was done.
 */
public final class LocalTime {
    public static final int SLOWEST_PERCENT = 25, FASTEST_PERCENT = 400, MAX_RADIUS = 8, MAX_TICKS = 1_200;
    public static final double SLOWEST = SLOWEST_PERCENT / 100.0, FASTEST = FASTEST_PERCENT / 100.0;
    /** Parts of a tick that a clock counts. Every whole percent is exact. */
    public static final int WHOLE = 10_000;
    /**
     * Mana a tick that holds one block of space at e times the ordinary rate, or at 1/e of it. {@link Energy#HOLD} keeps one
     * whole block as it is, and this is a tenth of that. Three blocks around at double rate then take two thirds of a full
     * lamp. At a quarter rate for ten seconds they take 53, about one ordinary barrier (54). Provisional.
     */
    public static final double PER_BLOCK = Energy.HOLD / 10;
    /** What a body falls and jumps with, and the share of its upward speed that the air leaves it each tick. */
    private static final double GRAVITY = .08, JUMP = .42, AIR = .98;
    /** The game lets nothing fall harder than one block a tick, every tick. */
    private static final double MOST_GRAVITY = 1 / GRAVITY;

    private LocalTime() {}

    /** How strongly a rate differs from the ordinary one: its logarithm. Rates outside the range count as its edge. */
    public static double strength(int percent) { return Math.log(Math.clamp(percent / 100.0, SLOWEST, FASTEST)); }

    /** How much of a field is there. All of it inside, then it fades out over the last block before the rim. */
    public static double share(double distance, double radius) { return Math.clamp(radius - distance, 0, 1); }

    /** Blocks that a field holds. The part that fades counts for the power it really takes, which goes with the square. */
    public static double volume(int radius) {
        if (radius < 0 || radius > MAX_RADIUS) throw new IllegalArgumentException("Invalid time field radius");
        if (radius == 0) return 0;
        double full = radius - 1;
        return 4 * Math.PI * (full * full * full / 3 + radius * radius / 3.0 - radius / 2.0 + .2);
    }

    /** Mana a tick. */
    public static double power(int radius, int percent) {
        double strength = strength(percent);
        return PER_BLOCK * volume(radius) * strength * strength;
    }

    /** Mana for the whole time, paid in advance. */
    public static double price(int radius, int percent, int ticks) { return power(radius, percent) * ticks; }

    /** Ticks in which time that nobody holds back goes most of the way to its ordinary rate. Provisional. */
    public static final int RELAX = 100;
    /** A difference in rate this small, as a logarithm, is as good as none. */
    private static final double SMALLEST = .05;

    /**
     * How far one portion of mana reaches that goes into time at once, with nothing to hold it there. It spreads until it
     * can no longer slow all of that place to the slowest rate, so none of it is wasted.
     */
    public static int burst(double mana) {
        if (!(mana >= 0) || !Double.isFinite(mana)) throw new IllegalArgumentException("Invalid mana");
        int radius = 1;
        while (radius < MAX_RADIUS && power(radius, SLOWEST_PERCENT) < mana / RELAX) radius++;
        return radius;
    }

    /** Ticks until a burst with this much mana left is as good as over, if nothing in it holds mana. */
    public static int fading(int radius, double mana) {
        double strength2 = mana / RELAX / (PER_BLOCK * volume(radius));
        return strength2 <= SMALLEST * SMALLEST ? 0 : (int) Math.min(MAX_TICKS, Math.ceil(RELAX * Math.log(strength2 / (SMALLEST * SMALLEST))));
    }

    /**
     * The rate where fields overlap, each given as its logarithm there. Rates multiply, so opposite ones cancel. But two
     * equal fields together would take four times the power of one, and only twice that is paid. So they go no further than
     * the work of all of them reaches, and never out of range.
     */
    public static double combined(double... strengths) {
        double sum = 0, paid = 0;
        for (double strength : strengths) {
            sum += strength;
            paid += strength * strength;
        }
        double reach = Math.sqrt(paid);
        return Math.clamp(Math.exp(Math.clamp(sum, -reach, reach)), SLOWEST, FASTEST);
    }

    private static long parts(double rate) { return Math.round(rate * WHOLE); }

    /** The rate as a clock counts it. */
    public static double counted(double rate) { return parts(rate) / (double) WHOLE; }

    /** Turns a rate into whole ticks. What is left over is kept, so nothing is lost or gained over time. */
    public static final class Clock {
        private long owed;

        /** Ticks that are due in this tick of the world. */
        public int next(double rate) {
            if (!(rate >= SLOWEST && rate <= FASTEST)) throw new IllegalArgumentException("Invalid rate of time");
            owed += parts(rate);
            int due = (int) (owed / WHOLE);
            owed %= WHOLE;
            return due;
        }
    }

    /** What comes by chance has no clock. Each chance counts this often, on average exactly the rate. The draw is from 0 to 1. */
    public static int chances(double rate, double draw) { return (int) (rate + draw); }

    /** How much harder things fall, seen from outside. */
    public static double gravity(double rate) { return Math.min(rate * rate, MOST_GRAVITY); }

    /**
     * How much faster a jump starts, seen from outside: about the rate itself. The air brakes a body by the tick of the world,
     * which would make slow jumps too low for one block and fast ones two blocks high. This one reaches the ordinary height.
     */
    public static double jump(double rate) {
        double fall = GRAVITY * gravity(rate), height = height(JUMP, GRAVITY), low = 0, high = 2;
        for (int i = 0; i < 40; i++) {
            double middle = (low + high) / 2;
            if (height(middle, fall) < height) low = middle;
            else high = middle;
        }
        return high / JUMP;
    }

    static double height(double speed, double fall) {
        double height = 0;
        for (; speed > 0; speed = (speed - fall) * AIR) height += speed;
        return height;
    }

    private static boolean is(Energy.Step step, String name) { return step.op().name().equals(name); }

    /** Whether these steps set a rate of time. */
    public static boolean timed(List<Energy.Step> steps) {
        return steps.stream().anyMatch(step -> is(step, "TEMPO") || is(step, "LAST"));
    }

    /** A time field is exactly Anchor, Field Radius, Tempo and Last. Nothing else may share its anchor or skip a part of it. */
    public static boolean valid(List<Energy.Step> steps) {
        return !timed(steps) || steps.size() == 4 && is(steps.get(0), "ANCHOR") && is(steps.get(1), "FIELD_RADIUS")
                && is(steps.get(2), "TEMPO") && is(steps.get(3), "LAST")
                && steps.get(1).amount() <= MAX_RADIUS && steps.get(3).amount() <= MAX_TICKS
                && steps.get(2).amount() >= SLOWEST_PERCENT && steps.get(2).amount() <= FASTEST_PERCENT;
    }
}
