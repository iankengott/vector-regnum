package vectorregnum.neoforge;

import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import net.minecraft.ResourceLocationException;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import vectorregnum.core.physics.AmbientManaField;
import vectorregnum.neoforge.ReciprocalManaTrialState.CopperContact;
import vectorregnum.neoforge.ReciprocalManaTrialState.RoutedViewport;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;
import vectorregnum.neoforge.presentation.ClientAmbientManaSight;
import vectorregnum.neoforge.presentation.ReciprocalFineWakeChannels;

/** Visual-only local ambient sampling. Other players' state and raw source positions never travel. */
@EventBusSubscriber(modid = VectorRegnumMod.MOD_ID, bus = EventBusSubscriber.Bus.GAME)
public final class ManaGogglesSight {
    public static final String VERSION = "2";
    private static final int MAX_DIMENSION = 256;
    private static final int MAX_COORDINATE = 30_000_000;
    private static final int MAX_VIEWERS = 24;
    private static final int MAX_SNAPSHOTS_PER_TICK = 3;
    private static final int REQUEST_INTERVAL = 10;
    private static final int SAMPLE_INTERVAL = 10;
    /**
     * An unchanged frame goes out again once this old, so every second sample. The client drops a frame after 32 of
     * its own ticks (ClientAmbientManaSight.MAX_AGE). Those follow the clock, so a slow server counts time too.
     */
    static final int RESEND_TICKS = 15;
    static final long RESEND_MILLIS = 750;
    private static final int MAX_DEV_CADENCE_AGE = 2;
    private static final boolean RECORD_DEV_FINE_CADENCE = FMLEnvironment.dist == Dist.DEDICATED_SERVER
            && ReciprocalFineWakeTransport.registrationEnabled();
    private static final Map<MinecraftServer, Session> SESSIONS = new WeakHashMap<>();

    private ManaGogglesSight() { }

    public enum Action { TOGGLE, CYCLE }

    public enum Mode {
        COARSE(AmbientManaField.Scale.COARSE),
        MIDDLE(AmbientManaField.Scale.MIDDLE),
        FINE(AmbientManaField.Scale.FINE);

        private final AmbientManaField.Scale scale;
        Mode(AmbientManaField.Scale scale) { this.scale = scale; }
        public ManaGogglesFootprint.Shape shape() { return ManaGogglesFootprint.shape(scale); }
        public int spacing() { return shape().horizontalStep(); }
        public int verticalSpacing() { return shape().verticalStep(); }
        public int width() { return shape().side(); }
        public int height() { return shape().layers(); }
        public int cellCount() { return shape().size(); }
        public int centerIndex() { return shape().centerIndex(); }
        Mode next() { return values()[(ordinal()+1) % values().length]; }
    }

    private static final class Session {
        final Map<UUID, View> viewers = new LinkedHashMap<>();
        final Map<UUID, Long> lastRequest = new LinkedHashMap<>();
    }

    private static final class View {
        final ServerPlayer wearer;
        final ResourceKey<Level> dimension;
        Mode mode;
        long next;
        // Private witness lease only; ordinary goggles continue to follow their existing rules.
        long generation;
        Object activationIdentity=new Object();
        ItemStack activationHead;
        ServerGamePacketListenerImpl activationConnection;
        long lastOrdinaryFineQueuedTick = Long.MIN_VALUE;
        Snapshot sent;
        long sentTick, sentMillis;

        View(ServerPlayer wearer) {
            this.wearer = wearer;
            this.dimension = wearer.serverLevel().dimension();
            this.mode = ManaGogglesPreferences.defaultMode(wearer);
            this.activationHead=wearer.getItemBySlot(EquipmentSlot.HEAD);
            this.activationConnection=wearer.connection;
        }

        void rotatePrivateActivation() {
            if (generation<Long.MAX_VALUE) generation++;
            activationIdentity=new Object();
            activationHead=wearer.getItemBySlot(EquipmentSlot.HEAD);
            activationConnection=wearer.connection;
            lastOrdinaryFineQueuedTick=Long.MIN_VALUE;
            sent=null;
        }

        /** Whether the wearer still has this very frame and will keep it until the next sample. */
        boolean has(Snapshot packet, long now) {
            return sent != null && now - sentTick < RESEND_TICKS && Util.getMillis() - sentMillis < RESEND_MILLIS
                    && sent.sameOnWire(packet);
        }
    }

    public static void register(PayloadRegistrar base) {
        var registrar = base.versioned(VERSION);
        registrar.playToServer(ActionPayload.TYPE, ActionPayload.CODEC, (packet, context) -> {
            if (context.player() instanceof ServerPlayer wearer) request(wearer, packet.action());
        });
        if (FMLEnvironment.dist == Dist.CLIENT)
            registrar.playToClient(Snapshot.TYPE, Snapshot.CODEC, (packet, context) -> ClientSide.accept(packet));
        else registrar.playToClient(Snapshot.TYPE, Snapshot.CODEC, (packet, context) -> {});
    }

    public record ActionPayload(Action action) implements CustomPacketPayload {
        public static final Type<ActionPayload> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(VectorRegnumMod.MOD_ID, "mana_goggles_action"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ActionPayload> CODEC = StreamCodec.of(
                (buf, packet) -> buf.writeByte(packet.action.ordinal()),
                buf -> {
                    if (buf.readableBytes() != 1) throw new DecoderException("invalid mana goggles action length");
                    return new ActionPayload(readEnum(Action.values(), buf.readUnsignedByte(), "mana goggles action"));
                });

        public ActionPayload { Objects.requireNonNull(action); }
        @Override public Type<ActionPayload> type() { return TYPE; }
    }

    public record Cell(boolean visible, double density, Vec3 flow) {
        public static final Cell VOID = new Cell(false, 0, Vec3.ZERO);
        /** The four bytes that travel: density, then the flow. */
        private int packed() {
            // Truncate toward zero so a normalized vector never quantizes above unit length.
            return (int)Math.round(density * 255) << 24 | ((int)(flow.x * 127) & 255) << 16
                    | ((int)(flow.y * 127) & 255) << 8 | (int)(flow.z * 127) & 255;
        }
        public Cell {
            if (!Double.isFinite(density) || density < 0 || density > 1 || flow == null
                    || !Double.isFinite(flow.lengthSqr()) || flow.lengthSqr() > 1.000000001
                    || !visible && (density != 0 || !flow.equals(Vec3.ZERO)))
                throw new IllegalArgumentException("invalid ambient cell");
        }
    }

    public record Snapshot(ResourceLocation dimension, BlockPos listener, BlockPos origin,
                           Mode mode, Vec3 look, boolean clear, List<Cell> cells) implements CustomPacketPayload {
        public static final Type<Snapshot> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(VectorRegnumMod.MOD_ID, "mana_goggles_snapshot"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Snapshot> CODEC =
                StreamCodec.of(Snapshot::encode, Snapshot::decode);

        public Snapshot {
            if (dimension == null || dimension.toString().length() > MAX_DIMENSION || dimension.getPath().isEmpty()
                    || !bounded(listener) || !bounded(origin) || mode == null || look == null
                    || cells == null || cells.size() != (clear ? 0 : mode.cellCount()))
                throw new IllegalArgumentException("invalid mana goggles snapshot");
            if (clear || mode == Mode.COARSE) {
                if (!look.equals(Vec3.ZERO) || !listener.equals(origin) || clear && mode != Mode.COARSE)
                    throw new IllegalArgumentException("invalid panoramic frame");
            } else if (!Double.isFinite(look.lengthSqr()) || Math.abs(look.lengthSqr() - 1) > 1e-6
                    || listener.distSqr(origin) > 49) {
                throw new IllegalArgumentException("invalid focal frame");
            }
            listener = listener.immutable();
            origin = origin.immutable();
            cells = List.copyOf(cells);
        }

        /** World blocks in y, z, x order; x runs fastest, the center is mode-specific. */
        public BlockPos position(int index) {
            if (index < 0 || index >= cells.size()) throw new IndexOutOfBoundsException(index);
            return mode.shape().position(origin, index);
        }

        @Override public Type<Snapshot> type() { return TYPE; }

        private static void encode(RegistryFriendlyByteBuf buf, Snapshot packet) {
            buf.writeUtf(packet.dimension.toString(), MAX_DIMENSION);
            buf.writeBlockPos(packet.listener);
            buf.writeBlockPos(packet.origin);
            buf.writeByte(packet.mode.ordinal());
            buf.writeByte(packet.clear ? 1 : 0);
            if (!packet.clear && packet.mode != Mode.COARSE) {
                buf.writeByte((int)Math.round(packet.look.x * 127));
                buf.writeByte((int)Math.round(packet.look.y * 127));
                buf.writeByte((int)Math.round(packet.look.z * 127));
            }
            for (Cell cell : packet.cells) {
                buf.writeByte(cell.visible ? 1 : 0);
                if (cell.visible) buf.writeInt(cell.packed());
            }
        }

        /** Whether both read the same after the trip, where a change too small for the wire is lost. */
        boolean sameOnWire(Snapshot other) {
            if (clear != other.clear || mode != other.mode || !dimension.equals(other.dimension)
                    || !listener.equals(other.listener) || !origin.equals(other.origin)
                    || Math.round(look.x * 127) != Math.round(other.look.x * 127)
                    || Math.round(look.y * 127) != Math.round(other.look.y * 127)
                    || Math.round(look.z * 127) != Math.round(other.look.z * 127)) return false;
            for (int i = 0; i < cells.size(); i++) {
                Cell a = cells.get(i), b = other.cells.get(i);
                if (a.visible != b.visible || a.visible && a.packed() != b.packed()) return false;
            }
            return true;
        }

        private static Snapshot decode(RegistryFriendlyByteBuf buf) {
            try {
                String encodedDimension = buf.readUtf(MAX_DIMENSION);
                var dimension = ResourceLocation.parse(encodedDimension);
                if (!dimension.toString().equals(encodedDimension) || dimension.getPath().isEmpty())
                    throw new DecoderException("invalid ambient dimension");
                var listener = buf.readBlockPos();
                var origin = buf.readBlockPos();
                var mode = readEnum(Mode.values(), buf.readUnsignedByte(), "mana goggles mode");
                boolean clear = readFlag(buf, "mana goggles clear");
                Vec3 look = Vec3.ZERO;
                if (!clear && mode != Mode.COARSE) {
                    look = new Vec3(buf.readByte()/127.0, buf.readByte()/127.0, buf.readByte()/127.0);
                    if (Math.abs(look.lengthSqr() - 1) > .025) throw new DecoderException("invalid focus bearing");
                    look = look.normalize();
                }
                int count = clear ? 0 : mode.cellCount();
                List<Cell> cells = new ArrayList<>(count);
                for (int i = 0; i < count; i++) {
                    if (!readFlag(buf, "ambient cell mask")) cells.add(Cell.VOID);
                    else {
                        double density = buf.readUnsignedByte() / 255.0;
                        var flow = new Vec3(buf.readByte()/127.0, buf.readByte()/127.0, buf.readByte()/127.0);
                        cells.add(new Cell(true, density, flow));
                    }
                }
                if (buf.isReadable()) throw new DecoderException("unexpected ambient snapshot suffix");
                return new Snapshot(dimension, listener, origin, mode, look, clear, cells);
            } catch (ResourceLocationException | IllegalArgumentException | IndexOutOfBoundsException malformed) {
                throw new DecoderException("malformed ambient snapshot", malformed);
            }
        }
    }

    private static boolean readFlag(RegistryFriendlyByteBuf buf, String label) {
        int flag = buf.readUnsignedByte();
        if (flag > 1) throw new DecoderException("invalid " + label);
        return flag == 1;
    }

    private static <T> T readEnum(T[] constants, int ordinal, String label) {
        if (ordinal >= constants.length) throw new DecoderException("invalid " + label);
        return constants[ordinal];
    }

    private static boolean bounded(BlockPos pos) {
        return pos != null && pos.getX() >= -MAX_COORDINATE && pos.getX() < MAX_COORDINATE
                && pos.getZ() >= -MAX_COORDINATE && pos.getZ() < MAX_COORDINATE
                && pos.getY() >= -2048 && pos.getY() <= 2047;
    }

    private static boolean live(ServerPlayer player) {
        return player != null && player.serverLevel().getServer().isSameThread()
                && player.serverLevel().getServer().getPlayerList().getPlayer(player.getUUID()) == player
                && player.connection != null && !player.hasDisconnected() && player.isAlive()
                && !player.isRemoved() && !player.isSpectator();
    }

    static boolean wearing(ServerPlayer player) {
        return live(player) && player.getItemBySlot(EquipmentSlot.HEAD).is(VectorRegnumContent.MANA_GOGGLES.get());
    }

    /** A worn but inactive pair does not silently disable unaided ambient hearing. */
    static boolean activeForAudio(ServerPlayer player) {
        if (!wearing(player)) return false;
        var session = SESSIONS.get(player.serverLevel().getServer());
        var view = session == null ? null : session.viewers.get(player.getUUID());
        return view != null && view.wearer == player && view.dimension.equals(player.serverLevel().dimension());
    }

    /**
     * Exclusion only, for a current opaque custody footprint. Never exposes
     * a position oracle or returns the ordinary ambient sample, and never
     * extends Fine to a solid terminal, occluded cell or out-of-cone site.
     */
    static boolean privateFineViewport(ServerPlayer wearer, ReciprocalManaTrialState.RoutedViewport footprint) {
        if (footprint == null || activeFineView(wearer) == null || !footprint.currentFor(wearer)) return false;
        var gate = fineFramePredicate(wearer);
        return gate != null && footprint.project(gate);
    }

    /** Optional private receipt gate. The ordinary Fine sampler still does not sample solids. */
    static boolean privateFineViewportWithExactCopperContacts(ServerPlayer wearer,
            ReciprocalManaTrialState.RoutedViewport footprint) {
        if (footprint == null || activeFineView(wearer) == null || !footprint.currentFor(wearer)) return false;
        var air = fineFramePredicate(wearer);
        return air != null && footprint.projectWithCopper((site, role) -> role == null
                ? air.test(site) : ReciprocalFineCopperContact.certifiesFirstSurface(wearer, footprint, role, site));
    }

    /** Sender preparation only. No action, preference, sequence, packet, or ongoing sampler is created here. */
    static Optional<FineSample> currentFineSample(ServerPlayer wearer) {
        var view=activeFineView(wearer);
        if (view==null || view.activationHead!=wearer.getItemBySlot(EquipmentSlot.HEAD)
                || view.activationConnection!=wearer.connection) return Optional.empty();
        var generation=view.generation;
        var activation=view.activationIdentity;
        var eye=wearer.getEyePosition();
        var look=wearer.getViewVector(1).normalize();
        var world=wearer.serverLevel();
        var connection=wearer.connection;
        long tick=world.getGameTime();
        var captured=sampleFrame(wearer,Mode.FINE);
        if (captured==null || captured.snapshot.clear() || captured.snapshot.mode()!=Mode.FINE
                || !captured.snapshot.look().equals(look)) return Optional.empty();
        var scope=new FineSample(wearer,view,generation,activation,world,connection,eye,look,tick,captured);
        return scope.currentFor(wearer) ? Optional.of(scope) : Optional.empty();
    }

    /** Exact, non-constructible current normal sample for one caller on this server tick. */
    static final class FineSample {
        private final ServerPlayer wearer;
        private final View view;
        private final long generation,tick;
        private final Object activation;
        private final ServerLevel world;
        private final ServerGamePacketListenerImpl connection;
        private final ItemStack head;
        private final Vec3 eye,look;
        private final Snapshot snapshot;
        private final AmbientManaWorld.GogglesFrame frame;

        private FineSample(ServerPlayer wearer,View view,long generation,Object activation,ServerLevel world,
                ServerGamePacketListenerImpl connection,Vec3 eye,Vec3 look,long tick,SampledFrame captured) {
            this.wearer=wearer;
            this.view=view;
            this.generation=generation;
            this.activation=activation;
            this.world=world;
            this.connection=connection;
            this.head=view.activationHead;
            this.eye=eye;
            this.look=look;
            this.tick=tick;
            snapshot=captured.snapshot;
            frame=captured.frame;
        }

        Snapshot snapshot() { return snapshot; }

        // This alone carries no authority and has no reference to player, level or view.
        Object activationIdentity() { return activation; }

        boolean currentFor(ServerPlayer actor) {
            return actor==wearer && activeFineView(actor)==view && view.generation==generation
                    && view.activationIdentity==activation && actor.serverLevel()==world && actor.connection==connection
                    && view.activationConnection==connection && view.activationHead==head
                    && actor.getItemBySlot(EquipmentSlot.HEAD)==head
                    && world.getGameTime()==tick && actor.blockPosition().equals(snapshot.listener())
                    && actor.getEyePosition().equals(eye) && actor.getViewVector(1).normalize().equals(look);
        }

        boolean permitsCopperFootprint(ServerPlayer actor,BlockPos knownSite) {
            return currentFor(actor) && bounded(knownSite) && Mode.FINE.shape().contains(snapshot.origin(),knownSite);
        }

        private boolean visibleAir(ServerPlayer actor,BlockPos knownSite) {
            if (!permitsCopperFootprint(actor,knownSite) || world.isOutsideBuildHeight(knownSite)
                    || !world.getWorldBorder().isWithinBounds(knownSite)) return false;
            var center=snapshot.origin();
            int x=knownSite.getX()-center.getX()+2, y=knownSite.getY()-center.getY()+2,
                    z=knownSite.getZ()-center.getZ()+2;
            if (!snapshot.cells().get(x+5*(z+5*y)).visible()) return false;
            var chunk=world.getChunkSource().getChunkNow(knownSite.getX()>>4,knownSite.getZ()>>4);
            if (chunk==null) return false;
            var state=chunk.getBlockState(knownSite);
            return state.isAir() && state.getFluidState().isEmpty()
                    && SpellSecurityPolicy.canModifyBlock(actor,knownSite,state)
                    && frame.sample(knownSite).isPresent();
        }
    }

    static boolean privateFineViewportWithExactCopperContacts(ServerPlayer wearer,RoutedViewport footprint,
            FineSample exact) {
        return privateFineViewportWithExactCopperContacts(wearer,footprint,exact,(pos,role)->true);
    }

    /** Extra filter may only exclude a real contact after this exact sample has admitted it. */
    static boolean privateFineViewportWithExactCopperContacts(ServerPlayer wearer,RoutedViewport footprint,
            FineSample exact,BiPredicate<BlockPos,CopperContact> excludeOnly) {
        if (footprint==null || exact==null || excludeOnly==null || !exact.currentFor(wearer)
                || !footprint.currentFor(wearer)) return false;
        boolean admitted=footprint.projectWithCopper((site,role)->(role==null
                ? exact.visibleAir(wearer,site)
                : ReciprocalFineCopperContact.certifiesFirstSurface(wearer,footprint,role,site,exact))
                && excludeOnly.test(site,role));
        return admitted && exact.currentFor(wearer);
    }

    static boolean isLiveFineWearer(ServerPlayer wearer) {
        return activeFineView(wearer) != null;
    }

    private static View activeFineView(ServerPlayer player) {
        if (!wearing(player) || player.isCreative() || !player.connection.hasChannel(Snapshot.TYPE)) return null;
        var session = SESSIONS.get(player.serverLevel().getServer());
        var view = session == null ? null : session.viewers.get(player.getUUID());
        return view != null && view.wearer == player && view.mode == Mode.FINE
                && view.dimension.equals(player.serverLevel().dimension()) ? view : null;
    }

    /** A local sender attestation only, never client receipt, frame installation, or render proof. */
    static OptionalLong lastOrdinaryFineQueued(ServerPlayer wearer, ServerGamePacketListenerImpl exactConnection,
            Object exactActivation) {
        if (!RECORD_DEV_FINE_CADENCE || exactConnection == null || exactActivation == null)
            return OptionalLong.empty();
        var view = activeFineView(wearer);
        if (!ownsOrdinaryFineCadence(wearer, view, exactConnection, exactActivation)) return OptionalLong.empty();
        long tick = view.lastOrdinaryFineQueuedTick, now = wearer.serverLevel().getGameTime();
        return tick >= 0 && now >= tick && now - tick <= MAX_DEV_CADENCE_AGE
                ? OptionalLong.of(tick) : OptionalLong.empty();
    }

    private static boolean ownsOrdinaryFineCadence(ServerPlayer wearer, View view,
            ServerGamePacketListenerImpl connection, Object activation) {
        return view != null && connection != null && activation != null
                && activeFineView(wearer) == view && wearer.connection == connection
                && view.activationConnection == connection && view.activationIdentity == activation
                && view.activationHead == wearer.getItemBySlot(EquipmentSlot.HEAD)
                && wearer.getMainHandItem().isEmpty() && wearer.getOffhandItem().isEmpty()
                && ReciprocalFineWakeChannels.exactlyNegotiated(connection.getConnection());
    }

    /** Private, tick-local predicate; only the bounded custody certificate may supply positions. */
    private static Predicate<BlockPos> fineFramePredicate(ServerPlayer wearer) {
        var view = activeFineView(wearer);
        if (view == null) return null;
        var world = wearer.serverLevel();
        var connection = wearer.connection;
        var worn = wearer.getItemBySlot(EquipmentSlot.HEAD);
        long tick = world.getGameTime();
        var eye = wearer.getEyePosition();
        var look = wearer.getViewVector(1).normalize();
        var frame = AmbientManaWorld.observeForGoggles(wearer, Mode.FINE.scale).orElse(null);
        if (frame == null || !bounded(frame.center()) || frame.listener().distSqr(frame.center()) > 49)
            return null;
        return site -> activeFineView(wearer) == view && wearer.serverLevel() == world
                && wearer.connection == connection && wearer.getItemBySlot(EquipmentSlot.HEAD) == worn
                && world.getGameTime() == tick && wearer.getEyePosition().equals(eye)
                && wearer.getViewVector(1).normalize().equals(look) && frame.sample(site).isPresent();
    }

    static void request(ServerPlayer wearer, Action action) {
        if (!wearing(wearer) || !wearer.connection.hasChannel(Snapshot.TYPE)) return;
        var server = wearer.serverLevel().getServer();
        var session = SESSIONS.computeIfAbsent(server, ignored -> new Session());
        UUID id = wearer.getUUID();
        long now = server.overworld().getGameTime();
        Long last = session.lastRequest.get(id);
        if (last != null && now - last < REQUEST_INTERVAL) return;
        // The request table can contain only authenticated current connections.
        session.lastRequest.put(id, now);
        var existing = session.viewers.get(id);
        if (existing != null && (existing.wearer != wearer || !existing.dimension.equals(wearer.level().dimension()))) {
            session.viewers.remove(id);
            clear(wearer);
            return;
        }
        if (action == Action.CYCLE) {
            if (existing != null) {
                existing.mode = existing.mode.next();
                existing.rotatePrivateActivation();
                ManaGogglesPreferences.rememberAcceptedCycle(wearer, existing.mode);
                existing.next = now;
            }
        } else if (existing != null) {
            session.viewers.remove(id);
            clear(wearer);
        } else if (session.viewers.size() < MAX_VIEWERS) {
            session.viewers.put(id, new View(wearer));
        }
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        var server = event.getServer();
        var session = SESSIONS.get(server);
        if (session == null || session.viewers.isEmpty()) return;
        long now = server.overworld().getGameTime();
        int sampled = 0;
        for (var iterator = session.viewers.values().iterator(); iterator.hasNext();) {
            View view = iterator.next();
            ServerPlayer player = view.wearer;
            if (!wearing(player) || !player.connection.hasChannel(Snapshot.TYPE)
                    || !player.serverLevel().dimension().equals(view.dimension)) {
                iterator.remove();
                clear(player);
                continue;
            }
            if (sampled >= MAX_SNAPSHOTS_PER_TICK || now < view.next) continue;
            view.next = now + SAMPLE_INTERVAL;
            sampled++;
            var cadenceConnection = RECORD_DEV_FINE_CADENCE && view.mode == Mode.FINE ? player.connection : null;
            var cadenceActivation = cadenceConnection != null
                    && ownsOrdinaryFineCadence(player, view, cadenceConnection, view.activationIdentity)
                    ? view.activationIdentity : null;
            var cadenceWorld = cadenceActivation == null ? null : player.serverLevel();
            Snapshot packet = sample(player, view.mode);
            if (packet != null) {
                // The private witness counts every ordinary frame, so there none is left out.
                if (cadenceActivation == null && view.has(packet, now)) continue;
                var connection = player.connection;
                connection.send(packet);
                view.sent = packet;
                view.sentTick = now;
                view.sentMillis = Util.getMillis();
                // Never reached if the existing ordinary send throws. No second
                // sample/send, no altered schedule, and no claim of receipt.
                if (cadenceActivation != null && connection == cadenceConnection && player.serverLevel() == cadenceWorld
                        && !packet.clear() && packet.mode() == Mode.FINE
                        && packet.dimension().equals(cadenceWorld.dimension().location())
                        && ownsOrdinaryFineCadence(player, view, connection, cadenceActivation))
                    view.lastOrdinaryFineQueuedTick = now;
            } else {
                iterator.remove();
                clear(player);
            }
        }
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var s = SESSIONS.get(player.serverLevel().getServer());
        if (s == null) return;
        var current = s.viewers.get(player.getUUID());
        if (current != null && current.wearer == player) s.viewers.remove(player.getUUID());
        s.lastRequest.remove(player.getUUID());
    }

    @SubscribeEvent
    public static void dimensionChanged(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var s = SESSIONS.get(player.serverLevel().getServer());
        if (s != null && s.viewers.remove(player.getUUID()) != null) clear(player);
    }

    @SubscribeEvent
    public static void stop(ServerStoppingEvent event) { SESSIONS.remove(event.getServer()); }

    private static void clear(ServerPlayer player) {
        if (player.connection == null || player.hasDisconnected() || !player.connection.hasChannel(Snapshot.TYPE)) return;
        var id = player.serverLevel().dimension().location();
        // A clear needs no spatial position; bounding the origin does not suppress the clear.
        if (id.toString().length() <= MAX_DIMENSION)
            player.connection.send(new Snapshot(id, BlockPos.ZERO, BlockPos.ZERO, Mode.COARSE, Vec3.ZERO, true, List.of()));
    }

    private record SampledFrame(Snapshot snapshot,AmbientManaWorld.GogglesFrame frame) {}

    static Snapshot sample(ServerPlayer wearer,Mode mode) {
        var captured=sampleFrame(wearer,mode);
        return captured==null ? null : captured.snapshot;
    }

    private static SampledFrame sampleFrame(ServerPlayer wearer,Mode mode) {
        if (!wearing(wearer)) return null;
        var world = wearer.serverLevel();
        var origin = wearer.blockPosition();
        var id = world.dimension().location();
        if (!bounded(origin) || id.toString().length() > MAX_DIMENSION) return null;
        var observed = AmbientManaWorld.observeForGoggles(wearer, mode.scale);
        if (observed.isEmpty()) return null;
        var frame = observed.orElseThrow();
        if (!bounded(frame.center()) || frame.listener().distSqr(frame.center()) > 49) return null;
        List<Cell> cells = new ArrayList<>(mode.cellCount());
        for (int i = 0; i < mode.cellCount(); i++) {
            var sample = frame.sample(frame.shape().position(frame.center(), i));
            if (sample.isEmpty()) cells.add(Cell.VOID);
            else {
                var value = sample.orElseThrow();
                var flow = value.flow();
                cells.add(new Cell(true,value.density(),new Vec3(flow.x(),flow.y(),flow.z())));
            }
        }
        return new SampledFrame(new Snapshot(id,frame.listener(),frame.center(),mode,frame.look(),false,cells),frame);
    }

    /** Sided wrapper keeps client classes out of the dedicated runtime. */
    private static final class ClientSide {
        static void accept(Snapshot snapshot) { ClientAmbientManaSight.handle(snapshot); }
    }
}
