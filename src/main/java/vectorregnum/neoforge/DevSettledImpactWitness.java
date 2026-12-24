package vectorregnum.neoforge;

import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPipeline;
import io.netty.channel.ChannelPromise;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.ResourceEscrow;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.core.effect.PersistentEffectContract;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.neoforge.effect.PersistentEffectService;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;
import vectorregnum.neoforge.presentation.SettledImpactPayload;
import vectorregnum.neoforge.presentation.SettledImpactPayload.Kind;
import vectorregnum.neoforge.presentation.SettledImpactPayload.Medium;
import vectorregnum.neoforge.progression.ProgressionSpellLibrary;

/** A disposable solo visual check of three ordinary authored paid spells, not a renderer preset. */
public final class DevSettledImpactWitness {
    private static final int JOIN_DELAY = 80;
    private static final int FIRST_LOOK_TICKS = 164;
    private static final int LATER_LOOK_TICKS = 96;
    private static final int RESULT_TICKS = 64;
    private static final int AUDIO_SYNC_BEFORE_CAST = 34;
    private static final int AUDIO_SYNC_LABEL_TICKS = 12;
    private static final boolean AUDIO_SYNC = flag("VECTOR_REGNUM_SETTLED_IMPACT_AUDIO_SLATE");
    private static final String TAP = "vector_regnum_settled_witness";
    private static boolean registered, used;
    private static UUID queued;
    private static int joinRemaining;
    private static Run run;

    private DevSettledImpactWitness() {}

    // A future caller must let this opt-in replace the generic showcase entirely.
    public static boolean tryRegister() {
        if (!flag("VECTOR_REGNUM_VISUAL_CHECK") || !flag("VECTOR_REGNUM_SETTLED_IMPACT_CHECK")
                || flag("VECTOR_REGNUM_FIREBALL_CHECK") || flag("VECTOR_REGNUM_MANA_GOGGLES_CHECK")
                || flag("VECTOR_REGNUM_MANA_THERMAL_CHECK") || flag("VECTOR_REGNUM_FIELD_FLOW_CHECK")
                || flag("VECTOR_REGNUM_NATURAL_HEARING_CHECK"))
            return false;
        if (!registered) {
            registered = true;
            NeoForge.EVENT_BUS.register(DevSettledImpactWitness.class);
        }
        return true;
    }

    private static boolean flag(String key) { return "1".equals(System.getenv(key)); }

    private static boolean allowed(MinecraftServer server) {
        return server instanceof DedicatedServer dedicated && dedicated.getPort() == 25575
                && "127.0.0.1".equals(dedicated.getLocalIp())
                && "vector-regnum-test".equals(dedicated.getProperties().levelName);
    }

    @SubscribeEvent
    public static void joined(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer actor) || !allowed(actor.getServer())) return;
        if (queued != null || run != null) {
            queued = null;
            used = true;
            finish("additional player");
        } else if (!used) {
            queued = actor.getUUID();
            joinRemaining = JOIN_DELAY;
        }
    }

    @SubscribeEvent
    public static void left(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity().getUUID().equals(queued)) queued = null;
        if (run != null && run.actor == event.getEntity()) finish("logout");
    }

    @SubscribeEvent
    public static void stop(ServerStoppingEvent event) {
        queued = null;
        finish("shutdown");
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        var server = event.getServer();
        if (!allowed(server)) return;
        try {
            if (run != null) {
                if (!run.advance()) finish("completed");
            } else if (queued != null && --joinRemaining <= 0) {
                var actor = server.getPlayerList().getPlayer(queued);
                queued = null;
                used = true;
                require(actor != null && server.getPlayerList().getPlayerCount() == 1
                        && actor.serverLevel() == server.overworld() && actor.isAlive() && !actor.isSpectator()
                        && !actor.hasPermissions(2) && actor.getCamera() == actor
                        && !actor.isPassenger() && !actor.isVehicle()
                        && !NeoForgeVmService.hasActiveSpell(actor.getUUID())
                        && actor.connection.hasChannel(SettledImpactPayload.TYPE),
                        "need one idle nonoperator overworld visitor with negotiated settled impact v1");
                run = new Run(actor);
                run.open();
            }
        } catch (RuntimeException failure) {
            VectorRegnumMod.LOGGER.warn("SETTLED_IMPACT_ABORT reason={}", failure.getMessage());
            finish("aborted");
        }
    }

    private static void finish(String reason) {
        var active = run;
        run = null;
        if (active != null) active.close(reason);
    }

    private enum Phase { LOOK, WAIT, SHOW }

    private record Trial(String label, MagicCircle design, Kind kind, PresentationElement element,
                         float radius, Vec3 cameraOffset, boolean slows) {}

    private static final class Run {
        final ServerPlayer actor;
        final ServerLevel world;
        final GameType priorMode;
        final Vec3 priorPos, priorMotion, priorKnown;
        final float priorYaw, priorPitch, priorHead, priorBody, priorFall;
        final boolean priorGravity, priorFlying;
        final double priorMana, priorCapacity;
        final long priorLock;
        final Set<UUID> originalEffects;
        final Map<BlockPos, BlockState> touched = new LinkedHashMap<>();
        final LinkedHashMap<BlockPos, BlockState> placed = new LinkedHashMap<>();
        final List<Trial> trials = trials();
        final Set<String> admittedLabels = new LinkedHashSet<>();
        final Set<UUID> observedStatus = new LinkedHashSet<>();
        final ArrayBlockingQueue<SettledImpactPayload> delivered = new ArrayBlockingQueue<>(4);
        final AtomicBoolean overflow = new AtomicBoolean();
        BlockPos stage;
        Vec3 camera, expectedEye, expectedHit, expectedArea;
        Pig body, control;
        ChannelPipeline pipeline;
        ChannelOutboundHandlerAdapter tap;
        Trial trial;
        Phase phase;
        int next, remaining, proved;
        long showResultAt;
        boolean captionShown;
        boolean tookPose;
        double balance, held;
        float health, controlHealth;
        Terminal terminal;
        SettledImpactPayload proof;
        double shortestDirected = Double.NaN, firstStrength = Double.NaN;

        Run(ServerPlayer actor) {
            this.actor = actor;
            world = actor.serverLevel();
            priorMode = actor.gameMode.getGameModeForPlayer();
            priorPos = actor.position();
            priorYaw = actor.getYRot();
            priorPitch = actor.getXRot();
            priorHead = actor.getYHeadRot();
            priorBody = actor.yBodyRot;
            priorMotion = actor.getDeltaMovement();
            priorKnown = actor.getKnownMovement();
            priorFall = actor.fallDistance;
            priorGravity = actor.isNoGravity();
            priorFlying = actor.getAbilities().flying;
            priorMana = actor.getData(PlayerAttachmentContent.MANA);
            priorCapacity = actor.getData(PlayerAttachmentContent.MANA_CAPACITY);
            priorLock = actor.getData(PlayerAttachmentContent.CHANNEL_LOCK_UNTIL);
            originalEffects = Set.copyOf(PersistentEffectService.ownedBy(actor).stream()
                    .map(PersistentEffectContract::effectId).toList());
        }

        void open() {
            require(originalEffects.isEmpty(), "practice witness must not alter any pre-existing ongoing effects");
            for (int z : new int[]{12, -12, 18, -18, 24, -24}) {
                var candidate = actor.blockPosition().offset(0, 0, z);
                if (!loaded(candidate)) continue;
                int y = world.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, candidate.getX(), candidate.getZ());
                candidate = new BlockPos(candidate.getX(), y, candidate.getZ());
                if (space(candidate)) { stage = candidate; break; }
            }
            require(stage != null, "no loaded, claimed-permitted level sightline");
            var channel = actor.connection.getConnection().channel();
            require(channel != null && channel.isActive(), "negotiated client transport disappeared");
            pipeline = channel.pipeline();
            require(pipeline.get(TAP) == null, "duplicate capture handler");
            tap = new ChannelOutboundHandlerAdapter() {
                @Override public void write(ChannelHandlerContext ctx, Object message, ChannelPromise promise)
                        throws Exception {
                    if (message instanceof ClientboundCustomPayloadPacket packet
                            && packet.payload() instanceof SettledImpactPayload cue
                            && !delivered.offer(cue)) overflow.set(true);
                    ctx.write(message, promise); // Witness only; the actual client still receives this packet.
                }
            };
            pipeline.addLast(TAP, tap);

            // A quiet pale backdrop behind both measured straight paths and
            // masonry controls within the blast radius. Replace only verified air.
            for (int x = -4; x <= 5; x++) {
                for (int y = 0; y < 3; y++) {
                    var block = y == 0 || (x + 4) % 3 == 0 ? Blocks.SMOOTH_STONE : Blocks.STONE_BRICKS;
                    put(stage.offset(x, y, 4), block.defaultBlockState());
                }
            }
            put(stage.offset(-2, 0, 1), Blocks.SMOOTH_STONE.defaultBlockState());
            put(stage.offset(2, 0, 1), Blocks.SMOOTH_STONE.defaultBlockState());
            tookPose = true;
            actor.setGameMode(GameType.SURVIVAL);
            actor.setNoGravity(true);
            ManaData.setForTesting(actor, 5000, 5000);
            begin();
        }

        boolean space(BlockPos at) {
            for (int x = -10; x <= 5; x++) for (int z = -9; z <= 4; z++) {
                var floor = at.offset(x, -1, z);
                if (!loaded(floor) || !world.getBlockState(floor).isSolidRender(world, floor)) return false;
                for (int y = 0; y < 3; y++) {
                    var pos = at.offset(x, y, z);
                    if (!loaded(pos) || world.isOutsideBuildHeight(pos) || !world.getWorldBorder().isWithinBounds(pos)
                            || !world.getBlockState(pos).isAir()
                            || !SpellSecurityPolicy.canModifyBlock(actor, pos, world.getBlockState(pos))) return false;
                }
            }
            var center = Vec3.atBottomCenterOf(at);
            var envelope = new AABB(center, center).inflate(13, 4, 13);
            if (!loadedRay(envelope.getMinPosition(), envelope.getMaxPosition())) return false;
            return world.getEntitiesOfClass(LivingEntity.class, envelope,
                    other -> other != actor && other.isAlive()).isEmpty();
        }

        void put(BlockPos pos, BlockState block) {
            require(loaded(pos), "backdrop chunk vanished");
            var old = world.getBlockState(pos);
            require(old.isAir() && SpellSecurityPolicy.canModifyBlock(actor, pos, old), "backdrop placement denied");
            touched.put(pos, old);
            require(world.setBlock(pos, block, Block.UPDATE_ALL), "backdrop placement refused");
            placed.put(pos, block);
        }

        void begin() {
            discardBodies();
            delivered.clear();
            overflow.set(false);
            trial = trials.get(next);
            Vec3 center = Vec3.atBottomCenterOf(stage);
            body = pig(center);
            control = pig(center.add(4.5, 0, 1));
            camera = center.add(trial.cameraOffset());
            pin(true);
            require(checkTargets(), "chosen view does not expose the exact eligible bodies");
            phase = Phase.LOOK;
            remaining = next == 0 ? FIRST_LOOK_TICKS : LATER_LOOK_TICKS;
            terminal = null;
            proof = null;
            held = 0;
            captionShown = false;
            announce();
            VectorRegnumMod.LOGGER.info("SETTLED_IMPACT_READY trial={} kind={} element={} cast_in_ticks={} actor_mode=survival",
                    trial.label(), trial.kind(), trial.element(), remaining);
        }

        private Pig pig(Vec3 location) {
            var pig = EntityType.PIG.create(world);
            require(pig != null, "practice pig unavailable");
            pig.moveTo(location.x, location.y, location.z, 180, 0);
            var maxHealth = pig.getAttribute(Attributes.MAX_HEALTH);
            require(maxHealth != null, "practice pig has no health record");
            maxHealth.setBaseValue(20);
            pig.setHealth(20);
            pig.setNoAi(true);
            pig.setNoGravity(true);
            pig.setSilent(true);
            require(world.addFreshEntity(pig), "practice pig spawn refused");
            return pig;
        }

        private void pin(boolean teleport) {
            Vec3 focus = trial.kind() == Kind.DIRECTED
                    ? body.getBoundingBox().getCenter()
                    : camera.add(1.52, .32, 3.2);
            if (teleport || actor.position().distanceToSqr(camera) > .015) {
                actor.moveTo(camera.x, camera.y, camera.z, actor.getYRot(), actor.getXRot());
                actor.lookAt(EntityAnchorArgument.Anchor.EYES, focus);
                actor.connection.teleport(camera.x, camera.y, camera.z, actor.getYRot(), actor.getXRot());
            } else {
                actor.lookAt(EntityAnchorArgument.Anchor.EYES, focus);
            }
            actor.setDeltaMovement(Vec3.ZERO);
            actor.setKnownMovement(Vec3.ZERO);
        }

        private EntityHitResult picked() {
            Vec3 eye = actor.getEyePosition();
            Vec3 end = eye.add(actor.getViewVector(1).scale(14));
            var envelope = new AABB(eye, end).inflate(1);
            require(loadedRay(envelope.getMinPosition(), envelope.getMaxPosition()), "actual pick near unloaded terrain");
            return ProjectileUtil.getEntityHitResult(actor, eye, end, envelope,
                    entity -> entity instanceof LivingEntity living && living.isAlive(), eye.distanceToSqr(end));
        }

        private boolean checkTargets() {
            if (body == null || control == null || !body.isAlive() || !control.isAlive()
                    || !SpellSecurityPolicy.canAffectEntity(actor, body, 24)
                    || !SpellSecurityPolicy.canAffectEntity(actor, control, 24)) return false;
            var eye = actor.getEyePosition();
            var here = body.getBoundingBox().getCenter();
            if (!loadedRay(eye, here) || !actor.hasLineOfSight(body)) return false;
            var envelope = new AABB(camera, Vec3.atBottomCenterOf(stage)).inflate(6, 3, 6);
            if (!loadedRay(envelope.getMinPosition(), envelope.getMaxPosition())
                    || !world.getEntitiesOfClass(LivingEntity.class, envelope,
                    e -> e != actor && e != body && e != control && e.isAlive()).isEmpty()) return false;
            var hit = picked();
            if (trial.kind() == Kind.DIRECTED) return hit != null && hit.getEntity() == body;
            var range = trial.radius() * trial.radius();
            return (hit == null || hit.getEntity() != body) && here.distanceToSqr(camera) < range
                    && control.position().distanceToSqr(camera) > range + 2;
        }

        private boolean controlsIntact() {
            return placed.entrySet().stream().allMatch(entry -> loaded(entry.getKey())
                    && world.getBlockState(entry.getKey()) == entry.getValue());
        }

        private void announce() {
            actor.displayClientMessage(Component.literal(switch (next) {
                case 0 -> "1 / 3   Cinder Orchard | short aimed fire";
                case 1 -> "2 / 3   Snowglass Needle | farther aimed ice";
                default -> "3 / 3   Quarry Hush | local effect, aimed aside";
            }), true);
        }

        private void audioSync() {
            // An edit-only slate before real paid admission; it is not an
            // invocation or effect sound, and must be trimmed from the clip.
            actor.displayClientMessage(Component.literal("Audio sync " + (next + 1) + " / 3"), true);
            actor.playNotifySound(SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.PLAYERS, .68F, 1F);
            VectorRegnumMod.LOGGER.info("SETTLED_IMPACT_AUDIO_SLATE trial={} world_tick={} ticks_before_cast={}",
                    trial.label(), world.getGameTime(), AUDIO_SYNC_BEFORE_CAST);
        }

        boolean advance() {
            require(world.getServer().getPlayerList().getPlayerCount() == 1
                    && world.getServer().getPlayerList().getPlayer(actor.getUUID()) == actor
                    && actor.serverLevel() == world && actor.isAlive() && !actor.hasPermissions(2)
                    && actor.getCamera() == actor && !actor.isPassenger() && !actor.isVehicle()
                    && actor.gameMode.getGameModeForPlayer() == GameType.SURVIVAL
                    && actor.connection.hasChannel(SettledImpactPayload.TYPE), "viewer left the guarded survival context");
            require(!overflow.get(), "unexpected number of outgoing receipt packets");
            if (phase == Phase.LOOK) {
                pin(false);
                if (remaining == 63) announce();
                if (AUDIO_SYNC && remaining == AUDIO_SYNC_BEFORE_CAST + 1) audioSync();
                if (AUDIO_SYNC && remaining == AUDIO_SYNC_BEFORE_CAST + 1 - AUDIO_SYNC_LABEL_TICKS)
                    announce();
                if (--remaining <= 0) start();
            } else if (phase == Phase.WAIT) {
                require(--remaining > 0, "terminal outcome or wire receipt never arrived");
                if (terminal == null) {
                    pin(false);
                    require(delivered.isEmpty(), "received an impact before settled gameplay");
                    require(checkTargets() && controlsIntact() && CastingResourceService.activeCount(actor.getUUID()) == 1,
                            "wind-up lost its exact approved target, controls or paid reservation");
                } else {
                    require(terminal.outcome() == ResourceEscrow.Outcome.SUCCESS, "ordinary cast failed: " + terminal);
                    if (proof == null) proof = delivered.poll();
                    if (proof != null) confirm();
                }
            } else {
                // Don't introduce new camera sway/teleport through the effect;
                // let the actual pig displacement speak in the fixed composition.
                actor.setDeltaMovement(Vec3.ZERO);
                actor.setKnownMovement(Vec3.ZERO);
                if (!captionShown && world.getGameTime() >= showResultAt) {
                    captionShown = true;
                    actor.displayClientMessage(Component.literal(String.format(java.util.Locale.ROOT,
                            "Paid %.1f mana  |  %.1f HP lost%s", terminal.paid(), terminal.damage(),
                            proof.kind() == Kind.LOCAL ? "  |  no travel" : "  |  measured impact")), true);
                }
                require(delivered.isEmpty(), "one commit unexpectedly produced another measured cue");
                if (--remaining <= 0) {
                    if (++next == trials.size()) return false;
                    finishOwnStatus();
                    begin();
                }
            }
            return true;
        }

        private void start() {
            require(checkTargets() && controlsIntact() && !NeoForgeVmService.hasActiveSpell(actor.getUUID())
                    && CastingResourceService.activeCount(actor.getUUID()) == 0 && delivered.isEmpty(),
                    "pre-cast anchor, permissions or escrow changed");
            // The renderer sees only the common receipt. The following capture is
            // an independent observed pick before the ordinary paid cast can begin.
            expectedEye = actor.getEyePosition();
            var pick = trial.kind() == Kind.DIRECTED ? picked() : null;
            expectedHit = pick != null ? pick.getLocation() : actor.position();
            expectedArea = trial.kind() == Kind.LOCAL ? actor.position()
                    : trial.radius() > 0 ? body.getBoundingBox().getCenter() : expectedHit;
            health = body.getHealth();
            controlHealth = control.getHealth();
            balance = ManaData.available(actor);
            phase = Phase.WAIT;
            remaining = 112;
            actor.displayClientMessage(Component.empty(), true);
            require(CircleAuthoringService.activateCircleAt(actor, trial.design(), true, expectedEye,
                    CastingMethod.BARE, false, ItemStack.EMPTY, this::terminal), "paid authored start refused");
            admittedLabels.add(trial.design().name());
            held = balance - ManaData.available(actor);
            require(held > 0 && CastingResourceService.activeCount(actor.getUUID()) == 1,
                    "authored BARE escrow did not reserve actual mana");
            VectorRegnumMod.LOGGER.info("SETTLED_IMPACT_CAST trial={} method=BARE authored_title={} reserved_mana={}",
                    trial.label(), trial.design().name(), held);
        }

        private void terminal(ResourceEscrow.Outcome outcome) {
            if (trial.slows()) {
                String matching = "s|" + body.getUUID() + "|minecraft:slowness|";
                for (var contract : PersistentEffectService.ownedBy(actor)) {
                    if (!originalEffects.contains(contract.effectId()) && !contract.handles().isEmpty()
                            && contract.handles().stream().allMatch(h -> h.startsWith(matching)))
                        observedStatus.add(contract.effectId());
                }
            }
            terminal = new Terminal(outcome, balance - ManaData.available(actor), health - body.getHealth(),
                    body.getDeltaMovement().length(), control.getHealth() == controlHealth,
                    body.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), controlsIntact(),
                    CastingResourceService.activeCount(actor.getUUID()));
        }

        private void confirm() {
            require(terminal.paid() > 0 && terminal.paid() <= held + .001 && terminal.damage() > 0
                    && terminal.controlUnchanged() && terminal.blocksUnchanged() && terminal.escrows() == 0,
                    "no measured paid gameplay settlement: " + terminal);
            require(trial.slows() == terminal.slowed() && (!trial.slows() || observedStatus.size() == 1),
                    "the expected authored practice-body slow did not settle once");
            require(proof.dimension().equals(world.dimension().location()) && proof.kind() == trial.kind()
                    && proof.element() == trial.element() && proof.medium() == Medium.AIR
                    && Math.abs(proof.radius() - trial.radius()) < 1e-5,
                    "packet did not describe the actual settled effect: " + proof);
            double expectedStrength = trial.kind() == Kind.DIRECTED && trial.radius() > 0 ? proof.strength()
                    : SettledCastPresentation.measuredStrength(terminal.damage(), terminal.momentum(), SpellStrikes.mass(body));
            require(Math.abs(proof.strength() - expectedStrength) < 1e-4,
                    "receipt strength was not based on committed body changes: " + proof.strength() + " vs " + expectedStrength);
            require(proof.areaCenter().distanceToSqr(expectedArea) < 1e-6, "actual area center does not match: " + proof);
            double distance = proof.start().distanceTo(proof.impact());
            if (proof.kind() == Kind.DIRECTED) {
                require(proof.start().distanceToSqr(expectedEye) < 1e-6
                        && proof.impact().distanceToSqr(expectedHit) < 1e-6, "actual measured collider changed: " + proof);
                if (next == 0) {
                    require(proof.impact().distanceToSqr(proof.areaCenter()) > .015 && terminal.momentum() > .05,
                            "blast lost its separate real impact and area or physical push");
                    shortestDirected = distance;
                    firstStrength = proof.strength();
                } else {
                    require(distance > shortestDirected + 3 && proof.strength() < firstStrength - .1,
                            "the independently authored ice trial must be longer and measurably weaker");
                }
            } else {
                require(distance == 0 && proof.visualTicks() == 0 && proof.start().equals(proof.areaCenter()),
                        "the measured local area invented travel");
            }
            proved++;
            showResultAt = world.getGameTime() + proof.visualTicks() + 12;
            remaining = RESULT_TICKS;
            phase = Phase.SHOW;
            VectorRegnumMod.LOGGER.info(
                    "SETTLED_IMPACT_RESULT trial={} outcome=SUCCESS kind={} element={} medium={} reserved={} paid={} "
                            + "hp_lost={} motion={} slowed={} start={} hit={} area={} range={} radius={} strength={} flight_ticks={} controls_unchanged=true",
                    trial.label(), proof.kind(), proof.element(), proof.medium(), held, terminal.paid(),
                    terminal.damage(), terminal.momentum(), terminal.slowed(), proof.start(), proof.impact(),
                    proof.areaCenter(), distance, proof.radius(), proof.strength(), proof.visualTicks());
        }

        private void finishOwnStatus() {
            for (var id : observedStatus) PersistentEffectService.cancelCommitted(world.getServer(), id);
            observedStatus.clear();
        }

        private void discardBodies() {
            if (body != null) { body.discard(); body = null; }
            if (control != null) { control.discard(); control = null; }
        }

        private boolean loadedRay(Vec3 from, Vec3 to) {
            return InstrumentSight.allSightlineChunksLoaded(from, to,
                    (x, z) -> world.getChunkSource().getChunkNow(x, z) != null);
        }

        private boolean loaded(BlockPos pos) {
            return world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null;
        }

        void close(String reason) {
            if (pipeline != null && tap != null && pipeline.get(TAP) == tap) pipeline.remove(tap);
            try {
                for (var label : admittedLabels)
                    NeoForgeVmService.cancelLabel(label, "disposable settled impact witness ended");
                if (!admittedLabels.isEmpty()) finishOwnStatus();
            } finally {
                discardBodies();
                placed.reversed().forEach((pos, state) -> {
                    if (loaded(pos) && world.getBlockState(pos) == state)
                        world.setBlock(pos, touched.get(pos), Block.UPDATE_ALL);
                });
                if (tookPose) {
                    actor.setData(PlayerAttachmentContent.MANA, priorMana);
                    actor.setData(PlayerAttachmentContent.MANA_CAPACITY, priorCapacity);
                    actor.setData(PlayerAttachmentContent.CHANNEL_LOCK_UNTIL, priorLock);
                    actor.setGameMode(priorMode);
                    actor.setNoGravity(priorGravity);
                    actor.getAbilities().flying = priorFlying;
                    actor.onUpdateAbilities();
                    actor.fallDistance = priorFall;
                    if (actor.serverLevel() == world && !actor.isRemoved()) {
                        actor.connection.teleport(priorPos.x, priorPos.y, priorPos.z, priorYaw, priorPitch);
                        actor.setYHeadRot(priorHead);
                        actor.setYBodyRot(priorBody);
                    }
                    actor.setDeltaMovement(priorMotion);
                    actor.setKnownMovement(priorKnown);
                }
                VectorRegnumMod.LOGGER.info("SETTLED_IMPACT_CLEANUP reason={} proven_trials={}", reason, proved);
            }
        }
    }

    private record Terminal(ResourceEscrow.Outcome outcome, double paid, double damage, double momentum,
                            boolean controlUnchanged, boolean slowed, boolean blocksUnchanged, int escrows) {}

    private static List<Trial> trials() {
        var baseline = LibraryEditableCircles.copy(ProgressionSpellLibrary.BY_ID.get("fireball"));
        var fire = new MagicCircle(baseline.schemaVersion(), "cinder.orchard", "Cinder Orchard",
                baseline.ringCount(), baseline.slotsPerRing(), baseline.executionOrder());
        var ice = author("snowglass.needle", "Snowglass Needle",
                sigil(0, "ORIGIN_SELF"), sigil(1, "LOOK_VECTOR"), sigil(2, "ELEMENT_ICE"),
                sigil(3, "SHAPE_PROJECTILE"), sigil(4, "SET_MAGNITUDE", 1), sigil(5, "APPLY_DAMAGE"),
                sigil(6, "EXECUTE"));
        var local = author("quarry.hush", "Quarry Hush",
                sigil(0, "ORIGIN_SELF"), sigil(1, "SHAPE_AURA"), sigil(2, "SELECT_NEARBY_ENTITIES", 4.5),
                sigil(3, "FILTER_LIVING"), sigil(4, "SET_TARGET_LIMIT", 1), sigil(5, "ELEMENT_EARTH"),
                sigil(6, "SET_MAGNITUDE", 2), sigil(7, "SET_DURATION", 34),
                sigil(8, "APPLY_SLOW"), sigil(9, "APPLY_DAMAGE"), sigil(10, "EXECUTE"));
        float radius = (float) baseline.executionOrder().stream().filter(s -> s.type().equals("VM_SEM_SET_RADIUS"))
                .flatMap(s -> s.parameters().stream()).mapToDouble(value ->
                        ((CircleValue.NumberValue) value).value().doubleValue()).findFirst().orElseThrow();
        return List.of(new Trial("directed_fire", fire, Kind.DIRECTED, PresentationElement.FIRE, radius,
                        new Vec3(0, 0, -6.3), false),
                new Trial("directed_ice", ice, Kind.DIRECTED, PresentationElement.ICE, 0,
                        new Vec3(-8.6, 0, -7.2), false),
                new Trial("local_earth", local, Kind.LOCAL, PresentationElement.EARTH, 4.5f,
                        new Vec3(-2.4, 0, -2.7), true));
    }

    private static MagicCircle author(String id, String title, PlacedSigil... sigils) {
        return new MagicCircle(MagicCircle.CURRENT_SCHEMA_VERSION, id, title, 2, 8, List.of(sigils));
    }

    private static PlacedSigil sigil(int index, String type, double... numbers) {
        return new PlacedSigil(new CircleCoordinate(index / 8, index % 8),
                type.equals("EXECUTE") ? type : "VM_SEM_" + type,
                Arrays.stream(numbers).mapToObj(CircleValue::number).toList());
    }

    private static void require(boolean allowed, String reason) {
        if (!allowed) throw new IllegalStateException(reason);
    }
}
