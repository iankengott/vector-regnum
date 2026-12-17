package vectorregnum.neoforge;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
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
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.ResourceEscrow;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;
import vectorregnum.neoforge.progression.ProgressionSpellLibrary;

/** Two actual paid casts for a disposable, explicitly opted-in Hermes session only. */
public final class DevFireballWitness {
    private static final int JOIN_DELAY = 80;
    private static final int CAMERA_HOLD = 135;
    private static final int AFTER_IMPACT = 56;
    private static final int AUDIO_SLATE_BEFORE_CAST = 85;
    private static final boolean AUDIO_SLATE = "1".equals(System.getenv("VECTOR_REGNUM_FIREBALL_AUDIO_SLATE"));
    private static boolean registered, used;
    private static UUID queued;
    private static int joinRemaining;
    private static Run run;

    private DevFireballWitness() { }

    // In the dedicated capture mode, replace the normal visual showcase entirely.
    public static boolean tryRegister() {
        if (!"1".equals(System.getenv("VECTOR_REGNUM_VISUAL_CHECK"))
                || !"1".equals(System.getenv("VECTOR_REGNUM_FIREBALL_CHECK"))) return false;
        if (!registered) {
            registered = true;
            NeoForge.EVENT_BUS.register(DevFireballWitness.class);
        }
        return true;
    }

    private static boolean allowed(MinecraftServer server) {
        return server instanceof DedicatedServer dedicated
                && dedicated.getPort() == 25575
                && "127.0.0.1".equals(dedicated.getLocalIp())
                && "vector-regnum-test".equals(dedicated.getProperties().levelName);
    }

    @SubscribeEvent
    public static void joined(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !allowed(player.getServer())) return;
        if (run != null || queued != null) {
            finish("additional player joined");
            queued = null;
            used = true;
            return;
        }
        if (!used) {
            queued = player.getUUID();
            joinRemaining = JOIN_DELAY;
        }
    }

    @SubscribeEvent
    public static void left(PlayerEvent.PlayerLoggedOutEvent event) {
        if (run != null && run.actor == event.getEntity()) finish("logout");
        if (event.getEntity().getUUID().equals(queued)) queued = null;
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event) {
        finish("shutdown");
        queued = null;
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
                        && actor.serverLevel() == server.overworld() && actor.getCamera() == actor
                        && !NeoForgeVmService.hasActiveSpell(actor.getUUID()), "need one idle overworld visitor");
                run = new Run(actor);
                run.open();
            }
        } catch (RuntimeException unavailable) {
            VectorRegnumMod.LOGGER.warn("FIREBALL_ABORT reason={}", unavailable.getMessage());
            finish("aborted");
        }
    }

    private static void finish(String why) {
        Run ending = run;
        run = null;
        if (ending != null) ending.close(why);
    }

    private enum Phase { PREVIEW, WINDUP, AFTERMATH }

    private static final class Run {
        final ServerPlayer actor;
        final ServerLevel world;
        final GameType priorMode;
        final Vec3 priorPos, priorMotion, priorKnown;
        final float priorYaw, priorPitch, priorHead, priorBody, priorFall;
        final boolean priorGravity, priorFlying;
        final double priorMana, priorCapacity;
        final long priorLock;
        final MagicCircle fireball = LibraryEditableCircles.copy(ProgressionSpellLibrary.BY_ID.get("fireball"));
        final Map<BlockPos, BlockState> originals = new LinkedHashMap<>();
        final LinkedHashMap<BlockPos, BlockState> installed = new LinkedHashMap<>();
        Map<BlockPos, BlockState> witness;
        BlockPos stage;
        Pig target;
        Vec3 camera;
        Phase phase;
        int angle, remaining, successes;
        float healthBefore;
        double fundsBefore;
        boolean startAttempted;
        Receipt receipt;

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
        }

        void open() {
            for (int z : new int[]{12,-12,18,-18}) {
                var at = actor.blockPosition().offset(0,0,z);
                if (!loaded(at)) continue;
                int y = world.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,at.getX(),at.getZ());
                at = new BlockPos(at.getX(), y, at.getZ());
                if (space(at)) { stage = at; break; }
            }
            require(stage != null, "no loaded clear arena");
            // A pale low wall behind both sightlines. Nothing is cleared or replaced.
            for (int x=-3;x<=3;x++) for (int y=1;y<=3;y++) {
                var tone = x == 0 || y == 1 ? Blocks.SMOOTH_STONE : Blocks.STONE_BRICKS;
                put(stage.offset(x,y,3),tone.defaultBlockState());
            }
            for (int x : new int[] {-2, 2}) for (int z : new int[] {0, 1}) {
                put(stage.offset(x,0,z),Blocks.SMOOTH_STONE.defaultBlockState());
            }
            actor.setGameMode(GameType.SURVIVAL);
            actor.setNoGravity(true);
            ManaData.setForTesting(actor, 5000, 5000);
            actor.setData(PlayerAttachmentContent.CHANNEL_LOCK_UNTIL, 0L);
            nextAngle();
        }

        boolean space(BlockPos at) {
            for (int x=-6;x<=3;x++) for (int z=-8;z<=3;z++) {
                var floor = at.offset(x,-1,z);
                if (!loaded(floor) || !world.getBlockState(floor).isSolidRender(world,floor)) return false;
                for (int y=0;y<=3;y++) {
                    var pos=at.offset(x,y,z);
                    if (!loaded(pos) || !world.getWorldBorder().isWithinBounds(pos)
                            || world.isOutsideBuildHeight(pos) || !world.getBlockState(pos).isAir()
                            || !SpellSecurityPolicy.canModifyBlock(actor,pos,world.getBlockState(pos))) return false;
                }
            }
            Vec3 p=Vec3.atCenterOf(at);
            return world.getEntitiesOfClass(LivingEntity.class,new AABB(p,p).inflate(9,3,9),
                    candidate -> candidate != actor && candidate.isAlive()).isEmpty();
        }

        boolean loaded(BlockPos pos) {
            return world.getChunkSource().getChunkNow(pos.getX() >> 4,pos.getZ() >> 4) != null;
        }

        void put(BlockPos pos, BlockState proposed) {
            require(loaded(pos), "backdrop is no longer loaded");
            var old=world.getBlockState(pos);
            require(old.isAir() && SpellSecurityPolicy.canModifyBlock(actor,pos,old), "backdrop denied");
            originals.put(pos.immutable(),old);
            require(world.setBlock(pos,proposed,Block.UPDATE_ALL), "backdrop placement refused");
            installed.put(pos.immutable(),proposed);
        }

        void nextAngle() {
            if (target != null) target.discard();
            Vec3 center=Vec3.atBottomCenterOf(stage);
            camera = angle == 0 ? center.add(0,0,-6.3) : center.add(-5.4,0,-4.8);
            target=EntityType.PIG.create(world);
            require(target!=null,"practice body unavailable");
            target.moveTo(center.x,center.y,center.z, angle == 0 ? 180 : 135,0);
            var life=target.getAttribute(Attributes.MAX_HEALTH);
            require(life!=null,"practice body has no health attribute");
            life.setBaseValue(20);
            target.setHealth(20);
            target.setNoAi(true);
            target.setNoGravity(true);
            target.setSilent(true);
            require(world.addFreshEntity(target),"practice body spawn refused");
            pin(true);
            require(visibleTarget(),"no exact visible permitted practice target");
            phase=Phase.PREVIEW;
            remaining=CAMERA_HOLD;
            receipt=null;
            VectorRegnumMod.LOGGER.info("FIREBALL_READY angle={} cast_in_ticks={} spell=fireball actor_mode=survival",
                    label(),remaining);
        }

        String label() { return angle==0?"front":"oblique"; }

        void pin(boolean teleport) {
            if (teleport || actor.position().distanceToSqr(camera)>.015) {
                actor.moveTo(camera.x,camera.y,camera.z,actor.getYRot(),actor.getXRot());
                actor.lookAt(EntityAnchorArgument.Anchor.EYES,targetPoint());
                actor.connection.teleport(camera.x,camera.y,camera.z,actor.getYRot(),actor.getXRot());
            } else actor.lookAt(EntityAnchorArgument.Anchor.EYES,targetPoint());
            actor.setDeltaMovement(Vec3.ZERO);
            actor.setKnownMovement(Vec3.ZERO);
        }

        Vec3 targetPoint() {
            return target.position().add(0,target.getBbHeight()*.68,0);
        }

        boolean visibleTarget() {
            if (target == null || !target.isAlive() || !SpellSecurityPolicy.canAffectEntity(actor,target)) return false;
            Vec3 eye=actor.getEyePosition();
            Vec3 end=targetPoint();
            if (actor.getViewVector(1).dot(end.subtract(eye).normalize()) < .998) return false;
            if (!InstrumentSight.allSightlineChunksLoaded(eye,end,
                    (x,z)->world.getChunkSource().getChunkNow(x,z)!=null) || !actor.hasLineOfSight(target)) return false;
            Vec3 past=end.add(end.subtract(eye).normalize().scale(.4));
            var hit=ProjectileUtil.getEntityHitResult(actor,eye,past,new AABB(eye,past).inflate(1),
                    e->e instanceof LivingEntity living && living.isAlive(),eye.distanceToSqr(past));
            return hit != null && hit.getEntity() == target && world.getEntitiesOfClass(LivingEntity.class,
                    target.getBoundingBox().inflate(3.25),other->other!=actor && other!=target && other.isAlive()).isEmpty();
        }

        Map<BlockPos,BlockState> witnessBlocks() {
            Map<BlockPos,BlockState> result=new LinkedHashMap<>();
            // Use only our stable physical controls, including four masonry
            // blocks well inside the spell's impact radius. Random-ticking turf
            // in the surrounding world is not evidence of this cast's effects.
            installed.forEach((pos,state) -> {
                require(loaded(pos) && world.getBlockState(pos) == state, "arena control unavailable at " + pos);
                result.put(pos,state);
            });
            return result;
        }

        boolean advance() {
            require(world.getServer().getPlayerList().getPlayerCount()==1
                    && world.getServer().getPlayerList().getPlayer(actor.getUUID())==actor
                    && actor.serverLevel()==world && actor.isAlive() && actor.getCamera()==actor
                    && actor.gameMode.getGameModeForPlayer()==GameType.SURVIVAL,"session no longer eligible");
            if (phase==Phase.PREVIEW) {
                pin(false);
                if (AUDIO_SLATE && remaining == AUDIO_SLATE_BEFORE_CAST) {
                    actor.sendSystemMessage(Component.literal("Audio sync: " + label()), true);
                    actor.playNotifySound(SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.PLAYERS, .68F, 1F);
                    VectorRegnumMod.LOGGER.info("FIREBALL_AUDIO_SLATE angle={} ticks_before_cast={}",
                            label(), AUDIO_SLATE_BEFORE_CAST);
                }
                if (--remaining<=0) start();
            } else if (phase==Phase.WINDUP) {
                if (receipt!=null) {
                    require(receipt.outcome==ResourceEscrow.Outcome.SUCCESS && receipt.debit>0
                            && receipt.health<healthBefore && receipt.motion.lengthSqr()>.01
                            && receipt.blocksUnchanged,"authoritative paid impact not established: "+receipt);
                    VectorRegnumMod.LOGGER.info(
                            "FIREBALL_RESULT angle={} outcome=SUCCESS mana_paid={} target_health_before={} target_health_after={} impulse={} control_blocks_unchanged={} control_count={}",
                            label(),receipt.debit,healthBefore,receipt.health,receipt.motion,receipt.blocksUnchanged,witness.size());
                    successes++;
                    target.setNoAi(false);
                    target.setNoGravity(false);
                    phase=Phase.AFTERMATH;
                    remaining=AFTER_IMPACT;
                } else {
                    pin(false);
                    require(--remaining>0 && visibleTarget(),"wind-up expired or exact target changed");
                }
            } else if (--remaining<=0) {
                if (++angle==2) return false;
                nextAngle();
            }
            return true;
        }

        void start() {
            require(visibleTarget() && !NeoForgeVmService.hasActiveSpell(actor.getUUID()),"aim changed before cast");
            healthBefore=target.getHealth();
            fundsBefore=ManaData.available(actor);
            witness=witnessBlocks();
            phase=Phase.WINDUP;
            remaining=100;
            startAttempted=true;
            require(CircleAuthoringService.activateCircleAt(actor,fireball,true,actor.getEyePosition(),
                    CastingMethod.BARE,false,ItemStack.EMPTY,this::terminal),"canonical paid Fireball refused");
            VectorRegnumMod.LOGGER.info("FIREBALL_CAST angle={} method=BARE canonical_id=fireball",label());
        }

        void terminal(ResourceEscrow.Outcome outcome) {
            // Do not cancel or mutate the VM collection inside its own callback.
            String difference=outcome != ResourceEscrow.Outcome.SUCCESS ? "cast did not settle successfully"
                    : witness.entrySet().stream().filter(e->!loaded(e.getKey()) || world.getBlockState(e.getKey())!=e.getValue())
                    .findFirst().map(e->"control " + e.getKey() + " expected " + e.getValue()
                            + ", found " + (loaded(e.getKey()) ? world.getBlockState(e.getKey()) : "<unloaded>"))
                    .orElse("");
            receipt=new Receipt(outcome,fundsBefore-ManaData.available(actor),target.getHealth(),
                    target.getDeltaMovement(),difference.isEmpty(),difference);
        }

        void close(String why) {
            // cancelLabel settles synchronously, before returning the saved mana.
            if (startAttempted) NeoForgeVmService.cancelLabel(fireball.name(),"disposable Fireball witness ended");
            if (target!=null) target.discard();
            installed.reversed().forEach((pos,state)->{
                if (loaded(pos) && world.getBlockState(pos)==state)
                    world.setBlock(pos,originals.get(pos),Block.UPDATE_ALL);
            });
            actor.setData(PlayerAttachmentContent.MANA,priorMana);
            actor.setData(PlayerAttachmentContent.MANA_CAPACITY,priorCapacity);
            actor.setData(PlayerAttachmentContent.CHANNEL_LOCK_UNTIL,priorLock);
            actor.setGameMode(priorMode);
            actor.setNoGravity(priorGravity);
            actor.getAbilities().flying=priorFlying;
            actor.onUpdateAbilities();
            actor.fallDistance=priorFall;
            actor.setDeltaMovement(priorMotion);
            actor.setKnownMovement(priorKnown);
            if (actor.serverLevel()==world && !actor.isRemoved()) {
                actor.connection.teleport(priorPos.x,priorPos.y,priorPos.z,priorYaw,priorPitch);
                actor.setYHeadRot(priorHead);
                actor.setYBodyRot(priorBody);
            }
            VectorRegnumMod.LOGGER.info("FIREBALL_CLEANUP reason={} proven_angles={}",why,successes);
        }
    }

    private record Receipt(ResourceEscrow.Outcome outcome,double debit,float health,Vec3 motion,
                           boolean blocksUnchanged,String witnessDifference) { }

    private static void require(boolean condition,String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
