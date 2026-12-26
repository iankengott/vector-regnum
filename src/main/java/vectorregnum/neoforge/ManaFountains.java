package vectorregnum.neoforge;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import vectorregnum.core.Element;
import vectorregnum.core.physics.LooseManaPockets;
import vectorregnum.core.physics.ManaCascade;
import vectorregnum.core.physics.ManaDrag;
import vectorregnum.core.physics.ManaFountain;
import vectorregnum.core.physics.ManaLight;
import vectorregnum.core.physics.Motion;
import vectorregnum.core.physics.Strike;
import vectorregnum.core.vm2.Vector3;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;
import vectorregnum.neoforge.presentation.FountainPayload;
import vectorregnum.neoforge.presentation.ServerTraces;

/**
 * Bare mana on its way through the world, see {@link ManaFountain}. It drags along whatever stands in it, warms what its
 * light falls on, throws bolts and bends space, each as far as the mana there is dense enough for it. Everything it does is
 * paid from what was poured in, and what is left where it comes apart is loose mana.
 */
@EventBusSubscriber(modid = VectorRegnumMod.MOD_ID)
public final class ManaFountains {
    static final int MAX_PER_OWNER = 2, MAX_PER_WORLD = 8;
    /** Radius of a page as it hangs in the air, and what passes the rim of a small one in a tick. */
    static final double PAGE = 2.6;
    private static final double PASSES = vectorregnum.core.casting.RimCapacity.perTick(8);
    private static final int MAX_BODIES = 768;
    private static final double TOLD = 160;
    /** Charge that breaks through the air, a quarter of an ordinary thunderbolt, and how far it looks for a way. */
    private static final double BOLT = 115.2;
    private static final int BOLTS = 2, WAYS = 6;
    private static final double SPARK_REACH = 20;
    /** Blocks around it that its light is followed to in one tick. */
    private static final int RAYS = 24;
    private static final double LIT = 24;
    /** Every how many layers one lights up the world, and how far up. */
    private static final int LAMPS = 4, LAMPS_UP = 48;
    /** Ticks for which heat in a body adds up before it hurts, as with burning. */
    private static final int HURTS = 5;
    private static final List<Fountain> ACTIVE = new ArrayList<>();

    private ManaFountains() {}

    /** Where all of the mana went, for whoever checks the sum. */
    public static final class Books {
        double poured, motion, bodies, ground, gone, bolts, space, loose;
        double spent() { return motion + bodies + ground + gone + bolts + space + loose; }
    }

    static final class Fountain {
        final long id = ServerTraces.nextInstanceId();
        final ServerPlayer owner;
        final ServerLevel world;
        final Vec3 base, way, right, ahead;
        final ManaFountain flow;
        final Books books = new Books();
        private final Map<Entity, Double> heat = new HashMap<>();
        private final Map<BlockPos, Integer> lamps = new HashMap<>();
        private final List<FountainPayload.Bolt> bolts = new ArrayList<>();
        private double poured, waiting, purity = 1, charge, bent;
        private SpellWell well;
        private vectorregnum.core.presentation.PresentationElement element = vectorregnum.core.presentation.PresentationElement.ARCANE;
        private int age;
        private boolean over;

        Fountain(ServerPlayer owner, Vec3 base, Vec3 way, double rim) {
            this.owner = owner;
            world = owner.serverLevel();
            this.base = base;
            this.way = way.normalize();
            right = (Math.abs(this.way.y) > .9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).cross(this.way).normalize();
            ahead = this.way.cross(right);
            flow = new ManaFountain(rim);
        }

        /** More mana for the next tick. */
        void pour(double mana, double pure) {
            if (mana <= 0) return;
            purity = (purity * poured + pure * mana) / (poured + mana);
            poured += mana;
            books.poured += mana;
        }

        void comes(vectorregnum.neoforge.progression.ManaAffinity channel) { element = vectorregnum.core.presentation.PresentationElement.valueOf(channel.name()); }

        Vec3 at(double layer) { return base.add(way.scale(layer)); }

        double held() { return flow.total() + poured + waiting + charge + bent + heat.values().stream().mapToDouble(Double::doubleValue).sum(); }

        /** Layers up to the first block that is in the way. */
        private int open() {
            int most = Math.min(ManaFountain.LAYERS, flow.height() + 2);
            for (int i = 0; i < most; i++) {
                var pos = BlockPos.containing(at(i + .5));
                if (world.isOutsideBuildHeight(pos)) continue;
                if (!world.isLoaded(pos)) return Math.max(1, i);
                if (i > 0 && CarvedShape.solid(world.getBlockState(pos), world, pos)) return i;
            }
            return ManaFountain.LAYERS;
        }

        boolean act() {
            if (!world.tickRateManager().runsNormally()) return true;
            if (!SpellCasters.isCurrent(owner) || owner.serverLevel() != world || !world.isLoaded(BlockPos.containing(base))) return false;
            double now = Math.min(PASSES, waiting);
            waiting -= now;
            poured += now;
            var tick = flow.tick(poured, purity, open());
            poured = 0;
            purity = 1;
            if (tick.left() > 0) spill(at(tick.top() + .5), tick.left());
            books.gone += tick.cooled();
            double[] glow = new double[ManaFountain.LAYERS];
            for (int i = 0; i < glow.length; i++) glow[i] = tick.lost()[i].light() + tick.lost()[i].heat();
            bodies(glow);
            shine(glow);
            discharge(tick);
            bend(tick);
            if (age % ManaGlowBlock.CHECK_TICKS == 0) light(tick);
            if (age % FountainPayload.REFRESH == 0) tell();
            age++;
            return !flow.isEmpty() || waiting > 0;
        }

        private void spill(Vec3 at, double mana) {
            books.loose += mana;
            LooseMana.get(world).letGo(owner, at, mana);
        }

        /** Whatever stands in it is dragged along, and takes up the light and heat that the mana gives off inside it. */
        private void bodies(double[] glow) {
            int high = flow.height();
            if (high == 0) return;
            var reach = new AABB(base, at(high)).inflate(flow.rim() + 1);
            var found = world.getEntities((Entity) null, reach, this::moves);
            for (int i = 0; i < found.size() && i < MAX_BODIES; i++) body(found.get(i), glow, high);
            if (age % HURTS == 0) hurt();
        }

        private boolean moves(Entity body) {
            return body.isAlive() && !body.isPassenger() && !body.isSpectator() && !body.noPhysics
                    && !(body instanceof Player player && player.getAbilities().flying)
                    && !(body instanceof net.minecraft.world.entity.decoration.HangingEntity)
                    && (body instanceof FallingBlockEntity || body.getSelfAndPassengers().allMatch(one -> SpellSecurityPolicy.canAffectEntity(owner, one, Double.MAX_VALUE)));
        }

        private void body(Entity body, double[] glow, int high) {
            var box = body.getBoundingBox();
            var middle = box.getCenter().subtract(base);
            double along = middle.dot(way), wide = Math.max(.1, body.getBbWidth()), tall = Math.max(.1, body.getBbHeight());
            // How far it reaches along the flow, and how wide it is across.
            double half = (Math.abs(way.y) * tall + (1 - Math.abs(way.y)) * wide) / 2;
            var off = middle.subtract(way.scale(along));
            double far = off.length(), taken = 0, grip = 0, inward = 0, spin = 0;
            for (int i = Math.max(0, (int) Math.floor(along - half)); i < Math.min(high, Math.ceil(along + half)); i++) {
                double r = flow.radius(i), inside = Math.clamp((r + wide / 2 - far) / wide, 0, 1);
                double share = inside * (Math.min(i + 1, along + half) - Math.max(i, along - half));
                if (share <= 0) continue;
                double here = flow.density(i) * share;
                grip += here;
                inward += here * flow.closing(i) * Math.min(1, far / r);
                spin += here * flow.spin(i) * Math.min(1, far / r);
                // As much as crosses the part of the layer that it takes up.
                double heat = glow[i] * Math.min(1, wide * wide / (Math.PI * r * r)) * share;
                glow[i] -= heat;
                taken += heat;
            }
            if (taken > 0) {
                if (body instanceof LivingEntity) heat.merge(body, taken, Double::sum);
                else books.gone += taken;
            }
            if (grip <= 0) return;
            var out = far < 1e-6 ? Vec3.ZERO : off.scale(1 / far);
            var stream = way.scale(ManaFountain.SPEED).subtract(out.scale(inward / grip)).add(way.cross(out).scale(spin / grip));
            var before = BodyMotion.of(body);
            if (body.onGround() && before.y < 0) before = new Vec3(before.x, 0, before.z);
            // The mass behind each bit of its surface grows with its height, see ManaDrag.
            var change = stream.subtract(before).scale(Math.min(1, ManaDrag.GRIP * grip / (tall * tall)));
            if (change.length() < ManaDrag.STILL) return;
            var after = before.add(change);
            if (after.length() > Motion.SPEED_LIMIT) return;
            double work = ManaDrag.work(vector(before), vector(after), wide, tall);
            int layer = Math.clamp((int) along, 0, high - 1);
            if (work > 0) {
                double paid = flow.work(layer, work);
                if (paid < work - 1e-9) {
                    // Not enough mana there for all of it. The same way, but with less speed.
                    double part = paid / work;
                    after = before.add(change.scale(part));
                }
                books.motion += paid;
            } else if (work < 0) {
                flow.give(layer, -work);
                books.motion += work;
            }
            BodyMotion.add(body, after.subtract(before));
            body.hasImpulse = true;
            body.resetFallDistance();
            if (body instanceof FallingBlockEntity block) block.time = 1;
            if (body instanceof ServerPlayer player) player.connection.clientIsFloating = false;
        }

        private void hurt() {
            var all = List.copyOf(heat.entrySet());
            heat.clear();
            for (var one : all) {
                double energy = one.getValue();
                books.bodies += energy;
                if (!(one.getKey() instanceof LivingEntity body) || !body.isAlive()) continue;
                double harm = body instanceof ServerPlayer player ? energy - BodyHeat.take(player, energy) : energy;
                if (harm > 0) SpellStrikes.deliver(owner, body, Element.LIGHT, new Strike.Hit(harm, 0, 0, 0, 0), Vec3.ZERO);
            }
        }

        /** Light and heat go out to all sides. The ground they fall on takes up as much as its color lets it. */
        private void shine(double[] glow) {
            double all = 0, high = 0;
            for (int i = 0; i < glow.length; i++) {
                all += glow[i];
                high += glow[i] * (i + .5);
            }
            if (all <= 0) return;
            var from = at(high / all);
            double kept = 0, least = flow.radius(Math.max(0, flow.height() - 1)), area = Math.PI * (LIT * LIT - least * least);
            for (int n = 0; n < RAYS && area > 0; n++) {
                double r = Math.sqrt(least * least + world.random.nextDouble() * (LIT * LIT - least * least)), turn = world.random.nextDouble() * 2 * Math.PI;
                int x = (int) Math.floor(base.x + r * Math.cos(turn)), z = (int) Math.floor(base.z + r * Math.sin(turn));
                if (!world.hasChunk(x >> 4, z >> 4)) continue;
                var pos = new BlockPos(x, world.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z);
                var to = from.subtract(Vec3.atCenterOf(pos).add(0, .5, 0));
                double far2 = Math.max(1, to.lengthSqr()), falls = Math.max(0, to.y) / Math.sqrt(far2);
                // This block stands for all that no ray went to.
                double units = all * falls / (4 * Math.PI * far2) * area / RAYS;
                int whole = (int) Math.floor(units + world.random.nextDouble());
                if (whole > 0) kept += ThermalStorage.get(world).warm(world, pos, OpticalWorld.absorbed(whole, world, pos, world.getBlockState(pos)));
            }
            books.ground += kept;
            books.gone += all - kept;
        }

        /** Charge gathers on the outside until it breaks through to whatever is easiest to reach. */
        private void discharge(ManaFountain.Tick tick) {
            charge += tick.charge();
            for (int n = 0; n < BOLTS && charge >= BOLT; n++) {
                double energy = charge / (BOLTS - n);
                charge -= energy;
                strike(energy);
            }
        }

        private record Way(double length, Vec3 from, Vec3 to, LivingEntity body, BlockPos ground) {}

        private Way way(Vec3 to, LivingEntity body, BlockPos ground) {
            int layer = Math.clamp((long) to.subtract(base).dot(way), 0, Math.max(0, flow.height() - 1));
            // It leaves above the place it goes to, where the charge had more room to gather.
            layer = Math.min(Math.max(0, flow.height() - 1), layer + 4 + world.random.nextInt(8));
            var axis = at(layer + .5);
            var out = to.subtract(axis);
            var side = out.subtract(way.scale(out.dot(way)));
            var from = side.lengthSqr() < 1e-6 ? axis : axis.add(side.normalize().scale(Math.min(side.length(), flow.radius(layer))));
            return new Way(from.distanceTo(to) * (.6 + .8 * world.random.nextDouble()), from, to, body, ground);
        }

        private void strike(double energy) {
            var ways = new ArrayList<Way>();
            for (int i = 0; i < WAYS; i++) {
                double r = SPARK_REACH * Math.sqrt(world.random.nextDouble()), turn = world.random.nextDouble() * 2 * Math.PI;
                int x = (int) Math.floor(base.x + r * Math.cos(turn)), z = (int) Math.floor(base.z + r * Math.sin(turn));
                if (!world.hasChunk(x >> 4, z >> 4)) continue;
                int y = world.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
                ways.add(way(new Vec3(x + .5, y, z + .5), null, new BlockPos(x, y - 1, z)));
            }
            for (var body : world.getEntitiesOfClass(LivingEntity.class, new AABB(base, at(flow.height())).inflate(SPARK_REACH), this::moves))
                ways.add(way(body.getBoundingBox().getCenter().add(0, body.getBbHeight() * .4, 0), body, null));
            var best = ways.stream().min(java.util.Comparator.comparingDouble(Way::length)).orElse(null);
            if (best == null) {
                spill(at(0), energy);
                return;
            }
            double left;
            if (best.body != null) {
                var on = ElectricCurrent.struck(owner, best.body, energy);
                left = on.flow().left();
                SpellStrikes.deliver(owner, best.body, Element.LIGHTNING, new Strike.Hit(on.kept(), 0, 0, 0, 0), Vec3.ZERO);
            } else left = ElectricCurrent.struck(owner, best.ground, energy).left();
            books.bolts += energy - left;
            if (left > 0) spill(best.to, left);
            if (bolts.size() < FountainPayload.MAX_BOLTS) bolts.add(new FountainPayload.Bolt(best.from, best.to, (float) energy));
        }

        /** The densest part bends space around itself. All that goes into it is one well, which the mana keeps feeding. */
        private void bend(ManaFountain.Tick tick) {
            bent += tick.space();
            long whole = (long) (bent * LooseManaPockets.QUANTA_PER_MANA);
            if (whole <= 0) return;
            double all = 0, high = 0;
            for (int i = 0; i < ManaFountain.LAYERS; i++) {
                double space = tick.lost()[i].space();
                all += space;
                high += space * (i + .5);
            }
            // Below this a well does not even reach a block.
            if (well == null && bent < 1 || all <= 0 && well == null) return;
            var next = SpellWell.feed(well, owner, well == null ? at(high / all) : well.centre, whole);
            if (next == null) return;
            well = next;
            double given = LooseManaPockets.mana(whole);
            bent -= given;
            books.space += given;
        }

        private void light(ManaFountain.Tick tick) {
            lamps.clear();
            for (int i = 1; i < Math.min(LAMPS_UP, flow.height()); i += LAMPS) {
                double light = 0;
                for (int k = i; k < i + LAMPS && k < ManaFountain.LAYERS; k++) light += tick.lost()[k].light() * 20;
                int level = ManaLight.level(light);
                var pos = BlockPos.containing(at(i + .5));
                if (level == 0 || !world.isLoaded(pos) || !ManaGlowBlock.empty(world.getBlockState(pos))) continue;
                lamps.put(pos, level);
                if (world.getBlockState(pos).isAir()) world.setBlock(pos, TemporarySpellContent.MANA_GLOW.get().defaultBlockState()
                        .setValue(ManaGlowBlock.LEVEL, level), net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
            }
        }

        private void tell() {
            int high = flow.height(), step = FountainPayload.LAYERS, many = Math.min(FountainPayload.MAX_SAMPLES, (high + step - 1) / step);
            float[] wide = new float[many], dense = new float[many];
            for (int i = 0; i < many; i++) {
                int layer = Math.min(ManaFountain.LAYERS - 1, i * step);
                wide[i] = (float) flow.radius(layer);
                dense[i] = (float) flow.density(layer);
            }
            var payload = new FountainPayload(id, element, base, way, (float) flow.rim(), wide, dense, List.copyOf(bolts), over ? 0 : 3 * FountainPayload.REFRESH);
            bolts.clear();
            for (var viewer : world.players())
                if (viewer.position().closerThan(base, TOLD) && SpellCasters.receives(viewer, FountainPayload.TYPE)) PacketDistributor.sendToPlayer(viewer, payload);
        }

        private void close() {
            if (over) return;
            over = true;
            hurt();
            spill(at(Math.max(0, flow.height() / 2)), flow.total() + poured + waiting + charge + bent);
            poured = waiting = charge = bent = 0;
            tell();
        }
    }

    private static Vector3 vector(Vec3 v) { return new Vector3(v.x, v.y, v.z); }

    static boolean room(ServerPlayer owner) {
        return ACTIVE.stream().filter(one -> one.world == owner.serverLevel()).count() < MAX_PER_WORLD
                && ACTIVE.stream().filter(one -> one.owner.getUUID().equals(owner.getUUID())).count() < MAX_PER_OWNER;
    }

    /** A new flow from here, or null when there are too many. The caller pours mana into it. */
    static Fountain open(ServerPlayer owner, Vec3 base, Vec3 way, double rim) {
        if (!room(owner)) return null;
        var fountain = new Fountain(owner, base, way, rim);
        ACTIVE.add(fountain);
        return fountain;
    }

    static boolean runs(Fountain fountain) { return fountain != null && ACTIVE.contains(fountain); }

    /** One paid burst, as an ordinary circle sends it. */
    static boolean send(ServerPlayer owner, Vec3 base, Vec3 way, double rim, double mana) {
        var fountain = open(owner, base, way, rim);
        if (fountain == null) return false;
        fountain.waiting = mana;
        fountain.comes(ManaData.channelAffinity(owner));
        fountain.books.poured = mana;
        return true;
    }

    /** Light of the mana that passes a block. */
    static int glow(ServerLevel world, BlockPos pos) {
        int most = 0;
        for (var one : ACTIVE) if (one.world == world) most = Math.max(most, one.lamps.getOrDefault(pos, 0));
        return most;
    }

    /** Mana on its way in a world. */
    static double held(ServerLevel world) { return ACTIVE.stream().filter(one -> one.world == world).mapToDouble(Fountain::held).sum(); }

    private static void endIf(Predicate<Fountain> end) {
        var ended = new ArrayList<Fountain>();
        ACTIVE.removeIf(one -> end.test(one) && ended.add(one));
        ended.forEach(Fountain::close);
    }

    static void cancel(UUID owner) { endIf(one -> one.owner.getUUID().equals(owner)); }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        GreatCarvings.tick(event.getServer());
        if (!ACTIVE.isEmpty()) endIf(one -> !one.act());
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event) { endIf(one -> true); }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) { ACTIVE.clear(); }
}
