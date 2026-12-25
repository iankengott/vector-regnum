package vectorregnum.neoforge;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.physics.AmbientManaField;
import vectorregnum.core.vm2.Vector3;
import vectorregnum.neoforge.ManaGogglesFootprint.GoggleRay;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlockEntity;
import vectorregnum.neoforge.progression.ProgressionContent;

/** Read-only environmental sampling authority, independent of the caller's equipment. */
public final class AmbientManaWorld {
    private static final int MAX_DIMENSION = 256;
    private static final int MAX_COORDINATE = 30_000_000;
    private static final int SOURCE_RANGE = 6;
    private static final int SOURCE_VISITS_PER_CHUNK = 1_024;
    private static final int MAX_VISIBLE_SOURCES = 6;
    private static final double CAST_RANGE = 24;
    private static final byte[] SALT_DOMAIN =
            "vector_regnum:ambient_sight:v1".getBytes(StandardCharsets.UTF_8);
    private static final Map<ServerLevel, Long> SALTS = Collections.synchronizedMap(new WeakHashMap<>());

    private AmbientManaWorld() {}

    /**
     * Sample one already selected spell focus. Never acquires another target.
     * An empty result is unavailable, not zero density. Callers must still
     * validate the actual cast, route, and commit separately.
     */
    public static Optional<AmbientManaField.Sample> sampleForCast(ServerPlayer caster, BlockPos focus,
            AmbientManaField.Scale scale) {
        if (!live(caster) || scale == null || !bounded(focus)) return Optional.empty();
        var world = caster.serverLevel();
        Vec3 eye = caster.getEyePosition();
        var distance = eye.distanceToSqr(Vec3.atCenterOf(focus));
        if (!Double.isFinite(distance) || distance > CAST_RANGE * CAST_RANGE
                || permitted(caster,world,focus) == null
                || !visible(caster,world,eye,focus,false)) return Optional.empty();
        var observation = observe(caster,world,scale);
        return observation == null ? Optional.empty() : Optional.of(observation.at(focus));
    }

    /** One unassisted invitation to hear only the server's permitted, visible COARSE background. */
    static Optional<NaturalManaHearing.Frame> observeForHearing(ServerPlayer listener) {
        if (!live(listener)) return Optional.empty();
        var world = listener.serverLevel();
        var origin = listener.blockPosition().immutable();
        if (permitted(listener, world, origin) == null) return Optional.empty();
        Vec3 ear = listener.getEyePosition();
        long tick = world.getGameTime();
        var observation = observe(listener, world, AmbientManaField.Scale.COARSE);
        if (observation == null) return Optional.empty();
        return Optional.of(point -> {
            if (point == null || !Double.isFinite(point.distanceToSqr(ear)) || point.distanceToSqr(ear) > 49
                    || !live(listener) || listener.serverLevel() != world || world.getGameTime() != tick
                    || !listener.blockPosition().equals(origin)
                    || listener.getEyePosition().distanceToSqr(ear) > 1.0e-6
                    || permitted(listener, world, BlockPos.containing(point)) == null
                    || !InstrumentSight.allSightlineChunksLoaded(ear, point,
                            (x, z) -> world.getChunkSource().getChunkNow(x, z) != null)
                    || world.clip(new ClipContext(ear, point, ClipContext.Block.COLLIDER,
                            ClipContext.Fluid.NONE, listener)).getType() != HitResult.Type.MISS)
                return Optional.empty();
            return Optional.of(observation.at(point));
        });
    }

    /** A tick-local frame for the already validated wearer; only layout and observations leave this class. */
    static Optional<GogglesFrame> observeForGoggles(ServerPlayer wearer, AmbientManaField.Scale scale) {
        if (!live(wearer) || scale == null) return Optional.empty();
        var world = wearer.serverLevel();
        var listener = wearer.blockPosition().immutable();
        if (permitted(wearer,world,listener) == null) return Optional.empty();
        Vec3 eye = wearer.getEyePosition();
        Vec3 look = scale == AmbientManaField.Scale.COARSE ? Vec3.ZERO : wearer.getViewVector(1).normalize();
        if (!Double.isFinite(eye.lengthSqr()) || !Double.isFinite(look.lengthSqr())
                || scale != AmbientManaField.Scale.COARSE && look.lengthSqr() < .99) return Optional.empty();
        BlockPos center = scale == AmbientManaField.Scale.COARSE
                ? listener : focalCenter(wearer,world,eye,look,scale);
        if (center == null) return Optional.empty();
        var observation = observe(wearer,world,scale);
        return observation == null ? Optional.empty() : Optional.of(new GogglesFrame(
                wearer,world,listener,center,eye,look,world.getGameTime(),observation));
    }

    /** A denied/unloaded step never acquires further space. A collider ends the focal ray at its near surface. */
    private static BlockPos focalCenter(ServerPlayer wearer, ServerLevel world, Vec3 eye, Vec3 look,
            AmbientManaField.Scale scale) {
        Vec3 last = ManaGogglesFootprint.focalPrefix(scale,eye,look,
                (from,to) -> goggleRay(wearer,world,from,to));
        BlockPos acquired = BlockPos.containing(last);
        return permitted(wearer,world,acquired) == null ? null : acquired;
    }

    static final class GogglesFrame {
        private final ServerPlayer wearer;
        private final ServerLevel world;
        private final BlockPos listener, center;
        private final Vec3 eye, look;
        private final long tick;
        private final Observation observation;
        private final ManaGogglesFootprint.Shape shape;

        private GogglesFrame(ServerPlayer wearer, ServerLevel world, BlockPos listener, BlockPos center,
                Vec3 eye, Vec3 look, long tick, Observation observation) {
            this.wearer = wearer;
            this.world = world;
            this.listener = listener;
            this.center = center;
            this.eye = eye;
            this.look = look;
            this.tick = tick;
            this.observation = observation;
            shape = ManaGogglesFootprint.shape(observation.scale);
        }

        BlockPos listener() { return listener; }
        BlockPos center() { return center; }
        Vec3 look() { return look; }
        ManaGogglesFootprint.Shape shape() { return shape; }

        Optional<AmbientManaField.Sample> sample(BlockPos pos) {
            if (!live(wearer) || wearer.serverLevel() != world || world.getGameTime() != tick
                    || !wearer.blockPosition().equals(listener) || wearer.getEyePosition().distanceToSqr(eye) > 1.0e-6
                    || !bounded(pos) || !shape.contains(center,pos)) return Optional.empty();
            Vec3 end = Vec3.atCenterOf(pos);
            var scale = observation.scale;
            if (!ManaGogglesFootprint.coneAllows(scale,eye,look,end)
                    || permitted(wearer,world,pos) == null) return Optional.empty();
            var ray = goggleRay(wearer,world,eye,end);
            if (!ray.available() || ray.hit() != null) return Optional.empty();
            if (scale != AmbientManaField.Scale.COARSE) return Optional.of(observation.at(pos));

            // Regional background has no local node inputs. Mask an entire
            // incomplete stencil; use one eye ray to the displayed center,
            // not 735 per-cell sub-rays looking for undisclosed scene objects.
            var offsets = ManaGogglesFootprint.coarseOffsets();
            for (BlockPos offset : offsets)
                if (permitted(wearer,world,pos.offset(offset)) == null) return Optional.empty();
            double density = 0;
            Vector3 current = Vector3.ZERO;
            for (BlockPos offset : offsets) {
                var cell = observation.at(pos.offset(offset));
                density += cell.density();
                current = current.plus(cell.flow());
            }
            double count = offsets.size();
            return Optional.of(new AmbientManaField.Sample(Math.clamp(density / count,0,1),current.scaled(1 / count)));
        }
    }

    /** Short-circuit the ray at the first collider or unauthorized voxel, without a chunk ticket. */
    private static GoggleRay goggleRay(ServerPlayer wearer, ServerLevel world, Vec3 eye, Vec3 end) {
        if (!InstrumentSight.allSightlineChunksLoaded(eye,end,
                (x,z) -> world.getChunkSource().getChunkNow(x,z) != null)) return GoggleRay.UNKNOWN;
        var context = new ClipContext(eye,end,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,wearer);
        return BlockGetter.traverseBlocks(eye,end,context,(ray,pos) -> {
            var chunk = permitted(wearer,world,pos);
            if (chunk == null) return GoggleRay.UNKNOWN;
            var state = chunk.getBlockState(pos);
            var hit = ray.getBlockShape(state,world,pos).clip(eye,end,pos);
            return hit == null ? null : new GoggleRay(true,hit.getLocation());
        }, ignored -> GoggleRay.CLEAR);
    }

    private record Observation(long salt, String dimension, AmbientManaField.Scale scale,
                               List<AmbientManaField.LocalSource> sources, ServerLevel world, LooseMana loose) {
        AmbientManaField.Sample at(BlockPos pos) {
            return at(Vec3.atCenterOf(pos));
        }

        AmbientManaField.Sample at(Vec3 position) {
            return loose.raise(world,position,AmbientManaField.sample(salt,dimension,
                    new Vector3(position.x,position.y,position.z),scale,sources));
        }
    }

    /** The regional ley current at a point, without nearby sources. For the server's own transport, never a player. */
    static vectorregnum.core.vm2.Vector3 regionalCurrent(ServerLevel world, Vec3 at) {
        return AmbientManaField.sample(SALTS.computeIfAbsent(world, AmbientManaWorld::deriveSalt),
                world.dimension().location().toString(), new vectorregnum.core.vm2.Vector3(at.x, at.y, at.z),
                AmbientManaField.Scale.COARSE, List.of()).flow();
    }

    private static Observation observe(ServerPlayer actor, ServerLevel world, AmbientManaField.Scale scale) {
        String dimension = world.dimension().location().toString();
        if (dimension.length() > MAX_DIMENSION || !bounded(actor.blockPosition())) return null;
        long salt = SALTS.computeIfAbsent(world,AmbientManaWorld::deriveSalt);
        return new Observation(salt,dimension,scale,scale == AmbientManaField.Scale.COARSE
                ? List.of() : sources(actor,world,actor.blockPosition()),world,LooseMana.get(world));
    }

    private static boolean live(ServerPlayer player) {
        return player != null && player.serverLevel().getServer().isSameThread()
                && player.serverLevel().getServer().getPlayerList().getPlayer(player.getUUID()) == player
                && player.connection != null && !player.hasDisconnected() && player.isAlive()
                && !player.isRemoved() && !player.isSpectator();
    }

    private static boolean bounded(BlockPos pos) {
        return pos != null && pos.getX() >= -MAX_COORDINATE && pos.getX() < MAX_COORDINATE
                && pos.getZ() >= -MAX_COORDINATE && pos.getZ() < MAX_COORDINATE
                && pos.getY() >= -2048 && pos.getY() <= 2047;
    }

    private static boolean visible(ServerPlayer actor, ServerLevel world, Vec3 eye, BlockPos pos,
            boolean requireSourceHit) {
        Vec3 center = Vec3.atCenterOf(pos);
        if (!InstrumentSight.allSightlineChunksLoaded(eye,center,
                (x,z) -> world.getChunkSource().getChunkNow(x,z) != null)) return false;
        var hit = world.clip(new ClipContext(eye,center,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,actor));
        // Seeing the exact crystal shell establishes the source. A cast may
        // instead select an ordinary noncolliding but permitted focus.
        return hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(pos)
                || !requireSourceHit && hit.getType() == HitResult.Type.MISS;
    }

    private static LevelChunk permitted(ServerPlayer player, ServerLevel world, BlockPos pos) {
        if (!bounded(pos) || world.isOutsideBuildHeight(pos) || !world.getWorldBorder().isWithinBounds(pos)) return null;
        var chunk = world.getChunkSource().getChunkNow(pos.getX() >> 4,pos.getZ() >> 4);
        return chunk != null && SpellSecurityPolicy.canModifyBlock(player,pos,chunk.getBlockState(pos)) ? chunk : null;
    }

    private static List<AmbientManaField.LocalSource> sources(ServerPlayer wearer, ServerLevel world, BlockPos origin) {
        Vec3 eye = wearer.getEyePosition();
        List<BlockPos> candidates = new ArrayList<>();
        // Six-block range intersects at most four chunk columns. Look through their existing block-entity
        // maps, which cost one type check an entry. Sixteen each once hid a crystal in a room full of chests.
        for (int cx = (origin.getX()-SOURCE_RANGE)>>4; cx <= (origin.getX()+SOURCE_RANGE)>>4; cx++)
            for (int cz = (origin.getZ()-SOURCE_RANGE)>>4; cz <= (origin.getZ()+SOURCE_RANGE)>>4; cz++) {
                var chunk = world.getChunkSource().getChunkNow(cx,cz);
                if (chunk == null) continue;
                var entities = chunk.getBlockEntities().values().iterator();
                for (int i = 0; i < SOURCE_VISITS_PER_CHUNK && entities.hasNext(); i++) {
                    var entity = entities.next();
                    if (!(entity instanceof ManaCrystalNodeBlockEntity) || entity.isRemoved()) continue;
                    var pos = entity.getBlockPos();
                    if (eye.distanceToSqr(Vec3.atCenterOf(pos)) <= SOURCE_RANGE * SOURCE_RANGE) candidates.add(pos);
                }
            }
        candidates.sort(Comparator.comparingDouble((BlockPos pos) -> eye.distanceToSqr(Vec3.atCenterOf(pos)))
                .thenComparingLong(BlockPos::asLong));
        List<AmbientManaField.LocalSource> sources = new ArrayList<>(MAX_VISIBLE_SOURCES);
        for (var pos : candidates) {
            var chunk = permitted(wearer,world,pos);
            if (chunk == null) continue;
            var state = chunk.getBlockState(pos);
            if (!state.is(ProgressionContent.MANA_CRYSTAL_NODE.get())) continue;
            int charge = state.getValue(ManaCrystalNodeBlock.CHARGE);
            if (charge <= 0) continue;
            Vec3 center = Vec3.atCenterOf(pos);
            if (!visible(wearer, world, eye, pos, true)) continue;
            sources.add(new AmbientManaField.LocalSource(new Vector3(center.x,center.y,center.z),charge/8.0));
            // Hidden source candidates do not consume a visible slot.
            if (sources.size() == MAX_VISIBLE_SOURCES) break;
        }
        return List.copyOf(sources);
    }

    private static long deriveSalt(ServerLevel world) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            digest.update(SALT_DOMAIN);
            var key = world.getServer().overworld().getDataStorage().computeIfAbsent(
                    PrivateKey.FACTORY,"vector_regnum_ambient_private_key");
            digest.update(key.bytes);
            digest.update(ByteBuffer.allocate(Long.BYTES).putLong(world.getSeed()).array());
            digest.update(world.dimension().location().toString().getBytes(StandardCharsets.UTF_8));
            return ByteBuffer.wrap(digest.digest()).getLong();
        } catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }

    private static final class PrivateKey extends SavedData {
        private static final SavedData.Factory<PrivateKey> FACTORY =
                new SavedData.Factory<>(PrivateKey::new, (tag, provider) -> {
                    byte[] bytes = tag.getByteArray("key");
                    return bytes.length == 16 ? new PrivateKey(bytes) : new PrivateKey();
                });
        final byte[] bytes;
        PrivateKey() {
            this(new byte[16]);
            new SecureRandom().nextBytes(bytes);
            setDirty();
        }
        PrivateKey(byte[] bytes) { this.bytes = Arrays.copyOf(bytes, bytes.length); }
        @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
            tag.putByteArray("key", bytes.clone());
            return tag;
        }
    }

}
