package vectorregnum.neoforge;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;

/** Dev-only natural-hearing receipt, never an audio source or a way to shorten a timer. */
final class DevNaturalManaHearingWitness {
    private static final int JOIN_DELAY = 100;
    private static final int AFTER_RECEIPT = 80;
    private static final int GROUND_SETTLES = 400;
    private static final int WALK = 144, MAX_WALKS = 4;
    // One full normal countdown with delivery slack. The first natural
    // bearing is not selected by the witness; an unqualified one stays quiet.
    private static final long MAX_WAIT = 2_240;
    private static boolean registered, used;
    private static UUID queued;
    private static int delay;
    private static Run active;

    private DevNaturalManaHearingWitness() {}

    /** Later one-line exclusive diversion from the regular visual showcase. */
    static boolean tryRegister() {
        if (!flag("VECTOR_REGNUM_VISUAL_CHECK") || !flag("VECTOR_REGNUM_NATURAL_HEARING_CHECK")
                || flag("VECTOR_REGNUM_FIREBALL_CHECK") || flag("VECTOR_REGNUM_MANA_GOGGLES_CHECK")
                || flag("VECTOR_REGNUM_MANA_THERMAL_CHECK") || flag("VECTOR_REGNUM_FIELD_FLOW_CHECK")) return false;
        if (!registered) {
            registered = true;
            NeoForge.EVENT_BUS.addListener(DevNaturalManaHearingWitness::join);
            NeoForge.EVENT_BUS.addListener(DevNaturalManaHearingWitness::leave);
            NeoForge.EVENT_BUS.addListener(DevNaturalManaHearingWitness::stop);
            NeoForge.EVENT_BUS.addListener(DevNaturalManaHearingWitness::tick);
        }
        return true;
    }

    /**
     * Later permission predicate for the existing visual-showcase suppression only.
     * Call before its normal scheduler runs; never call the scheduler from this class.
     */
    static boolean allowsNaturalSurvey(MinecraftServer server) {
        var run = active;
        return allowed(server) && run != null && run.world.getServer() == server
                && run.site != null && run.sentAt < 0 && run.eligible()
                && run.actor.position().distanceToSqr(run.site.feet) < 1e-6;
    }

    /**
     * Later call only after the production authority sent its own real payload.
     * This receipt is not evidence that Minecraft played a sound or that a person heard it.
     */
    static void sent(ServerPlayer listener, NaturalManaHearing.Cue cue) {
        var run = active;
        if (run == null || listener != run.actor || !allowsNaturalSurvey(run.world.getServer())
                || !cue.dimension().equals(run.world.dimension().location())
                || !cue.listener().equals(listener.blockPosition())) return;
        run.sentAt = run.world.getGameTime();
        VectorRegnumMod.LOGGER.info("NATURAL_HEARING_SENT bearing={} strength={} wait_ticks={} "
                        + "ordinary_schedule=true acoustic_playback_unverified",
                cue.bearing(),cue.strength(),run.sentAt-run.readyAt);
    }

    private static boolean flag(String name) { return "1".equals(System.getenv(name)); }

    private static boolean allowed(MinecraftServer server) {
        return server instanceof DedicatedServer dedicated && dedicated.getPort() == 25575
                && "127.0.0.1".equals(dedicated.getLocalIp())
                && "vector-regnum-test".equals(dedicated.getProperties().levelName);
    }

    private static void join(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !allowed(player.getServer())) return;
        if (active != null || queued != null) {
            queued = null;
            used = true;
            finish("additional observer joined");
        } else if (!used) { queued = player.getUUID(); delay = JOIN_DELAY; }
    }

    private static void leave(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity().getUUID().equals(queued)) queued = null;
        if (active != null && active.actor == event.getEntity()) finish("logout");
    }

    private static void stop(ServerStoppingEvent event) {
        queued = null;
        finish("shutdown");
    }

    private static void tick(ServerTickEvent.Post event) {
        var server = event.getServer();
        if (!allowed(server)) return;
        try {
            if (active != null) {
                if (!active.advance()) finish("real packet verified; playback not established");
            } else if (queued != null && --delay <= 0) {
                var actor = server.getPlayerList().getPlayer(queued);
                queued = null;
                used = true;
                require(actor != null && server.getPlayerList().getPlayerCount() == 1
                        && actor.serverLevel() == server.overworld() && actor.getCamera() == actor
                        && actor.connection.hasChannel(NaturalManaHearing.Cue.TYPE) && !actor.hasPermissions(2)
                        && !actor.isPassenger() && !actor.isVehicle() && !actor.isSleeping()
                        && !NeoForgeVmService.hasActiveSpell(actor.getUUID()), "need one eligible idle local audio client");
                active = new Run(actor);
                active.open();
            }
        } catch (RuntimeException failure) {
            VectorRegnumMod.LOGGER.warn("NATURAL_HEARING_ABORT reason={}",failure.getMessage());
            finish("no valid normal hearing receipt");
        }
    }

    private static void finish(String why) {
        var run = active;
        active = null;
        if (run != null) run.close(why);
    }

    private static void require(boolean valid,String why) {
        if (!valid) throw new IllegalStateException(why);
    }

    private record Site(Vec3 feet,int qualifiers,int strengthSum,NaturalManaHearing.Bearing preferred) {
        int score() { return qualifiers * 100 + strengthSum; }
    }

    private static final class Run {
        final ServerPlayer actor;
        final ServerLevel world;
        final GameType priorMode;
        final Vec3 priorFeet, priorMotion, priorKnown;
        final float priorYaw, priorPitch, priorHead, priorBody, priorFall;
        final boolean priorNoGravity, priorFlying;
        final net.minecraft.world.item.ItemStack priorHeadItem;
        final List<BlockPos> candidates = new ArrayList<>();
        Site best, site;
        int visited, qualified;
        long readyAt, sentAt = -1, settledAt = -1, startAt;
        int walked;
        boolean altered;

        Run(ServerPlayer actor) {
            this.actor = actor; world = actor.serverLevel();
            priorMode = actor.gameMode.getGameModeForPlayer();
            priorFeet = actor.position(); priorMotion = actor.getDeltaMovement(); priorKnown = actor.getKnownMovement();
            priorYaw = actor.getYRot(); priorPitch = actor.getXRot();
            priorHead = actor.getYHeadRot(); priorBody = actor.yBodyRot; priorFall = actor.fallDistance;
            priorNoGravity = actor.isNoGravity(); priorFlying = actor.getAbilities().flying;
            priorHeadItem = actor.getItemBySlot(EquipmentSlot.HEAD).copy();
        }

        void open() {
            look(BlockPos.containing(priorFeet));
            altered = true;
            actor.setGameMode(GameType.SURVIVAL);
            actor.setNoGravity(true);
            actor.setItemSlot(EquipmentSlot.HEAD,net.minecraft.world.item.ItemStack.EMPTY);
            // Rain is far louder than the cue and would hide it from the recording.
            world.setWeatherParameters(24_000,0,false,false);
            VectorRegnumMod.LOGGER.info("NATURAL_HEARING_PREFLIGHT limit={} real_coarse=true "
                    + "normal_audio_wait_unchanged=true",candidates.size());
        }

        /** A quiet region is ordinary. Walk on a quarter of the field's period, as a player would. */
        private void walkOn() {
            require(++walked <= MAX_WALKS,"no real site with at least three coherent open COARSE bearings on the way");
            var next = priorFeet.add(WALK * walked,0,0);
            actor.moveTo(next.x,next.y,next.z,actor.getYRot(),0);
            actor.connection.teleport(next.x,next.y,next.z,actor.getYRot(),0);
            VectorRegnumMod.LOGGER.info("NATURAL_HEARING_WALK blocks={}",WALK * walked);
            look(BlockPos.containing(next));
        }

        private void look(BlockPos base) {
            candidates.clear();
            visited = 0;
            settledAt = -1;
            startAt = world.getGameTime() + JOIN_DELAY;
            // A larger, fixed block grid is more honest than moving a band.
            // Only look at loaded columns. No blocks are placed or destroyed.
            for (int x : new int[]{-64,-48,-24,0,24,48,64})
                for (int z : new int[]{-64,-48,-24,0,24,48,64}) {
                    if (Math.abs(x) == 64 && Math.abs(z) == 64) continue;
                    candidates.add(base.offset(x,0,z));
                }
            candidates.sort(Comparator.comparingDouble((BlockPos pos) -> base.distSqr(pos)).thenComparingLong(BlockPos::asLong));
        }

        boolean eligible() {
            var server = world.getServer();
            return server.getPlayerList().getPlayerCount() == 1
                    && server.getPlayerList().getPlayer(actor.getUUID()) == actor
                    && actor.serverLevel() == world && actor.getCamera() == actor
                    && actor.isAlive() && !actor.isRemoved() && !actor.hasDisconnected()
                    && actor.gameMode.getGameModeForPlayer() == GameType.SURVIVAL
                    && !actor.hasPermissions(2) && !actor.isPassenger() && !actor.isSleeping()
                    && actor.getItemBySlot(EquipmentSlot.HEAD).isEmpty()
                    && actor.connection.hasChannel(NaturalManaHearing.Cue.TYPE);
        }

        private boolean loaded(BlockPos pos) {
            return world.getChunkSource().getChunkNow(pos.getX() >> 4,pos.getZ() >> 4) != null;
        }

        private Site inspect(BlockPos column) {
            if (!loaded(column)) return null;
            int y = world.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,column.getX(),column.getZ());
            BlockPos ground = column.atY(y);
            var floor = ground.below();
            if (world.isOutsideBuildHeight(ground.above(2)) || !world.getWorldBorder().isWithinBounds(ground)
                    || !world.getBlockState(floor).isSolidRender(world,floor)
                    || !world.getBlockState(ground).isAir() || !world.getBlockState(ground.above()).isAir()
                    || !SpellSecurityPolicy.canModifyBlock(actor,ground,world.getBlockState(ground))) return null;
            Vec3 standing = Vec3.atBottomCenterOf(ground);
            // Probe from a real actor's eye this tick, never teleport the client
            // or create a player ticket during the scan. The chosen site alone
            // later uses the guarded witness camera teleport.
            Vec3 previous = actor.position();
            try {
                actor.setPos(standing);
                var frame = AmbientManaWorld.observeForHearing(actor);
                if (frame.isEmpty()) return null;
                var seen = frame.orElseThrow();
                Vec3 eye = actor.getEyePosition();
                int positive = 0, sum = 0, strongest = 0;
                NaturalManaHearing.Bearing preferred = null;
                for (var direction : NaturalManaHearing.Bearing.values()) {
                    int strength = NaturalManaHearing.qualifyingStrength(seen,eye,direction);
                    if (strength > 0) { positive++; sum += strength; }
                    if (strength > strongest) { strongest = strength; preferred = direction; }
                }
                return positive == 0 ? null : new Site(standing,positive,sum,preferred);
            } finally { actor.setPos(previous); }
        }

        boolean advance() {
            require(eligible(),"listener is no longer eligible");
            if (site == null) {
                // The first look makes the ground work out how it turns the current. Judge the places after that.
                if (world.getGameTime() < startAt) return true;
                if (settledAt < 0) {
                    if (visited < candidates.size()) inspect(candidates.get(visited++));
                    else { settledAt = world.getGameTime() + GROUND_SETTLES; visited = 0; }
                    return true;
                }
                if (world.getGameTime() < settledAt) return true;
                if (visited < candidates.size()) {
                    var candidate = inspect(candidates.get(visited++));
                    if (candidate != null) {
                        qualified++;
                        if (best == null || candidate.score() > best.score()) best = candidate;
                    }
                }
                if (visited == candidates.size() || best != null && best.qualifiers == 4) {
                    if (best == null || best.qualifiers < 3) {
                        walkOn();
                        return true;
                    }
                    site = best;
                    place();
                    readyAt = world.getGameTime();
                    VectorRegnumMod.LOGGER.info("NATURAL_HEARING_READY tested={} eligible_sites={} allowed_bearings={} "
                                    + "wait_budget_ticks={} no_goggles=true actual_playback_pending",
                            visited,qualified,site.qualifiers,MAX_WAIT);
                }
                return true;
            }
            long now = world.getGameTime();
            require(actor.position().distanceToSqr(site.feet) < .015,"stationary witness moved");
            actor.setPos(site.feet);
            actor.setDeltaMovement(Vec3.ZERO);
            actor.setKnownMovement(Vec3.ZERO);
            if (sentAt >= 0) return now - sentAt < AFTER_RECEIPT;
            require(now - readyAt <= MAX_WAIT,"no real cue within one ordinary countdown; first direction may have been quiet or blocked");
            if ((now - readyAt) % 40 == 0) {
                var fresh = AmbientManaWorld.observeForHearing(actor);
                require(fresh.isPresent() && NaturalManaHearing.qualifyingStrength(fresh.orElseThrow(),
                        actor.getEyePosition(),site.preferred) > 0,"selected real aperture is now unavailable or obscured");
            }
            return true;
        }

        private void place() {
            var normal = site.preferred.direction();
            float yaw = (float)Math.toDegrees(Math.atan2(-normal.x,normal.z));
            actor.moveTo(site.feet.x,site.feet.y,site.feet.z,yaw,0);
            actor.setYHeadRot(yaw);
            actor.setYBodyRot(yaw);
            actor.connection.teleport(site.feet.x,site.feet.y,site.feet.z,yaw,0);
            actor.setDeltaMovement(Vec3.ZERO);
            actor.setKnownMovement(Vec3.ZERO);
        }

        void close(String why) {
            if (altered) {
                actor.setItemSlot(EquipmentSlot.HEAD,priorHeadItem);
                actor.setGameMode(priorMode);
                actor.setNoGravity(priorNoGravity);
                actor.getAbilities().flying = priorFlying;
                actor.onUpdateAbilities();
                actor.fallDistance = priorFall;
                actor.setDeltaMovement(priorMotion);
                actor.setKnownMovement(priorKnown);
                if (actor.serverLevel() == world && !actor.isRemoved()) {
                    actor.connection.teleport(priorFeet.x,priorFeet.y,priorFeet.z,priorYaw,priorPitch);
                    actor.setYHeadRot(priorHead);
                    actor.setYBodyRot(priorBody);
                }
            }
            VectorRegnumMod.LOGGER.info("NATURAL_HEARING_CLEANUP reason={} natural_packet={} audio_unverified=true",
                    why,sentAt>=0);
        }
    }
}
