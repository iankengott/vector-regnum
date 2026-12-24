package vectorregnum.neoforge.presentation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.neoforge.presentation.SpellAuraPayload.Kind;

class SpellAuraPayloadTest {
    private static final Vec3 AT = new Vec3(1.5, -60, 2e7);
    private static final int NOBODY = SpellAuraPayload.NOBODY, MAX = SpellAuraPayload.MAX_TICKS;
    private static final int ARCANE = PresentationElement.ARCANE.ordinal();

    private static RegistryFriendlyByteBuf buffer() { return new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY); }

    private static int body(Kind kind) { return kind == Kind.REACH ? NOBODY : 7; }

    private static float widest(Kind kind) { return kind == Kind.GAZE ? 180 : 32; }

    @Test
    void everyKindAndElementArrivesAsItWasSent() {
        for (var kind : Kind.values()) for (var element : PresentationElement.values()) {
            arrives(new SpellAuraPayload(0, kind, element, body(kind), NOBODY, Vec3.ZERO, 0, 1, -1, 0, 0, false));
            arrives(new SpellAuraPayload(Long.MAX_VALUE, kind, element, body(kind), 9, AT, MAX, MAX, MAX, widest(kind), SpellAuraPayload.MAX_ENERGY, true));
        }
    }

    private static void arrives(SpellAuraPayload sent) {
        var buffer = buffer();
        SpellAuraPayload.CODEC.encode(buffer, sent);
        assertEquals(sent, SpellAuraPayload.CODEC.decode(buffer));
        assertEquals(0, buffer.readableBytes());
    }

    @Test
    void refusesWhatCouldNotBeShown() {
        refused(-1, Kind.SLOW, 7, 9, AT, 1, 10, -1, 0);
        refused(1, null, 7, 9, AT, 1, 10, -1, 0);
        refused(1, Kind.SLOW, -2, 9, AT, 1, 10, -1, 0);
        refused(1, Kind.SLOW, 7, -2, AT, 1, 10, -1, 0);
        refused(1, Kind.SLOW, 7, 9, null, 1, 10, -1, 0);
        for (var at : new Vec3[] {new Vec3(Double.NaN, 0, 0), new Vec3(0, Double.NaN, 0), new Vec3(0, 0, Double.NaN),
                new Vec3(4e7, 0, 0), new Vec3(0, -4e7, 0), new Vec3(0, 0, Double.POSITIVE_INFINITY)})
            refused(1, Kind.SLOW, 7, 9, at, 1, 10, -1, 0);
        refused(1, Kind.SLOW, 7, 9, AT, -1, 10, -1, 0);
        refused(1, Kind.SLOW, 7, 9, AT, 0, 0, -1, 0);
        refused(1, Kind.SLOW, 7, 9, AT, 0, MAX + 1, -1, 0);
        refused(1, Kind.SLOW, 7, 9, AT, 11, 10, -1, 0);
        refused(1, Kind.SLOW, 7, 9, AT, 1, 10, -2, 0);
        refused(1, Kind.SLOW, 7, 9, AT, 1, 10, 11, 0);
        for (var kind : Kind.values()) {
            for (float amount : new float[] {-.1F, Float.NaN, widest(kind) + .1F})
                refused(1, kind, body(kind), 9, AT, 1, 10, -1, amount);
            // Only a reach is around a place; everything else is on a body.
            refused(1, kind, kind == Kind.REACH ? 7 : NOBODY, 9, AT, 1, 10, -1, 0);
        }
        assertThrows(IllegalArgumentException.class, () -> new SpellAuraPayload(1, Kind.SLOW, null, 7, 9, AT, 1, 10, -1, 0, 0, false));
        for (float energy : new float[] {-.1F, Float.NaN, SpellAuraPayload.MAX_ENERGY + 1})
            assertThrows(IllegalArgumentException.class, () -> new SpellAuraPayload(1, Kind.REACH, PresentationElement.ICE, NOBODY, NOBODY, AT, 1, 10, 5, 4, energy, false));
    }

    private static void refused(long id, Kind kind, int body, int other, Vec3 at, int age, int ticks, int strikes, float amount) {
        assertThrows(IllegalArgumentException.class,
                () -> new SpellAuraPayload(id, kind, PresentationElement.SOUND, body, other, at, age, ticks, strikes, amount, 0, false),
                () -> kind + " body " + body + " other " + other + " at " + at + " " + age + "/" + ticks + " strikes " + strikes + " amount " + amount);
    }

    @Test
    void aBadPacketIsRefusedWhileBeingRead() {
        int slow = Kind.SLOW.ordinal(), reach = Kind.REACH.ordinal();
        // What is written by hand here is a good packet until one thing in it is wrong.
        assertEquals(Kind.SLOW, SpellAuraPayload.CODEC.decode(written(1, slow, ARCANE, 7, 9, AT, 1, 10, -1, 0)).kind());
        broken(written(-1, slow, ARCANE, 7, 9, AT, 1, 10, -1, 0));
        broken(written(1, Kind.values().length, ARCANE, 7, 9, AT, 1, 10, -1, 0));
        broken(written(1, 255, ARCANE, 7, 9, AT, 1, 10, -1, 0));
        broken(written(1, slow, PresentationElement.values().length, 7, 9, AT, 1, 10, -1, 0));
        broken(written(1, slow, ARCANE, -2, 9, AT, 1, 10, -1, 0));
        broken(written(1, slow, ARCANE, NOBODY, 9, AT, 1, 10, -1, 0));
        broken(written(1, reach, ARCANE, 7, 9, AT, 1, 10, -1, 0));
        broken(written(1, slow, ARCANE, 7, -2, AT, 1, 10, -1, 0));
        broken(written(1, slow, ARCANE, 7, 9, new Vec3(0, Double.NaN, 0), 1, 10, -1, 0));
        broken(written(1, slow, ARCANE, 7, 9, AT, -1, 10, -1, 0));
        broken(written(1, slow, ARCANE, 7, 9, AT, 0, 0, -1, 0));
        broken(written(1, slow, ARCANE, 7, 9, AT, 1, MAX + 1, -1, 0));
        broken(written(1, slow, ARCANE, 7, 9, AT, 11, 10, -1, 0));
        broken(written(1, slow, ARCANE, 7, 9, AT, 1, 10, -2, 0));
        broken(written(1, slow, ARCANE, 7, 9, AT, 1, 10, 11, 0));
        broken(written(1, slow, ARCANE, 7, 9, AT, 1, 10, -1, Float.NaN));
        broken(written(1, slow, ARCANE, 7, 9, AT, 1, 10, -1, 33));
        // Cut short at every length.
        var whole = written(1, slow, ARCANE, 7, 9, AT, 1, 10, -1, 0);
        for (int length = 0; length < whole.readableBytes(); length++)
            broken(new RegistryFriendlyByteBuf(whole.copy(0, length), RegistryAccess.EMPTY));
    }

    private static void broken(RegistryFriendlyByteBuf buffer) {
        assertThrows(DecoderException.class, () -> SpellAuraPayload.CODEC.decode(buffer));
    }

    private static RegistryFriendlyByteBuf written(long id, int kind, int element, int body, int other, Vec3 at, int age, int ticks,
            int strikes, float amount) {
        var buffer = buffer();
        buffer.writeVarLong(id);
        buffer.writeByte(kind);
        buffer.writeByte(element);
        buffer.writeVarInt(body);
        buffer.writeVarInt(other);
        buffer.writeVec3(at);
        buffer.writeVarInt(age);
        buffer.writeVarInt(ticks);
        buffer.writeVarInt(strikes);
        buffer.writeFloat(amount);
        buffer.writeFloat(0);
        buffer.writeBoolean(false);
        return buffer;
    }
}
