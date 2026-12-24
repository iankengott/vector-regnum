package vectorregnum.neoforge.presentation;

import io.netty.handler.codec.DecoderException;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.presentation.PresentationElement;

/**
 * One stage of a cast that anybody near it can see. It says what the server did and nothing about the spell's name,
 * its target or its cost.
 *
 * @param at the caster's eye, or where a flying spell started or landed
 * @param toward where the caster looks, how far a flying spell goes in one tick, or out of the face it hit
 * @param power how strongly the reserved mana shines, see {@link vectorregnum.core.physics.ManaGlow}, or how strongly a flying spell strikes, 0..1
 * @param size radius in blocks of what flies, or 0
 * @param age ticks of the stage that are over already, for who comes late
 */
public record CastStagePayload(long instanceId, UUID caster, Stage stage, PresentationElement element, Vec3 at,
        Vec3 toward, float power, float size, int age, int ticks) implements CustomPacketPayload {
    public static final String VERSION = "2";
    public static final int MAX_TICKS = 1_200;
    public static final double MAX_SPEED = 8, MAX_SIZE = 4;
    private static final double WORLD_EDGE = 30_000_000;
    public static final Type<CastStagePayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("vector_regnum", "cast_stage"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CastStagePayload> CODEC =
            StreamCodec.of((buffer, value) -> value.write(buffer), CastStagePayload::read);

    public enum Stage {
        /** Mana gathers. The spell goes off after {@link #ticks}. */
        WIND_UP,
        /** The spell went off and was paid for. */
        RELEASED,
        /** Nothing happened, and the mana went back. */
        RETURNED,
        /** The spell failed or was broken off, and its mana is gone. */
        BROKEN,
        /** A spell flies that really takes this long to get anywhere. */
        FLIGHT,
        /** The flying spell hit something. */
        LANDED
    }

    public CastStagePayload {
        if (instanceId < 0 || caster == null || stage == null || element == null || !bounded(at, WORLD_EDGE)
                || !bounded(toward, MAX_SPEED) || !(power >= 0 && power <= vectorregnum.core.physics.ManaGlow.MOST) || !(size >= 0 && size <= MAX_SIZE) || age < 0 || ticks < 0 || age > ticks || ticks > MAX_TICKS)
            throw new IllegalArgumentException("invalid cast stage");
    }

    private static boolean bounded(Vec3 point, double most) {
        return point != null && Math.abs(point.x) <= most && Math.abs(point.y) <= most && Math.abs(point.z) <= most;
    }

    private static CastStagePayload read(RegistryFriendlyByteBuf buffer) {
        try {
            long id = buffer.readVarLong();
            var caster = buffer.readUUID();
            int stage = buffer.readUnsignedByte(), element = buffer.readUnsignedByte();
            return new CastStagePayload(id, caster, Stage.values()[stage], PresentationElement.values()[element],
                    buffer.readVec3(), buffer.readVec3(), buffer.readFloat(), buffer.readFloat(), buffer.readVarInt(), buffer.readVarInt());
        } catch (IllegalArgumentException | IndexOutOfBoundsException malformed) {
            throw new DecoderException("invalid cast stage", malformed);
        }
    }

    private void write(RegistryFriendlyByteBuf buffer) {
        buffer.writeVarLong(instanceId);
        buffer.writeUUID(caster);
        buffer.writeByte(stage.ordinal());
        buffer.writeByte(element.ordinal());
        buffer.writeVec3(at);
        buffer.writeVec3(toward);
        buffer.writeFloat(power);
        buffer.writeFloat(size);
        buffer.writeVarInt(age);
        buffer.writeVarInt(ticks);
    }

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
