package vectorregnum.neoforge;

import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import vectorregnum.core.physics.FieldGeometry;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;
import vectorregnum.neoforge.presentation.ClientFieldSight;

/** Opt-in perception of already visible nearby fields, never a source of spell authority. */
@EventBusSubscriber(modid = VectorRegnumMod.MOD_ID, bus = EventBusSubscriber.Bus.GAME)
public final class FieldSight {
    static final int PRACTICE_REQUIRED = 8;
    private static final String PRACTICE = "vector_regnum.field_practice";
    private static final int MAX_FIELDS = 8;
    private static final int MAX_DIMENSION_ID = 256;
    private static final double MAX_WORLD_COORDINATE = 30_000_000;
    private static final int MAX_VIEWERS = 64;
    private static final int MAX_TOGGLE_ACTORS = 1024;
    private static final int CADENCE = 5;
    /**
     * Unchanged fields go out again once this old. The client drops them after 15 of its own ticks
     * (WorldTraceRenderPolicy.FIELD_TTL). Those follow the clock, so a slow server counts time too.
     */
    static final int RESEND_TICKS = 10;
    static final long RESEND_MILLIS = 350;
    private static final int TOGGLE_COOLDOWN = 10;
    private static final double RANGE = 24;
    private static final Map<UUID, View> VIEWERS = new LinkedHashMap<>();
    private static final Map<UUID, Long> LAST_REQUEST = new LinkedHashMap<>();

    private FieldSight() {}

    static final class View {
        private final ResourceKey<Level> dimension;
        private List<FieldView> sent;
        private long sentTick, sentMillis;

        View(ResourceKey<Level> dimension) { this.dimension = dimension; }

        /** Whether the viewer still shows exactly this. An empty view has nothing that could expire. */
        boolean has(List<FieldView> fields, long tick, long millis) {
            return fields.equals(sent) && (fields.isEmpty()
                    || tick - sentTick < RESEND_TICKS && millis - sentMillis < RESEND_MILLIS);
        }

        void sent(List<FieldView> fields, long tick, long millis) {
            sent = fields;
            sentTick = tick;
            sentMillis = millis;
        }
    }

    public static void register(PayloadRegistrar registrar) {
        registrar.playToServer(Toggle.TYPE, Toggle.CODEC, (ignored, context) -> {
            if (context.player() instanceof ServerPlayer player) request(player);
        });
        // Only this channel changes: older clients lack the authorized spatial
        // strength, falloff and pull or repel and must not misread subsequent entries.
        var snapshotRegistrar = registrar.versioned("4");
        if (FMLEnvironment.dist == Dist.CLIENT) {
            snapshotRegistrar.playToClient(Snapshot.TYPE, Snapshot.CODEC,
                    (snapshot, context) -> ClientSide.accept(snapshot));
        } else {
            snapshotRegistrar.playToClient(Snapshot.TYPE, Snapshot.CODEC, (snapshot, context) -> {});
        }
    }

    public static void toggle() {
        if (FMLEnvironment.dist == Dist.CLIENT) ClientSide.sendToggle();
    }

    /** Call only for successful, personally performed field operations after settlement. */
    public static void earned(ServerPlayer player) {
        if (!ready(player) || player.isCreative()) return;
        var data = player.getPersistentData();
        CompoundTag persisted = data.getCompound(Player.PERSISTED_NBT_TAG);
        int before = Math.clamp(persisted.getInt(PRACTICE), 0, PRACTICE_REQUIRED);
        if (before >= PRACTICE_REQUIRED) return;
        persisted.putInt(PRACTICE, before + 1);
        data.put(Player.PERSISTED_NBT_TAG, persisted);
        if (before + 1 == PRACTICE_REQUIRED) notice(player, "learned");
    }

    public static boolean hasSkill(ServerPlayer player) {
        return player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG)
                .getInt(PRACTICE) >= PRACTICE_REQUIRED;
    }

    private static void request(ServerPlayer player) {
        if (!ready(player) || !player.connection.hasChannel(Snapshot.TYPE)) return;
        UUID id = player.getUUID();
        long tick = player.serverLevel().getServer().overworld().getGameTime();
        Long last = LAST_REQUEST.get(id);
        if (last != null && tick - last < TOGGLE_COOLDOWN) return;
        if (last == null && LAST_REQUEST.size() >= MAX_TOGGLE_ACTORS) return;
        LAST_REQUEST.put(id, tick);

        if (VIEWERS.remove(id) != null) {
            send(player, List.of());
            notice(player, "off");
        } else if (!hasSkill(player)) {
            notice(player, "locked");
        } else if (VIEWERS.size() >= MAX_VIEWERS) {
            notice(player, "busy");
        } else {
            VIEWERS.put(id, new View(player.serverLevel().dimension()));
            notice(player, "on");
        }
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        var server = event.getServer();
        long tick = server.overworld().getGameTime();
        if (tick % CADENCE != 0) return;
        Iterator<Map.Entry<UUID, View>> iterator = VIEWERS.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            var player = server.getPlayerList().getPlayer(entry.getKey());
            if (!ready(player) || !player.serverLevel().dimension().equals(entry.getValue().dimension)
                    || !hasSkill(player) || !player.connection.hasChannel(Snapshot.TYPE)) {
                iterator.remove();
                if (player != null && player.connection.hasChannel(Snapshot.TYPE)) send(player, List.of());
                continue;
            }
            var fields = visible(player);
            long millis = Util.getMillis();
            if (entry.getValue().has(fields, tick, millis)) continue;
            send(player, fields);
            entry.getValue().sent(fields, tick, millis);
        }
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        VIEWERS.remove(id);
        LAST_REQUEST.remove(id);
    }

    @SubscribeEvent
    public static void stop(ServerStoppingEvent ignored) {
        VIEWERS.clear();
        LAST_REQUEST.clear();
    }

    private static boolean ready(ServerPlayer player) {
        return player != null && player.serverLevel().getServer().isSameThread()
                && player.isAlive() && !player.isRemoved() && !player.isSpectator()
                && player.serverLevel().hasChunkAt(player.blockPosition());
    }

    static List<FieldView> visible(ServerPlayer player) {
        var allowed = MotionCast.visibleFields(player, RANGE, MAX_FIELDS,
                (center, installation) -> visible(player, center, installation));
        return publicInterference(allowed);
    }

    /** Instruments may report only the existence of nearby, already visible activity. */
    static boolean hasObservableActivity(ServerPlayer player) {
        return ready(player) && !MotionCast.visibleFields(player, 8, 1,
                (center, installation) -> visible(player, center, installation)).isEmpty();
    }

    // Never replicate an authoritative interference value that might reveal a hidden field.
    static List<FieldView> publicInterference(List<FieldView> fields) {
        var output = new ArrayList<FieldView>(fields.size());
        for (int i = 0; i < fields.size(); ++i) {
            FieldView current = fields.get(i);
            double sum = 0;
            for (int j = 0; j < fields.size(); ++j) {
                if (j == i) continue;
                FieldView other = fields.get(j);
                if (current.strength <= 0 || other.strength <= 0) continue;
                double overlap = coverage(current.radius, other.radius, current.center.distanceTo(other.center));
                double alignment = current.direction().normalize().dot(other.direction().normalize());
                double relative = other.strength() / Math.max(Math.max(current.strength(), other.strength()), 1e-6);
                sum += overlap * alignment * relative;
            }
            output.add(new FieldView(current.center(), current.direction(), current.radius(),
                    current.strength(), Math.clamp(sum, -1, 1), current.spatialStrength(), current.falloff(),
                    current.toward()));
        }
        return List.copyOf(output);
    }

    /** Fraction of the receiver's volume covered by the visible source sphere. This is a
     * public geometric cue, not a measurement of force on a potentially hidden target. */
    private static double coverage(double receiver, double source, double distance) {
        if (distance >= receiver + source) return 0;
        if (distance <= Math.abs(receiver - source)) {
            double ratio = Math.min(1, source / receiver);
            return ratio * ratio * ratio;
        }
        // Normalize scale before computing the lens volume so small shapes
        // cannot underflow a product of powers in world coordinates.
        double scale = Math.max(receiver, source);
        double a = receiver / scale, b = source / scale, d = distance / scale;
        double gap = a + b - d, difference = a - b;
        double volumeFraction = gap * gap * (d * d + 2 * d * (a + b) - 3 * difference * difference)
                / (16 * d * a * a * a);
        return Double.isFinite(volumeFraction) ? Math.clamp(volumeFraction, 0, 1) : 0;
    }

    private static boolean visible(ServerPlayer player, Vec3 target, BlockPos installation) {
        ServerLevel world = player.serverLevel();
        Vec3 eye = player.getEyePosition();
        if (target.distanceToSqr(eye) > RANGE * RANGE) return false;
        BlockPos from = BlockPos.containing(eye);
        BlockPos to = BlockPos.containing(target);
        if (world.isOutsideBuildHeight(to) || !world.getWorldBorder().isWithinBounds(to)) return false;
        // The vanilla clip accessor cannot request a missing chunk after this bounded check.
        int minChunkX = (Math.min(from.getX(), to.getX()) - 1) >> 4;
        int maxChunkX = (Math.max(from.getX(), to.getX()) + 1) >> 4;
        int minChunkZ = (Math.min(from.getZ(), to.getZ()) - 1) >> 4;
        int maxChunkZ = (Math.max(from.getZ(), to.getZ()) + 1) >> 4;
        for (int x = minChunkX; x <= maxChunkX; ++x) {
            for (int z = minChunkZ; z <= maxChunkZ; ++z) {
                if (world.getChunkSource().getChunkNow(x, z) == null) return false;
            }
        }
        var chunk = world.getChunkSource().getChunkNow(to.getX() >> 4, to.getZ() >> 4);
        if (chunk == null || !SpellSecurityPolicy.canModifyBlock(player, to, chunk.getBlockState(to))) return false;
        var hit = world.clip(new ClipContext(eye, target, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, player));
        // A shaped installed field is centered on the support's top face, exactly
        // at the bottom of its controller. Seeing that controller first is enough
        // to see the source. MotionCast has revalidated its current state and
        // separately requires an unobstructed body ray with no such exemption.
        return hit.getType() == HitResult.Type.MISS
                || installation != null && installation.equals(to)
                && hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(installation);
    }

    /** Synthetic visual inspection only; never learns or toggles gameplay sight. */
    public static void preview(ServerPlayer player, List<FieldView> fields) {
        if (!"1".equals(System.getenv("VECTOR_REGNUM_VISUAL_CHECK")) || !ready(player)
                || !player.connection.hasChannel(Snapshot.TYPE) || fields.size() > MAX_FIELDS) return;
        send(player, fields);
        // It took the place of the real view, which has to come again.
        var view = VIEWERS.get(player.getUUID());
        if (view != null) view.sent = null;
    }

    private static void notice(ServerPlayer player, String suffix) {
        player.displayClientMessage(Component.translatable("vector_regnum.field_sight." + suffix), true);
    }

    private static void send(ServerPlayer player, List<FieldView> fields) {
        var dimension = player.serverLevel().dimension().location();
        if (dimension.toString().length() > MAX_DIMENSION_ID) return;
        player.connection.send(new Snapshot(dimension, fields));
    }

    /** Local body cue plus optional exposed shape potential. Spatial strength is not net movement,
     * and the footprint is not authority to affect other entities or to query hidden geometry. */
    public record FieldView(Vec3 center, Vec3 direction, double radius, double strength, double interference,
                            double spatialStrength, FieldGeometry.Falloff falloff, int toward) {
        /** {@code toward} is 1 for a pull to the centre, -1 for a push away from it, 0 for one direction throughout. */
        public FieldView(Vec3 center, Vec3 direction, double radius, double strength, double interference,
                         double spatialStrength, FieldGeometry.Falloff falloff) {
            this(center, direction, radius, strength, interference, spatialStrength, falloff, 0);
        }

        public FieldView(Vec3 center, Vec3 direction, double radius, double strength, double interference) {
            this(center, direction, radius, strength, interference, 0, FieldGeometry.Falloff.UNIFORM);
        }

        public FieldView {
            if (!finite(center) || Math.abs(center.x) > MAX_WORLD_COORDINATE
                    || Math.abs(center.y) > MAX_WORLD_COORDINATE || Math.abs(center.z) > MAX_WORLD_COORDINATE
                    || !finite(direction) || direction.lengthSqr() > 4.0
                    || !Double.isFinite(radius) || radius <= 0 || radius > 8
                    || !Double.isFinite(strength) || strength < 0 || strength > 64
                    || !Double.isFinite(interference) || Math.abs(interference) > 1
                    || !Double.isFinite(spatialStrength) || spatialStrength < 0 || spatialStrength > 1
                    || spatialStrength > 0 && Math.abs(direction.lengthSqr() - 1) > 1e-9
                    || falloff == null || Math.abs(toward) > 1) {
                throw new IllegalArgumentException("invalid field view");
            }
        }

        private static boolean finite(Vec3 v) {
            return v != null && Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z);
        }
    }

    private record Toggle() implements CustomPacketPayload {
        static final Type<Toggle> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(VectorRegnumMod.MOD_ID, "field_sight_toggle"));
        static final StreamCodec<RegistryFriendlyByteBuf, Toggle> CODEC =
                StreamCodec.unit(new Toggle());
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    record Snapshot(ResourceLocation dimension, List<FieldView> fields) implements CustomPacketPayload {
        static final Type<Snapshot> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(VectorRegnumMod.MOD_ID, "field_sight_snapshot"));
        static final StreamCodec<RegistryFriendlyByteBuf, Snapshot> CODEC =
                StreamCodec.of(Snapshot::encode, Snapshot::decode);
        Snapshot {
            Objects.requireNonNull(dimension, "snapshot dimension");
            if (dimension.getPath().isEmpty() || dimension.toString().length() > MAX_DIMENSION_ID)
                throw new IllegalArgumentException("invalid field sight dimension id");
            if (fields.size() > MAX_FIELDS) throw new IllegalArgumentException("too many fields");
            fields = List.copyOf(fields);
        }

        private static void encode(RegistryFriendlyByteBuf buffer, Snapshot payload) {
            buffer.writeUtf(payload.dimension.toString(), MAX_DIMENSION_ID);
            buffer.writeVarInt(payload.fields.size());
            for (FieldView field : payload.fields) {
                writeVector(buffer, field.center());
                writeVector(buffer, field.direction());
                buffer.writeDouble(field.radius());
                buffer.writeDouble(field.strength());
                buffer.writeDouble(field.interference());
                buffer.writeDouble(field.spatialStrength());
                buffer.writeVarInt(switch (field.falloff()) {
                    case UNIFORM -> 0;
                    case LINEAR -> 1;
                    case QUADRATIC -> 2;
                });
                buffer.writeByte(field.toward());
            }
        }

        private static Snapshot decode(RegistryFriendlyByteBuf buffer) {
            try {
                String encodedDimension = buffer.readUtf(MAX_DIMENSION_ID);
                ResourceLocation dimension = ResourceLocation.tryParse(encodedDimension);
                if (dimension == null || dimension.getPath().isEmpty() || !dimension.toString().equals(encodedDimension))
                    throw new DecoderException("invalid field sight dimension id");
                int count = buffer.readVarInt();
                if (count < 0 || count > MAX_FIELDS) throw new DecoderException("invalid field count");
                var fields = new ArrayList<FieldView>(count);
                for (int i = 0; i < count; ++i) {
                    var center = readVector(buffer);
                    var direction = readVector(buffer);
                    double radius = buffer.readDouble(), strength = buffer.readDouble();
                    double interference = buffer.readDouble(), spatialStrength = buffer.readDouble();
                    var falloff = switch (buffer.readVarInt()) {
                        case 0 -> FieldGeometry.Falloff.UNIFORM;
                        case 1 -> FieldGeometry.Falloff.LINEAR;
                        case 2 -> FieldGeometry.Falloff.QUADRATIC;
                        default -> throw new DecoderException("invalid field falloff");
                    };
                    fields.add(new FieldView(center, direction, radius, strength, interference,
                            spatialStrength, falloff, buffer.readByte()));
                }
                return new Snapshot(dimension, fields);
            } catch (IllegalArgumentException | IndexOutOfBoundsException invalid) {
                throw new DecoderException("invalid field sight snapshot", invalid);
            }
        }

        private static void writeVector(RegistryFriendlyByteBuf buffer, Vec3 v) {
            buffer.writeDouble(v.x);
            buffer.writeDouble(v.y);
            buffer.writeDouble(v.z);
        }

        private static Vec3 readVector(RegistryFriendlyByteBuf buffer) {
            return new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble());
        }

        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client class references stay behind the physical-side registration branch. */
    private static final class ClientSide {
        private static void sendToggle() {
            var listener = Minecraft.getInstance().getConnection();
            if (listener != null && listener.hasChannel(Toggle.TYPE))
                PacketDistributor.sendToServer(new Toggle());
        }

        private static void accept(Snapshot snapshot) {
            ClientFieldSight.replace(snapshot.dimension(), snapshot.fields());
        }
    }
}
