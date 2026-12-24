package vectorregnum.neoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.neoforge.presentation.SettledImpactPayload;
import vectorregnum.neoforge.presentation.SettledImpactPayload.Kind;
import vectorregnum.neoforge.presentation.SettledImpactPayload.Medium;

final class SettledImpactReceiptTest {
    @Test
    void directedExactHitAndSeparateAreaCenterRoundTripWithTheActualElementAndMedium() {
        var start = new Vec3(1.27, 11.62, -.2);
        var impact = new Vec3(8.55, 11.42, -.73);
        var center = new Vec3(8.85, 11.21, -.67);
        var value = new SettledImpactPayload(200, Level.NETHER.location(), Kind.DIRECTED, PresentationElement.ICE,
                Medium.WATER, start, impact, center, 3.25F, .425F);
        assertRoundTrip(value);
        assertEquals(1, value.visualTicks());
        assertEquals(start, value.start());
        assertEquals(impact, value.impact());
        assertEquals(center, value.areaCenter());
    }

    @Test
    void localAreaRoundTripsWithoutAnInventedPathAndReceiptsRejectInvalidEnvelopes() {
        var center = new Vec3(3, 10, 8);
        var value = new SettledImpactPayload(12, Level.OVERWORLD.location(), Kind.LOCAL, PresentationElement.EARTH,
                Medium.SOLID, center, center, center, 8, .9F);
        assertRoundTrip(value);
        assertEquals(0, value.visualTicks());
        assertFalse(SettledImpactPayload.boundedGeometry(Kind.LOCAL, Vec3.ZERO, center, center, 8));
        assertFalse(SettledImpactPayload.boundedGeometry(Kind.DIRECTED, center, center, center, 8));
        assertFalse(SettledImpactPayload.boundedGeometry(Kind.DIRECTED, Vec3.ZERO, new Vec3(25, 0, 0), center, 8));
        assertFalse(SettledImpactPayload.boundedGeometry(Kind.DIRECTED, Vec3.ZERO, center, new Vec3(0, 0, 28), 8));
        assertFalse(SettledImpactPayload.boundedGeometry(Kind.LOCAL, center, center, center, 25));
        assertFalse(SettledImpactPayload.withinRange(Vec3.ZERO, new Vec3(Double.NaN, 0, 0)));
        assertTrue(SettledImpactPayload.withinRange(new Vec3(30_000_000, 0, 0), new Vec3(29_999_976, 0, 0)));
        assertFalse(SettledImpactPayload.withinRange(new Vec3(30_000_001, 0, 0), new Vec3(29_999_976, 0, 0)));
        assertThrows(IllegalArgumentException.class, () -> new SettledImpactPayload(
                12, Level.OVERWORLD.location(), Kind.LOCAL, PresentationElement.ARCANE, Medium.AIR,
                center, center, center, 1, 0));
    }

    @Test
    void actualMeasuredEffectControlsStrengthAndNoUnapprovedDraftCanFinish() {
        assertEquals(5 * 2.56 / 96, SettledCastPresentation.measuredStrength(5, 0, 1), 1e-6);
        assertEquals((2 * 2.56 + 16 * .5 * 1.44) / 96, SettledCastPresentation.measuredStrength(2, 1.2, .5), 1e-6, "harm and motion are one energy");
        assertEquals(1, SettledCastPresentation.measuredStrength(75, 20, 1));
        assertEquals(0, SettledCastPresentation.measuredStrength(0, 0, 1));
        assertEquals(0, SettledCastPresentation.measuredStrength(-1, 1, 1));
        assertEquals(0, SettledCastPresentation.measuredStrength(Double.NaN, 1, 1));
        assertEquals(0, SettledCastPresentation.measuredStrength(1, Double.POSITIVE_INFINITY, 1));
        assertNull(SettledCastPresentation.finish(null, 1, java.util.List.of()));
        assertFalse(SettledCastPresentation.observesTarget(null, null));
        assertNull(SettledCastPresentation.captureLocal(null, Vec3.ZERO, PresentationElement.AIR, 4));
        assertNull(SettledCastPresentation.captureDirected(null, null, Vec3.ZERO, PresentationElement.FIRE, 3));
    }

    @Test
    void wireRefusesUnknownKindsElementsMediaDimensionTokensAndTrailingData() {
        assertMalformed("the_nether", 0, 1, 0, false);
        assertMalformed("minecraft:the_nether", 2, 1, 0, false);
        assertMalformed("minecraft:the_nether", 0, 255, 0, false);
        assertMalformed("minecraft:the_nether", 0, 1, 3, false);
        assertMalformed("minecraft:the_nether", 0, 1, 0, true);
    }

    private static void assertMalformed(String dimension, int kind, int element, int medium, boolean suffix) {
        var b = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            b.writeVarLong(1);
            b.writeUtf(dimension);
            b.writeByte(kind);
            b.writeByte(element);
            b.writeByte(medium);
            for (double component : new double[]{2, 3, 4, 4, 3, 4, 4, 3, 4}) b.writeDouble(component);
            b.writeFloat(3);
            b.writeFloat(.5F);
            if (suffix) b.writeByte(0);
            assertThrows(DecoderException.class, () -> SettledImpactPayload.CODEC.decode(b));
        } finally {
            b.release();
        }
    }

    private static void assertRoundTrip(SettledImpactPayload payload) {
        var b = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            SettledImpactPayload.CODEC.encode(b, payload);
            assertEquals(payload, SettledImpactPayload.CODEC.decode(b));
            assertFalse(b.isReadable());
        } finally {
            b.release();
        }
    }
}
