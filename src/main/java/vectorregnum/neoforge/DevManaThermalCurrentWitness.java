package vectorregnum.neoforge;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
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
import vectorregnum.core.physics.AmbientManaField;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.ManaThermalCoupling;
import vectorregnum.core.vm2.Vector3;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;

/** Optional isolated Hermes demonstration. Only G and Shift+G enable the real client view. */
final class DevManaThermalCurrentWitness {
    private static final String LABEL = "Measured ambient thermal witness";
    private static final String PRACTICE = "vector_regnum.field_practice";
    private static final String LESSON = "vector_regnum.teaching_v1";
    private static final int HEAT = 256;
    private static final int MIN_DELIVERED_DIFFERENCE = 3;
    private static final int FIRST_LOOK = 170;
    private static final int SECOND_LOOK = 104;
    private static final int AFTERMATH = 74;
    private static final int JOIN_DELAY = 100;
    private static final double CAMERA_BACK = .42;
    private static final int MAX_PAIRS_PER_POSE = 3;
    private static final int MAX_IN_FRAME_SEEDS = 5;
    // Comparable shallow angles, with alternatives only to clear actual terrain
    // and capture a complete real Coarse cell at a usable world-fixed seed height.
    private static final List<CameraPose> CAMERA_POSES = List.of(
            new CameraPose(5.65,1.32),new CameraPose(4.68,.90),new CameraPose(7.10,2.10));
    private static final List<Direction> HORIZONTAL =
            List.of(Direction.NORTH,Direction.SOUTH,Direction.WEST,Direction.EAST);
    private static boolean registered, used;
    private static UUID queued;
    private static int delay;
    private static Run run;

    private DevManaThermalCurrentWitness() {}

    static boolean tryRegister() {
        if (!enabled("VECTOR_REGNUM_VISUAL_CHECK") || !enabled("VECTOR_REGNUM_MANA_THERMAL_CHECK")
                || enabled("VECTOR_REGNUM_FIREBALL_CHECK") || enabled("VECTOR_REGNUM_MANA_GOGGLES_CHECK")
                || enabled("VECTOR_REGNUM_FIELD_FLOW_CHECK")) return false;
        if (!registered) {
            registered = true;
            NeoForge.EVENT_BUS.addListener(DevManaThermalCurrentWitness::joined);
            NeoForge.EVENT_BUS.addListener(DevManaThermalCurrentWitness::left);
            NeoForge.EVENT_BUS.addListener(DevManaThermalCurrentWitness::stop);
            NeoForge.EVENT_BUS.addListener(DevManaThermalCurrentWitness::tick);
        }
        return true;
    }

    private static boolean enabled(String name) { return "1".equals(System.getenv(name)); }

    private static boolean allowed(MinecraftServer server) {
        return server instanceof DedicatedServer dedicated && dedicated.getPort() == 25575
                && "127.0.0.1".equals(dedicated.getLocalIp())
                && "vector-regnum-test".equals(dedicated.getProperties().levelName);
    }

    private static void joined(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !allowed(player.getServer())) return;
        if (run != null || queued != null) {
            queued = null;
            used = true;
            finish("additional player joined");
        } else if (!used) {
            queued = player.getUUID();
            delay = JOIN_DELAY;
        }
    }

    private static void left(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity().getUUID().equals(queued)) queued = null;
        if (run != null && run.actor == event.getEntity()) finish("logout");
    }

    private static void stop(ServerStoppingEvent event) {
        queued = null;
        finish("shutdown");
    }

    private static void tick(ServerTickEvent.Post event) {
        var server = event.getServer();
        if (!allowed(server)) return;
        try {
            if (run != null) {
                if (!run.advance()) finish("completed");
            } else if (queued != null && --delay <= 0) {
                var actor = server.getPlayerList().getPlayer(queued);
                queued = null;
                used = true;
                require(actor != null && server.getPlayerList().getPlayerCount() == 1
                        && actor.serverLevel() == server.overworld() && actor.getCamera() == actor
                        && !actor.isPassenger() && !actor.isVehicle() && !ManaGogglesSight.wearing(actor)
                        && !NeoForgeVmService.hasActiveSpell(actor.getUUID()), "need one idle overworld viewer without an already equipped pair of goggles");
                run = new Run(actor);
                run.open();
            }
        } catch (RuntimeException failure) {
            VectorRegnumMod.LOGGER.warn("MANA_THERMAL_ABORT reason={}",failure.getMessage());
            finish("aborted");
        }
    }

    private static void finish(String why) {
        var ending = run;
        run = null;
        if (ending != null) ending.close(why);
    }

    private static void require(boolean condition,String message) {
        if (!condition) throw new IllegalStateException(message);
    }

    private enum Phase { LOOK, CAST, AFTERMATH }

    private record CameraPose(double side,double up) {}
    private record ViewSite(BlockPos focus,Vec3 camera) {}
    private record Panorama(int coherentSeeds,int scaledMeanStrength) {
        static final Panorama NONE = new Panorama(0,0);
    }
    private record Trial(BlockPos focus, Direction direction, Vec3 camera, ManaThermalCoupling.Conversion model) {
        BlockPos receiver() { return focus.relative(direction); }
        int expectedDelivered() { return model.realizedHeat()/2; }
    }
    private record Pair(Trial aligned, Trial opposed) {
        int contrast() { return aligned.expectedDelivered() - opposed.expectedDelivered(); }
    }
    private record Heat(int source,int receiver) {
        int received() { return receiver - Energy.AMBIENT; }
    }
    private record Settlement(ResourceEscrow.Outcome outcome,double debit,Heat after) { }
    private record Staged(BlockState prior,BlockState set) { }

    private static final class Run {
        final ServerPlayer actor;
        final ServerLevel world;
        final Vec3 priorPosition, priorMotion, priorKnown;
        final float priorYaw, priorPitch, priorHeadYaw, priorBodyYaw, priorFall;
        final boolean priorNoGravity, priorFlying, hadPersisted;
        final Tag priorPractice, priorLesson, priorGogglesPreference;
        final GameType priorMode;
        final ItemStack priorHead;
        final double priorMana, priorCapacity;
        final long priorLock;
        final LinkedHashMap<BlockPos,Staged> changed = new LinkedHashMap<>();
        Pair pair;
        Trial trial;
        Phase phase;
        Settlement settlement;
        int wait, angle, successes, firstReceived;
        boolean altered, attempted;
        double firstDebit, before;
        ManaThermalCoupling.Conversion expected;

        Run(ServerPlayer actor) {
            this.actor=actor;
            world=actor.serverLevel();
            priorPosition=actor.position();
            priorMode=actor.gameMode.getGameModeForPlayer();
            priorHead=actor.getItemBySlot(EquipmentSlot.HEAD).copy();
            priorYaw=actor.getYRot(); priorPitch=actor.getXRot();
            priorHeadYaw=actor.getYHeadRot(); priorBodyYaw=actor.yBodyRot;
            priorNoGravity=actor.isNoGravity(); priorFlying=actor.getAbilities().flying;
            priorMotion=actor.getDeltaMovement(); priorKnown=actor.getKnownMovement(); priorFall=actor.fallDistance;
            priorMana=actor.getData(PlayerAttachmentContent.MANA);
            priorCapacity=actor.getData(PlayerAttachmentContent.MANA_CAPACITY);
            priorLock=actor.getData(PlayerAttachmentContent.CHANNEL_LOCK_UNTIL);
            var root=actor.getPersistentData();
            hadPersisted=root.contains(Player.PERSISTED_NBT_TAG);
            var persisted=root.getCompound(Player.PERSISTED_NBT_TAG);
            var practice=persisted.get(PRACTICE); var lesson=persisted.get(LESSON);
            var gogglesPreference=persisted.get(ManaGogglesPreferences.SAVED_KEY);
            priorPractice=practice==null ? null : practice.copy();
            priorLesson=lesson==null ? null : lesson.copy();
            priorGogglesPreference=gogglesPreference==null ? null : gogglesPreference.copy();
        }

        void open() {
            altered=true;
            actor.setGameMode(GameType.SURVIVAL);
            actor.setNoGravity(true);
            actor.setItemSlot(EquipmentSlot.HEAD,new ItemStack(VectorRegnumContent.MANA_GOGGLES.get()));
            ManaData.setForTesting(actor,5000,5000);
            actor.setData(PlayerAttachmentContent.CHANNEL_LOCK_UNTIL,0L);
            pair=choosePair();
            require(pair!=null && pair.contrast()>=MIN_DELIVERED_DIFFERENCE,
                    "no matched authorized Coarse panorama with a clear real aligned/opposed heat difference");
            require(cameraOffset(pair.aligned).distanceToSqr(cameraOffset(pair.opposed))<1e-12,
                    "opposite routes must have the same camera offset and compass bearing");
            // Surveying changes only server-side position, never the client camera.
            // The first real camera is sent only after a valid pair is selected.
            begin(pair.aligned);
        }

        private Pair choosePair() {
            // Nine existing candidate surfaces per pose. No synthetic salt,
            // guessed ley direction, changed node or force-loaded test chunk.
            var base=BlockPos.containing(priorPosition);
            for (var pose : CAMERA_POSES) {
                List<Trial> proposals=new ArrayList<>();
                for (int x : new int[]{-7,0,7}) for (int z : new int[]{-7,0,7}) {
                    var column=base.offset(x,0,z);
                    if (!loaded(column)) continue;
                    var focus=column.atY(world.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                            column.getX(),column.getZ()));
                    if (!freshCopperSpace(focus)) continue;
                    for (var direction : HORIZONTAL) {
                        if (!freshCopperSpace(focus.relative(direction))) continue;
                        var camera=camera(focus,direction,pose);
                        if (!openCamera(camera)) continue;
                        actor.setPos(camera);
                        var sample=AmbientManaWorld.sampleForCast(actor,focus,AmbientManaField.Scale.MIDDLE);
                        if (sample.isEmpty()) continue;
                        proposals.add(new Trial(focus,direction,camera,conversion(direction,sample.orElseThrow())));
                    }
                }

                List<Pair> pairs=new ArrayList<>();
                for (var a : proposals) for (var b : proposals) {
                    if (a.model.signedCurrentDensity() <= 0 || b.model.signedCurrentDensity() >= 0
                            || b.direction != a.direction.getOpposite() || a.focus.distSqr(b.focus) < 16) continue;
                    var pair=new Pair(a,b);
                    if (pair.contrast() >= MIN_DELIVERED_DIFFERENCE) pairs.add(pair);
                }
                pairs.sort(Comparator.comparingInt(Pair::contrast).reversed());
                Map<ViewSite,Panorama> views=new HashMap<>();
                Pair best=null;
                int bestSupport=0;
                for (var pair : pairs.subList(0,Math.min(pairs.size(),MAX_PAIRS_PER_POSE))) {
                    var first=panoramaFor(pair.aligned,views);
                    if (first.coherentSeeds==0) continue;
                    var second=panoramaFor(pair.opposed,views);
                    int support=Math.min(first.coherentSeeds,second.coherentSeeds);
                    if (support>bestSupport) {
                        best=pair;
                        bestSupport=support;
                        if (support>=2) break;
                    }
                }
                if (best!=null) return best;
            }
            return null;
        }

        private Panorama panoramaFor(Trial trial, Map<ViewSite,Panorama> views) {
            return views.computeIfAbsent(new ViewSite(trial.focus,trial.camera),ignored->{
                actor.setPos(trial.camera);
                return panorama(trial);
            });
        }

        private Panorama panorama(Trial shot) {
            var frame=AmbientManaWorld.observeForGoggles(actor,AmbientManaField.Scale.COARSE).orElse(null);
            if (frame==null) return Panorama.NONE;
            var shape=frame.shape();
            int h=shape.horizontalStep(), v=shape.verticalStep();
            Vec3 eye=actor.getEyePosition(), center=Vec3.atCenterOf(frame.center());
            Vec3 forward=Vec3.atCenterOf(shot.focus).subtract(eye).normalize();
            Vec3 right=forward.cross(new Vec3(0,1,0)).normalize(), up=right.cross(forward);
            double bx=Math.floor(center.x/h)*h, by=Math.floor(center.y/v)*v, bz=Math.floor(center.z/h)*h;

            // Same world-fixed seed lattice as the Coarse renderer. Restrict the
            // preview survey to seeds well inside the upper part of the aimed frame.
            // The estimate does not claim the client actually drew a resulting curve.
            List<Vec3> seeds=new ArrayList<>();
            for (int y=0;y<shape.layers()-1;y++)
                for (int z=-shape.side()/2;z<shape.side()/2;z++)
                    for (int x=-shape.side()/2;x<shape.side()/2;x++) {
                        Vec3 seed=new Vec3(bx+(x+.67)*h,by+(y+1-shape.layers()*.5)*v,bz+(z+.67)*h);
                        Vec3 relative=seed.subtract(eye);
                        double depth=relative.dot(forward), pitch=relative.dot(up);
                        if (depth>=6 && depth<=24 && Math.abs(relative.dot(right))<=depth*.73
                                && pitch>depth*.03 && pitch<depth*.53) seeds.add(seed);
                    }
            seeds.sort(Comparator.comparingDouble(seed->seed.distanceToSqr(eye)));
            Map<BlockPos,Optional<AmbientManaField.Sample>> cells=new HashMap<>();
            int support=0, strength=0;
            for (int i=0;i<Math.min(MAX_IN_FRAME_SEEDS,seeds.size());i++) {
                Vec3 point=seeds.get(i);
                if (!InstrumentSight.allSightlineChunksLoaded(eye,point,
                        (x,z)->world.getChunkSource().getChunkNow(x,z)!=null)) continue;
                if (world.clip(new ClipContext(eye,point,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,actor))
                        .getType()!=HitResult.Type.MISS) continue;
                int dx=(int)Math.floor((point.x-center.x)/h)*h;
                int dy=(int)Math.floor((point.y-center.y)/v)*v;
                int dz=(int)Math.floor((point.z-center.z)/h)*h;
                var corner=frame.center().offset(dx,dy,dz);
                Vector3 sum=Vector3.ZERO;
                double magnitude=0;
                boolean complete=true;
                for (int y=0;y<=1 && complete;y++) for (int z=0;z<=1 && complete;z++) for (int x=0;x<=1;x++) {
                    var measured=cells.computeIfAbsent(corner.offset(x*h,y*v,z*h),frame::sample).orElse(null);
                    if (measured==null) { complete=false; break; }
                    var flow=measured.flow();
                    sum=sum.plus(flow);
                    magnitude+=flow.length();
                }
                if (!complete || sum.length()/8<.035 || sum.length()<.75*magnitude) continue;
                support++;
                strength=Math.max(strength,(int)Math.round(100*sum.length()/8));
                if (support>=2) break;
            }
            return new Panorama(support,strength);
        }

        private boolean loaded(BlockPos pos) {
            return world.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4)!=null;
        }

        private boolean openCamera(Vec3 camera) {
            var bounds=actor.getDimensions(actor.getPose()).makeBoundingBox(camera);
            var min=new Vec3(bounds.minX,bounds.minY,bounds.minZ);
            var max=new Vec3(bounds.maxX,bounds.maxY,bounds.maxZ);
            return !world.isOutsideBuildHeight(BlockPos.containing(min))
                    && !world.isOutsideBuildHeight(BlockPos.containing(max))
                    && world.getWorldBorder().isWithinBounds(bounds)
                    && InstrumentSight.allSightlineChunksLoaded(min,max,
                            (x,z)->world.getChunkSource().getChunkNow(x,z)!=null)
                    && world.noCollision(actor,bounds);
        }

        private boolean freshCopperSpace(BlockPos pos) {
            if (!loaded(pos) || !loaded(pos.below()) || world.isOutsideBuildHeight(pos)
                    || !world.getWorldBorder().isWithinBounds(pos)) return false;
            var state=world.getBlockState(pos);
            if (!state.isAir() || world.getBlockEntity(pos)!=null
                    || !world.getBlockState(pos.below()).isSolidRender(world,pos.below())
                    || !SpellSecurityPolicy.canModifyBlock(actor,pos,state)) return false;
            var store=ThermalStorage.get(world);
            long now=world.getGameTime();
            return pristine(store.read(pos,state,now)) && pristine(store.read(pos,Blocks.COPPER_BLOCK.defaultBlockState(),now));
        }

        private static boolean pristine(Energy.Cell cell) {
            return cell.heat()==Energy.AMBIENT && cell.insulatedUntil()==0;
        }

        private static Vec3 camera(BlockPos focus,Direction axis,CameraPose pose) {
            // The shallower view gives the real regional ribbon room above and
            // around both copper faces. Keep the same compass heading even
            // when the route reverses; only the destination changes screen side.
            Direction along=axis.getAxis()==Direction.Axis.X ? Direction.EAST : Direction.SOUTH;
            var side=along.getClockWise();
            return Vec3.atBottomCenterOf(focus).add(side.getStepX()*pose.side-along.getStepX()*CAMERA_BACK,
                    pose.up,side.getStepZ()*pose.side-along.getStepZ()*CAMERA_BACK);
        }

        private static Vec3 cameraOffset(Trial trial) {
            return trial.camera.subtract(Vec3.atBottomCenterOf(trial.focus));
        }

        private void putCopper(BlockPos pos) {
            require(freshCopperSpace(pos),"stage cell ceased to be empty and ambient");
            var old=world.getBlockState(pos);
            var copper=Blocks.COPPER_BLOCK.defaultBlockState();
            require(world.setBlock(pos,copper,Block.UPDATE_ALL),"temporary copper placement refused");
            changed.put(pos.immutable(),new Staged(old,copper));
        }

        private void begin(Trial next) {
            trial=next;
            putCopper(next.focus);
            putCopper(next.receiver());
            require(openCamera(next.camera),"camera body space is no longer clear and loaded");
            pin(true);
            expected=sampleModel();
            require(expected.equals(next.model),"ambient observation changed during site placement");
            var backdrop=panorama(trial);
            require(backdrop.coherentSeeds>0,"the placed scene lost its authorized Coarse panorama");
            require(heat().equals(new Heat(Energy.AMBIENT,Energy.AMBIENT)),"trial starts with exactly ambient copper");
            phase=Phase.LOOK;
            wait=angle==0 ? FIRST_LOOK : SECOND_LOOK;
            settlement=null;
            showSetup();
            VectorRegnumMod.LOGGER.info("MANA_THERMAL_READY side={} aim={} cast_in_ticks={} measured_contrast={} "
                            + "operator_action={} overlay_requested=COARSE saved_mode={} conversion_sample=MIDDLE "
                            + "camera_yaw={} camera_pitch={} regional_coherent_seeds={} regional_mean_flow_pct={}",
                    label(),trial.direction,wait,pair.contrast(),
                    angle==0 ? "g_then_cycle_only_if_needed" : "keep_coarse_enabled",
                    ManaGogglesPreferences.defaultMode(actor),actor.getYRot(),actor.getXRot(),
                    backdrop.coherentSeeds,backdrop.scaledMeanStrength);
            if (angle==0)
                VectorRegnumMod.LOGGER.info("MANA_THERMAL_CONTROLS first-person; press G to enable the real goggles; "
                        + "if not Coarse, use Shift+G to cycle to Coarse. Keep Coarse active for both casts; "
                        + "the coarse regional overlay is context, not the middle-scale conversion measurement.");
        }

        private String label() { return angle==0 ? "aligned" : "opposed"; }

        private String captionPhase() { return angle==0 ? "Aiding" : "Opposing"; }

        // Compass heading is held by camera(), so source/receiver labels are
        // screen-relative to the pair on both sides, not hidden world markers.
        private boolean receiverRight() {
            Direction positive = trial.direction.getAxis() == Direction.Axis.X ? Direction.EAST : Direction.SOUTH;
            return trial.direction == positive;
        }

        private void showSetup() {
            actor.displayClientMessage(Component.literal(captionPhase() + " current • "
                    + (receiverRight() ? "Left source → right receiver" : "Right source → left receiver")),true);
        }

        private void showResult() {
            actor.displayClientMessage(Component.literal(captionPhase() + " • "
                    + (receiverRight() ? "Source L → receiver R" : "Source R → receiver L")
                    + " +" + settlement.after.received() + " heat • "
                    + String.format(java.util.Locale.ROOT,"%.2f μ paid",settlement.debit)),true);
        }

        private void pin(boolean force) {
            Vec3 camera=trial.camera;
            Vec3 look=Vec3.atCenterOf(trial.focus);
            if (force || actor.position().distanceToSqr(camera)>.0075) {
                actor.moveTo(camera.x,camera.y,camera.z,0,0);
                actor.lookAt(EntityAnchorArgument.Anchor.EYES,look);
                actor.connection.teleport(camera.x,camera.y,camera.z,actor.getYRot(),actor.getXRot());
            } else if (actor.getViewVector(1).dot(look.subtract(actor.getEyePosition()).normalize())<.9999) {
                actor.lookAt(EntityAnchorArgument.Anchor.EYES,look);
            }
            actor.setDeltaMovement(Vec3.ZERO);
            actor.setKnownMovement(Vec3.ZERO);
        }

        private ManaThermalCoupling.Conversion sampleModel() {
            Vec3 eye=actor.getEyePosition(), center=Vec3.atCenterOf(trial.focus), look=actor.getViewVector(1);
            require(look.dot(center.subtract(eye).normalize())>.9999,"live eye has lost the fixed copper framing");
            Vec3 end=eye.add(look.scale(eye.distanceTo(center)+.2));
            var hit=InstrumentSight.firstLoadedHit(eye,end,
                    (x,z)->world.getChunkSource().getChunkNow(x,z)!=null,
                    (a,b)->world.clip(new ClipContext(a,b,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,actor)))
                    .orElseThrow(()->new IllegalStateException("loaded first-hit aim prefix unavailable"));
            require(hit.getType()==HitResult.Type.BLOCK && hit.getBlockPos().equals(trial.focus),
                    "live camera must first select the actual copper focus: " + hit.getType() + "/" + hit.getBlockPos());
            return conversion(trial.direction,AmbientManaWorld.sampleForCast(actor,trial.focus,AmbientManaField.Scale.MIDDLE)
                    .orElseThrow(()->new IllegalStateException("real permitted ambient sample unavailable")));
        }

        private static ManaThermalCoupling.Conversion conversion(Direction direction,AmbientManaField.Sample sample) {
            return ManaThermalCoupling.convert(HEAT,Energy.Face.values()[direction.get3DDataValue()],sample);
        }

        private MagicCircle design() {
            return new MagicCircle(MagicCircle.CURRENT_SCHEMA_VERSION,"measured_ambient_thermal",LABEL,1,8,List.of(
                    sigil(0,"VM_MANA_COUPLING",1),
                    sigil(1,"VM_HEAT",HEAT),
                    sigil(2,"VM_LINK",trial.direction.get3DDataValue()+1),
                    sigil(3,"VM_CONDUCT",128),
                    new PlacedSigil(new CircleCoordinate(0,4),"EXECUTE")));
        }

        private boolean advance() {
            require(world.getServer().getPlayerList().getPlayerCount()==1
                    && world.getServer().getPlayerList().getPlayer(actor.getUUID())==actor
                    && actor.serverLevel()==world && actor.isAlive() && actor.getCamera()==actor
                    && actor.gameMode.getGameModeForPlayer()==GameType.SURVIVAL
                    && ManaGogglesSight.wearing(actor),"viewer is no longer eligible");
            pin(false);
            if (phase==Phase.LOOK && wait==45) showSetup();
            if (phase==Phase.AFTERMATH && wait==35) showResult();
            if (phase==Phase.LOOK && --wait<=0) {
                expected=sampleModel();
                require(heat().equals(new Heat(Energy.AMBIENT,Energy.AMBIENT)),"fresh heat baseline changed before admission");
                require(!NeoForgeVmService.hasActiveSpell(actor.getUUID()),"viewer already casting");
                before=ManaData.available(actor);
                phase=Phase.CAST;
                wait=100;
                attempted=true;
                require(CircleAuthoringService.activateCircleAt(actor,design(),true,actor.getEyePosition(),
                        CastingMethod.BARE,false,ItemStack.EMPTY,this::settled),"ordinary paid cast refused");
                require(ManaData.available(actor)<before,"no ordinary mana reservation appeared");
                VectorRegnumMod.LOGGER.info("MANA_THERMAL_CAST side={} method=bare conversion_input={} native=true",label(),HEAT);
            } else if (phase==Phase.CAST && settlement!=null) {
                verifySettlement();
                phase=Phase.AFTERMATH;
                wait=AFTERMATH;
            } else if (phase==Phase.CAST) {
                require(--wait>0 && expected.equals(sampleModel()),"funded wind-up lost its exact site or sample");
            } else if (phase==Phase.AFTERMATH && --wait<=0) {
                restoreCopper();
                if (++angle==2) return false;
                begin(pair.opposed);
            }
            return true;
        }

        private void settled(ResourceEscrow.Outcome outcome) {
            // The terminal callback runs after stage publication and escrow settlement.
            Heat committed=null;
            if (outcome==ResourceEscrow.Outcome.SUCCESS && ownsCopper(trial.focus) && ownsCopper(trial.receiver()))
                committed=heat();
            settlement=new Settlement(outcome,before-ManaData.available(actor),committed);
        }

        private void verifySettlement() {
            require(settlement.outcome==ResourceEscrow.Outcome.SUCCESS && settlement.debit>0
                    && CastingResourceService.activeCount(actor.getUUID())==0,"paid terminal evidence missing");
            int transfer=expected.realizedHeat()/2;
            double sign=expected.signedCurrentDensity();
            require(angle==0 ? sign>0 : sign<0,"real source no longer matches the chosen current orientation");
            require(new Heat(Energy.AMBIENT+expected.realizedHeat()-transfer,
                    Energy.AMBIENT+transfer).equals(settlement.after),
                    "exact committed copper heat differs from the measured conversion");
            int received=settlement.after.received();
            if (angle==0) { firstDebit=settlement.debit; firstReceived=received; }
            else require(Math.abs(firstDebit-settlement.debit)<1e-7
                    && firstReceived-received>=MIN_DELIVERED_DIFFERENCE,
                    "opposite signed current failed the equal-payment comparison");
            successes++;
            VectorRegnumMod.LOGGER.info("MANA_THERMAL_RESULT side={} outcome=SUCCESS link={} offered={} realized={} lost={} "
                            + "focus_heat={} receiver_heat={} delivered={} actual_mana_debit={} same_paid_route={}",
                    label(),trial.direction,expected.declaredHeat(),expected.realizedHeat(),expected.residualWaste(),
                    settlement.after.source,settlement.after.receiver,received,settlement.debit,angle==1);
            showResult();
        }

        private Heat heat() {
            return new Heat(heat(trial.focus),heat(trial.receiver()));
        }

        private boolean ownsCopper(BlockPos pos) {
            var staged=changed.get(pos);
            return staged!=null && loaded(pos) && world.getBlockState(pos)==staged.set;
        }

        private int heat(BlockPos pos) {
            require(ownsCopper(pos),"witness copper not present");
            return ThermalStorage.get(world).read(pos,world.getBlockState(pos),world.getGameTime()).heat();
        }

        private void restoreCopper() {
            for (Map.Entry<BlockPos,Staged> entry : changed.reversed().entrySet()) {
                var pos=entry.getKey();
                var staged=entry.getValue();
                if (!loaded(pos) || world.getBlockState(pos)!=staged.set) continue;
                // The race with passive diffusion is avoided by cleaning both
                // fresh cells well before their normal 100-tick passive visit.
                if (attempted) ThermalStorage.get(world).write(pos,staged.set,
                        Energy.Cell.ambient(world.getGameTime()),actor);
                world.setBlock(pos,staged.prior,Block.UPDATE_ALL);
            }
            changed.clear();
            attempted=false;
        }

        void close(String reason) {
            if (attempted) NeoForgeVmService.cancelLabel(LABEL,"disposable thermal-current witness ended");
            restoreCopper();
            if (altered) {
                actor.setItemSlot(EquipmentSlot.HEAD,priorHead);
                actor.setData(PlayerAttachmentContent.MANA,priorMana);
                actor.setData(PlayerAttachmentContent.MANA_CAPACITY,priorCapacity);
                actor.setData(PlayerAttachmentContent.CHANNEL_LOCK_UNTIL,priorLock);
                var root=actor.getPersistentData();
                var persisted=root.getCompound(Player.PERSISTED_NBT_TAG);
                restore(persisted,PRACTICE,priorPractice);
                restore(persisted,LESSON,priorLesson);
                // Only restore the previous value after the isolated demonstration.
                // Any mode used in the shot comes from the operator's regular inputs.
                restore(persisted,ManaGogglesPreferences.SAVED_KEY,priorGogglesPreference);
                if (!hadPersisted && persisted.isEmpty()) root.remove(Player.PERSISTED_NBT_TAG);
                else root.put(Player.PERSISTED_NBT_TAG,persisted);
                actor.setGameMode(priorMode);
                actor.setNoGravity(priorNoGravity);
                actor.getAbilities().flying=priorFlying;
                actor.onUpdateAbilities();
                actor.fallDistance=priorFall;
                actor.setDeltaMovement(priorMotion);
                actor.setKnownMovement(priorKnown);
                if (actor.serverLevel()==world && !actor.isRemoved()) {
                    actor.connection.teleport(priorPosition.x,priorPosition.y,priorPosition.z,priorYaw,priorPitch);
                    actor.setYHeadRot(priorHeadYaw);
                    actor.setYBodyRot(priorBodyYaw);
                }
            }
            VectorRegnumMod.LOGGER.info("MANA_THERMAL_CLEANUP reason={} proven_casts={}",reason,successes);
        }

        private static void restore(net.minecraft.nbt.CompoundTag data,String key,Tag old) {
            if (old==null) data.remove(key); else data.put(key,old);
        }
    }

    private static PlacedSigil sigil(int slot,String type,int value) {
        return new PlacedSigil(new CircleCoordinate(0,slot),type,
                List.of(new CircleValue.NumberValue(Integer.toString(value))));
    }
}
