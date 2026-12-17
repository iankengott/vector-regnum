package vectorregnum.neoforge;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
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
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import vectorregnum.core.physics.AmbientManaField;
import vectorregnum.core.vm2.Vector3;
import vectorregnum.neoforge.ManaGogglesSight.Mode;
import vectorregnum.neoforge.ManaGogglesSight.Snapshot;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlockEntity;
import vectorregnum.neoforge.progression.ProgressionContent;

/** Opt-in disposable visual witness. Only the wearer's ordinary G and Shift+G initiate client sight. */
final class DevManaGogglesWitness {
    private static final int JOIN_DELAY = 100;
    private static final int MAX_SCORED_SITES = 5;
    private static final int MAX_SEEDS_PER_PAN = 5;
    private static final double PAN_DROP = -2.05;
    private static final long DAY_LENGTH = 24_000, NOON = 6_000, MIDNIGHT = 18_000;
    private static final List<Direction> PAN_DIRECTIONS =
            List.of(Direction.SOUTH,Direction.EAST,Direction.NORTH,Direction.WEST);
    private static boolean registered, used;
    private static UUID queued;
    private static int countdown;
    private static Scene scene;

    private DevManaGogglesWitness() {}

    static boolean tryRegister() {
        if (!"1".equals(System.getenv("VECTOR_REGNUM_VISUAL_CHECK"))
                || !"1".equals(System.getenv("VECTOR_REGNUM_MANA_GOGGLES_CHECK"))
                || "1".equals(System.getenv("VECTOR_REGNUM_FIELD_FLOW_CHECK"))
                || "1".equals(System.getenv("VECTOR_REGNUM_FIREBALL_CHECK"))) return false;
        if (!registered) {
            registered = true;
            NeoForge.EVENT_BUS.addListener(DevManaGogglesWitness::joined);
            NeoForge.EVENT_BUS.addListener(DevManaGogglesWitness::left);
            NeoForge.EVENT_BUS.addListener(DevManaGogglesWitness::stopping);
            NeoForge.EVENT_BUS.addListener(DevManaGogglesWitness::tick);
        }
        return true;
    }

    private static boolean allowed(MinecraftServer server) {
        return server instanceof DedicatedServer dedicated && dedicated.getPort() == 25575
                && "127.0.0.1".equals(dedicated.getLocalIp())
                && "vector-regnum-test".equals(dedicated.getProperties().levelName);
    }

    public static void joined(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !allowed(player.getServer())) return;
        if (scene != null || queued != null) {
            queued = null;
            used = true;
            finish("additional player joined");
        } else if (!used) {
            queued = player.getUUID();
            countdown = JOIN_DELAY;
        }
    }

    public static void left(PlayerEvent.PlayerLoggedOutEvent event) {
        if (scene != null && scene.actor == event.getEntity()) finish("logout");
        if (event.getEntity().getUUID().equals(queued)) queued = null;
    }

    public static void stopping(ServerStoppingEvent event) {
        queued = null;
        finish("shutdown");
    }

    public static void tick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (!allowed(server)) {
            if (scene != null) finish("sandbox guard revoked");
            return;
        }
        try {
            if (scene != null) {
                if (!scene.advance()) finish("completed");
            } else if (queued != null && --countdown <= 0) {
                ServerPlayer player = server.getPlayerList().getPlayer(queued);
                queued = null;
                used = true;
                require(player != null && server.getPlayerList().getPlayerCount() == 1
                        && player.serverLevel() == server.overworld() && player.getCamera() == player
                        && !player.isPassenger() && !player.isVehicle()
                        && !NeoForgeVmService.hasActiveSpell(player.getUUID()), "requires one idle overworld viewer");
                scene = new Scene(player);
                scene.open();
            }
        } catch (RuntimeException failure) {
            VectorRegnumMod.LOGGER.warn("MANA_GOGGLES_ABORT reason={}", failure.getMessage());
            finish("aborted");
        }
    }

    private static void finish(String reason) {
        Scene ending = scene;
        scene = null;
        if (ending != null) ending.close(reason);
    }

    private record Staged(BlockState before, BlockState witness) {}
    private record Survey(Vec3 camera,BlockPos source,int weakestPanStrength) { }

    private static final class Scene {
        final ServerPlayer actor;
        final ServerLevel world;
        final GameType previousMode;
        final Vec3 previousPos, previousMotion, previousKnown;
        final float yaw, pitch, headYaw, bodyYaw, previousFall;
        final boolean previousNoGravity, previousFlying;
        final int priorSlot;
        final ItemStack priorHead, priorMain, priorOff;
        final Tag priorPreference;
        final boolean lensCheck;
        final LinkedHashMap<BlockPos, Staged> staged = new LinkedHashMap<>();
        BlockPos source;
        ManaCrystalNodeBlockEntity sourceEntity;
        Vec3 camera, look, focus, chamber;
        Map<Mode, Snapshot> charged;
        Map<Mode, Snapshot> discharged;
        int age = -1;
        boolean actorAltered;
        Long dayBeforeLens;

        Scene(ServerPlayer actor) {
            this.actor = actor;
            world = actor.serverLevel();
            lensCheck = "1".equals(System.getenv("VECTOR_REGNUM_MANA_GOGGLES_LENS_CHECK"));
            previousMode = actor.gameMode.getGameModeForPlayer();
            previousPos = actor.position();
            previousMotion = actor.getDeltaMovement();
            previousKnown = actor.getKnownMovement();
            yaw = actor.getYRot();
            pitch = actor.getXRot();
            headYaw = actor.getYHeadRot();
            bodyYaw = actor.yBodyRot;
            previousFall = actor.fallDistance;
            previousNoGravity = actor.isNoGravity();
            previousFlying = actor.getAbilities().flying;
            priorSlot = actor.getInventory().selected;
            priorHead = actor.getItemBySlot(EquipmentSlot.HEAD).copy();
            priorMain = actor.getMainHandItem().copy();
            priorOff = actor.getOffhandItem().copy();
            var prior = actor.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).get(ManaGogglesPreferences.SAVED_KEY);
            priorPreference = prior == null ? null : prior.copy();
        }

        void open() {
            // Searching never sends a camera packet or requests a chunk. Make
            // the same authenticated actor's final standing height predictable
            // before measuring, and restore them even if no real site qualifies.
            actorAltered = true;
            actor.setGameMode(GameType.SURVIVAL);
            actor.setNoGravity(true);
            var survey=chooseSite();
            require(survey!=null,"no permitted natural terrain with coherent regional lines in all four panes");
            camera=survey.camera;
            source=survey.source;
            put(source, ProgressionContent.MANA_CRYSTAL_NODE.get().defaultBlockState()
                    .setValue(ManaCrystalNodeBlock.NATURAL, false).setValue(ManaCrystalNodeBlock.CHARGE, 8));
            require(world.getBlockEntity(source) instanceof ManaCrystalNodeBlockEntity, "fixture node has no real block entity");
            sourceEntity = (ManaCrystalNodeBlockEntity) world.getBlockEntity(source);
            preference(null);  // Start this disposable stage at normal new-wearer Coarse, restored on close.
            ItemStack goggles = new ItemStack(VectorRegnumContent.MANA_GOGGLES.get());
            actor.setItemInHand(InteractionHand.MAIN_HAND, goggles);
            require(actor.gameMode.useItem(actor, world, goggles, InteractionHand.MAIN_HAND).consumesAction()
                    && ManaGogglesSight.wearing(actor), "normal equipping action refused");
            actor.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            actor.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            chamber = camera.add(0, actor.getEyeHeight(), 0);
            focus = chamber.add(panDirection(Direction.SOUTH));
            turn(focus);
            require(visibleSource(), "actual loaded collision ray cannot see the staged source");
            int backdrop=regionalPanorama();
            require(backdrop>0,"staged node obscured the preflight panorama");
            charged = preflight();
            // Compare the production sampler at the identical camera pose. No packets
            // or toggle are sent by the stage; client controls remain authoritative.
            setCharge(0);
            discharged = preflight();
            validateComparison(charged, discharged);
            setCharge(8);
            require(charged.equals(preflight()), "recharging did not restore original samples");
            if (lensCheck) {
                require(!ManaGogglesSight.activeForAudio(actor) && !world.isRaining() && !world.isThundering(),
                        "lens comparison needs a normal inactive viewer and clear weather");
                lensTime(NOON);
                lensFrame("day_off", false, Mode.COARSE);
            }
            VectorRegnumMod.LOGGER.info(
                    "MANA_GOGGLES_READY operation=press_g expected=coarse spacing=8 vertical_spacing=4 camera_fixed=true native_equip=true");
            VectorRegnumMod.LOGGER.info(
                    "MANA_GOGGLES_PANORAMA natural_terrain=true camera_pitch={} regional_pans=4 weakest_mean_flow_pct={}",
                    actor.getXRot(),backdrop);
        }

        private boolean loaded(BlockPos pos) {
            return world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null;
        }

        private static Vec3 panDirection(Direction cardinal) {
            return new Vec3(cardinal.getStepX()*8,PAN_DROP,cardinal.getStepZ()*8);
        }

        private Survey chooseSite() {
            var base=BlockPos.containing(previousPos);
            Survey best=null;
            int scored=0;
            for (int[] offset : new int[][]{{0,12},{0,-12},{28,0},{-28,0},{0,42},{0,-42},{42,0},{-42,0},
                    {35,35},{-35,35},{35,-35},{-35,-35}}) {
                var column=base.offset(offset[0],0,offset[1]);
                if (!loaded(column)) continue;
                var floor=column.atY(world.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,column.getX(),column.getZ()));
                for (double height : new double[]{1.65,.78,2.40}) {
                    var proposedCamera=Vec3.atBottomCenterOf(floor).add(0,height,0);
                    BlockPos listener=BlockPos.containing(proposedCamera);
                    // A seed plane in the upper interpolation band is favored;
                    // otherwise a clear sky over a solid floor can still have no seeds.
                    if ((listener.getY() & 3)>1 || !openCamera(proposedCamera)) continue;
                    actor.setPos(proposedCamera);
                    Vec3 eye=actor.getEyePosition(), direction=panDirection(Direction.SOUTH).normalize();
                    Vec3 finePoint=eye.add(direction.scale(4));
                    var probe=BlockPos.containing(finePoint).east();
                    if (!clear(eye,finePoint) || !clear(eye,eye.add(panDirection(Direction.EAST).normalize().scale(4)))
                            || !clear(eye,Vec3.atCenterOf(probe))
                            || !loaded(probe) || !world.getBlockState(probe).isAir()
                            || world.getBlockEntity(probe)!=null
                            || !SpellSecurityPolicy.canModifyBlock(actor,probe,world.getBlockState(probe))) continue;
                    int panorama=regionalPanorama();
                    scored++;
                    if (panorama>0 && (best==null || panorama>best.weakestPanStrength))
                        best=new Survey(proposedCamera,probe,panorama);
                    if (scored>=MAX_SCORED_SITES) return best;
                    break;
                }
            }
            return best;
        }

        private boolean openCamera(Vec3 feet) {
            var bounds=actor.getDimensions(actor.getPose()).makeBoundingBox(feet);
            var min=new Vec3(bounds.minX,bounds.minY,bounds.minZ);
            var max=new Vec3(bounds.maxX,bounds.maxY,bounds.maxZ);
            return !world.isOutsideBuildHeight(BlockPos.containing(min))
                    && !world.isOutsideBuildHeight(BlockPos.containing(max))
                    && world.getWorldBorder().isWithinBounds(bounds)
                    && InstrumentSight.allSightlineChunksLoaded(min,max,
                            (x,z)->world.getChunkSource().getChunkNow(x,z)!=null)
                    && world.noCollision(actor,bounds);
        }

        private boolean clear(Vec3 eye,Vec3 position) {
            return InstrumentSight.allSightlineChunksLoaded(eye,position,
                    (x,z)->world.getChunkSource().getChunkNow(x,z)!=null)
                    && world.clip(new ClipContext(eye,position,ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE,actor)).getType()==HitResult.Type.MISS;
        }

        /** Actual loaded Coarse evidence; never an assertion about client frames. */
        private int regionalPanorama() {
            var frame=AmbientManaWorld.observeForGoggles(actor,AmbientManaField.Scale.COARSE).orElse(null);
            if (frame==null) return 0;
            var layout=frame.shape();
            int h=layout.horizontalStep(), v=layout.verticalStep();
            Vec3 eye=actor.getEyePosition(), center=Vec3.atCenterOf(frame.center());
            double bx=Math.floor(center.x/h)*h, by=Math.floor(center.y/v)*v, bz=Math.floor(center.z/h)*h;
            var seedPoints=new ArrayList<Vec3>();
            for (int x=-layout.side()/2;x<layout.side()/2;x++)
                for (int z=-layout.side()/2;z<layout.side()/2;z++)
                    seedPoints.add(new Vec3(bx+(x+.67)*h,by+v*.5,bz+(z+.67)*h));
            seedPoints.sort(Comparator.comparingDouble(seed->seed.distanceToSqr(eye)));
            Map<BlockPos,Optional<AmbientManaField.Sample>> cells=new HashMap<>();
            int weakest=100;
            for (var cardinal : PAN_DIRECTIONS) {
                var distant=frame.center().relative(cardinal,2*h);
                if (sample(frame,cells,distant).isEmpty() && sample(frame,cells,distant.above(v)).isEmpty())
                    return 0;
                Vec3 forward=panDirection(cardinal).normalize();
                Vec3 right=forward.cross(new Vec3(0,1,0)).normalize(), up=right.cross(forward);
                int checked=0, strongest=0;
                for (var seed : seedPoints) {
                    Vec3 delta=seed.subtract(eye);
                    double depth=delta.dot(forward), vertical=delta.dot(up);
                    if (depth<5 || depth>25 || Math.abs(delta.dot(right))>.74*depth
                            || vertical<-.22*depth || vertical>.47*depth) continue;
                    if (++checked>MAX_SEEDS_PER_PAN) break;
                    if (!clear(eye,seed)) continue;
                    int dx=(int)Math.floor((seed.x-center.x)/h)*h;
                    int dy=(int)Math.floor((seed.y-center.y)/v)*v;
                    int dz=(int)Math.floor((seed.z-center.z)/h)*h;
                    var corner=frame.center().offset(dx,dy,dz);
                    Vector3 sum=Vector3.ZERO;
                    double magnitude=0;
                    boolean complete=true;
                    for (int y=0;y<=1 && complete;y++) for (int z=0;z<=1 && complete;z++) for (int x=0;x<=1;x++) {
                        var value=sample(frame,cells,corner.offset(x*h,y*v,z*h)).orElse(null);
                        if (value==null) { complete=false; break; }
                        var flow=value.flow();
                        sum=sum.plus(flow);
                        magnitude+=flow.length();
                    }
                    if (complete && sum.length()/8>=.045 && sum.length()>=.75*magnitude)
                        strongest=Math.max(strongest,(int)Math.round(100*sum.length()/8));
                }
                if (strongest==0) return 0;
                weakest=Math.min(weakest,strongest);
            }
            return weakest;
        }

        private static Optional<AmbientManaField.Sample> sample(AmbientManaWorld.GogglesFrame frame,
                Map<BlockPos,Optional<AmbientManaField.Sample>> cells,BlockPos pos) {
            return cells.computeIfAbsent(pos,frame::sample);
        }

        private void put(BlockPos pos, BlockState state) {
            require(loaded(pos), "fixture cell unloaded");
            var old = world.getBlockState(pos);
            require(old.isAir() && world.getBlockEntity(pos) == null
                    && SpellSecurityPolicy.canModifyBlock(actor, pos, old), "fixture cell denied");
            require(world.setBlock(pos, state, Block.UPDATE_ALL), "fixture placement refused");
            staged.put(pos.immutable(), new Staged(old, state));
        }

        private void setCharge(int value) {
            require(loaded(source) && world.getBlockEntity(source) == sourceEntity
                    && world.getBlockState(source) == staged.get(source).witness(), "staged source no longer owned");
            var prior = staged.get(source);
            require(SpellSecurityPolicy.canModifyBlock(actor, source, prior.witness()), "source change denied");
            var proposed = prior.witness().setValue(ManaCrystalNodeBlock.CHARGE, value);
            require(world.setBlock(source, proposed, Block.UPDATE_ALL), "real source charge update refused");
            staged.put(source, new Staged(prior.before(), proposed));
            require(world.getBlockEntity(source) == sourceEntity, "unexpected source entity replacement");
        }

        private boolean visibleSource() {
            Vec3 eye = actor.getEyePosition(), center = Vec3.atCenterOf(source);
            if (!InstrumentSight.allSightlineChunksLoaded(eye, center,
                    (x, z) -> world.getChunkSource().getChunkNow(x, z) != null)) return false;
            var hit = world.clip(new ClipContext(eye, center, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, actor));
            return hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(source);
        }

        private void pin(boolean force) {
            Vec3 eye = actor.getEyePosition();
            if (force || actor.position().distanceToSqr(camera) > .01) {
                actor.moveTo(camera.x, camera.y, camera.z, 0, 0);
                actor.lookAt(EntityAnchorArgument.Anchor.EYES, look);
                actor.connection.teleport(camera.x, camera.y, camera.z, actor.getYRot(), actor.getXRot());
            } else if (actor.getViewVector(1).dot(look.subtract(eye).normalize()) < .9999) {
                actor.lookAt(EntityAnchorArgument.Anchor.EYES, look);
            }
            actor.setDeltaMovement(Vec3.ZERO);
            actor.setKnownMovement(Vec3.ZERO);
        }

        private void turn(Vec3 target) {
            look = target;
            pin(true); // The normal dedicated connection transports actual view rotation to the client.
        }

        private void pan(String heading, Vec3 direction) {
            turn(chamber.add(direction));
            require(charged.get(Mode.COARSE).equals(ManaGogglesSight.sample(actor,Mode.COARSE)),
                    "fixed-position panorama changed after actual view turn");
            VectorRegnumMod.LOGGER.info("MANA_GOGGLES_PAN heading={} same_camera=true spacing=8",heading);
        }

        /** Set/restore only this one tag, without touching any other player data or opt-in. */
        private void preference(Tag value) {
            var root = actor.getPersistentData();
            var saved = root.getCompound(Player.PERSISTED_NBT_TAG);
            if (value == null) saved.remove(ManaGogglesPreferences.SAVED_KEY);
            else saved.put(ManaGogglesPreferences.SAVED_KEY,value.copy());
            root.put(Player.PERSISTED_NBT_TAG,saved);
        }

        private Map<Mode, Snapshot> preflight() {
            var result = new EnumMap<Mode, Snapshot>(Mode.class);
            BlockPos listener = BlockPos.containing(camera);
            for (Mode mode : Mode.values()) {
                Snapshot s = ManaGogglesSight.sample(actor, mode);
                int horizontal = switch (mode) { case COARSE -> 8; case MIDDLE -> 3; case FINE -> 1; };
                int vertical = switch (mode) { case COARSE -> 4; case MIDDLE -> 2; case FINE -> 1; };
                int count = switch (mode) { case COARSE -> 147; case MIDDLE -> 75; case FINE -> 125; };
                require(s != null && !s.clear() && s.mode() == mode && s.listener().equals(listener)
                        && s.cells().size() == count && s.cells().get(mode.centerIndex()).visible()
                        && s.position(1).getX() - s.position(0).getX() == horizontal
                        && s.position(mode.width()).getZ() - s.position(0).getZ() == horizontal
                        && s.position(mode.width() * mode.width()).getY() - s.position(0).getY() == vertical,
                        "unexpected approved sample grid for " + mode);
                Vec3 actual = actor.getViewVector(1).normalize();
                if (mode == Mode.COARSE) {
                    require(s.origin().equals(listener) && s.look().equals(Vec3.ZERO), "regional frame must not depend on yaw");
                    require(hasFourAzimuths(s), "regional witness has no genuine four-azimuth coverage");
                } else {
                    double distance = mode == Mode.FINE ? 4 : 2.5;
                    var expected = BlockPos.containing(actor.getEyePosition().add(actual.scale(distance)));
                    require(s.origin().equals(expected) && s.look().dot(actual) > .999
                            && !s.origin().equals(listener), "live gaze did not acquire the distinct intended aperture " + mode);
                }
                result.put(mode, s);
            }
            return result;
        }

        private static boolean hasFourAzimuths(Snapshot s) {
            int directions = 0;
            for (int i = 0; i < s.cells().size(); i++) {
                if (!s.cells().get(i).visible()) continue;
                var offset = s.position(i).subtract(s.listener());
                if (offset.getX() >= 16) directions |= 1;
                if (offset.getX() <= -16) directions |= 2;
                if (offset.getZ() >= 16) directions |= 4;
                if (offset.getZ() <= -16) directions |= 8;
            }
            return directions == 15;
        }

        private static int wireDifferences(Snapshot a, Snapshot b) {
            int differences = 0;
            for (int i = 0; i < a.cells().size(); i++) {
                var old = a.cells().get(i);
                var now = b.cells().get(i);
                if (old.visible() != now.visible() || Math.round(old.density() * 255) != Math.round(now.density() * 255)
                        || (int)(old.flow().x * 127) != (int)(now.flow().x * 127)
                        || (int)(old.flow().y * 127) != (int)(now.flow().y * 127)
                        || (int)(old.flow().z * 127) != (int)(now.flow().z * 127)) differences++;
            }
            return differences;
        }

        private static void validateComparison(Map<Mode, Snapshot> high, Map<Mode, Snapshot> low) {
            int coarse = wireDifferences(high.get(Mode.COARSE), low.get(Mode.COARSE));
            int middle = wireDifferences(high.get(Mode.MIDDLE), low.get(Mode.MIDDLE));
            int fine = wireDifferences(high.get(Mode.FINE), low.get(Mode.FINE));
            double fineCharged=high.get(Mode.FINE).cells().get(Mode.FINE.centerIndex()).density();
            double fineDrained=low.get(Mode.FINE).cells().get(Mode.FINE.centerIndex()).density();
            require(high.get(Mode.COARSE).equals(low.get(Mode.COARSE)) && coarse == 0 && middle > 0 && fine > 0
                            && fineCharged-fineDrained>=.015,
                    "actual charge did not produce the expected scale behavior at the visible Fine focus");
            VectorRegnumMod.LOGGER.info(
                    "MANA_GOGGLES_PREFLIGHT cells=147,75,125 spacing=8,3,1 vertical=4,2,1 changed_on_wire_coarse={} middle={} fine={} native_source=true",
                    coarse, middle, fine);
            VectorRegnumMod.LOGGER.info("MANA_GOGGLES_FINE_CENTER actual_charged_pct={} actual_drained_pct={}",
                    Math.round(fineCharged*100),Math.round(fineDrained*100));
        }

        boolean advance() {
            require(world.getServer().getPlayerList().getPlayerCount() == 1
                    && world.getServer().getPlayerList().getPlayer(actor.getUUID()) == actor
                    && actor.serverLevel() == world && actor.getCamera() == actor && actor.isAlive()
                    && actor.gameMode.getGameModeForPlayer() == GameType.SURVIVAL
                    && ManaGogglesSight.wearing(actor) && actor.getInventory().selected == priorSlot,
                    "viewer is no longer in the fixed equipment session");
            pin(false);
            switch (++age) {
                case 16 -> pan("east",panDirection(Direction.EAST));
                case 28 -> {
                    if (lensCheck) lensExpected("day_coarse_on", true, Mode.COARSE);
                }
                case 33 -> pan("north",panDirection(Direction.NORTH));
                case 50 -> pan("west",panDirection(Direction.WEST));
                case 68 -> {
                    turn(focus);
                    require(charged.get(Mode.COARSE).equals(ManaGogglesSight.sample(actor,Mode.COARSE)),
                            "same-place south pan is not an invariant regional frame");
                    VectorRegnumMod.LOGGER.info("MANA_GOGGLES_PAN heading=south same_camera=true spacing=8");
                }
                case 72 -> {
                    if (lensCheck) lensFrame("day_coarse_on", true, Mode.COARSE);
                }
                case 80 -> marker("shift_g", "middle", 3);
                case 160 -> marker("shift_g", "fine", 1);
                case 217 -> {
                    turn(chamber.add(panDirection(Direction.EAST)));
                    Snapshot other = ManaGogglesSight.sample(actor,Mode.FINE);
                    require(other != null && other.listener().equals(charged.get(Mode.FINE).listener())
                            && !other.origin().equals(charged.get(Mode.FINE).origin())
                            && other.look().dot(charged.get(Mode.FINE).look()) < .1,
                            "turn did not replace the real focus aperture");
                    VectorRegnumMod.LOGGER.info("MANA_GOGGLES_FOCUS_TURN old_focus_invalid=true actual_gaze=true camera_fixed=true");
                }
                case 237 -> turn(focus);
                case 250 -> {
                    setCharge(0);
                    require(visibleSource() && discharged.equals(preflight()), "drained source samples changed unexpectedly");
                    marker("none", "fine_drained", 1);
                }
                case 325 -> marker("shift_g", "coarse_drained", 8);
                case 405 -> {
                    setCharge(8);
                    require(visibleSource() && charged.equals(preflight()), "charged source samples failed exact comparison");
                    marker("none", "coarse_recharged", 8);
                }
                case 415 -> {
                    if (lensCheck) {
                        lensFrame("day_coarse_recharged_on", true, Mode.COARSE);
                        marker("shift_g", "lens_middle", 3);
                    }
                }
                case 432 -> {
                    if (lensCheck) {
                        lensFrame("day_middle_recharged_on", true, Mode.MIDDLE);
                        marker("shift_g", "lens_fine", 1);
                    }
                }
                case 454 -> {
                    if (lensCheck) {
                        lensFrame("day_fine_on_before_night", true, Mode.FINE);
                        lensTime(MIDNIGHT);
                        VectorRegnumMod.LOGGER.info("MANA_GOGGLES_LENS_LIGHT phase=midnight native_input=none camera_fixed=true");
                    }
                }
                case 477 -> {
                    if (lensCheck) lensFrame("dark_fine_on", true, Mode.FINE);
                }
                case 485 -> marker("g", "off", 0);
                case 495 -> {
                    if (lensCheck) lensFrame("dark_off", false, Mode.FINE);
                }
                case 512 -> {
                    if (lensCheck) VectorRegnumMod.LOGGER.info(
                            "MANA_GOGGLES_LENS_OPTIONAL operation=g expected=dark_fine_reenabled");
                }
                case 528 -> {
                    if (lensCheck && ManaGogglesSight.activeForAudio(actor))
                        lensFrame("dark_fine_reenabled", true, Mode.FINE);
                }
                case 533 -> {
                    if (lensCheck && ManaGogglesSight.activeForAudio(actor))
                        marker("g", "lens_dark_final_off", 0);
                }
                case 548 -> {
                    if (lensCheck) lensFrame("dark_final_off", false, Mode.FINE);
                }
                case 550 -> { return false; }
                default -> { }
            }
            return true;
        }

        private static void marker(String operation, String expected, int spacing) {
            VectorRegnumMod.LOGGER.info("MANA_GOGGLES_MARKER operation={} expected={} spacing={}", operation, expected, spacing);
        }

        private void lensTime(long phase) {
            var server = world.getServer();
            require(lensCheck && allowed(server) && world == server.overworld()
                    && server.getPlayerList().getPlayerCount() == 1
                    && server.getPlayerList().getPlayer(actor.getUUID()) == actor && actor.serverLevel() == world,
                    "lens clock is limited to the guarded solo overworld");
            long day = world.getDayTime();
            if (dayBeforeLens == null) dayBeforeLens = day;
            world.setDayTime(Math.addExact(Math.subtractExact(day, Math.floorMod(day, DAY_LENGTH)), phase));
        }

        private void lensExpected(String stage, boolean active, Mode mode) {
            require(ManaGogglesSight.activeForAudio(actor) == active && ManaGogglesPreferences.defaultMode(actor) == mode,
                    "expected native lens input not accepted: " + stage);
        }

        private void lensFrame(String stage, boolean active, Mode mode) {
            lensExpected(stage, active, mode);
            long phase = Math.floorMod(world.getDayTime(), DAY_LENGTH);
            boolean dark = stage.startsWith("dark_");
            long expected = dark ? MIDNIGHT : NOON;
            require(Math.abs(phase - expected) <= 600 && !world.isRaining() && !world.isThundering(),
                    "lens comparison lighting left the intended clear sky phase");
            require(actor.position().distanceToSqr(camera) < .0001
                    && actor.getEyePosition().distanceToSqr(chamber) < .0001
                    && actor.getViewVector(1).dot(focus.subtract(chamber).normalize()) > .9999
                    && visibleSource(), "lens comparison changed the authorized camera or current source visibility");
            var s = ManaGogglesSight.sample(actor, mode);
            require(charged.get(mode).equals(s), "lens comparison changed genuine samples: " + stage);
            // Server receipt only. The focused capture still needs eyes-on
            // evidence that the center and HUD remain readable in both phases.
            int center = (int) Math.round(s.cells().get(mode.centerIndex()).density() * 100);
            VectorRegnumMod.LOGGER.info(
                    "MANA_GOGGLES_LENS_FRAME stage={} active={} mode={} center_pct={} same_approved_samples=true sky_phase={}",
                    stage, active, mode, center, phase);
        }

        void close(String reason) {
            // Restore the exact old day clock first, even if a subsequent
            // cleanup (or the normal visual setup) fails. Game time/gamerules are untouched.
            if (dayBeforeLens != null) {
                world.setDayTime(dayBeforeLens);
                VectorRegnumMod.LOGGER.info("MANA_GOGGLES_LENS_CLOCK_RESTORED exact={}",
                        world.getDayTime() == dayBeforeLens);
                dayBeforeLens = null;
            }
            staged.reversed().forEach((pos, stage) -> {
                if (loaded(pos) && world.getBlockState(pos) == stage.witness()
                        && (!pos.equals(source) || sourceEntity == null || world.getBlockEntity(pos) == sourceEntity))
                    world.setBlock(pos, stage.before(), Block.UPDATE_ALL);
            });
            if (actorAltered) {
                preference(priorPreference);
                actor.getInventory().selected = priorSlot;
                actor.setItemSlot(EquipmentSlot.HEAD, priorHead);
                actor.setItemInHand(InteractionHand.MAIN_HAND, priorMain);
                actor.setItemInHand(InteractionHand.OFF_HAND, priorOff);
                actor.setGameMode(previousMode);
                actor.setNoGravity(previousNoGravity);
                actor.getAbilities().flying = previousFlying;
                actor.onUpdateAbilities();
                actor.fallDistance = previousFall;
                actor.setDeltaMovement(previousMotion);
                actor.setKnownMovement(previousKnown);
                if (actor.serverLevel() == world && !actor.isRemoved()) {
                    actor.connection.teleport(previousPos.x, previousPos.y, previousPos.z, yaw, pitch);
                    actor.setYHeadRot(headYaw);
                    actor.setYBodyRot(bodyYaw);
                }
            }
            VectorRegnumMod.LOGGER.info("MANA_GOGGLES_CLEANUP reason={} fixture_ticks={}", reason, age);
        }
    }

    private static void require(boolean condition, String reason) {
        if (!condition) throw new IllegalStateException(reason);
    }
}
