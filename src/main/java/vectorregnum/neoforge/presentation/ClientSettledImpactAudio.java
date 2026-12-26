package vectorregnum.neoforge.presentation;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import vectorregnum.neoforge.presentation.SettledImpactPayload.Medium;
import vectorregnum.neoforge.presentation.SpatialSpellAudio.Phase;
import vectorregnum.neoforge.presentation.SpatialSpellAudio.Timbre;

/** One material-sensitive audio timeline per accepted receipt, only after the actual effect settled. */
final class ClientSettledImpactAudio {
    private static final Map<Long, Flight> ACTIVE = new LinkedHashMap<>();
    private static ClientLevel level;
    private static LocalPlayer listener;
    private static long lastStart = Long.MIN_VALUE;
    private static boolean initialized;

    private ClientSettledImpactAudio() {}

    static void start(SettledImpactPayload cue, SettledImpactVisualProfile.Path path) {
        var client = Minecraft.getInstance();
        if (!ready(client) || !client.level.dimension().location().equals(cue.dimension())) return;
        long now = ClientClock.now();
        var settings = ClientPresentationRuntime.accessibility();
        Vec3 ear = listener.getEyePosition();
        if (settings.audioIntensity() <= 0 || ACTIVE.containsKey(cue.instanceId())
                || ACTIVE.size() >= SpatialSpellAudio.IMPACT_MAX_ACTIVE
                || lastStart != Long.MIN_VALUE && now - lastStart < SpatialSpellAudio.IMPACT_START_GAP
                || !(nearPath(ear, cue.start(), cue.impact()) || nearPath(ear, cue.areaCenter(), cue.areaCenter())))
            return;

        lastStart = now;
        // Matter was heard as it flew, and it is there now.
        if (path == null || !CastForms.instant(cue.element())) {
            hear(client, cue, cue.areaCenter(), cue.areaCenter(), Phase.ARRIVAL);
            return;
        }
        ACTIVE.put(cue.instanceId(), new Flight(cue, path, now, cue.visualTicks(), false));
        hear(client, cue, path.from(), path.from(), Phase.HAND);
    }

    private static boolean ready(Minecraft client) {
        if (client.level == null || client.player == null || client.player.level() != client.level || !client.player.isAlive()) return false;
        if (!initialized) {
            initialized = true;
            NeoForge.EVENT_BUS.addListener(ClientSettledImpactAudio::tick);
            NeoForge.EVENT_BUS.addListener(ClientSettledImpactAudio::logout);
        }
        if (level != client.level || listener != client.player) {
            clear();
            level = client.level;
            listener = client.player;
        }
        return true;
    }

    /** Something that was thrown is heard as it leaves, on its way and where it ends, unless a strike of its own tells that. */
    static void fly(CastStagePayload stage) {
        var client = Minecraft.getInstance();
        if (stage.stage() != CastStagePayload.Stage.FLIGHT && stage.stage() != CastStagePayload.Stage.LANDED || !ready(client)) return;
        long key = ~stage.instanceId();
        var flying = ACTIVE.remove(key);
        if (flying != null) {
            // One whose way was bent goes on sounding.
            if (stage.stage() == CastStagePayload.Stage.FLIGHT) {
                ACTIVE.put(key, flying);
                return;
            }
            endWhoosh(flying);
        }
        var settings = ClientPresentationRuntime.accessibility();
        if (settings.audioIntensity() <= 0 || stage.power() <= 0 || stage.toward().lengthSqr() < 1e-6) return;
        boolean lands = stage.stage() == CastStagePayload.Stage.LANDED;
        var way = stage.toward().normalize();
        double far = lands ? .5 : Math.min(SettledImpactPayload.MAX_RANGE - .01, stage.toward().length() * stage.ticks());
        var end = stage.at().add(way.scale(far));
        var cue = new SettledImpactPayload(stage.instanceId(), level.dimension().location(), SettledImpactPayload.Kind.DIRECTED, stage.element(), Medium.AIR,
                stage.at(), end, end, 0, stage.power());
        if (lands) {
            hear(client, cue, stage.at(), stage.at().add(way.scale(.1)), Phase.ARRIVAL);
            return;
        }
        if (ACTIVE.size() >= SpatialSpellAudio.IMPACT_MAX_ACTIVE || !nearPath(listener.getEyePosition(), stage.at(), end)) return;
        ACTIVE.put(key, new Flight(cue, SettledImpactVisualProfile.path(cue), ClientClock.now(), Math.max(2, stage.ticks()), true));
        hear(client, cue, stage.at(), stage.at(), Phase.HAND);
    }

    private static void tick(ClientTickEvent.Post ignored) {
        var client = Minecraft.getInstance();
        if (level == null) return;
        if (level != client.level || listener != client.player || !listener.isAlive()
                || ClientPresentationRuntime.accessibility().audioIntensity() <= 0) {
            clear();
            return;
        }
        long now = ClientClock.now();
        var pending = ACTIVE.values().iterator();
        while (pending.hasNext()) {
            var flight = pending.next();
            long age = now - flight.birth;
            int duration = flight.duration;
            if (age < 0) {
                endWhoosh(flight);
                pending.remove();
            } else if (age >= duration) {
                endWhoosh(flight);
                if (age <= duration + 1 && !flight.thrown) {
                    hear(client, flight.cue, flight.path.impact(), flight.path.visibleImpact(), Phase.ARRIVAL);
                }
                pending.remove();
            } else if (!flight.released && age >= SpatialSpellAudio.IMPACT_RELEASE_TICK) {
                flight.released = true;
                hear(client, flight.cue, flight.path.from(), flight.path.from(), Phase.RELEASE);
                if (flight.path.length() > .5 && nearPath(listener.getEyePosition(),
                        flight.path.from(), flight.path.impact())) {
                    flight.whoosh = new Whoosh(flight, age);
                    client.getSoundManager().play(flight.whoosh);
                }
            }
        }
    }

    private static boolean nearPath(Vec3 ear, Vec3 start, Vec3 end) {
        Vec3 path = end.subtract(start);
        double length = path.lengthSqr();
        double along = length < 1e-8 ? 0 : Math.clamp(ear.subtract(start).dot(path) / length, 0, 1);
        return SpatialSpellAudio.within(ear, start.add(path.scale(along)), 22);
    }

    private static void hear(Minecraft client, SettledImpactPayload receipt, Vec3 endpoint, Vec3 realVisiblePoint,
            Phase phase) {
        var settings = ClientPresentationRuntime.accessibility();
        var cue = SpatialSpellAudio.impact(receipt, phase, settings.audioIntensity(),
                settings.reducedMotion() || settings.photosensitive());
        Vec3 ear = listener.getEyePosition();
        if (cue.gain() > 0 && SpatialSpellAudio.within(ear, endpoint, cue.radius())
                && ClientSettledImpact.visible(client, ear, realVisiblePoint)) {
            level.playLocalSound(endpoint.x, endpoint.y, endpoint.z, sound(cue.timbre(), phase, receipt),
                    SoundSource.PLAYERS, cue.gain(), cue.pitch(), false);
        }
    }

    private static SoundEvent sound(Timbre style, Phase phase, SettledImpactPayload receipt) {
        return switch (style) {
            case EMBER -> switch (phase) {
                case HAND -> SoundEvents.FLINTANDSTEEL_USE;
                case RELEASE -> SoundEvents.FIRECHARGE_USE;
                case WHOOSH -> SoundEvents.ELYTRA_FLYING;
                case ARRIVAL -> receipt.strength() >= .66f
                        ? SoundEvents.GENERIC_EXPLODE.value() : SoundEvents.BLAZE_SHOOT;
            };
            case FROST -> switch (phase) {
                case HAND -> SoundEvents.SNOW_HIT;
                case RELEASE -> SoundEvents.GLASS_HIT;
                case WHOOSH -> SoundEvents.BREEZE_SLIDE;
                case ARRIVAL -> SoundEvents.GLASS_BREAK;
            };
            case WATER -> switch (phase) {
                case HAND -> SoundEvents.BUBBLE_COLUMN_BUBBLE_POP;
                case RELEASE -> SoundEvents.PLAYER_SPLASH;
                case WHOOSH -> SoundEvents.BUBBLE_COLUMN_UPWARDS_INSIDE;
                case ARRIVAL -> receipt.medium() == Medium.SOLID
                        ? SoundEvents.SPLASH_POTION_BREAK : SoundEvents.PLAYER_SPLASH_HIGH_SPEED;
            };
            case STONE -> switch (phase) {
                case HAND -> SoundEvents.SAND_HIT;
                case RELEASE -> SoundEvents.STONE_HIT;
                case WHOOSH -> SoundEvents.BREEZE_SLIDE;
                case ARRIVAL -> SoundEvents.DRIPSTONE_BLOCK_BREAK;
            };
            case AIR -> switch (phase) {
                case HAND -> SoundEvents.WOOL_HIT;
                case RELEASE -> SoundEvents.WIND_CHARGE_THROW;
                case WHOOSH -> SoundEvents.BREEZE_SLIDE;
                case ARRIVAL -> SoundEvents.PLAYER_ATTACK_STRONG;
            };
            case RESONANT -> switch (phase) {
                case HAND -> SoundEvents.AMETHYST_BLOCK_HIT;
                case RELEASE -> SoundEvents.AMETHYST_BLOCK_CHIME;
                case WHOOSH -> SoundEvents.BREEZE_SLIDE;
                case ARRIVAL -> SoundEvents.SHULKER_BULLET_HIT;
            };
            case STEAM -> SoundEvents.FIRE_EXTINGUISH; // Resolved only for wet hot contact at arrival.
        };
    }

    private static void endWhoosh(Flight flight) {
        if (flight.whoosh != null) {
            Minecraft.getInstance().getSoundManager().stop(flight.whoosh);
            flight.whoosh = null;
        }
    }

    private static void logout(ClientPlayerNetworkEvent.LoggingOut ignored) { clear(); }

    private static void clear() {
        ACTIVE.values().forEach(ClientSettledImpactAudio::endWhoosh);
        ACTIVE.clear();
        level = null;
        listener = null;
        lastStart = Long.MIN_VALUE;
    }

    private static final class Flight {
        final SettledImpactPayload cue;
        final SettledImpactVisualProfile.Path path;
        final long birth;
        final int duration;
        /** Whether it really flies, and may be stopped on its way. */
        final boolean thrown;
        boolean released;
        Whoosh whoosh;

        Flight(SettledImpactPayload cue, SettledImpactVisualProfile.Path path, long birth, int duration, boolean thrown) {
            this.duration = duration;
            this.thrown = thrown;
            this.cue = cue;
            this.path = path;
            this.birth = birth;
        }
    }

    private static final class Whoosh extends AbstractTickableSoundInstance {
        private final Flight flight;
        private final ClientLevel world;
        private final LocalPlayer observer;

        Whoosh(Flight flight, long age) {
            super(sound(SpatialSpellAudio.timbre(flight.cue, Phase.WHOOSH), Phase.WHOOSH, flight.cue),
                    SoundSource.PLAYERS, RandomSource.create());
            this.flight = flight;
            this.world = level;
            this.observer = listener;
            this.looping = false;
            update(Minecraft.getInstance(), age);
        }

        @Override public void tick() {
            var client = Minecraft.getInstance();
            if (client.level != world || client.player != observer || !observer.isAlive()) {
                stop();
                return;
            }
            long age = ClientClock.now() - flight.birth;
            if (age < 0 || age >= flight.duration) stop();
            else update(client, age);
        }

        private void update(Minecraft client, long age) {
            var settings = ClientPresentationRuntime.accessibility();
            if (settings.audioIntensity() <= 0) { stop(); return; }
            boolean gentle = settings.reducedMotion() || settings.photosensitive();
            var cue = SpatialSpellAudio.impact(flight.cue, Phase.WHOOSH, settings.audioIntensity(), gentle);
            int duration = flight.duration;
            Vec3 p = flight.path.point(gentle ? .5 : age / (double) duration);
            x = p.x;
            y = p.y;
            z = p.z;
            pitch = cue.pitch();
            Vec3 ear = observer.getEyePosition();
            volume = SpatialSpellAudio.within(ear, p, cue.radius()) && ClientSettledImpact.visible(client, ear, p)
                    ? cue.gain() * SpatialSpellAudio.flightEnvelope(age, duration) : 0;
        }

        @Override public boolean canStartSilent() { return true; }
    }
}
