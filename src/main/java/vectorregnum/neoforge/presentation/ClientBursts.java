package vectorregnum.neoforge.presentation;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import vectorregnum.neoforge.presentation.SettledImpactPayload.Medium;
import vectorregnum.neoforge.presentation.SpellBurstPayload.Kind;

/** Keeps what has just gone off besides a blast, which {@link ClientCasts} has. {@link BurstForms} knows how it looks. */
final class ClientBursts {
    static final int MAX_BURSTS = 24;
    /** The older traces of an event go on longer than its picture, so its number is remembered longer too. */
    private static final int MAX_KNOWN = 256;
    /** An element that got loose goes out in this many arms. */
    private static final int ARMS = 6;
    /** Which way the figure of a lasting effect lies when there is no hand it came apart in. */
    private static final Vec3 LEANING = new Vec3(.6, .5, .6).normalize(), BELOW = new Vec3(0, -.5, 0);
    private static final List<Burst> BURSTS = new ArrayList<>();
    private static final ArrayDeque<Long> KNOWN = new ArrayDeque<>();
    private static ClientLevel level;

    private record Burst(SpellBurstPayload sent, long began, double seed) {}

    private ClientBursts() {}

    static void clear() {
        BURSTS.clear();
        KNOWN.clear();
    }

    /** Whether the server tells of these at all, so that guesses from the spell's program are not wanted. */
    static boolean told() {
        var connection = Minecraft.getInstance().getConnection();
        return connection != null && connection.hasChannel(SpellBurstPayload.TYPE);
    }

    /** Whether this was drawn here, so the particles that carry the same number are not wanted. */
    static boolean draws(long id) { return KNOWN.contains(id); }

    static void start(SpellBurstPayload sent) {
        var now = Minecraft.getInstance().level;
        if (now != level) clear();
        level = now;
        if (level == null || !ClientDrawnEffects.available() || KNOWN.contains(sent.id())) return;
        if (KNOWN.size() >= MAX_KNOWN) KNOWN.removeFirst();
        KNOWN.addLast(sent.id());
        if (NearestFirst.room(BURSTS, MAX_BURSTS, NearestFirst.distance(sent.at()), old -> NearestFirst.distance(old.sent.at())))
            BURSTS.add(new Burst(sent, level.getGameTime(), (sent.id() * .618034) % 1));
    }

    /** How long it can be seen, in seconds. */
    private static double whole(Kind kind) {
        return switch (kind) {
            case DETONATED -> BurstForms.DETONATION;
            case ESCAPED -> BurstForms.ESCAPE;
            case MISCAST -> BurstForms.MISCAST;
            case COLLAPSED -> BurstForms.FAULT;
            case BROKEN -> BurstForms.BROKEN_BLOCK;
            case CHANGED -> BurstForms.CHANGED_BLOCK;
        };
    }

    /** The moment that tells the most when nothing may move. */
    private static double still(Kind kind) {
        return switch (kind) {
            case DETONATED, CHANGED -> BurstForms.STILL;
            case ESCAPED -> .6;
            case MISCAST -> .5;
            case COLLAPSED -> .2;
            case BROKEN -> .15;
        };
    }

    static void collect(List<Shown> shown, Vec3 eye, double partial) {
        if (BURSTS.isEmpty()) return;
        var client = Minecraft.getInstance();
        if (client.level != level) { clear(); return; }
        long now = level.getGameTime();
        var settings = ClientPresentationRuntime.accessibility();
        boolean still = settings.reducedMotion();
        double bright = settings.photosensitive() ? .7 : 1;
        for (var bursts = BURSTS.iterator(); bursts.hasNext();) {
            var burst = bursts.next();
            var sent = burst.sent;
            double real = Math.max(0, now - burst.began + partial) / 20, whole = whole(sent.kind()), seed = burst.seed;
            if (real >= whole) { bursts.remove(); continue; }
            double fade = bright * (still ? 1 - real / whole : 1), t = still ? still(sent.kind()) : real;
            var element = sent.element();
            var ink = CastForms.ink(element, Medium.AIR);
            var at = sent.at();
            switch (sent.kind()) {
                case DETONATED -> {
                    var body = level.getEntity(sent.body());
                    if (body == null) continue;
                    boolean inside = body == client.player && client.options.getCameraType().isFirstPerson();
                    if (body != client.player && client.player != null && body.isInvisibleTo(client.player)) continue;
                    double height = body.getBbHeight();
                    var middle = body.getPosition((float) partial).add(0, height / 2, 0);
                    shown.add(Shown.near(eye, middle, 2.5, (out, detail) -> BurstForms.detonate(out.at(middle.subtract(eye), ink, fade, still ? 0 : detail), height, inside, sent.size(), t, seed)));
                }
                case ESCAPED -> shown.add(Shown.near(eye, at, sent.size() + 1, (out, detail) ->
                        BurstForms.escape(out.at(at.subtract(eye), ink, fade, still ? 0 : detail), element, sent.size(), ARMS, t, seed)));
                case MISCAST -> shown.add(Shown.along(eye, at, at.add(sent.toward()), 2, (out, detail) ->
                        BurstForms.miscast(out.at(at.subtract(eye), ink, fade, still ? 0 : detail), element, sent.toward(), t, seed)));
                case COLLAPSED -> shown.add(Shown.near(eye, at, 2, (out, detail) ->
                        BurstForms.fault(out.at(at.subtract(eye), ink, fade, still ? 0 : detail), element, BELOW, LEANING, false, t, .6, seed)));
                case BROKEN -> {
                    double wide = 2 + Math.sqrt(sent.blocks().stream().mapToDouble(pos -> pos.distSqr(BlockPos.ZERO)).max().orElse(0));
                    shown.add(Shown.near(eye, at, wide, (out, detail) -> BurstForms.broken(out.at(at.subtract(eye), ink, fade, still ? 0 : detail), element, sent.blocks(), t, seed)));
                }
                case CHANGED -> {
                    for (var pos : sent.blocks()) {
                        var middle = at.add(Vec3.atCenterOf(pos));
                        shown.add(Shown.near(eye, middle, 1.5, (out, detail) -> BurstForms.changed(out.at(middle.subtract(eye), ink, fade, still ? 0 : detail), element, t, seed)));
                    }
                }
            }
        }
    }
}
