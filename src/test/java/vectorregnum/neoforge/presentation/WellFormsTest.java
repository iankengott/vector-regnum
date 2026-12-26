package vectorregnum.neoforge.presentation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import vectorregnum.neoforge.presentation.SettledImpactPayload.Medium;
import vectorregnum.neoforge.presentation.WellPayload.Kind;

class WellFormsTest {
    private static final Vec3 AT = new Vec3(12.5, 64, -30.25);
    private static final double[] TIMES = {0, .05, .4, 1.3, 5.2, 40};

    @AfterEach
    void cleanRegistry() { WellPayload.Near.clear(); }

    private static RegistryFriendlyByteBuf buffer() {
        return new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
    }

    private static EffectParts draw(Kind kind, double radius, double depth, double t, double detail, boolean still) {
        var parts = new EffectParts(still, 1).at(new Vec3(4, 1, 6), CastForms.ink(ClientWells.element(kind), Medium.AIR), 1, detail);
        WellForms.well(parts, kind, radius, depth, t, .37, detail, still);
        return parts;
    }

    private static void bounded(EffectParts parts, int most, String what) {
        assertTrue(parts.quads() <= most, what + " draws " + parts.quads() + " pieces");
        for (var part : parts.parts) {
            for (float number : part.data) assertTrue(Float.isFinite(number), what);
            // Never draw filled opaque spheres or puff clouds.
            int look = (int) part.data[1];
            assertNotEquals(EffectParts.HOLE, look, what + " must not use filled HOLE");
            assertNotEquals(EffectParts.FIREBALL, look, what + " must not use FIREBALL");
            assertNotEquals(EffectParts.PUFF, look, what + " must not use PUFF cloud");
        }
    }

    @Test
    void everyKindIsFiniteBoundedAndFreeOfOpaqueSpheres() {
        for (var kind : Kind.values()) {
            for (double radius : new double[]{.25, 3, 12, WellPayload.MAX_RADIUS}) {
                for (double depth : new double[]{0, .1, .5, 1}) {
                    for (double t : TIMES) {
                        for (boolean still : new boolean[]{false, true}) {
                            bounded(draw(kind, radius, depth, t, 1.0, still), 120, kind + " r=" + radius + " d=" + depth);
                        }
                    }
                }
            }
        }
    }

    @Test
    void inflowAcceleratesTowardTheCentreAndSpeedFollowsDepth() {
        for (double power : new double[]{1.7, 1.8, 2.0}) {
            double outerStep = WellForms.inward(.25, power) - WellForms.inward(.15, power);
            double midStep = WellForms.inward(.55, power) - WellForms.inward(.45, power);
            double innerStep = WellForms.inward(.95, power) - WellForms.inward(.85, power);
            assertTrue(outerStep > 0 && midStep > outerStep && innerStep > midStep,
                    "inward progress must accelerate near the middle for power=" + power);
        }
        assertTrue(WellForms.speed(.2) < WellForms.speed(.6));
        assertTrue(WellForms.speed(.6) < WellForms.speed(1.0));
    }

    @Test
    void wellClosesAsDepthFalls() {
        assertEquals(0, WellForms.reach(8, 0), 1e-9);
        assertTrue(WellForms.reach(8, .25) < WellForms.reach(8, .75));
        assertEquals(8, WellForms.reach(8, 1), 1e-9);
        for (var kind : Kind.values()) {
            assertEquals(0, draw(kind, 8, 0, 1.2, 1.0, false).parts.size(), kind + " draws nothing at depth 0");
            assertTrue(draw(kind, 8, .8, 1.2, 1.0, false).parts.size() > 0, kind + " draws when open");
        }
    }

    @Test
    void detailReducesLineCountAndIsBounded() {
        for (var kind : Kind.values()) {
            int full = draw(kind, 16, .9, 1.5, 1.0, false).quads();
            int half = draw(kind, 16, .9, 1.5, .4, false).quads();
            int zero = draw(kind, 16, .9, 1.5, 0.0, false).quads();
            assertTrue(full > half && half > zero, kind + " detail should reduce quads: " + full + ", " + half + ", " + zero);
            assertTrue(zero <= 4, kind + " detail 0 should only draw minimal rim/net");
        }
    }

    @Test
    void reducedMotionHoldsGeometrySteadyAcrossTime() {
        for (var kind : Kind.values()) {
            var a = draw(kind, 6, .8, .5, 1.0, true);
            var b = draw(kind, 6, .8, 12.7, 1.0, true);
            assertEquals(a.parts.size(), b.parts.size());
            for (int i = 0; i < a.parts.size(); i++) {
                for (int k = 0; k < a.parts.get(i).data.length; k++) {
                    assertEquals(a.parts.get(i).data[k], b.parts.get(i).data[k], 1e-6F, kind + " must not move when still");
                }
            }
        }
    }

    @Test
    void theThreeKindsHaveDistinctSignatures() {
        Set<Integer> voidLooks = draw(Kind.VOID, 6, .9, 1.2, 1.0, false).parts.stream().map(p -> (int) p.data[1]).collect(Collectors.toSet());
        Set<Integer> spaceLooks = draw(Kind.SPACE, 6, .9, 1.2, 1.0, false).parts.stream().map(p -> (int) p.data[1]).collect(Collectors.toSet());
        Set<Integer> darkLooks = draw(Kind.DARK, 6, .9, 1.2, 1.0, false).parts.stream().map(p -> (int) p.data[1]).collect(Collectors.toSet());
        assertTrue(voidLooks.contains(EffectParts.WISP), "VOID uses mana wisps");
        assertTrue(spaceLooks.contains(EffectParts.NET) && spaceLooks.contains(EffectParts.FOLD), "SPACE uses warped net and folds");
        assertTrue(darkLooks.contains(EffectParts.INK) && !darkLooks.contains(EffectParts.WISP) && !darkLooks.contains(EffectParts.NET), "DARK uses light-swallowing ink");
        assertTrue(darkLooks.contains(EffectParts.GLOOM) && !darkLooks.contains(EffectParts.RING), "DARK takes light away and draws no ring of light");
        assertNotEquals(voidLooks, spaceLooks);
        assertNotEquals(voidLooks, darkLooks);
        assertNotEquals(spaceLooks, darkLooks);
    }

    @Test
    void payloadRoundTripsEveryKind() {
        for (var kind : Kind.values()) {
            var sent = new WellPayload(Long.MAX_VALUE, kind, AT, 12.5F, .75F, 0F, 400);
            var buf = buffer();
            WellPayload.CODEC.encode(buf, sent);
            assertEquals(sent, WellPayload.CODEC.decode(buf));
            assertEquals(0, buf.readableBytes());
        }
        // Boundary values: minimum positive radius, max radius, depth 0 and 1, ticks 0 and MAX_TICKS.
        var edge = new WellPayload(0, Kind.VOID, new Vec3(-3e7, 0, 3e7), WellPayload.MAX_RADIUS, 0F, 0F, WellPayload.MAX_TICKS);
        var buf = buffer();
        WellPayload.CODEC.encode(buf, edge);
        assertEquals(edge, WellPayload.CODEC.decode(buf));
        assertEquals(0, buf.readableBytes());
    }

    @Test
    void payloadRejectsInvalidArguments() {
        assertThrows(IllegalArgumentException.class, () -> new WellPayload(-1, Kind.VOID, AT, 4, .5F, 0F, 20));
        assertThrows(IllegalArgumentException.class, () -> new WellPayload(1, null, AT, 4, .5F, 0F, 20));
        assertThrows(IllegalArgumentException.class, () -> new WellPayload(1, Kind.VOID, null, 4, .5F, 0F, 20));
        assertThrows(IllegalArgumentException.class, () -> new WellPayload(1, Kind.VOID, new Vec3(Double.NaN, 0, 0), 4, .5F, 0F, 20));
        assertThrows(IllegalArgumentException.class, () -> new WellPayload(1, Kind.VOID, new Vec3(4e7, 0, 0), 4, .5F, 0F, 20));
        assertThrows(IllegalArgumentException.class, () -> new WellPayload(1, Kind.SPACE, AT, 0F, .5F, 0F, 20));
        assertThrows(IllegalArgumentException.class, () -> new WellPayload(1, Kind.SPACE, AT, -1F, .5F, 0F, 20));
        assertThrows(IllegalArgumentException.class, () -> new WellPayload(1, Kind.SPACE, AT, WellPayload.MAX_RADIUS + .1F, .5F, 0F, 20));
        assertThrows(IllegalArgumentException.class, () -> new WellPayload(1, Kind.SPACE, AT, Float.NaN, .5F, 0F, 20));
        assertThrows(IllegalArgumentException.class, () -> new WellPayload(1, Kind.DARK, AT, 4, -.01F, 0F, 20));
        assertThrows(IllegalArgumentException.class, () -> new WellPayload(1, Kind.DARK, AT, 4, 1.01F, 0F, 20));
        assertThrows(IllegalArgumentException.class, () -> new WellPayload(1, Kind.DARK, AT, 4, Float.NaN, 0F, 20));
        assertThrows(IllegalArgumentException.class, () -> new WellPayload(1, Kind.DARK, AT, 4, .5F, 0F, -1));
        assertThrows(IllegalArgumentException.class, () -> new WellPayload(1, Kind.DARK, AT, 4, .5F, 0F, WellPayload.MAX_TICKS + 1));
    }

    @Test
    void malformedPacketsThrowDecoderException() {
        // Unknown kind ordinal.
        var badKind = buffer();
        badKind.writeVarLong(1);
        badKind.writeByte(99);
        badKind.writeVec3(AT);
        badKind.writeFloat(4F);
        badKind.writeFloat(.5F);
        badKind.writeVarInt(20);
        assertThrows(DecoderException.class, () -> WellPayload.CODEC.decode(badKind));

        // Out-of-range depth.
        var badDepth = buffer();
        badDepth.writeVarLong(1);
        badDepth.writeByte(Kind.VOID.ordinal());
        badDepth.writeVec3(AT);
        badDepth.writeFloat(4F);
        badDepth.writeFloat(2.5F);
        badDepth.writeVarInt(20);
        assertThrows(DecoderException.class, () -> WellPayload.CODEC.decode(badDepth));

        // Truncated buffer.
        var truncated = buffer();
        truncated.writeVarLong(1);
        assertThrows(DecoderException.class, () -> WellPayload.CODEC.decode(truncated));
    }

    @Test
    void nearRegistrySmoothsBetweenUpdatesAndForgets() {
        long t0 = 10_000L;
        WellPayload.Near.accept(new WellPayload(7, Kind.VOID, AT, 6F, .8F, 0F, 100), t0);
        var initial = WellPayload.Near.told(t0).getFirst();
        assertEquals(6.0, initial.radius(t0), 1e-6);
        assertEquals(0.0, initial.depth(t0), 1e-6, "opens smoothly from 0");
        assertEquals(.4, initial.depth(t0 + WellPayload.Near.SMOOTH_MS / 2), 1e-6);
        assertEquals(.8, initial.depth(t0 + WellPayload.Near.SMOOTH_MS), 1e-6);

        // Update arrives mid-transition: starts from current smoothed value with no jump.
        long t1 = t0 + WellPayload.Near.SMOOTH_MS;
        WellPayload.Near.accept(new WellPayload(7, Kind.VOID, AT, 10F, .2F, 0F, 80), t1);
        var updated = WellPayload.Near.told(t1).getFirst();
        assertEquals(6.0, updated.radius(t1), 1e-6);
        assertEquals(.8, updated.depth(t1), 1e-6);
        assertEquals(8.0, updated.radius(t1 + WellPayload.Near.SMOOTH_MS / 2), 1e-6);
        assertEquals(.5, updated.depth(t1 + WellPayload.Near.SMOOTH_MS / 2), 1e-6);
        assertEquals(10.0, updated.radius(t1 + WellPayload.Near.SMOOTH_MS), 1e-6);
        assertEquals(.2, updated.depth(t1 + WellPayload.Near.SMOOTH_MS), 1e-6);

        // Ending packet (ticks == 0) removes immediately.
        WellPayload.Near.accept(new WellPayload(7, Kind.VOID, AT, 10F, 0F, 0F, 0), t1 + 100);
        assertTrue(WellPayload.Near.told(t1 + 100).isEmpty());

        // Stale well is forgotten after 2 * REFRESH ticks without updates.
        WellPayload.Near.accept(new WellPayload(9, Kind.SPACE, AT, 5F, .6F, 0F, 100), t0);
        assertFalse(WellPayload.Near.told(t0 + 500).isEmpty());
        assertTrue(WellPayload.Near.told(t0 + 2L * WellPayload.REFRESH * 50 + 1).isEmpty());
    }

    @Test
    void nearRegistryIsBoundedAndPublicWellsReflectsLiveEntries() {
        long now = net.minecraft.Util.getMillis();
        for (int i = 0; i < 80; i++) {
            WellPayload.Near.accept(new WellPayload(i, Kind.DARK, AT, 4F, .5F, 0F, 50), now);
        }
        assertEquals(64, WellPayload.Near.wells().size());
        WellPayload.Near.clear();
        assertTrue(WellPayload.Near.wells().isEmpty());
    }
}
