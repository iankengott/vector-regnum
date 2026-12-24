package vectorregnum.neoforge.presentation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.neoforge.presentation.SpellBurstPayload.Kind;

class SpellBurstPayloadTest {
    private static final int NOBODY = SpellBurstPayload.NOBODY, MOST = SpellBurstPayload.MAX_OFFSET;
    private static final Vec3 AT = new Vec3(1.5, -60.25, 2e7), CORNER = new Vec3(-3, -60, 2e7), WAY = new Vec3(3, 1, -2);
    private static final List<BlockPos> ONE = List.of(BlockPos.ZERO), NONE = List.of();

    private static SpellBurstPayload burst(Kind kind, int body, Vec3 at, Vec3 toward, float size, List<BlockPos> blocks) {
        return new SpellBurstPayload(7, kind, PresentationElement.WATER, body, at, toward, size, blocks);
    }

    /** A good one of its kind. */
    private static SpellBurstPayload good(long id, Kind kind, PresentationElement element, List<BlockPos> blocks) {
        return new SpellBurstPayload(id, kind, element, kind == Kind.DETONATED ? 12 : NOBODY, kind.counts() ? CORNER : AT, kind == Kind.MISCAST ? WAY : Vec3.ZERO,
                kind == Kind.DETONATED ? .2F : kind == Kind.ESCAPED ? 4.5F : 0, kind.counts() ? blocks : NONE);
    }

    private static List<BlockPos> cube(int count) {
        var all = new ArrayList<BlockPos>();
        for (int i = 0; i < count; i++) all.add(new BlockPos(i % 5 - MOST, i / 5 % 5 - 2, MOST - i / 25));
        return all;
    }

    private static RegistryFriendlyByteBuf buffer() { return new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY); }

    @Test
    void everyKindAndElementArrivesAsItWasSentAndStaysSmall() {
        for (var kind : Kind.values()) for (var element : PresentationElement.values()) for (var blocks : List.of(ONE, cube(SpellBurstPayload.MAX_BLOCKS))) {
            var sent = good(Long.MAX_VALUE, kind, element, blocks);
            var buffer = buffer();
            SpellBurstPayload.CODEC.encode(buffer, sent);
            assertTrue(buffer.readableBytes() <= (kind.counts() ? 40 + 3 * blocks.size() : 64), kind + " takes " + buffer.readableBytes());
            assertEquals(sent, SpellBurstPayload.CODEC.decode(buffer));
            assertEquals(0, buffer.readableBytes());
        }
        // The least and the most are still allowed.
        burst(Kind.DETONATED, 0, AT, Vec3.ZERO, 0, NONE);
        burst(Kind.DETONATED, 0, AT, Vec3.ZERO, 1, NONE);
        burst(Kind.ESCAPED, NOBODY, AT, Vec3.ZERO, (float) SpellBurstPayload.MAX_REACH, NONE);
        burst(Kind.MISCAST, NOBODY, AT, new Vec3(0, SpellBurstPayload.MAX_REACH, 0), 0, NONE);
    }

    @Test
    void keepsItsOwnBlocks() {
        var moving = new BlockPos.MutableBlockPos(1, 2, 3);
        var blocks = new ArrayList<BlockPos>(List.of(moving));
        var sent = burst(Kind.BROKEN, NOBODY, CORNER, Vec3.ZERO, 0, blocks);
        moving.set(4, 5, 6);
        blocks.clear();
        assertEquals(List.of(new BlockPos(1, 2, 3)), sent.blocks());
    }

    @Test
    void refusesWhatCouldNotBeDrawn() {
        assertThrows(IllegalArgumentException.class, () -> good(-1, Kind.ESCAPED, PresentationElement.FIRE, NONE));
        assertThrows(IllegalArgumentException.class, () -> good(1, Kind.ESCAPED, null, NONE));
        refused(null, NOBODY, AT, Vec3.ZERO, 0, NONE);
        for (var kind : Kind.values()) {
            var fit = good(1, kind, PresentationElement.FIRE, ONE);
            refused(kind, -2, fit.at(), fit.toward(), fit.size(), fit.blocks());
            // Only a detonation names a body.
            refused(kind, kind == Kind.DETONATED ? NOBODY : 3, fit.at(), fit.toward(), fit.size(), fit.blocks());
            refused(kind, fit.body(), null, fit.toward(), fit.size(), fit.blocks());
            refused(kind, fit.body(), new Vec3(Double.NaN, 0, 0), fit.toward(), fit.size(), fit.blocks());
            refused(kind, fit.body(), new Vec3(4e7, 0, 0), fit.toward(), fit.size(), fit.blocks());
            refused(kind, fit.body(), fit.at(), null, fit.size(), fit.blocks());
            refused(kind, fit.body(), fit.at(), new Vec3(0, Double.NaN, 0), fit.size(), fit.blocks());
            refused(kind, fit.body(), fit.at(), kind == Kind.MISCAST ? new Vec3(0, 25, 0) : WAY, fit.size(), fit.blocks());
            for (float size : new float[]{-.1F, Float.NaN, kind == Kind.DETONATED ? 1.1F : kind == Kind.ESCAPED ? 24.1F : .1F})
                refused(kind, fit.body(), fit.at(), fit.toward(), size, fit.blocks());
            refused(kind, fit.body(), fit.at(), fit.toward(), fit.size(), null);
            // Blocks belong to what broke or changed blocks, and it always has some.
            refused(kind, fit.body(), fit.at(), fit.toward(), fit.size(), kind.counts() ? NONE : ONE);
        }
        for (var kind : List.of(Kind.BROKEN, Kind.CHANGED)) {
            refused(kind, NOBODY, AT, Vec3.ZERO, 0, ONE);
            refused(kind, NOBODY, CORNER, Vec3.ZERO, 0, cube(SpellBurstPayload.MAX_BLOCKS + 1));
            refused(kind, NOBODY, CORNER, Vec3.ZERO, 0, List.of(BlockPos.ZERO, BlockPos.ZERO));
            refused(kind, NOBODY, CORNER, Vec3.ZERO, 0, Collections.singletonList(null));
            for (var far : List.of(new BlockPos(MOST + 1, 0, 0), new BlockPos(0, -MOST - 1, 0), new BlockPos(0, 0, MOST + 1)))
                refused(kind, NOBODY, CORNER, Vec3.ZERO, 0, List.of(far));
        }
    }

    private static void refused(Kind kind, int body, Vec3 at, Vec3 toward, float size, List<BlockPos> blocks) {
        assertThrows(IllegalArgumentException.class, () -> burst(kind, body, at, toward, size, blocks), kind + " " + body + " " + at + " " + toward + " " + size + " " + blocks);
    }

    @Test
    void aBadPacketIsRefusedWhileBeingRead() {
        int broken = Kind.BROKEN.ordinal(), fire = PresentationElement.FIRE.ordinal();
        // What is written by hand here is a good packet until one thing in it is wrong.
        assertEquals(List.of(BlockPos.ZERO, new BlockPos(1, -1, 1)), SpellBurstPayload.CODEC.decode(written(1, broken, fire, CORNER, 0, 1)).blocks());
        bad(written(-1, broken, fire, CORNER, 0, 1));
        bad(written(1, Kind.values().length, fire, CORNER, 0, 1));
        bad(written(1, 255, fire, CORNER, 0, 1));
        bad(written(1, broken, PresentationElement.values().length, CORNER, 0, 1));
        bad(written(1, broken, fire, AT, 0, 1));
        bad(written(1, broken, fire, CORNER));
        bad(written(1, broken, fire, CORNER, 0, 0));
        bad(written(1, broken, fire, CORNER, 0, MOST + 1));
        bad(written(1, broken, fire, CORNER, new int[SpellBurstPayload.MAX_BLOCKS + 1]));
        var cut = written(1, broken, fire, CORNER, 0, 1);
        cut.writerIndex(cut.writerIndex() - 1);
        bad(cut);
        var hurt = buffer();
        hurt.writeVarLong(1);
        hurt.writeByte(Kind.DETONATED.ordinal());
        hurt.writeByte(fire);
        hurt.writeVec3(AT);
        hurt.writeVarInt(3);
        hurt.writeFloat(Float.NaN);
        bad(hurt);
    }

    private static void bad(RegistryFriendlyByteBuf buffer) { assertThrows(DecoderException.class, () -> SpellBurstPayload.CODEC.decode(buffer)); }

    /** One block for each number, that far along every axis and down. */
    private static RegistryFriendlyByteBuf written(long id, int kind, int element, Vec3 at, int... blocks) {
        var buffer = buffer();
        buffer.writeVarLong(id);
        buffer.writeByte(kind);
        buffer.writeByte(element);
        buffer.writeVec3(at);
        buffer.writeByte(blocks.length);
        for (int far : blocks) {
            buffer.writeByte(far);
            buffer.writeByte(-far);
            buffer.writeByte(far);
        }
        return buffer;
    }
}
