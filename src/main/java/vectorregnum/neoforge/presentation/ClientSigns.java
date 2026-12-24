package vectorregnum.neoforge.presentation;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.neoforge.presentation.SettledImpactPayload.Medium;
import vectorregnum.neoforge.presentation.WorldSignPayload.Kind;

/** Keeps the quiet things that happen to single blocks. {@link MoteForms} knows how they look. */
final class ClientSigns {
    static final int MAX_SIGNS = 48;
    private static final int MAX_KNOWN = 256;
    /** Mana that comes through a wall is told again every second. A late word must not break it off. */
    private static final int KEPT = 32;
    /** Seconds in which it comes and goes. */
    private static final double FADE = .6, FELT = 1.3;
    private static final List<Sign> SIGNS = new ArrayList<>();
    private static final ArrayDeque<Long> KNOWN = new ArrayDeque<>();
    private static ClientLevel level;

    private static final class Sign {
        final WorldSignPayload sent;
        final long began;
        final double seed;
        long until;
        double power;

        Sign(WorldSignPayload sent, long now) {
            this.sent = sent;
            began = now;
            until = now + KEPT;
            power = sent.power();
            // The same place always looks the same, so a crack does not move when it opens again.
            seed = Math.floorMod(sent.at().hashCode() * 31L + sent.out().ordinal(), 997L) / 997.0;
        }
    }

    private ClientSigns() {}

    static void clear() {
        SIGNS.clear();
        KNOWN.clear();
    }

    /** Whether this was drawn here, so the particles that carry the same number are not wanted. */
    static boolean draws(long id) { return KNOWN.contains(id); }

    static void start(WorldSignPayload sent) {
        var now = Minecraft.getInstance().level;
        if (now != level) clear();
        level = now;
        if (level == null || !ClientDrawnEffects.available()) return;
        if (KNOWN.size() >= MAX_KNOWN) KNOWN.removeFirst();
        KNOWN.addLast(sent.id());
        long time = level.getGameTime();
        if (sent.kind() == Kind.SEEPING) for (var sign : SIGNS) if (sign.sent.kind() == Kind.SEEPING && sign.sent.out() == sent.out() && sign.sent.at().equals(sent.at())) {
            sign.until = time + KEPT;
            // It swells and drops slowly, as the pressure does.
            sign.power += (sent.power() - sign.power) * .5;
            return;
        }
        // What is told again while it can still be seen would only lie on top of itself.
        for (var sign : SIGNS) if (sign.sent.kind() == sent.kind() && sign.sent.at().equals(sent.at()) && time - sign.began < 20 * whole(sign) - 5) return;
        if (NearestFirst.room(SIGNS, MAX_SIGNS, NearestFirst.distance(sent.at()), old -> NearestFirst.distance(old.sent.at()))) SIGNS.add(new Sign(sent, time));
    }

    /** How long it can be seen, in seconds. */
    private static double whole(Sign sign) {
        return switch (sign.sent.kind()) {
            case SEEPING -> (sign.until - sign.began) / 20.0;
            case BOILED -> MoteForms.steamTime(1);
            case HISSED -> MoteForms.hissTime(sign.power);
            case MELTED -> MoteForms.MELT;
            case FROZE -> MoteForms.FREEZE;
            case CHILLED -> MoteForms.RIME_TIME;
            case WARM -> MoteForms.warmTime(sign.power);
            case FELT -> FELT;
        };
    }

    static void collect(List<Shown> shown, Vec3 eye, double partial) {
        if (SIGNS.isEmpty()) return;
        if (Minecraft.getInstance().level != level) { clear(); return; }
        long now = level.getGameTime();
        var settings = ClientPresentationRuntime.accessibility();
        boolean still = settings.reducedMotion();
        double bright = settings.photosensitive() ? .7 : 1;
        for (var signs = SIGNS.iterator(); signs.hasNext();) {
            var sign = signs.next();
            var sent = sign.sent;
            boolean lasting = sent.kind() == Kind.SEEPING;
            double real = Math.max(0, now - sign.began + partial) / 20, whole = whole(sign);
            if (real >= whole) { signs.remove(); continue; }
            // Where nothing may move, the moment that tells the most is held while it fades.
            double t = still ? lasting ? 1 : whole * .4 : real, fade = bright * (still && !lasting ? 1 - real / whole : 1);
            double light = Math.min(1, real / FADE) * Math.min(1, (whole - real) / FADE);
            // Steam is white, not the color of water.
            var ink = CastForms.ink(sent.kind() == Kind.BOILED || sent.kind() == Kind.HISSED ? PresentationElement.AIR : sent.element(), Medium.AIR);
            shown.add(Shown.near(eye, sent.at(), 1.6, (out, detail) -> {
                out.at(sent.at().subtract(eye), ink, fade, still ? 0 : detail);
                switch (sent.kind()) {
                    case SEEPING -> MoteForms.seep(out, Vec3.atLowerCornerOf(sent.out().getNormal()), sign.power, t, light, sign.seed);
                    case BOILED -> MoteForms.boil(out, t, sign.seed);
                    case HISSED -> MoteForms.hiss(out, sign.power, t, sign.seed);
                    case MELTED -> MoteForms.melt(out, t, sign.seed);
                    case FROZE -> MoteForms.freeze(out, t, sign.seed);
                    case CHILLED -> MoteForms.rime(out, sign.power, t, sign.seed);
                    case WARM -> MoteForms.warmth(out, sign.power, t, sign.seed);
                    case FELT -> MoteForms.touch(out, sent.element(), sign.power, t, FELT, sign.seed);
                }
            }));
        }
    }
}
