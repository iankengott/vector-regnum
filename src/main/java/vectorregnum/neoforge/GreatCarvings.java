package vectorregnum.neoforge;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import vectorregnum.core.casting.Carving;
import vectorregnum.core.casting.Linework;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.Vm2CircleCompilation;
import vectorregnum.core.circle.Vm2CircleCompiler;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.ManaFountain;
import vectorregnum.core.physics.ManaGlow;
import vectorregnum.core.physics.Matter;
import vectorregnum.core.semantic.SemanticOpcode;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;
import vectorregnum.neoforge.presentation.CarvingPayload;
import vectorregnum.neoforge.presentation.RitualFlowPayload;
import vectorregnum.neoforge.presentation.ServerTraces;
import vectorregnum.neoforge.progression.ManaAffinity;
import vectorregnum.neoforge.progression.ManaReservoirBlockEntity;

/**
 * Placed circles that were cut into the ground around them at a great size, see {@link Carving}. A hand on the rim is the
 * small signal that opens the way. Then all stores that touch the rim empty through it, as fast as they are full and as it
 * can carry. The circle only says where the mana goes. What so much of it does on its way is up to {@link ManaFountains}.
 */
@EventBusSubscriber(modid = VectorRegnumMod.MOD_ID)
public final class GreatCarvings {
    /** Ticks in which a store would run dry at the rate it has when full. Provisional. */
    private static final double EMPTIES = 60;
    /** What a hand gives in a tick at most, the same as the rim of a drawn page of two positions. */
    private static final double HAND = 16;
    /** How far from the place they touched somebody can go. */
    private static final double REACH = 1;
    private static final double TOLD = 128;
    /** Loose blocks that are lifted off the grooves at once, and in all. */
    private static final int LIFTS = 32, MOST_LIFTED = 600;
    /** Fall of a loose block in a tick. */
    private static final double FALL = .04;
    private static final int WARMED = 24;
    private static final Set<SpellTabletBlockEntity> LOADED = new LinkedHashSet<>();
    private static final List<Outpour> POURING = new ArrayList<>();

    private GreatCarvings() {}

    /** The grooves of one circle in the world, and what may be done with it. */
    record Shape(BlockPos anchor, int size, int slots, List<BlockPos> strokes, Set<BlockPos> rim) {
        static Shape of(BlockPos anchor, int size, MagicCircle circle) {
            var radii = new double[circle.ringCount()];
            for (int ring = 0; ring < radii.length; ring++) radii[ring] = SpellVisualManager.radius(ring, circle) / SpellVisualManager.radius(0, circle) * size;
            var sigils = circle.executionOrder().stream().map(one -> new int[]{one.coordinate().ring(), one.coordinate().clockwiseSlot()}).toList();
            var strokes = Carving.strokes(radii, circle.slotsPerRing(), sigils).stream().map(spot -> at(anchor, spot)).toList();
            return new Shape(anchor, size, circle.slotsPerRing(), strokes, new HashSet<>(Carving.ring(size).stream().map(spot -> at(anchor, spot)).toList()));
        }

        /** The page lies with its top to the north. */
        private static BlockPos at(BlockPos anchor, Carving.Spot spot) { return anchor.offset(spot.x(), -1, -spot.z()); }
        Vec3 middle() { return Vec3.atBottomCenterOf(anchor); }
    }

    static void loaded(SpellTabletBlockEntity carving) { if (carving.carvedSize() > 0) LOADED.add(carving); }
    static void unloaded(SpellTabletBlockEntity carving) { LOADED.remove(carving); }

    // Cutting it.

    /** Cuts the circle placed at this block into the ground around it. */
    static boolean carve(ServerPlayer player, BlockPos anchor, int size) {
        var world = player.serverLevel();
        if (!(world.getBlockEntity(anchor) instanceof SpellTabletBlockEntity tablet) || tablet.inscription() == null || !tablet.mayActivate(player))
            return refuse(player, "nothing");
        var shape = Shape.of(anchor, size, tablet.inscription());
        double price = 0;
        int solid = 0;
        for (var pos : shape.strokes) {
            var state = world.getBlockState(pos);
            if (!SpellSecurityPolicy.canModifyBlock(player, pos, state)) return refuse(player, "protected");
            float hardness = state.getDestroySpeed(world, pos);
            if (!CarvedShape.solid(state, world, pos) || hardness < 0) continue;
            solid++;
            price += Matter.bonds(hardness) * Carving.DEPTH;
        }
        if (2 * solid < shape.strokes.size()) return refuse(player, "shallow");
        if (!ManaData.trySpend(player, price)) return refuse(player, "too_dear", Math.ceil(price));
        tablet.carve(size);
        LOADED.add(tablet);
        for (var pos : shape.strokes) if (!whole(world, pos)) tablet.broke(pos);
        world.playSound(null, anchor, SoundEvents.UI_STONECUTTER_TAKE_RESULT, SoundSource.BLOCKS, 2, .5F);
        tell(world, tablet, 0, ManaAffinity.ARCANE);
        player.sendSystemMessage(Component.translatable("message.vector_regnum.carving.carved", 2 * size + 1).withStyle(ChatFormatting.GOLD), false);
        return true;
    }

    private static boolean refuse(ServerPlayer player, String why, Object... more) {
        player.sendSystemMessage(Component.translatable("message.vector_regnum.carving." + why, more).withStyle(ChatFormatting.RED), true);
        return false;
    }

    private static boolean whole(ServerLevel world, BlockPos pos) {
        var state = world.getBlockState(pos);
        return CarvedShape.solid(state, world, pos) && !(state.getBlock() instanceof FallingBlock);
    }

    /** A page that is cut larger lets more through its rim, for any spell on it. */
    static Vm2CircleCompilation widened(ServerPlayer player, Vm2CircleCompilation compilation, BlockPos anchor) {
        if (anchor == null || !(player.serverLevel().getBlockEntity(anchor) instanceof SpellTabletBlockEntity tablet) || tablet.carvedSize() == 0) return compilation;
        var old = compilation.linework();
        return new Vm2CircleCompilation(compilation.executionOrder(), compilation.program(), compilation.diagnostics(),
                new Linework(old.slots() * tablet.carvedSize(), old.breaks() + tablet.broken().size(), old.balance()));
    }

    // Pouring.

    /** Which way it sends what is poured in, or null when it is another spell. */
    private static Vec3 jet(ServerPlayer player, SpellTabletBlockEntity tablet) {
        var compiled = Vm2CircleCompiler.compile(tablet.inscription(), CircleAuthoringService.vmContext(player, Vec3.atCenterOf(tablet.getBlockPos())));
        if (compiled.hasErrors() || compiled.compiledProgram().isEmpty()) return null;
        var steps = new ArrayList<Energy.Step>();
        for (var one : compiled.compiledProgram().get().instructions()) {
            if (one.semantic() == null) continue;
            if (one.semantic().opcode() == SemanticOpcode.ENERGY) steps.add(Energy.Step.read(one.semantic()));
            else if (one.semantic().opcode() != SemanticOpcode.EXECUTE) return null;
        }
        if (steps.isEmpty() || steps.getLast().op() != Energy.Op.JET || !Energy.validJet(steps)) return null;
        int axis = steps.size() == 2 ? steps.getFirst().amount() : 2;
        return axis == 7 ? new Vec3(0, 1, 0) : Vec3.atLowerCornerOf(Direction.from3DDataValue(axis - 1).getNormal());
    }

    /** Somebody who holds the way open. */
    static final class Outpour {
        final ServerPlayer owner;
        final ServerLevel world;
        final SpellTabletBlockEntity tablet;
        final Shape shape;
        final BlockPos touched;
        final Vec3 way;
        final List<BlockPos> stores;
        final double pageLoss, openness;
        final long stream = ServerTraces.nextInstanceId();
        ManaFountains.Fountain fountain;
        double given, escaped, warmed, faded, sent, cooling;
        private ManaAffinity channel = ManaAffinity.ARCANE;
        private int age, dry;

        Outpour(ServerPlayer owner, SpellTabletBlockEntity tablet, Shape shape, BlockPos touched, Vec3 way, double pageLoss) {
            this.owner = owner;
            this.tablet = tablet;
            this.shape = shape;
            this.touched = touched;
            this.way = way;
            this.pageLoss = pageLoss;
            world = owner.serverLevel();
            var near = new LinkedHashSet<BlockPos>();
            for (var pos : shape.rim) for (var side : Direction.values()) {
                var at = pos.relative(side);
                if (world.isLoaded(at) && world.getBlockEntity(at) instanceof ManaReservoirBlockEntity) near.add(at);
            }
            stores = List.copyOf(near);
            openness = Math.max(.05, shape.strokes.stream().mapToDouble(pos -> ThermalStorage.material(world.getBlockState(pos)).openness).average().orElse(.5));
        }

        private boolean holds() {
            return SpellCasters.isCurrent(owner) && owner.isAlive() && !owner.isSpectator() && owner.serverLevel() == world && !tablet.isRemoved()
                    && tablet.carvedSize() == shape.size && owner.canInteractWithBlock(touched, REACH);
        }

        boolean act() {
            if (!world.tickRateManager().runsNormally()) return true;
            if (!holds()) return false;
            double open = Carving.opening(++age, shape.size), room = Carving.capacity(shape.slots, shape.size) * open;
            var channels = new HashMap<ManaAffinity, Double>();
            double hand = Math.min(Math.min(HAND * open, room), ManaData.available(owner));
            if (hand > 0 && ManaData.trySpend(owner, hand)) channels.merge(ManaData.channelAffinity(owner), hand, Double::sum);
            else hand = 0;
            double offered = 0;
            var offers = new HashMap<ManaReservoirBlockEntity, Double>();
            for (var pos : stores) {
                if (!world.isLoaded(pos) || !(world.getBlockEntity(pos) instanceof ManaReservoirBlockEntity store) || store.stored() == 0
                        || !SpellSecurityPolicy.canModifyBlock(owner, pos, store.getBlockState())) continue;
                double offer = Math.max(Math.min(1, store.stored()), store.stored() / EMPTIES) * open;
                offers.put(store, offer);
                offered += offer;
            }
            double part = offered <= 0 ? 0 : Math.min(1, Math.max(0, room - hand) / offered);
            for (var one : offers.entrySet()) {
                int taken = one.getKey().drain((int) (one.getValue() * part + world.random.nextDouble()));
                if (taken > 0) channels.merge(one.getKey().affinity(), (double) taken, Double::sum);
            }
            double flow = channels.values().stream().mapToDouble(Double::doubleValue).sum();
            given += flow;
            if (flow < 1 && age > 20) dry++;
            else dry = 0;
            double share = flow / Carving.capacity(shape.slots, shape.size);
            if (flow > 0) {
                double pure = channels.values().stream().mapToDouble(one -> one * one).sum() / (flow * flow);
                pass(flow, Math.min(1, pure));
                channel = channels.entrySet().stream().max(java.util.Map.Entry.comparingByValue()).orElseThrow().getKey();
                if (fountain != null) fountain.comes(channel);
                lift(flow);
            }
            if (age % 5 == 0) {
                tell(world, tablet, (float) Math.min(1, share), channel);
                stream(hand);
            }
            sound(share);
            return dry < 20;
        }

        /** Some of it stays in the grooves as heat, some gets out where they are broken, and the rest goes on its way. */
        private void pass(double flow, double pure) {
            double heat = Math.min(flow, Carving.lost(flow, shape.slots, shape.size, openness));
            // Blocks take whole units of heat, so what is less waits here.
            cooling += heat;
            for (int i = 0; i < WARMED && cooling >= 1; i++) {
                int units = Math.max(1, (int) (cooling / (WARMED - i)));
                cooling -= units;
                int taken = ThermalStorage.get(world).warm(world, shape.strokes.get(world.random.nextInt(shape.strokes.size())), units);
                warmed += taken;
                faded += units - taken;
            }
            double left = flow - heat;
            if (age % 20 == 1) for (var pos : shape.strokes) if (!tablet.broken().contains(pos) && world.isLoaded(pos) && !whole(world, pos)) tablet.broke(pos);
            var broken = List.copyOf(tablet.broken());
            double out = left * (1 - (1 - pageLoss) * Math.pow(1 - Linework.LOSS_PER_BREAK, broken.size()));
            if (out > 0) {
                var at = broken.isEmpty() ? shape.middle() : Vec3.atCenterOf(broken.get(world.random.nextInt(broken.size())).above());
                LooseMana.get(world).letGo(owner, at, out);
                escaped += out;
                left -= out;
            }
            if (!ManaFountains.runs(fountain)) fountain = ManaFountains.open(owner, shape.middle(), way, shape.size);
            if (fountain != null) fountain.pour(left, pure);
            else LooseMana.get(world).letGo(owner, shape.middle(), left);
            sent += left;
        }

        /** What lies loose on a groove is dragged up as soon as the mana beneath it pulls harder than it weighs. */
        private void lift(double flow) {
            double dense = flow / (Math.PI * shape.size * shape.size * ManaFountain.SPEED), over = Math.PI * shape.size * shape.size / shape.strokes.size();
            // All of it comes out of the grooves, so right above them it is that much denser.
            if (way.y < .5 || vectorregnum.core.physics.ManaDrag.GRIP * dense * over < FALL) return;
            int flying = world.getEntitiesOfClass(FallingBlockEntity.class, new AABB(shape.anchor).inflate(shape.size + 2, 96, shape.size + 2)).size();
            for (int i = 0, lifted = 0; i < 4 * LIFTS && lifted < LIFTS && flying + lifted < MOST_LIFTED; i++) {
                var pos = shape.strokes.get(world.random.nextInt(shape.strokes.size())).above();
                // The uppermost one goes first.
                for (int up = 0; up < 6 && world.getBlockState(pos.above()).getBlock() instanceof FallingBlock; up++) pos = pos.above();
                var state = world.getBlockState(pos);
                if (!(state.getBlock() instanceof FallingBlock) || !world.getBlockState(pos.above()).getCollisionShape(world, pos.above()).isEmpty()
                        || !SpellSecurityPolicy.canModifyBlock(owner, pos, state)) continue;
                var body = FallingBlockEntity.fall(world, pos, state);
                body.setDeltaMovement(0, FALL, 0);
                lifted++;
            }
        }

        private void stream(double hand) {
            if (hand <= 0) return;
            float strength = (float) (ManaGlow.strength(hand) / ManaGlow.MOST);
            ServerTraces.gathering(world, new RitualFlowPayload(stream, owner.getId(), owner.getBoundingBox().getCenter(), Vec3.atCenterOf(touched).add(0, .55, 0), strength, strength));
        }

        private void sound(double share) {
            if (age == 1) world.playSound(null, touched, SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.PLAYERS, 2, .5F);
            if (age % 20 == 10) world.playSound(null, shape.anchor, SoundEvents.BEACON_AMBIENT, SoundSource.PLAYERS, (float) (1 + 5 * share), (float) (.5 + .5 * share));
        }
    }

    /** The carving whose rim is here, or under something loose that lies here. */
    private static SpellTabletBlockEntity rimAt(ServerLevel world, BlockPos pos) {
        var below = world.getBlockState(pos).getBlock() instanceof FallingBlock ? pos.below() : pos;
        for (var one : LOADED) if (one.getLevel() == world && !one.isRemoved() && one.shape() != null && one.shape().rim.contains(below)) return one;
        return null;
    }

    /** Opens the way here, or shuts it when this player holds it open already. */
    static Outpour touch(ServerPlayer player, BlockPos pos) {
        var tablet = rimAt(player.serverLevel(), pos);
        if (tablet == null || !player.canInteractWithBlock(pos, 0)) return null;
        var mine = POURING.stream().filter(one -> one.owner == player).findFirst();
        if (mine.isPresent()) {
            end(mine.get());
            return null;
        }
        if (POURING.stream().anyMatch(one -> one.tablet == tablet) || !SpellSecurityPolicy.canModifyBlock(player, tablet.getBlockPos(), tablet.getBlockState())) return null;
        var way = jet(player, tablet);
        if (way == null) {
            refuse(player, "no_jet");
            return null;
        }
        if (!ManaFountains.room(player)) {
            refuse(player, "full");
            return null;
        }
        var linework = Vm2CircleCompiler.compile(tablet.inscription(), CircleAuthoringService.vmContext(player, Vec3.atCenterOf(tablet.getBlockPos()))).linework();
        var outpour = new Outpour(player, tablet, tablet.shape(), pos.immutable(), way, linework.escaping());
        POURING.add(outpour);
        return outpour;
    }

    private static void end(Outpour outpour) {
        POURING.remove(outpour);
        if (!outpour.tablet.isRemoved()) tell(outpour.world, outpour.tablet, 0, outpour.channel);
    }

    static void cancel(UUID owner) { List.copyOf(POURING).stream().filter(one -> one.owner.getUUID().equals(owner)).forEach(GreatCarvings::end); }

    static void tick(MinecraftServer server) {
        for (var one : List.copyOf(POURING)) if (!one.act()) end(one);
        if (server.getTickCount() % CarvingPayload.REFRESH != 0) return;
        LOADED.removeIf(one -> one.isRemoved() || !(one.getLevel() instanceof ServerLevel));
        for (var one : LOADED) if (POURING.stream().noneMatch(pour -> pour.tablet == one)) tell((ServerLevel) one.getLevel(), one, 0, ManaAffinity.ARCANE);
    }

    // Telling.

    private static void tell(ServerLevel world, SpellTabletBlockEntity tablet, float flow, ManaAffinity channel) {
        var circle = tablet.inscription();
        if (circle == null) return;
        var middle = Vec3.atBottomCenterOf(tablet.getBlockPos()).add(0, .02, 0);
        var payload = new CarvingPayload(SpellVisualManager.describe(tablet.pageId(), circle, List.of(), flow, middle, new Vec3(1, 0, 0), new Vec3(0, 0, -1), 0),
                vectorregnum.core.presentation.PresentationElement.valueOf(channel.name()), (float) (tablet.carvedSize() / SpellVisualManager.radius(0, circle)), flow, tablet.isRemoved() ? 0 : 3 * CarvingPayload.REFRESH);
        for (var viewer : world.players())
            if (viewer.position().closerThan(middle, TOLD) && SpellCasters.receives(viewer, CarvingPayload.TYPE)) PacketDistributor.sendToPlayer(viewer, payload);
    }

    // The same on both sides, so that no other use of the thing in hand follows.
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void use(PlayerInteractEvent.RightClickBlock event) {
        var player = event.getEntity();
        if (player.isSpectator() || player.isSecondaryUseActive() || event.getItemStack().getItem() instanceof BlockItem) return;
        if (!(event.getLevel() instanceof ServerLevel world ? rimAt(world, event.getPos()) != null : CarvingPayload.Near.rimAt(event.getLevel(), event.getPos()))) return;
        if (event.getHand() == InteractionHand.MAIN_HAND && player instanceof ServerPlayer mage) touch(mage, event.getPos());
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        POURING.clear();
        LOADED.clear();
    }
}
