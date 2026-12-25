package vectorregnum.neoforge;

import net.minecraft.sounds.SoundSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.presentation.PresentationParticleStyle;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.neoforge.presentation.SpellLinkPayload;
import vectorregnum.neoforge.presentation.ServerTraces;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DiodeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import vectorregnum.core.physics.Circuit;
import vectorregnum.core.physics.Conductance;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.HeatEngine;
import vectorregnum.core.physics.Strike;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;

/**
 * A discharge in the world. It runs from one block through everything connected that conducts, down to the ground. Blocks
 * keep what they take as heat, bodies are harmed by it, and redstone turns it into a signal. Spells and thunderstorms both
 * come through here.
 */
@EventBusSubscriber(modid = VectorRegnumMod.MOD_ID)
public final class ElectricCurrent {
    /** Bodies and signals of one discharge, and discharges in one server tick. What comes on top is not lost, it stays with the caller. */
    public static final int MAX_BODIES = 64, MAX_SIGNALS = 8, MAX_A_TICK = 16;
    /** Blocks that one discharge looks at for a way into the ground, a metal roof of 64 by 64. */
    static final int MAX_LOOKED = 4_096;
    /** Stretches that are drawn for one discharge, and the least mana that shows. */
    private static final int MAX_SHOWN = 12;
    private static final double SHOWN = 1;
    /** Less harm than this, in health, nobody feels. */
    private static final double FELT = .01;
    /** A body counts as standing on whatever is this close under its feet. */
    private static final double SOLE = .06;
    private static final double SEAM = 1e-3;
    private static final AABB WHOLE = new AABB(0, 0, 0, 1, 1, 1);
    private static final Map<Block, Conductance.Kind> KINDS = new ConcurrentHashMap<>();
    private static final Map<TagKey<Block>, Conductance.Kind> TAGS = tags();
    private static int countedTick = -1, counted;

    private ElectricCurrent() {}

    /**
     * Where all of one discharge went, in mana: {@code heat + carried + harm + signal + left == energy}.
     *
     * @param heat whole units that blocks took up
     * @param carried heat in water, which carries it off and never stores it
     * @param harm what bodies took, at {@link Strike#HEALTH} for a point
     * @param signal what redstone gives off again until its signals end
     * @param left what found no way or no room. The caller lets it go as loose mana
     * @param shares what each part took, bodies on it included
     */
    public record Flow(double energy, int heat, double carried, double harm, double signal, double left, Map<BlockPos, Double> shares) {
        static Flow none(double energy) { return new Flow(energy, 0, 0, 0, 0, energy, Map.of()); }
        public boolean flowed() { return !shares.isEmpty(); }
    }

    /**
     * @param used heat that left the block
     * @param burned the part of it that no engine can use. It ran down to the surroundings, as with a lift or a signal
     * @param flow what the work did as a current
     */
    public record Dynamo(int used, double burned, Flow flow) {}

    /** @param kept what stayed in the body that was struck @param flow what went on through what it stands in */
    public record Struck(double kept, Flow flow) {}

    /** Mana goes into a block as electric energy, one for one. */
    static Flow current(ServerPlayer caster, BlockPos focus, int mana) { return discharge(caster.serverLevel(), caster, focus, mana, Set.of()); }

    /**
     * Surplus heat of a block drives a current out of it. Without a way to the ground no heat is used. The caller has to wait
     * a tick when that heat only just arrived from another cast, see {@link ThermalStorage#arrivedNow}.
     */
    static Dynamo dynamo(ServerPlayer caster, BlockPos focus, int most) {
        var world = caster.serverLevel();
        var idle = new Dynamo(0, 0, Flow.none(0));
        if (most <= 0 || !loaded(world, focus)) return idle;
        var storage = ThermalStorage.get(world);
        var state = world.getBlockState(focus);
        var cell = storage.read(focus, state, world.getGameTime());
        int used = Math.min(most, cell.heat() - Energy.AMBIENT);
        if (used <= 0) return idle;
        var net = Net.around(world, caster, focus);
        if (net == null) return idle;
        double work = HeatEngine.work(cell.heat(), cell.heat() - used);
        storage.write(focus, state, cell.withHeat(cell.heat() - used), caster);
        return new Dynamo(used, used - work, net.run(work, Set.of()));
    }

    /** A bolt of a spell that ends on a block. */
    static Flow struck(ServerPlayer caster, BlockPos pos, double energy) { return discharge(caster.serverLevel(), caster, pos, energy, Set.of()); }

    /**
     * A bolt that ends on a body. Whoever stands in water or on metal is only the first part of the way, so the current
     * goes on into it. On anything that carries worse than wet earth all of it stays in the body, as {@link Strike} has it.
     * The caller still harms the body itself, by {@link Struck#kept}.
     */
    static Struck struck(ServerPlayer caster, LivingEntity body, double energy) {
        var world = caster.serverLevel();
        var whole = new Struck(energy, Flow.none(0));
        if (!(energy > 0)) return whole;
        var looked = new Net(world, caster);
        Part best = null;
        for (var pos : under(body)) {
            var part = looked.look(pos.immutable());
            if (part != null && part.touches(body) && (best == null || part.conductance > best.conductance)) best = part;
        }
        if (best == null || best.conductance <= Conductance.Kind.EARTH.at(Energy.AMBIENT, true)) return whole;
        var net = Net.around(world, caster, best.pos);
        if (net == null) return whole;
        double own = 1 / flesh(body), kept = energy * own / (own + net.solved.resistance());
        return new Struck(kept, net.run(energy - kept, Set.of(body)));
    }

    /**
     * @param caster whose permissions count, or null for a cause of nature
     * @param spared bodies that already had their part
     */
    static Flow discharge(ServerLevel world, ServerPlayer caster, BlockPos source, double energy, Set<? extends Entity> spared) {
        if (!(energy > 0) || !Double.isFinite(energy)) return Flow.none(0);
        var net = Net.around(world, caster, source);
        return net == null ? Flow.none(energy) : net.run(energy, spared);
    }

    @SubscribeEvent
    public static void tagsChanged(TagsUpdatedEvent event) { KINDS.clear(); }

    private static Map<TagKey<Block>, Conductance.Kind> tags() {
        var found = new LinkedHashMap<TagKey<Block>, Conductance.Kind>();
        for (var kind : Conductance.Kind.values()) found.put(TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(
                VectorRegnumMod.MOD_ID, "conducts/" + kind.name().toLowerCase(Locale.ROOT))), kind);
        return found;
    }

    /** What a block is made of says how it conducts, unless a tag knows better. */
    static Conductance.Kind kind(BlockState state) {
        return KINDS.computeIfAbsent(state.getBlock(), block -> {
            for (var entry : TAGS.entrySet()) if (block.defaultBlockState().is(entry.getKey())) return entry.getValue();
            return Conductance.Kind.of(ThermalStorage.material(block.defaultBlockState()));
        });
    }

    private static double flesh(LivingEntity body) { return Conductance.body(Math.max(.1, body.getBbWidth()), Math.max(.1, body.getBbHeight())); }

    private static boolean loaded(ServerLevel world, BlockPos pos) { return world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null; }

    private static AABB feet(LivingEntity body) { return body.getBoundingBox().expandTowards(0, -SOLE, 0); }

    private static Iterable<BlockPos> under(LivingEntity body) {
        var box = feet(body);
        return BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ));
    }

    private static boolean room(ServerLevel world) {
        int now = world.getServer().getTickCount();
        if (now != countedTick) counted = 0;
        countedTick = now;
        return counted++ < MAX_A_TICK;
    }

    /**
     * @param water how much of the conductance is water, which cannot get warm
     * @param shape where it meets its neighbours @param wetted where a body meets it
     */
    private record Part(BlockPos pos, Conductance.Kind kind, double conductance, double water, AABB shape, AABB wetted) {
        boolean touches(LivingEntity body) { return wetted.move(pos).intersects(feet(body)); }
        boolean meets(Part other, Direction way) {
            return shape.inflate(SEAM).intersects(other.shape.move(way.getStepX(), way.getStepY(), way.getStepZ()));
        }
        double resistance() { return 1 / (2 * conductance); }
    }

    /** @param from the part before it, or -1 */
    private record Way(double resistance, int order, Part part, int from) {}

    private record Touch(LivingEntity body, List<Integer> parts) {}

    /** The best connected parts around one block. */
    private static final class Net {
        final ServerLevel world;
        final ServerPlayer caster;
        final long now;
        final Map<BlockPos, Optional<Part>> looked = new HashMap<>();
        final List<Part> parts = new ArrayList<>();
        final Map<BlockPos, Integer> index = new HashMap<>();
        /** On the easiest way from the source, the part before each part. */
        final List<Integer> from = new ArrayList<>();
        Circuit.Result solved;

        Net(ServerLevel world, ServerPlayer caster) {
            this.world = world;
            this.caster = caster;
            this.now = world.getGameTime();
        }

        /** Null when nothing can flow from here. */
        static Net around(ServerLevel world, ServerPlayer caster, BlockPos source) {
            var net = new Net(world, caster);
            var first = net.look(source.immutable());
            if (first == null || !room(world)) return null;
            net.search(first);
            if (net.parts.isEmpty()) return null;
            net.solve();
            return net.solved.flows() ? net : null;
        }

        /** What conducts here, or null. A spell has no way through a block that its caster may not change. */
        Part look(BlockPos pos) { return looked.computeIfAbsent(pos, at -> Optional.ofNullable(read(at))).orElse(null); }

        private Part read(BlockPos pos) {
            if (world.isOutsideBuildHeight(pos) || !world.getWorldBorder().isWithinBounds(pos)) return null;
            var chunk = world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            if (chunk == null) return null;
            var state = chunk.getBlockState(pos);
            if (ManaGlowBlock.empty(state) || caster != null && !SpellSecurityPolicy.canModifyBlock(caster, pos, state)) return null;
            var fluid = state.getFluidState();
            double height = fluid.is(FluidTags.WATER) ? fluid.getHeight(world, pos) : 0, solid = 0;
            var kind = kind(state);
            var shape = state.getShape(world, pos);
            // Grass and flowers are only something to a current when a tag says so.
            boolean there = !shape.isEmpty() && (kind != Conductance.Kind.DRY || !state.getCollisionShape(world, pos).isEmpty());
            if (there) {
                double fills = Math.min(1, shape.toAabbs().stream().mapToDouble(box -> box.getXsize() * box.getYsize() * box.getZsize()).sum());
                boolean wet = world.isRainingAt(pos.above()) || chunk.getFluidState(pos.above()).is(FluidTags.WATER);
                solid = fills * kind.at(ThermalStorage.get(world).warmth(pos, state, now) * Energy.AMBIENT, wet);
            }
            double water = height * Conductance.WATER;
            if (solid + water <= 0) return null;
            // Water closes up to whatever lies on it.
            var met = height > 0 ? WHOLE : shape.bounds();
            var wetted = height > 0 ? new AABB(0, 0, 0, 1, height, 1) : met;
            return new Part(pos, solid > 0 ? kind : Conductance.Kind.NOTHING, solid + water, water, met, solid > 0 && height > 0 ? wetted.minmax(shape.bounds()) : wetted);
        }

        /** The easiest ways first, so that a limit only ever cuts off what matters least. */
        /**
         * The easiest parts first, until there are enough of them and one leads into the ground. Behind much metal that one
         * can lie far down the list. Then the way to it stays, and the hardest of the others go.
         */
        private void search(Part first) {
            var open = new PriorityQueue<Way>(Comparator.comparingDouble(Way::resistance).thenComparingInt(Way::order));
            var best = new HashMap<BlockPos, Double>();
            var found = new ArrayList<Way>();
            var places = new HashMap<BlockPos, Integer>();
            int order = 0, out = -1;
            open.add(new Way(0, order++, first, -1));
            while (!open.isEmpty() && found.size() < (out < 0 ? MAX_LOOKED : Circuit.MAX_PARTS)) {
                var way = open.remove();
                if (places.containsKey(way.part.pos)) continue;
                int at = found.size();
                places.put(way.part.pos, at);
                found.add(way);
                if (out < 0 && (way.part.kind.ground || way.part.water > 0)) out = at;
                for (var side : Direction.values()) {
                    var next = look(way.part.pos.relative(side));
                    if (next == null || places.containsKey(next.pos) || !way.part.meets(next, side)) continue;
                    double far = way.resistance + way.part.resistance() + next.resistance();
                    if (far >= best.getOrDefault(next.pos, Double.POSITIVE_INFINITY)) continue;
                    best.put(next.pos, far);
                    open.add(new Way(far, order++, next, at));
                }
            }
            if (out < 0) return;
            var kept = new java.util.BitSet();
            for (int at = out; at >= 0; at = found.get(at).from) kept.set(at);
            // A longer way than this carries nothing.
            if (kept.cardinality() > Circuit.MAX_PARTS) return;
            for (int at = 0, room = Circuit.MAX_PARTS - kept.cardinality(); at < found.size() && room > 0; at++) if (!kept.get(at)) { kept.set(at); room--; }
            for (int at = kept.nextSetBit(0); at >= 0; at = kept.nextSetBit(at + 1)) {
                var way = found.get(at);
                index.put(way.part.pos, parts.size());
                parts.add(way.part);
                from.add(way.from < 0 ? -1 : index.get(found.get(way.from).part.pos));
            }
        }

        private void solve() {
            int count = parts.size();
            var conductance = new double[count];
            var ground = new double[count];
            var links = new ArrayList<int[]>();
            for (int i = 0; i < count; i++) {
                var part = parts.get(i);
                conductance[i] = part.conductance;
                ground[i] = part.kind.ground ? Conductance.DEEP : 0;
                for (var side : Direction.values()) {
                    var pos = part.pos.relative(side);
                    var other = index.get(pos);
                    if (other != null) {
                        if (other > i && part.meets(parts.get(other), side)) links.add(new int[] {i, other});
                    } else if (part.water > 0 && ground[i] == 0 && goesOn(pos)) ground[i] = Conductance.SEA;
                }
            }
            solved = Circuit.solve(conductance, ground, links, 0);
        }

        /** Water out of reach, or out of the loaded world. */
        private boolean goesOn(BlockPos pos) {
            if (!loaded(world, pos)) return true;
            var part = look(pos);
            return part != null && part.water > 0;
        }

        Flow run(double energy, Set<? extends Entity> spared) {
            int count = parts.size();
            var rest = new double[count];
            var shares = new LinkedHashMap<BlockPos, Double>();
            for (int i = 0; i < count; i++) {
                rest[i] = energy * solved.shares()[i];
                if (rest[i] > 0) shares.put(parts.get(i).pos, rest[i]);
            }
            show(energy);
            double harm = harm(rest, spared), signal = signal(rest), carried = 0;
            for (int i = 0; i < count; i++) {
                var part = parts.get(i);
                double taken = rest[i] * part.water / part.conductance;
                carried += taken;
                rest[i] -= taken;
            }
            int heat = heat(rest);
            return new Flow(energy, heat, carried, harm, signal, Math.max(0, energy - heat - carried - harm - signal), java.util.Collections.unmodifiableMap(shares));
        }

        /**
         * Draws the way it took over the surface of what it ran through. Each stretch is as strong as the energy that it
         * carried on, and what is inside the ground stays hidden.
         */
        private void show(double energy) {
            int count = parts.size();
            var through = new double[count];
            for (int i = count - 1; i >= 0; i--) {
                through[i] += energy * solved.shares()[i];
                if (i > 0) through[from.get(i)] += through[i];
            }
            var next = new ArrayList<List<Integer>>();
            for (int i = 0; i < count; i++) next.add(new ArrayList<>());
            for (int i = 1; i < count; i++) if (through[i] >= SHOWN) next.get(from.get(i)).add(i);
            var open = new PriorityQueue<Integer>(Comparator.comparingDouble((Integer i) -> -through[i]).thenComparingInt(i -> i));
            open.add(0);
            for (int told = 0; !open.isEmpty() && told < MAX_SHOWN; ) {
                int at = open.remove();
                var start = surface(parts.get(at));
                var ends = new ArrayList<SpellLinkPayload.End>();
                for (int end : next.get(at)) {
                    float strength = Math.clamp(Strike.width(through[end]), 0, 1);
                    // A straight line is one stretch.
                    var step = parts.get(end).pos.subtract(parts.get(at).pos);
                    while (next.get(end).size() == 1 && parts.get(next.get(end).getFirst()).pos.subtract(parts.get(end).pos).equals(step)) end = next.get(end).getFirst();
                    open.add(end);
                    var there = surface(parts.get(end));
                    if (there != null && ends.size() < SpellLinkPayload.MAX_ENDS) ends.add(new SpellLinkPayload.End(SpellLinkPayload.NOBODY, there, strength));
                }
                if (start == null || ends.isEmpty()) continue;
                ServerTraces.current(world, start, ends);
                told++;
            }
            var source = parts.getFirst();
            var at = surface(source);
            if (at == null) at = Vec3.atCenterOf(source.pos);
            float strength = Math.clamp(Strike.width(energy), 0, 1);
            ServerTraces.burst(world, at, PresentationParticleStyle.SPARK, PresentationElement.LIGHTNING, .3F + .5F * strength, strength, 10);
            // A thunderbolt has a sound of its own.
            if (caster != null) world.playSound(null, at.x, at.y, at.z, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS, .5F * Strike.loudness(energy), 1.6F);
        }

        /** Just outside a free side of a part, or null when it is all covered. */
        private Vec3 surface(Part part) {
            var box = part.wetted.move(part.pos);
            var middle = box.getCenter();
            for (var side : new Direction[] {Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, Direction.DOWN}) {
                var beside = part.pos.relative(side);
                if (!loaded(world, beside) || world.getBlockState(beside).isSolidRender(world, beside)) continue;
                if (part.water > 0 && side != Direction.UP) continue;
                if (part.water > 0 && world.getFluidState(beside).is(FluidTags.WATER)) continue;
                return middle.add(side.getStepX() * (box.getXsize() / 2 + .04), side.getStepY() * (box.getYsize() / 2 + .04), side.getStepZ() * (box.getZsize() / 2 + .04));
            }
            return null;
        }

        private double harm(double[] rest, Set<? extends Entity> spared) {
            var touched = touched(spared);
            var on = new HashMap<Integer, List<Integer>>();
            for (int i = 0; i < touched.size(); i++) for (int part : touched.get(i).parts) on.computeIfAbsent(part, key -> new ArrayList<>()).add(i);
            var taken = new double[touched.size()][];
            for (int i = 0; i < taken.length; i++) taken[i] = new double[touched.get(i).parts.size()];
            on.forEach((part, bodies) -> {
                var each = Conductance.taken(parts.get(part).conductance, bodies.stream().mapToDouble(i -> flesh(touched.get(i).body)).toArray());
                for (int i = 0; i < each.length; i++) taken[bodies.get(i)][touched.get(bodies.get(i)).parts.indexOf(part)] = each[i] * rest[part];
            });
            double harm = 0;
            for (int i = 0; i < taken.length; i++) {
                double all = java.util.Arrays.stream(taken[i]).sum();
                var body = touched.get(i).body;
                if (all < FELT * Strike.HEALTH || !body.isAlive()) continue;
                // As with every strike, the pause after another one does not swallow what was paid for.
                int pause = body.invulnerableTime;
                body.invulnerableTime = 0;
                if (!body.hurt(world.damageSources().magic(), (float) (all / Strike.HEALTH))) {
                    body.invulnerableTime = pause;
                    continue;
                }
                harm += all;
                for (int k = 0; k < taken[i].length; k++) rest[touched.get(i).parts.get(k)] -= taken[i][k];
            }
            return harm;
        }

        private List<Touch> touched(Set<? extends Entity> spared) {
            AABB all = null;
            for (var part : parts) {
                var box = part.wetted.move(part.pos);
                all = all == null ? box : all.minmax(box);
            }
            var found = new ArrayList<LivingEntity>();
            world.getEntities(EntityTypeTest.forClass(LivingEntity.class), all.inflate(2 * SOLE),
                    body -> body.isAlive() && !body.isSpectator() && !spared.contains(body)
                            && (caster == null || SpellSecurityPolicy.canAffectEntity(caster, body)) && !touching(body).isEmpty(), found, MAX_BODIES);
            return found.stream().map(body -> new Touch(body, touching(body))).toList();
        }

        private List<Integer> touching(LivingEntity body) {
            var touched = new ArrayList<Integer>();
            for (var pos : under(body)) {
                var part = index.get(pos);
                if (part != null && parts.get(part).touches(body)) touched.add(part);
            }
            return touched;
        }

        /** The parts with the most energy first. One that already gets a signal has no use for another. */
        private double signal(double[] rest) {
            double given = 0;
            int left = MAX_SIGNALS;
            var strongest = IntStream.range(0, rest.length).filter(i -> parts.get(i).kind == Conductance.Kind.REDSTONE).boxed()
                    .sorted(Comparator.comparingDouble((Integer i) -> -rest[i]).thenComparingInt(i -> i)).toList();
            for (int i : strongest) {
                int strength = (int) Math.min(15, rest[i] / Energy.signal(1, OracleSignalBlock.LIFETIME_TICKS) + 1e-9);
                if (strength == 0 || left == 0) break;
                var pos = parts.get(i).pos;
                var state = world.getBlockState(pos);
                if (world.hasNeighborSignal(pos) || state.getOptionalValue(BlockStateProperties.POWER).orElse(0) > 0) continue;
                if (!light(pos, state, strength)) continue;
                double used = Energy.signal(strength, OracleSignalBlock.LIFETIME_TICKS);
                rest[i] -= used;
                given += used;
                left--;
            }
            return given;
        }

        /** The same source of a signal as a pulse has, in free air beside the part. Its own saved tick takes it away again. */
        private boolean light(BlockPos part, BlockState state, int strength) {
            var signal = TemporarySpellContent.oracleSignal();
            var sides = state.getBlock() instanceof DiodeBlock ? List.of(state.getValue(BlockStateProperties.HORIZONTAL_FACING))
                    : List.of(Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, Direction.DOWN);
            for (var side : sides) {
                var pos = part.relative(side);
                if (!loaded(world, pos) || world.isOutsideBuildHeight(pos) || !world.getWorldBorder().isWithinBounds(pos)) continue;
                var there = world.getBlockState(pos);
                if (!ManaGlowBlock.empty(there) || caster != null && !SpellSecurityPolicy.canModifyBlock(caster, pos, there)
                        || world.getBlockTicks().hasScheduledTick(pos, signal)
                        || !world.getEntities((Entity) null, new AABB(pos)).isEmpty()) continue;
                if (world.setBlock(pos, signal.defaultBlockState().setValue(OracleSignalBlock.POWER, strength), Block.UPDATE_ALL)) return true;
            }
            return false;
        }

        /** Whole units, the largest remainders first. What is less than one unit in all, or finds a block full, is left. */
        private int heat(double[] rest) {
            var storage = ThermalStorage.get(world);
            double all = 0;
            var units = new int[rest.length];
            int whole = 0;
            for (int i = 0; i < rest.length; i++) {
                all += Math.max(0, rest[i]);
                whole += units[i] = (int) Math.max(0, rest[i]);
            }
            int missing = (int) (all + 1e-9) - whole;
            IntStream.range(0, rest.length).filter(i -> rest[i] > units[i]).boxed()
                    .sorted(Comparator.comparingDouble((Integer i) -> units[i] - rest[i]).thenComparingInt(i -> i)).limit(Math.max(0, missing)).forEach(i -> units[i]++);
            var warmed = new java.util.HashSet<BlockPos>();
            for (int i = 0; i < units.length; i++) if (units[i] > 0) warmed.add(parts.get(i).pos);
            if (caster != null && !storage.room(warmed, now)) return 0;
            int taken = 0;
            for (int i = 0; i < units.length; i++) if (units[i] > 0) taken += warm(storage, parts.get(i).pos, units[i]);
            return taken;
        }

        /** A spell's heat belongs to its caster and may spread and react. A thunderstorm's only fades. */
        private int warm(ThermalStorage storage, BlockPos pos, int units) {
            if (caster == null) return storage.warm(world, pos, units);
            var state = world.getBlockState(pos);
            if (ManaGlowBlock.empty(state)) return 0;
            var cell = storage.read(pos, state, now);
            int fits = Math.min(units, Energy.CAPACITY - cell.heat());
            if (fits > 0) storage.write(pos, state, cell.withHeat(cell.heat() + fits), caster);
            return Math.max(0, fits);
        }
    }
}
