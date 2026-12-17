package vectorregnum.neoforge;

import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.ResourceLocationException;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import vectorregnum.core.physics.AmbientManaField;
import vectorregnum.core.physics.ManaAcousticFlux;
import vectorregnum.core.vm2.Vector3;
import vectorregnum.neoforge.presentation.ClientNaturalManaHearing;

/** Rare, equipment-independent ambient clue. Never source records, noise maps, or player resources. */
public final class NaturalManaHearing {
    public static final String VERSION = "1";
    private static final int MAX_DIMENSION = 256;
    private static final int WORLD_EDGE = 30_000_000;
    static final int MIN_WAIT = 1120;
    static final int WAIT_VARIATION = 781;
    private static final int DISPATCH_INTERVAL = 20;
    private static final int PLAYERS_PER_DISPATCH = 16;
    private static final int MAX_PROBES = 2;
    private static final int MAX_SESSIONS = 128;
    private static final int MAX_STRENGTH = 15;
    public static final double HINT_OFFSET = 2.6;
    private static Authority authority;

    private NaturalManaHearing() {}

    /** Backed only by a tick-local, permitted hearing frame from AmbientManaWorld. */
    @FunctionalInterface
    interface Frame {
        Optional<AmbientManaField.Sample> sample(Vec3 point);
    }

    @FunctionalInterface
    interface FrameProvider {
        Optional<Frame> observe(ServerPlayer player);
    }

    /**
     * Common setup seam. There is deliberately no head-slot-only fallback:
     * wearing an inactive pair leaves natural hearing available.
     */
    static void initialize(FrameProvider observe, Predicate<ServerPlayer> gogglesActive) {
        if (authority != null) return;
        authority = new Authority(Objects.requireNonNull(observe),Objects.requireNonNull(gogglesActive));
        NeoForge.EVENT_BUS.addListener(authority::tick);
        NeoForge.EVENT_BUS.addListener(authority::left);
        NeoForge.EVENT_BUS.addListener(authority::stop);
    }

    public static void register(PayloadRegistrar base) {
        var registrar = base.optional().versioned(VERSION);
        if (FMLEnvironment.dist == Dist.CLIENT)
            registrar.playToClient(Cue.TYPE,Cue.CODEC,(cue,context)->ClientSide.accept(cue));
        else registrar.playToClient(Cue.TYPE,Cue.CODEC,(cue,context)->{});
    }

    public enum Bearing {
        NORTH(0,-1), EAST(1,0), SOUTH(0,1), WEST(-1,0);
        final Vec3 normal;
        Bearing(int x, int z) { normal = new Vec3(x,0,z); }
        public Vec3 direction() { return normal; }
    }

    /**
     * Own listener block and dimension are only stale-cue guards. Bearing is
     * one quantized nearby listening direction, not a source location or a
     * transmitted field vector. Strength is a 1..15 presentation bucket.
     */
    public record Cue(ResourceLocation dimension, BlockPos listener, long tick, Bearing bearing, int strength)
            implements CustomPacketPayload {
        public static final Type<Cue> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(VectorRegnumMod.MOD_ID,"natural_mana_hearing"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Cue> CODEC =
                StreamCodec.of(Cue::encode,Cue::decode);

        public Cue {
            if (dimension == null || dimension.toString().length() > MAX_DIMENSION
                    || dimension.getPath().isEmpty() || !bounded(listener) || tick < 0
                    || bearing == null || strength < 1 || strength > MAX_STRENGTH)
                throw new IllegalArgumentException("invalid natural mana cue");
            listener = listener.immutable();
        }

        @Override public Type<Cue> type() { return TYPE; }

        private static void encode(RegistryFriendlyByteBuf buf,Cue cue) {
            buf.writeUtf(cue.dimension.toString(),MAX_DIMENSION);
            buf.writeBlockPos(cue.listener);
            buf.writeVarLong(cue.tick);
            buf.writeByte(cue.bearing.ordinal()<<4 | cue.strength);
        }

        private static Cue decode(RegistryFriendlyByteBuf buf) {
            try {
                String encoded = buf.readUtf(MAX_DIMENSION);
                var dimension = ResourceLocation.parse(encoded);
                var listener = buf.readBlockPos();
                long tick = buf.readVarLong();
                int packed = buf.readUnsignedByte(), bearing = packed >> 4;
                if (!dimension.toString().equals(encoded) || bearing >= Bearing.values().length || buf.isReadable())
                    throw new DecoderException("invalid natural mana cue framing");
                return new Cue(dimension,listener,tick,Bearing.values()[bearing],packed & 15);
            } catch (ResourceLocationException | IllegalArgumentException | IndexOutOfBoundsException malformed) {
                throw new DecoderException("malformed natural mana cue",malformed);
            }
        }
    }

    private static boolean bounded(BlockPos pos) {
        return pos != null && pos.getX() >= -WORLD_EDGE && pos.getX() < WORLD_EDGE
                && pos.getZ() >= -WORLD_EDGE && pos.getZ() < WORLD_EDGE
                && pos.getY() >= -2048 && pos.getY() <= 2047;
    }

    static long interval(int sequence) {
        // Deterministic phase separation from allocation/attempt order, not a
        // world seed, player identifier, or mutable gameplay random stream.
        int mixed = sequence * 0x9e3779b9;
        mixed ^= mixed >>> 16;
        return MIN_WAIT + Math.floorMod(mixed, WAIT_VARIATION);
    }

    private static final class Ear {
        int phase;
        long next;
        Ear(int sequence,long now) { this.phase=sequence; next=now+interval(sequence); }
        Bearing take(long now,int sequence) {
            next=now+interval(sequence);
            return Bearing.values()[Math.floorMod(phase++,Bearing.values().length)];
        }
    }

    private static final class HearingSession {
        final Map<ServerPlayer,Ear> ears = new IdentityHashMap<>();
        int cursor, sequence;
    }

    private static final class Authority {
        final FrameProvider observer;
        final Predicate<ServerPlayer> gogglesActive;
        final Map<MinecraftServer,HearingSession> sessions = new IdentityHashMap<>();

        Authority(FrameProvider observer,Predicate<ServerPlayer> gogglesActive) {
            this.observer=observer;
            this.gogglesActive=gogglesActive;
        }

        void stop(ServerStoppingEvent event) { sessions.remove(event.getServer()); }

        void left(PlayerEvent.PlayerLoggedOutEvent event) {
            if (!(event.getEntity() instanceof ServerPlayer player)) return;
            var session=sessions.get(player.serverLevel().getServer());
            if (session!=null) session.ears.remove(player);
        }

        void tick(ServerTickEvent.Post event) {
            var server=event.getServer();
            if (DevShowcaseController.visualCheckRequested()
                    && !DevNaturalManaHearingWitness.allowsNaturalSurvey(server)) return;
            long now=server.overworld().getGameTime();
            if (now % DISPATCH_INTERVAL != 0) return;
            var players=server.getPlayerList().getPlayers();
            if (players.isEmpty()) return;
            var session=sessions.computeIfAbsent(server,ignored->new HearingSession());
            int probes=0;
            for (int scan=0;scan<Math.min(players.size(),PLAYERS_PER_DISPATCH) && probes<MAX_PROBES;scan++) {
                ServerPlayer wearer=players.get(Math.floorMod(session.cursor++,players.size()));
                if (!live(wearer) || !wearer.connection.hasChannel(Cue.TYPE)) continue;
                var ear=session.ears.get(wearer);
                if (ear==null) {
                    if (session.ears.size()>=MAX_SESSIONS) continue;
                    session.ears.put(wearer,new Ear(++session.sequence,now));
                    continue;
                }
                if (now<ear.next) continue;
                // Consuming the interval even through a denied probe avoids
                // rapid retriggering through goggles toggles, walls or travel.
                var bearing=ear.take(now,++session.sequence);
                if (gogglesActive.test(wearer) || wearer.isPassenger() || wearer.isSleeping()) continue;
                probes++;
                var pos=wearer.blockPosition().immutable();
                var level=wearer.serverLevel();
                var eye=wearer.getEyePosition();
                var frame=observer.observe(wearer);
                if (frame.isEmpty()) continue;
                int strength=qualifyingStrength(frame.orElseThrow(),eye,bearing);
                var id=level.dimension().location();
                if (strength>0 && id.toString().length()<=MAX_DIMENSION && bounded(pos)
                        && live(wearer) && wearer.serverLevel()==level && wearer.blockPosition().equals(pos)
                        && !gogglesActive.test(wearer)) {
                    var cue = new Cue(id,pos,level.getGameTime(),bearing,strength);
                    wearer.connection.send(cue);
                    if (DevShowcaseController.visualCheckRequested()) DevNaturalManaHearingWitness.sent(wearer,cue);
                }
            }
        }
    }

    private static boolean live(ServerPlayer player) {
        return player != null && player.serverLevel().getServer().isSameThread()
                && player.serverLevel().getServer().getPlayerList().getPlayer(player.getUUID())==player
                && player.connection != null && !player.hasDisconnected() && !player.isRemoved()
                && player.isAlive() && !player.isSpectator();
    }

    /** No response unless an actual coherent area crosses the shared acoustic threshold. */
    static int qualifyingStrength(Frame frame, Vec3 ear, Bearing bearing) {
        Vec3 center=ear.add(bearing.normal.scale(HINT_OFFSET));
        var central=frame.sample(center);
        if (central.isEmpty()) return 0;
        var wave=central.orElseThrow();
        if (wave.flow().length()<ManaAcousticFlux.STATIC_EPSILON) return 0;
        Vec3 normal=new Vec3(wave.flow().x(),wave.flow().y(),wave.flow().z()).normalize();
        Vec3 tilted=Math.abs(normal.y)<.85 ? new Vec3(0,1,0) : new Vec3(1,0,0);
        Vec3 horizontal=normal.cross(tilted).normalize(), vertical=horizontal.cross(normal).normalize();
        double width=ManaAcousticFlux.patchWidth(4);
        var patches=new ArrayList<ManaAcousticFlux.Patch>(ManaAcousticFlux.PATCHES);
        for (int row=-2;row<=2;row++) for (int col=-2;col<=2;col++) {
            var p=row==0 && col==0 ? central
                    : frame.sample(center.add(horizontal.scale(width*col)).add(vertical.scale(width*row)));
            patches.add(p.map(s->new ManaAcousticFlux.Patch(s.density(),s.flow())).orElse(null));
        }
        var flux=ManaAcousticFlux.measure(patches,new Vector3(normal.x,normal.y,normal.z),width);
        return flux.audible() ? 1+(int)Math.round(flux.normalizedStrength()*(MAX_STRENGTH-1)) : 0;
    }

    /** Only loaded on the physical client. */
    private static final class ClientSide {
        static void accept(Cue cue) { ClientNaturalManaHearing.handle(cue); }
    }
}
