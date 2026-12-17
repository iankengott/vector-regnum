package vectorregnum.neoforge.presentation;

import java.util.Objects;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import vectorregnum.core.physics.ManaAcousticFlux;
import vectorregnum.neoforge.NaturalManaHearing;
import vectorregnum.neoforge.VectorRegnumContent;
import vectorregnum.neoforge.VectorRegnumMod;

/** Plays only a locally authorized short aperture cue; there is no distant sound source or query. */
public final class ClientNaturalManaHearing {
    static final int MAX_AGE = 18;
    static final int FUTURE_LEAD = 3;
    private static final long PAUSE_NS = 45_000_000_000L;
    private static final double WALKED_SQUARED = .55 * .55;
    private static boolean initialized;
    private static final boolean WITNESS = "1".equals(System.getenv("VECTOR_REGNUM_NATURAL_HEARING_CHECK"));
    private static boolean witnessPlayback;
    private static boolean heard;
    private static long lastPlayedNanos;
    private static ClientLevel level;
    private static LocalPlayer listener;
    private static long lastTick = -1;
    private static NaturalCue playing;
    private static BooleanSupplier activeGoggles;

    private ClientNaturalManaHearing() {}

    /** Explicit main-client gate for the active goggles session, not just the equipment slot. */
    public static void setGogglesActive(BooleanSupplier active) { activeGoggles = Objects.requireNonNull(active); }

    /** Main client thread only; packet has one public listener block, local cardinal bearing and strength bucket. */
    public static void handle(NaturalManaHearing.Cue cue) {
        var client = Minecraft.getInstance();
        var current = client.level;
        var player = client.player;
        if (!eligible(client, current, player) || !current.dimension().location().equals(cue.dimension())
                || !player.blockPosition().equals(cue.listener()) || !fresh(current.getGameTime(), cue.tick())) return;
        if (!initialized) {
            initialized = true;
            NeoForge.EVENT_BUS.addListener(ClientNaturalManaHearing::tick);
            NeoForge.EVENT_BUS.addListener(ClientNaturalManaHearing::logout);
        }
        if (current != level || player != listener) {
            clearSession();
            level = current;
            listener = player;
        }
        if (cue.tick() <= lastTick) return;
        // Consume the packet's tick even on a local denial, so it cannot be replayed after moving.
        lastTick = cue.tick();
        long now = System.nanoTime();
        if (playing != null || heard && now - lastPlayedNanos < PAUSE_NS) return;

        Vec3 ear = player.getEyePosition();
        Vec3 sample = ear.add(cue.bearing().direction().scale(NaturalManaHearing.HINT_OFFSET));
        if (!visible(current, player, ear, sample)) return;
        var settings = ClientPresentationRuntime.accessibility();
        boolean gentle = settings.reducedMotion() || settings.photosensitive();
        if (gain(cue.strength(), settings.audioIntensity(), gentle) <= 0) return;

        playing = new NaturalCue(current, player, cue.listener(), cue.tick(), ear, sample, cue.strength(),
                current.getGameTime(), gentle ? 7 : 9);
        heard = true;
        lastPlayedNanos = now;
        witnessPlayback = false;
        client.getSoundManager().play(playing);
    }

    private static boolean eligible(Minecraft client, ClientLevel current, LocalPlayer player) {
        if (current == null || player == null || client.level != current || client.player != player
                || player.level() != current || player.isRemoved() || !player.isAlive() || player.isSpectator()
                || player.isSleeping() || player.isPassenger()
                || client.options.getSoundSourceVolume(SoundSource.MASTER) <= 0
                || client.options.getSoundSourceVolume(SoundSource.AMBIENT) <= 0
                || ClientPresentationRuntime.accessibility().audioIntensity() <= 0) return false;
        // When the real opt-in seam has not been installed, deny while worn rather than
        // accidentally overlap two ambient-coupling cues. Unequipped hearing still works.
        if (activeGoggles != null) return !activeGoggles.getAsBoolean();
        return !player.getItemBySlot(EquipmentSlot.HEAD).is(VectorRegnumContent.MANA_GOGGLES.get());
    }

    static boolean fresh(long now, long sent) {
        if (now < 0 || sent < 0) return false;
        return now >= sent ? now - sent <= MAX_AGE : sent - now <= FUTURE_LEAD;
    }

    static float gain(int strength, double preference, boolean gentle) {
        if (strength < 1 || strength > 15 || !Double.isFinite(preference) || preference <= 0) return 0;
        double normalized = (strength - 1) / 14.0;
        return (float) (Math.min(ManaAcousticFlux.MAX_QUIET_GAIN, .010 + .018 * normalized)
                * Math.min(1, preference) * (gentle ? .55 : 1));
    }

    private static boolean visible(ClientLevel world, LocalPlayer player, Vec3 from, Vec3 to) {
        BlockPos a = BlockPos.containing(from), b = BlockPos.containing(to);
        // This ray has only a short, public local destination; reject relocation/out-of-envelope.
        if (from.distanceToSqr(to) > 3.2 * 3.2 || world.isOutsideBuildHeight(a) || world.isOutsideBuildHeight(b)
                || !world.getWorldBorder().isWithinBounds(a) || !world.getWorldBorder().isWithinBounds(b)) return false;
        for (int cx = (Math.min(a.getX(), b.getX()) - 1) >> 4; cx <= (Math.max(a.getX(), b.getX()) + 1) >> 4; cx++) {
            for (int cz = (Math.min(a.getZ(), b.getZ()) - 1) >> 4; cz <= (Math.max(a.getZ(), b.getZ()) + 1) >> 4; cz++) {
                if (world.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false) == null) return false;
            }
        }
        return world.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player))
                .getType() == HitResult.Type.MISS;
    }

    private static void tick(ClientTickEvent.Post ignored) {
        var client = Minecraft.getInstance();
        if (level != client.level || listener != client.player) clearSession();
        else if (playing != null) {
            if (playing.isStopped() || !playing.allowed(client)) stop();
            else if (WITNESS && !witnessPlayback && client.getSoundManager().isActive(playing)) {
                witnessPlayback = true;
                VectorRegnumMod.LOGGER.info("NATURAL_HEARING_PLAYBACK tick={} bucket={} native_device_pending_verification",
                        playing.packetTick,playing.strength);
            }
        }
    }

    private static void logout(ClientPlayerNetworkEvent.LoggingOut ignored) { clearSession(); }

    private static void clearSession() {
        stop();
        level = null;
        listener = null;
        lastTick = -1;
        // Do not reset the independent real-time spacing on a dimension change or reconnect.
    }

    private static void stop() {
        if (playing == null) return;
        Minecraft.getInstance().getSoundManager().stop(playing);
        playing = null;
    }

    private static final class NaturalCue extends AbstractTickableSoundInstance {
        private final ClientLevel world;
        private final LocalPlayer player;
        private final BlockPos startBlock;
        private final long packetTick, birth;
        private final Vec3 startEye, sample;
        private final int strength, duration;

        NaturalCue(ClientLevel world, LocalPlayer player, BlockPos startBlock, long packetTick,
                   Vec3 startEye, Vec3 sample, int strength, long birth, int duration) {
            super(SoundEvents.BREEZE_IDLE_AIR, SoundSource.AMBIENT, RandomSource.create());
            this.world = world;
            this.player = player;
            this.startBlock = startBlock;
            this.packetTick = packetTick;
            this.startEye = startEye;
            this.sample = sample;
            this.strength = strength;
            this.birth = birth;
            this.duration = duration;
            this.x = sample.x;
            this.y = sample.y;
            this.z = sample.z;
            this.pitch = .61f;
            this.looping = false;
            update(0);
        }

        boolean allowed(Minecraft client) {
            if (!eligible(client, world, player)) return false;
            long now = world.getGameTime();
            if (now < birth || now - birth >= duration || !fresh(now, packetTick)
                    || !player.blockPosition().equals(startBlock)) return false;
            var ear = player.getEyePosition();
            return ear.distanceToSqr(startEye) <= WALKED_SQUARED && visible(world, player, ear, sample);
        }

        @Override public void tick() {
            if (!allowed(Minecraft.getInstance())) { stop(); return; }
            update(world.getGameTime() - birth);
        }

        private void update(long age) {
            var settings = ClientPresentationRuntime.accessibility();
            boolean gentle = settings.reducedMotion() || settings.photosensitive();
            volume = gain(strength, settings.audioIntensity(), gentle)
                    * SpatialSpellAudio.ambientEnvelope(age, duration);
        }
    }
}
