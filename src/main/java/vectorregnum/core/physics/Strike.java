package vectorregnum.core.physics;

import vectorregnum.core.Element;

/**
 * The one law for every spell that attacks. Mana is paid one for one for energy. The energy goes out as moving matter,
 * heat, cold, a discharge or light, loses some on its way, is shared by everybody it reaches, and hurts by what a body
 * takes up. No element has a damage number of its own: they differ in how heavy they are, how they travel and how much
 * of them stays in a body.
 *
 * <p>All energies are in mana. {@link Motion} sets the scale: 16 mana for one unit of mass at one block per tick.
 */
public final class Strike {
    /** Energy at power 1. Four times as much for twice the power. */
    public static final double PER_POWER = 6;
    /** Energy that costs a body one point of health. A fall of one block takes that point, and gravity puts this much into a player on the way. */
    public static final double HEALTH = 2.56;
    /** Energy that slows a body by one level for a second. Provisional. */
    public static final double HOLD = HEALTH / 4;
    /** Cold and a tight hold both slow by this many levels. */
    public static final int LEVELS = 3;
    /** What gives off its energy every way gives half of it to the side a body is on. */
    static final double FACING = .5;
    /** Of the heat in a gas, what its expansion turns into motion at constant pressure: 1 - 1/1.4. */
    static final double EXPANSION = 2 / 7.0;
    /** A discharge heats the air it breaks through. Sixteen blocks of it resist as much as a body. Provisional. */
    static final double AIR_RESISTANCE = 1 / 16.0;
    /** Light a body does not throw back. */
    static final double DARKNESS = .6;
    /** Mana goes as easily into a body as past it: water and air are equally open to it, see {@link Energy.Material}. */
    public static final double OPENNESS = Energy.Material.WATER.openness / (Energy.Material.WATER.openness + Energy.Material.AIR.openness);
    /** A held note leaves as wide as a chest and spreads by this much each block. Provisional. */
    static final double MOUTH = .4, SPREAD = .07;

    private Strike() {}

    /** @param mass as {@link Motion} counts it @param area the side it turns to the caster, in square blocks */
    public record Body(double mass, double area) {
        public Body {
            if (!(mass > 0) || !(area > 0) || !Double.isFinite(mass + area)) throw new IllegalArgumentException("invalid body");
        }
    }

    /**
     * Where the energy of one strike on one body ended up.
     *
     * @param harm what hurts at once
     * @param lingering heat that goes on burning, or cold that goes on slowing
     * @param motion what the body moves with now
     * @param lost what went past it, was left behind on the way or stays in what was thrown
     * @param speed how fast that motion is, in blocks per tick
     */
    public record Hit(double harm, double lingering, double motion, double lost, double speed) {
        public double points() { return harm / HEALTH; }
        public double energy() { return harm + lingering + motion + lost; }
        private Hit plus(Hit other) {
            // Both push the same way, and only one of them is ever more than nothing.
            return new Hit(harm + other.harm, lingering + other.lingering, motion + other.motion, lost + other.lost, Math.max(speed, other.speed));
        }
    }

    public static double energy(double power) {
        if (!Double.isFinite(power) || power < 0) throw new IllegalArgumentException("invalid power");
        return PER_POWER * power * power;
    }

    /** How strong something with this energy looks beside a strike of power 4, from 0 to 1. Every picture of a spell uses this one scale. */
    public static float strength(double energy) { return Double.isFinite(energy) && energy > 0 ? (float) Math.min(1, energy / energy(4)) : 0; }

    /** The root of {@link #strength}: how wide it is and how fast its pieces go. */
    public static float width(double energy) { return (float) Math.sqrt(strength(energy)); }

    /**
     * How loud something with this energy is, on the same scale. Sound pressure goes with the root of the energy. The game
     * plays nothing louder than 1, but carries what is above it further. What part of its energy a thing turns into sound
     * depends on what it is: that share is chosen where the sound is played.
     */
    public static float loudness(double energy) { return Double.isFinite(energy) && energy > 0 ? (float) Math.min(LOUDEST, Math.sqrt(energy / energy(4))) : 0; }

    private static final double LOUDEST = 2;

    /** The energy that slows one body for so long. */
    public static double hold(int ticks) { return HOLD * LEVELS * ticks / 20; }

    /** How long this energy slows one body. */
    public static int held(double energy) { return (int) (energy / (HOLD * LEVELS) * 20 + 1e-6); }

    /** A bolt that met a body. Matter has already flown there, anything else crosses {@code distance} at once. */
    public static Hit bolt(Element element, double power, double energy, double distance, Body body) {
        var matter = ThrownMatter.of(element, power, energy);
        if (matter == null) return ray(element, energy, distance, body);
        if (!ThrownMatter.gas(element)) return collide(energy, matter.mass(), body);
        return element == Element.FIRE ? soak(energy * FACING, energy * (1 - FACING)) : new Hit(energy * FACING, 0, 0, energy * (1 - FACING), 0);
    }

    /**
     * Work done on a body where it stands, with nothing thrown. Ice is only cold here.
     *
     * @param energy what this body gets of the whole @param share the same as a part of 1
     */
    public static Hit place(Element element, double power, double energy, double share, double distance, Body body) {
        if (element == Element.ICE || element == Element.FIRE) return soak(energy * FACING, energy * (1 - FACING));
        var matter = ThrownMatter.of(element, power, energy / share);
        if (matter == null) return ray(element, energy, distance, body);
        return ThrownMatter.gas(element) ? new Hit(energy * FACING, 0, 0, energy * (1 - FACING), 0) : collide(energy, matter.mass() * share, body);
    }

    /** One body in a blast. The blast moves the air of the whole ball it fills, so a wide one pushes more and hurts less. */
    public static Hit blast(Element element, double power, double energy, double share, double radius, Body body) {
        double toward = energy * FACING, away = energy - toward;
        var matter = ThrownMatter.of(element, power, energy / share);
        Hit hit;
        if (matter == null) hit = element == Element.SOUND ? new Hit(toward, 0, 0, 0, 0) : ray(element, toward, 0, body);
        else if (!ThrownMatter.gas(element)) hit = collide(toward, matter.mass() * share * FACING, body);
        else {
            double air = ThrownMatter.density(Element.AIR) * ThrownMatter.WATER * Math.PI * 4 / 3 * Math.pow(Math.max(.5, radius), 3) * share * FACING;
            double moving = Math.min(toward * (element == Element.FIRE ? EXPANSION : 1), 16 * air * Motion.SPEED_LIMIT * Motion.SPEED_LIMIT);
            double rest = toward - moving;
            hit = collide(moving, air, body).plus(element == Element.FIRE ? soak(rest, 0) : new Hit(rest, 0, 0, 0, 0));
        }
        return new Hit(hit.harm, hit.lingering, hit.motion, hit.lost + away, hit.speed);
    }

    /** A plain push with this energy behind it, as far as a body may be sped up. */
    public static double push(double energy, double mass) { return Math.min(Motion.SPEED_LIMIT, Math.sqrt(energy / (16 * mass))); }

    /**
     * What each body gets of a blast, as parts of 1. Within a block of its middle it hits in full and beyond that it thins
     * out as its shell grows. Together they never get more than there is.
     */
    public static double[] shares(double... distances) {
        var shares = new double[distances.length];
        double all = 0;
        for (int i = 0; i < shares.length; i++) all += shares[i] = 1 / Math.pow(Math.max(1, distances[i]), 2);
        for (int i = 0; i < shares.length; i++) shares[i] /= Math.max(1, all);
        return shares;
    }

    /** The two go on together. What they lose of their motion in that breaks the body. */
    private static Hit collide(double energy, double mass, Body body) {
        if (!(energy > 0) || !(mass > 0)) return new Hit(0, 0, 0, Math.max(0, energy), 0);
        double part = mass / (mass + body.mass), together = part * Math.sqrt(energy / (16 * mass));
        return new Hit(energy * (1 - part), 0, energy * part * (1 - part), energy * part * part, together);
    }

    /** Heat and cold go in at once by half. The other half stays on the body and goes in over time. */
    private static Hit soak(double taken, double lost) { return new Hit(taken / 2, taken / 2, 0, lost, 0); }

    private static Hit ray(Element element, double energy, double distance, Body body) {
        double taken = energy * switch (element) {
            case LIGHTNING -> 1 / (1 + AIR_RESISTANCE * Math.max(0, distance));
            case LIGHT -> DARKNESS;
            case SOUND -> Math.min(1, body.area / (Math.PI * Math.pow(MOUTH + SPREAD * Math.max(0, distance), 2)));
            // The simulation knows nothing about these that sets them apart from plain mana, so they strike like it.
            case ARCANE, VOID, TIME, SPACE, DARK -> OPENNESS;
            case EARTH, WATER, ICE, NATURE, AIR, FIRE -> throw new IllegalArgumentException("matter does not shine");
        };
        return new Hit(taken, 0, 0, energy - taken, 0);
    }
}
