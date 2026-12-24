package vectorregnum.neoforge.channel;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import vectorregnum.core.casting.CastingType;
import vectorregnum.neoforge.VectorRegnumMod;

/** The question how somebody wants to cast, and the answer. */
public final class ChannelNetworking {
    /** Opens the choice. */
    public record Open() implements CustomPacketPayload {
        public static final Open INSTANCE = new Open();
        public static final Type<Open> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(VectorRegnumMod.MOD_ID, "choose_casting_type"));
        static final StreamCodec<ByteBuf, Open> CODEC = StreamCodec.unit(INSTANCE);
        @Override public Type<Open> type() { return TYPE; }
    }

    /** The ordinal of a casting type, or -1 to take off what is worn. */
    public record Choice(int way) implements CustomPacketPayload {
        public static final Type<Choice> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(VectorRegnumMod.MOD_ID, "casting_type_choice"));
        static final StreamCodec<ByteBuf, Choice> CODEC = ByteBufCodecs.VAR_INT.map(Choice::new, Choice::way);
        @Override public Type<Choice> type() { return TYPE; }
    }

    private ChannelNetworking() {}

    public static void register(PayloadRegistrar registrar) {
        registrar.optional().playToServer(Choice.TYPE, Choice.CODEC, (choice, context) -> {
            if (!(context.player() instanceof ServerPlayer player)) return;
            if (choice.way == -1) Channels.takeOff(player);
            else if (choice.way >= 0 && choice.way < CastingType.values().length) Channels.choose(player, CastingType.values()[choice.way]);
        });
        if (FMLEnvironment.dist == Dist.CLIENT) registrar.optional().playToClient(Open.TYPE, Open.CODEC, (open, context) -> ClientSide.open());
        else registrar.optional().playToClient(Open.TYPE, Open.CODEC, (open, context) -> {});
    }

    /** Opens the screen without being asked by the server. Client only. */
    public static void show() { if (FMLEnvironment.dist == Dist.CLIENT) ClientSide.open(); }

    private static final class ClientSide {
        private static void open() { CastingTypeScreen.open(); }
    }
}
