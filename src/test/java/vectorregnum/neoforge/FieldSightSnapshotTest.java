package vectorregnum.neoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import java.util.List;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import vectorregnum.core.physics.FieldGeometry.Falloff;

class FieldSightSnapshotTest {
    @Test
    void unchangedFieldsGoOutAgainWellBeforeTheClientDropsThem() {
        var field = new FieldSight.FieldView(new Vec3(3, 5, 7), new Vec3(1, 0, 0), 4, .5, 0);
        var same = new FieldSight.FieldView(new Vec3(3, 5, 7), new Vec3(1, 0, 0), 4, .5, 0);
        var weaker = new FieldSight.FieldView(new Vec3(3, 5, 7), new Vec3(1, 0, 0), 4, .4, 0);
        var view = new FieldSight.View(Level.OVERWORLD);
        assertFalse(view.has(List.of(), 100, 5000), "the first view always goes out");
        view.sent(List.of(field), 100, 5000);
        assertTrue(view.has(List.of(same), 105, 5250));
        assertFalse(view.has(List.of(weaker), 105, 5250));
        assertFalse(view.has(List.of(), 105, 5250), "nothing left to see clears at once");
        assertFalse(view.has(List.of(same), 110, 5500));
        assertFalse(view.has(List.of(same), 105, 5400), "a slow server counts the clock");
        view.sent(List.of(), 110, 5500);
        assertTrue(view.has(List.of(), 9000, 900000), "an empty view cannot expire");
    }

    @Test
    void bothRealAndClearSnapshotsRetainTheSendingDimension() {
        var field = new FieldSight.FieldView(new Vec3(3, 5, 7), new Vec3(1, 0, 0), .6, .8, -.5);
        assertEquals(0, field.spatialStrength());
        var linear = new FieldSight.FieldView(new Vec3(3, 5, 7), new Vec3(1, 0, 0), 8, 0, -.5, .5, Falloff.LINEAR);
        var quadratic = new FieldSight.FieldView(new Vec3(0, 4, 3), new Vec3(-1, 0, 0), 4, .125, .4, .5,
                Falloff.QUADRATIC);
        var repel = new FieldSight.FieldView(new Vec3(0, 4, 3), new Vec3(0, 1, 0), 4, 0, 0, .25, Falloff.LINEAR, -1);
        assertWireRoundTrip(new FieldSight.Snapshot(Level.NETHER.location(), List.of(field, linear, quadratic, repel)));
        assertWireRoundTrip(new FieldSight.Snapshot(Level.OVERWORLD.location(), List.of()));
    }

    @Test
    void aValidDimensionDoesNotAllowAnOversizedFieldList() {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            buffer.writeResourceLocation(Level.OVERWORLD.location());
            buffer.writeVarInt(9);
            assertThrows(DecoderException.class, () -> FieldSight.Snapshot.CODEC.decode(buffer));
        } finally {
            buffer.release();
        }
    }

    @Test
    void rejectsInvalidFalloffAndNonFiniteOrOutOfRangeSpatialStrength() {
        assertBadShape(0.25, 3);
        assertBadShape(0.25, -1);
        assertBadShape(Double.NaN, 1);
        assertBadShape(Double.POSITIVE_INFINITY, 1);
        assertBadShape(-0.01, 1);
        assertBadShape(1.01, 1);
    }

    @Test
    void rejectsMalformedOrOversizedDimensionBeforeAllocatingFields() {
        for (String id : List.of("INVALID:Id", "minecraft:", "nether", "minecraft:" + "a".repeat(257))) {
            var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
            try {
                buffer.writeUtf(id);
                buffer.writeVarInt(0);
                assertThrows(DecoderException.class, () -> FieldSight.Snapshot.CODEC.decode(buffer));
            } finally {
                buffer.release();
            }
        }
    }

    private static void assertBadShape(double spatialStrength, int falloff) {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            buffer.writeResourceLocation(Level.OVERWORLD.location());
            buffer.writeVarInt(1);
            for (double number : new double[]{1, 2, 3, 1, 0, 0, 4, .15, -.5, spatialStrength})
                buffer.writeDouble(number);
            buffer.writeVarInt(falloff);
            buffer.writeByte(0);
            assertThrows(DecoderException.class, () -> FieldSight.Snapshot.CODEC.decode(buffer));
        } finally {
            buffer.release();
        }
    }

    private static void assertWireRoundTrip(FieldSight.Snapshot snapshot) {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            FieldSight.Snapshot.CODEC.encode(buffer, snapshot);
            assertEquals(snapshot, FieldSight.Snapshot.CODEC.decode(buffer));
            assertEquals(0, buffer.readableBytes());
        } finally {
            buffer.release();
        }
    }
}
