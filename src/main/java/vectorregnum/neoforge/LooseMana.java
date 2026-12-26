package vectorregnum.neoforge;

import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import vectorregnum.core.physics.AmbientManaField;
import vectorregnum.core.physics.FineMana;
import vectorregnum.core.physics.LooseManaPockets;
import vectorregnum.core.physics.LooseManaPockets.Cell;
import vectorregnum.core.physics.HeatBand;
import vectorregnum.core.physics.ManaDrag;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.core.presentation.PresentationParticleStyle;
import vectorregnum.core.vm2.Vector3;
import vectorregnum.neoforge.presentation.ServerTraces;
import vectorregnum.neoforge.presentation.WorldSignPayload;
import vectorregnum.neoforge.progression.ManaThreadItem;

/**
 * Mana spilled into one dimension by draws and jumps. It raises the local ambient density until
 * somebody crouches there to gather it. This is separate from the procedural natural background,
 * which has no stock and cannot be drawn.
 */
public final class LooseMana extends SavedData {
    private static final String FILE = "vector_regnum_loose_mana";
    private static final SavedData.Factory<LooseMana> FACTORY = new SavedData.Factory<>(LooseMana::new, LooseMana::load);
    private static final int SPREAD_INTERVAL = ManaGround.TICKS;
    private static final int GATHER_INTERVAL = 10;
    /** A crouching player takes an eighth of the cube's stock at a time, and at least one mana. */
    private static final int GATHER_DIVISOR = 8;
    /** Stock that fills half of the density left above the natural background. */
    private static final double HALF_DENSITY = 400.0 * LooseManaPockets.QUANTA_PER_MANA;
    private static final int TRAIL_POINTS = 8;
    /** Bodies that moving mana may carry in one tick. */
    private static final int MAX_CARRIED = 256;
    /** Cubes along each side of the regions that are searched for them. */
    private static final int REGION = 4;
    /** Leaking walls shown at once. */
    private static final int MAX_SEEPS = 8;
    /** Blocks one field may cool in a second, the ones in the fastest mana first. */
    private static final int MAX_SWEPT = 1024;
    /** An evenly filled cube with less than this loses under a quantum between two looks. */
    private static final double DULL = 325;
    /** Mana in one block that string can draw on. */
    private static final double FOCUSED = 2;
    private static final int CUBE_BLOCKS = LooseManaPockets.CELL_BLOCKS * LooseManaPockets.CELL_BLOCKS * LooseManaPockets.CELL_BLOCKS;

    private final LooseManaPockets pockets = new LooseManaPockets();
    private final ManaGround ground = new ManaGround();
    /** One-block detail where a paid force moves loose mana. It is not saved; the cubes hold the account. */
    private final FineMana detail = new FineMana();
    private LooseManaPockets.Medium medium;
    private boolean held;
    /** Ticks by which this dimension's second is moved, so that they do not all fall on one tick. */
    private int offset = -1;
    private java.util.List<FineMana.Seep> seeping = java.util.List.of();
    /** Where mana is dense enough to shine now, and how brightly. */
    private final java.util.Map<BlockPos, Integer> glows = new java.util.HashMap<>();
    private double burned;
    private double ranOff;
    private final java.util.Set<java.util.UUID> caughtForTesting = new java.util.HashSet<>();
    /** Work done on bodies that is still less than one quantum. */
    private double carriedWork;
    /** Heat that each field's mana has picked up and not yet let go. */
    private final java.util.Map<MotionCast.ManaForce, Integer> swept = new java.util.IdentityHashMap<>();
    /** The tick of the second, 11 to 20, in which each field sweeps heat along. */
    private final java.util.Map<MotionCast.ManaForce, Integer> turns = new java.util.IdentityHashMap<>();
    /** Light taken up since mana last shone, by cube. */
    private final java.util.Map<LooseManaPockets.Cell, Integer> lit = new java.util.HashMap<>();
    private long shaded;
    /** Net mana that stores have let out since the server started. */
    private double leaked;
    /** Mana that natural crystals here have ever taken in from the ley. The ley is the world's own source. */
    private double fromLey;
    private double shone, shoneFromBodies;
    /** The same by cube since the server started, for checks of one place while others burn too. */
    private final java.util.Map<Cell, Double> burnedIn = new java.util.HashMap<>();
    private long heated;

    public static LooseMana get(ServerLevel world) {
        return world.getDataStorage().computeIfAbsent(FACTORY, FILE);
    }

    /** All loose mana in this dimension. */
    public double total() { return LooseManaPockets.mana(pockets.total()); }
    public double at(Vec3 point) { return LooseManaPockets.mana(pockets.at(cell(point))); }

    public void spill(Vec3 point, double mana) {
        long quanta = LooseManaPockets.quanta(mana);
        if (quanta == 0) return;
        pockets.add(cell(point), quanta);
        setDirty();
    }

    /** How full the surroundings are, from 0 to 1. Only loose stock counts, not the natural background. */
    public double potential(Vec3 point) { return share(point); }

    /** Mana in one block. Without one-block detail the cube's stock counts as evenly spread. */
    public double inBlock(BlockPos pos) {
        double fine = detail.at(pos.getX(), pos.getY(), pos.getZ());
        return Double.isNaN(fine) ? at(Vec3.atCenterOf(pos)) / CUBE_BLOCKS : fine;
    }

    /** Removes mana the caller has already seen with {@link #at}. */
    public void take(Vec3 point, double mana) {
        long quanta = LooseManaPockets.quanta(mana);
        if (pockets.at(cell(point)) < quanta) throw new IllegalArgumentException("Not enough loose mana here");
        pockets.take(cell(point), quanta);
        setDirty();
    }

    /**
     * Account for everything a source gave up that its drawer did not receive. Mana spread too thin
     * to catch stays along the path. Mana lost to a mismatched channel heats the source. Anything
     * the drawer had no room for spills where they stand.
     */
    public static void loseDraw(ServerLevel world, BlockPos source, Vec3 drawer, double issued, double compatibility,
            double distance, double offered, double accepted) {
        double reached = issued / Math.pow(Math.max(1, distance), 2);
        int mismatch = (int) Math.floor(Math.min(reached * (1 - compatibility), issued - offered));
        int heated = mismatch <= 0 ? 0 : ThermalStorage.get(world).warm(world, source, mismatch);
        var loose = get(world);
        loose.spill(drawer, offered - accepted);
        loose.trail(Vec3.atCenterOf(source), drawer, issued - offered - heated);
    }

    private void trail(Vec3 from, Vec3 to, double mana) {
        long quanta = LooseManaPockets.quanta(mana);
        if (quanta == 0) return;
        int points = Math.clamp((int) Math.ceil(from.distanceTo(to) / LooseManaPockets.CELL_BLOCKS) + 1, 1, TRAIL_POINTS);
        for (int i = 0; i < points; i++) {
            long share = quanta / points + (i < quanta % points ? 1 : 0);
            pockets.add(cell(points == 1 ? to : from.lerp(to, i / (double) (points - 1))), share);
        }
        setDirty();
    }

    /** Moves loose mana at the player's feet into their free capacity. Returns the exact amount gained. */
    public static double gather(ServerPlayer player) {
        if (player.isSpectator() || !player.isAlive() || ManaData.isChannelLocked(player)) return 0;
        var loose = get(player.serverLevel());
        var cell = cell(player.position());
        long here = loose.pockets.at(cell);
        long room = (long) Math.floor(ManaData.room(player) * LooseManaPockets.QUANTA_PER_MANA);
        long taken = Math.min(room, Math.min(here, Math.max(LooseManaPockets.QUANTA_PER_MANA, here / GATHER_DIVISOR)));
        if (taken <= 0 || !ManaData.tryCreditExact(player, LooseManaPockets.mana(taken))) return 0;
        loose.pockets.take(cell, taken);
        loose.setDirty();
        return LooseManaPockets.mana(taken);
    }

    /**
     * Blocks turn the natural current aside. Loose stock raises density, and its slope pushes the
     * visible flow toward emptier cubes.
     */
    AmbientManaField.Sample raise(ServerLevel world, Vec3 point, AmbientManaField.Sample undisturbed) {
        var moving = detail.isEmpty() ? null
                : detail.flow((int) Math.floor(point.x), (int) Math.floor(point.y), (int) Math.floor(point.z));
        // Under a paid force the blocks' own flow is known, natural current included.
        if (moving != null) return new AmbientManaField.Sample(
                Math.clamp(undisturbed.density() + (1 - undisturbed.density()) * share(point), 0, 1),
                bounded(moving.scaled(1 / FineMana.FULL_CURRENT)));
        var change = detour(world, point);
        var natural = change.length() == 0 ? undisturbed
                : new AmbientManaField.Sample(undisturbed.density(), bounded(undisturbed.flow().plus(change)));
        if (pockets.isEmpty()) return natural;
        var c = cell(point);
        double here = share(point);
        var flow = new Vector3(share(new Cell(c.x() - 1, c.y(), c.z())) - share(new Cell(c.x() + 1, c.y(), c.z())),
                share(new Cell(c.x(), c.y() - 1, c.z())) - share(new Cell(c.x(), c.y() + 1, c.z())),
                share(new Cell(c.x(), c.y(), c.z() - 1)) - share(new Cell(c.x(), c.y(), c.z() + 1))).scaled(.5);
        if (here == 0 && flow.length() == 0) return natural;
        return new AmbientManaField.Sample(Math.clamp(natural.density() + (1 - natural.density()) * here, 0, 1),
                bounded(natural.flow().plus(flow)));
    }

    /** How the blocks around a point turn the natural current aside. */
    Vector3 detour(ServerLevel world, Vec3 point) { return ground.change(world, point); }

    /** How they change what drives it, or null while that is not worked out yet. */
    Vector3 push(ServerLevel world, Vec3 point) { return ground.push(world, point); }

    /** For tests that need ground without the spills of earlier ones. */
    void emptyForTesting() {
        for (var cell : java.util.List.copyOf(pockets.view().keySet())) {
            var middle = ManaGround.center(cell);
            take(middle, at(middle));
        }
    }

    /** For tests that compare exact readings over time: detours and loose mana stay as they are until released. */
    void holdStill() { held = true; }

    void release() { held = false; }

    private static Vector3 bounded(Vector3 flow) {
        return flow.length() > 1 ? flow.scaled(1 / flow.length()) : flow;
    }

    private double share(Cell cell) { return share((double) pockets.at(cell)); }

    private double share(Vec3 point) {
        double fine = detail.isEmpty() ? Double.NaN
                : detail.at((int) Math.floor(point.x), (int) Math.floor(point.y), (int) Math.floor(point.z));
        return Double.isNaN(fine) ? share(cell(point)) : share(fine * CUBE_BLOCKS * LooseManaPockets.QUANTA_PER_MANA);
    }

    private static double share(double stock) { return stock / (stock + HALF_DENSITY); }

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel world)) return;
        var loose = get(world);
        if (loose.held) return;
        long time = world.getGameTime() + loose.offset(world);
        boolean second = time % SPREAD_INTERVAL == 0;
        if (second || loose.medium == null) loose.medium = loose.ground.at(world);
        loose.push(world, time);
        if (time % ManaGlowBlock.CHECK_TICKS == 0) loose.shine(world);
        if (second) {
            // First in the second, so it may use all the readings it needs. Detours share out the rest.
            if (!loose.pockets.isEmpty() && loose.pockets.spread(loose.detail.isEmpty() ? loose.medium : loose.outsideDetail()) > 0)
                loose.setDirty();
            if (loose.pockets.trim(loose.detail.cells()) > 0) loose.setDirty();
            loose.showSeeps(world, time);
            loose.soakString(world);
        }
        loose.ground.settleABit(loose.medium);
    }

    /** None in the overworld, and different for each of the first 20 dimensions. */
    private int offset(ServerLevel world) {
        if (offset >= 0) return offset;
        int index = 0;
        for (var level : world.getServer().getAllLevels()) {
            if (level == world) break;
            index++;
        }
        return offset = index * 7 % SPREAD_INTERVAL;
    }

    /** Mana that pressure forces through a sealed wall shows where it comes out. The strongest places only. */
    private void showSeeps(ServerLevel world, long time) {
        seeping = java.util.stream.Stream.concat(detail.seeps().stream(), ManaGround.seeps(medium).stream())
                .sorted(java.util.Comparator.comparingDouble(FineMana.Seep::mana).reversed()).limit(MAX_SEEPS).toList();
        for (var seep : seeping) {
            double back = seep.up() ? -.4 : .4;
            var at = new Vec3(seep.x() + .5 + (seep.axis() == 0 ? back : 0), seep.y() + .5 + (seep.axis() == 1 ? back : 0),
                    seep.z() + .5 + (seep.axis() == 2 ? back : 0));
            var out = Direction.fromAxisAndDirection(Direction.Axis.VALUES[seep.axis()], seep.up() ? Direction.AxisDirection.POSITIVE : Direction.AxisDirection.NEGATIVE);
            long id = ServerTraces.sign(world, WorldSignPayload.Kind.SEEPING, PresentationElement.ARCANE,
                    new Vec3(seep.x() + .5, seep.y() + .5, seep.z() + .5).relative(out, -.5), out, seep.mana() / 16);
            ServerTraces.motes(world, id, at, PresentationParticleStyle.MOTES, PresentationElement.ARCANE, .35F,
                    (float) Math.clamp(.3 + seep.mana() / 16, .3, 1), SPREAD_INTERVAL);
            if (seep == seeping.getFirst() && time % (2 * SPREAD_INTERVAL) == 0) world.playSound(null, BlockPos.containing(at),
                    net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_RESONATE, net.minecraft.sounds.SoundSource.BLOCKS, .85F * vectorregnum.core.physics.Strike.loudness(seep.mana()), .6F);
        }
    }

    /** Where sealed walls gave way in the last second. */
    java.util.List<FineMana.Seep> seeping() { return seeping; }

    /**
     * String lying where mana has been focused takes up what one strand holds, one strand a second.
     * An evenly filled cube would need over a thousand mana for this, so in practice it takes a field.
     */
    private void soakString(ServerLevel world) {
        for (var cell : pockets.dense()) {
            double stock = LooseManaPockets.mana(pockets.at(cell));
            if (stock < ManaThreadItem.HELD || !detail.covers(cell) && stock < FOCUSED * CUBE_BLOCKS || !loaded(world, cell)) continue;
            int side = LooseManaPockets.CELL_BLOCKS;
            var box = new net.minecraft.world.phys.AABB(cell.x() * side, cell.y() * side, cell.z() * side,
                    (cell.x() + 1) * side, (cell.y() + 1) * side, (cell.z() + 1) * side);
            for (var item : world.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, box,
                    e -> e.isAlive() && e.getItem().is(net.minecraft.world.item.Items.STRING))) {
                var at = item.position();
                if (at(at) < ManaThreadItem.HELD || inBlock(BlockPos.containing(at)) < FOCUSED) continue;
                take(at, ManaThreadItem.HELD);
                ManaThreadItem.soak(world, item);
            }
        }
    }

    /** Paid shaped fields move the loose mana they reach, block by block, until it has evened out again. */
    private void push(ServerLevel world, long time) {
        var acting = MotionCast.manaForces(world);
        turns.keySet().retainAll(acting);
        var forces = new java.util.ArrayList<MotionCast.ManaForce>();
        for (var force : pockets.isEmpty() ? java.util.List.<MotionCast.ManaForce>of() : acting) {
            var reach = force.reach();
            reach.removeIf(c -> !loaded(world, c));
            // With nothing to move there, or no room left for more detail, the field only moves bodies.
            if (reach.stream().anyMatch(c -> pockets.at(c) > 0) && detail.cover(reach)) forces.add(force);
        }
        if (detail.isEmpty()) return;
        for (var cell : java.util.List.copyOf(detail.cells())) if (!loaded(world, cell)) detail.drop(cell);
        var blocks = ManaGround.blocks(world, medium);
        for (var cell : detail.cells())
            if (Math.floorMod(cell.hashCode() + world.getGameTime(), SPREAD_INTERVAL) == 0) detail.survey(cell, blocks);
        if (detail.step(pockets, blocks, forces) > 0) setDirty();
        carry(world);
        for (var force : forces) {
            if (!turns.containsKey(force)) turns.put(force, turn(turns.values(), time));
            if ((time - turns.get(force)) % SPREAD_INTERVAL == 0) sweepHeat(world, force);
        }
    }

    /**
     * The least taken tick of the second for a field that starts to sweep heat now, the last one among equals. All lie
     * in the ten ticks up to the glow that ends the second, which then lets go of all that heat under one limit. None
     * is earlier in the second than the start, or the last sweep of a field would come after its last such glow.
     */
    static int turn(java.util.Collection<Integer> taken, long time) {
        int best = SPREAD_INTERVAL, least = Integer.MAX_VALUE;
        int first = Math.max(SPREAD_INTERVAL - ManaGlowBlock.CHECK_TICKS + 1, Math.floorMod(time - 1, SPREAD_INTERVAL) + 1);
        for (int tick = SPREAD_INTERVAL; tick >= first; tick--) {
            int sharing = java.util.Collections.frequency(taken, tick);
            if (sharing >= least) continue;
            least = sharing;
            best = tick;
        }
        return best;
    }

    /**
     * Heat is one band of the same mana, so a field that sweeps mana along takes heat with it from the
     * open faces of the ground. It pays for that from its own budget. The heat goes where the mana goes.
     */
    private void sweepHeat(ServerLevel world, MotionCast.ManaForce force) {
        var heat = ThermalStorage.get(world);
        record Bare(BlockPos pos, double speed) {}
        var bare = new java.util.ArrayList<Bare>();
        int side = LooseManaPockets.CELL_BLOCKS;
        for (var cell : force.reach()) {
            if (!detail.covers(cell)) continue;
            var low = new BlockPos(cell.x() * side, cell.y() * side, cell.z() * side);
            for (var pos : BlockPos.betweenClosed(low, low.offset(side - 1, side - 1, side - 1))) {
                if (ManaGlowBlock.empty(world.getBlockState(pos))) continue;
                // The mana that streams past counts, not what seeps through the block.
                double speed = 0;
                for (var face : net.minecraft.core.Direction.values()) {
                    var beside = pos.relative(face);
                    // Water, soil and plants on top are thin enough for the stream above them to count.
                    for (int i = 0; face == net.minecraft.core.Direction.UP && i < 3 && world.hasChunkAt(beside)
                            && !ManaGlowBlock.empty(world.getBlockState(beside)) && !CarvedShape.solid(world.getBlockState(beside), world, beside); i++)
                        beside = beside.above();
                    if (!world.hasChunkAt(beside) || CarvedShape.solid(world.getBlockState(beside), world, beside)) continue;
                    // Mana that arrives and stays takes no heat away, however hard the field pulls there.
                    var flow = detail.through(beside.getX(), beside.getY(), beside.getZ());
                    double streams = flow == null ? 0 : flow.length();
                    // The field's own speed can only lower this, and takes longer to work out.
                    if (streams < HeatBand.SLOWEST || streams <= speed) continue;
                    var push = force.speed(beside.getX() + .5, beside.getY() + .5, beside.getZ() + .5);
                    speed = Math.max(speed, Math.min(Math.sqrt(Math.pow(push.x(), 2) + Math.pow(push.y(), 2) + Math.pow(push.z(), 2)), streams));
                }
                if (speed >= HeatBand.SLOWEST) bare.add(new Bare(pos.immutable(), speed));
            }
        }
        bare.sort(java.util.Comparator.comparingDouble(Bare::speed).reversed().thenComparing(Bare::pos));
        int left = MAX_SWEPT;
        for (var block : bare) {
            if (left == 0 || force.budgetLeft() <= 0) return;
            int taken = heat.chill(force.caster(), block.pos,
                    now -> (int) Math.min(HeatBand.swept(now, block.speed), force.budgetLeft() / HeatBand.WORK));
            force.spend(taken * HeatBand.WORK);
            if (taken == 0) continue;
            left--;
            swept.merge(force, taken, Integer::sum);
            if (left % 32 != 0) continue;
            int now = heat.read(block.pos, world.getBlockState(block.pos), world.getGameTime()).heat();
            if (now <= 160) ThermalEnvironment.frost(world, block.pos, WorldSignPayload.Kind.CHILLED, 1 - now / (double) vectorregnum.core.physics.Energy.AMBIENT, taken);
        }
    }

    /**
     * Mana that a field has set moving, or that rushes out of a dense place, takes light bodies along.
     * Only where one-block detail is known. Players are left alone: a field that may move them already
     * asks for permission, and this has no owner to ask.
     */
    private void carry(ServerLevel world) {
        int side = REGION * LooseManaPockets.CELL_BLOCKS, moved = 0;
        var cells = detail.cells().stream().filter(c -> LooseManaPockets.mana(pockets.at(c)) >= 1).toList();
        // One search for each region, not for each cube. The world lists bodies by its own sections, so those of
        // one cube come in the same order either way, and that decides who is left out at the limit.
        var bodies = new java.util.HashMap<Cell, java.util.List<net.minecraft.world.entity.Entity>>();
        for (var region : cells.stream().map(LooseMana::region).distinct().toList()) {
            var box = new net.minecraft.world.phys.AABB(region.x() * side, region.y() * side, region.z() * side,
                    (region.x() + 1) * side, (region.y() + 1) * side, (region.z() + 1) * side);
            for (var body : world.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, box, LooseMana::light)) {
                // A body may touch two cubes. The one that holds its middle moves it.
                var cell = cell(body.getBoundingBox().getCenter());
                if (region.equals(region(cell))) bodies.computeIfAbsent(cell, c -> new java.util.ArrayList<>()).add(body);
            }
        }
        for (var cell : cells) {
            for (var body : bodies.getOrDefault(cell, java.util.List.of())) {
                if (++moved > MAX_CARRIED) return;
                var at = body.getBoundingBox().getCenter();
                int x = (int) Math.floor(at.x), y = (int) Math.floor(at.y), z = (int) Math.floor(at.z);
                var v = body.getDeltaMovement();
                // Some other mod may have left a speed that is no number.
                if (!Double.isFinite(v.lengthSqr())) continue;
                // A body on the ground keeps a little downward speed that never moves it.
                double weight = body.onGround() ? Math.min(0, v.y) : 0;
                var before = new Vector3(v.x, v.y - weight, v.z);
                double width = body.getBbWidth(), height = body.getBbHeight(), here = detail.at(x, y, z);
                var flow = detail.flow(x, y, z).scaled(1 / 20.0);
                Vector3 after;
                if (detail.moves(x, y, z)) {
                    var shared = ManaDrag.share(here, flow, before, width, height);
                    if (shared == null) continue;
                    after = shared.velocity();
                    detail.stir(x, y, z, shared.pushed());
                } else {
                    after = ManaDrag.carry(here, flow, before, width, height);
                    if (after == null) continue;
                }
                double up = after.y() + weight;
                body.setDeltaMovement(after.x(), up, after.z());
                body.hasImpulse = true;
                // The ground holds what does not lift the body off it.
                if (weight < 0) after = new Vector3(after.x(), Math.max(0, up), after.z());
                carriedWork += detail.trade(cell, ManaDrag.work(before, after, width, height));
                long quanta = Math.min(pockets.at(cell), (long) (carriedWork * LooseManaPockets.QUANTA_PER_MANA));
                if (quanta <= 0) continue;
                pockets.take(cell, quanta);
                carriedWork -= LooseManaPockets.mana(quanta);
                burned += LooseManaPockets.mana(quanta);
                burnedIn.merge(cell, LooseManaPockets.mana(quanta), Double::sum);
                setDirty();
            }
        }
    }

    private static Cell region(Cell cell) {
        return new Cell(Math.floorDiv(cell.x(), REGION), Math.floorDiv(cell.y(), REGION), Math.floorDiv(cell.z(), REGION));
    }

    private static boolean light(net.minecraft.world.entity.Entity body) {
        return body.isAlive() && !body.noPhysics && !body.isPassenger()
                && (body instanceof net.minecraft.world.entity.item.ItemEntity
                    || body instanceof net.minecraft.world.entity.ExperienceOrb
                    || body instanceof net.minecraft.world.entity.projectile.Projectile
                    || body instanceof net.minecraft.world.entity.Mob);
    }

    /** Motion of the mana that is followed point by point here, in mana times blocks a second. For checks. */
    Vector3 motion() { return detail.motion(); }

    /** Mana that has become light and heat in this dimension since the server started. */
    public double burned() { return burned; }
    double burnedAt(Vec3 point) { return burnedIn.getOrDefault(cell(point), 0.0); }
    /**
     * Loose mana and what has burned, without what stores anywhere have leaked or taken up, or what ran off
     * casters it did not suit. Only spills and draws change it, so a check is not disturbed by somebody else's vial.
     */
    public double accounted() { return total() + burned - leaked - ranOff; }

    /** What a caster had set aside for a lasting force and it had no use for. */
    void letGo(net.minecraft.server.level.ServerPlayer caster, Vec3 at, double mana) {
        if (!caughtForTesting.contains(caster.getUUID())) spill(at, mana);
    }

    /** Mana of a cast that runs off somebody whose nature it does not suit. */
    void runOff(net.minecraft.server.level.ServerPlayer caster, double mana) {
        if (caughtForTesting.contains(caster.getUUID())) return;
        spill(caster.position(), mana);
        ranOff += LooseManaPockets.mana(LooseManaPockets.quanta(mana));
    }
    /** What runs off this caster is caught, so that a check sees only the mana it put somewhere itself. */
    void catchForTesting(net.minecraft.server.level.ServerPlayer caster) { caughtForTesting.add(caster.getUUID()); }
    /** All that has run off casters here since the server started. */
    double ranOff() { return ranOff; }
    /** What stores have leaked into the open, less what they took up from it. */
    double leaked() { return leaked; }

    /** A store and its surroundings levelling out. Positive mana leaves the store. */
    public void exchange(Vec3 point, double mana) {
        if (mana > 0) spill(point, mana);
        else if (mana < 0) take(point, -mana);
        leaked += mana;
    }
    public void suppliedByLey(double mana) {
        if (mana == 0) return;
        fromLey += mana;
        setDirty();
    }
    public double fromLey() { return fromLey; }

    /** Mana that crystals and vessels here have shone away since the server started. */
    public double shone() { return shone; }
    public void shine(double mana) { shone += mana; }
    /** The same light, from somebody who holds the mana in their own body. */
    void shineFromBody(double mana) {
        shine(mana);
        shoneFromBodies += mana;
    }
    double shoneFromBodies() { return shoneFromBodies; }

    /**
     * How readily mana reaches a block from its six sides, against one buried in ordinary rock. Sealed or
     * frozen neighbours hold it back. Nothing brings more than the rock does.
     */
    public static double inflow(ServerLevel world, BlockPos pos) {
        double sum = 0;
        for (var side : net.minecraft.core.Direction.values()) {
            var beside = pos.relative(side);
            sum += !world.hasChunkAt(beside) ? 1 : Math.min(1, ManaGround.open(world.getBlockState(beside), beside,
                    ThermalStorage.get(world), world.getGameTime()) / vectorregnum.core.physics.Energy.Material.STONE.openness);
        }
        return sum / 6;
    }

    /** Heat that blocks took up from loose mana since the server started. */
    public long heated() { return heated; }

    /** Light that the mana in this block took up. It becomes heat, which leaves the way the mana's own heat does. */
    void lit(BlockPos pos, int units) {
        lit.merge(cell(Vec3.atCenterOf(pos)), units, Integer::sum);
        shaded += units;
    }

    /** Light that mana in this dimension has taken up since the server started. */
    long shaded() { return shaded; }

    /** Light level that loose mana gives this block, 0 when it does not shine. */
    int glow(ServerLevel world, BlockPos pos) { return Math.max(glow(pos), ManaFountains.glow(world, pos)); }
    int glow(BlockPos pos) { return glows.getOrDefault(pos, 0); }

    /** Dense mana turns into light and heat by itself, wherever it came from. */
    private void shine(ServerLevel world) {
        glows.clear();
        double seconds = ManaGlowBlock.CHECK_TICKS / 20.0;
        var given = new java.util.ArrayList<FineMana.Glow>();
        if (!detail.isEmpty()) given.addAll(detail.glow(pockets, seconds, new FineMana.Ground() {
            @Override public boolean holds(int x, int y, int z) { return clear(world, new BlockPos(x, y, z)); }
        }));
        for (var cell : pockets.dense()) {
            double each = LooseManaPockets.mana(pockets.at(cell)) / CUBE_BLOCKS;
            if (each * CUBE_BLOCKS < DULL || detail.covers(cell) || !loaded(world, cell)) continue;
            double lost = FineMana.burn(each, seconds) * CUBE_BLOCKS;
            double taken = LooseManaPockets.mana(pockets.take(cell, LooseManaPockets.quanta(lost)));
            var middle = BlockPos.containing(ManaGround.center(cell));
            given.add(new FineMana.Glow(cell, middle.getX(), middle.getY(), middle.getZ(), lost / seconds / 2, (int) (taken / 2 + world.random.nextDouble()), taken));
        }
        for (var glow : given) {
            if (glow.burned() > 0) {
                burned += glow.burned();
                if (burnedIn.size() > LooseManaPockets.MAX_POCKETS) burnedIn.clear();
                burnedIn.merge(glow.cell(), glow.burned(), Double::sum);
                setDirty();
            }
            var pos = new BlockPos(glow.x(), glow.y(), glow.z());
            var dimmed = lit.remove(glow.cell());
            int heat = glow.heat() + (dimmed == null ? 0 : dimmed);
            if (heat > 0) heated += warm(world, pos, heat);
            int level = vectorregnum.core.physics.ManaLight.level(glow.light());
            if (level == 0 || !clear(world, pos)) continue;
            glows.put(pos, level);
            if (world.getBlockState(pos).isAir()) world.setBlock(pos, TemporarySpellContent.MANA_GLOW.get().defaultBlockState()
                    .setValue(ManaGlowBlock.LEVEL, level), net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
        }
        for (var player : world.players()) {
            if (!player.isAlive() || player.isSpectator()) continue;
            // The mana that left a body in its last second lights up what is around it.
            int level = vectorregnum.core.physics.ManaLight.level(BodyHeat.light(player));
            var pos = BlockPos.containing(player.getEyePosition());
            if (level == 0 || level <= glow(pos) || !clear(world, pos)) continue;
            glows.put(pos, level);
            if (world.getBlockState(pos).isAir()) world.setBlock(pos, TemporarySpellContent.MANA_GLOW.get().defaultBlockState()
                    .setValue(ManaGlowBlock.LEVEL, level), net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
        }
        // Mana too thin to shine still warms its surroundings with the light it took up.
        lit.forEach((cell, units) -> { if (loaded(world, cell)) heated += warm(world, BlockPos.containing(ManaGround.center(cell)), units); });
        lit.clear();
        letGo(world, given);
    }

    /**
     * Heat that a field swept up ends where the mana is densest within its own reach. Forcing it into the blocks
     * there takes real work, and what the field cannot pay for blows away with the air. Fields that hold one
     * ball together share what the ball can hand on.
     */
    private void letGo(ServerLevel world, java.util.List<FineMana.Glow> given) {
        var handed = new java.util.HashMap<FineMana.Glow, Integer>();
        for (var force : swept.isEmpty() ? java.util.List.<MotionCast.ManaForce>of() : MotionCast.manaForces(world)) {
            int carried = swept.getOrDefault(force, 0);
            if (carried == 0) continue;
            var ball = given.stream().filter(glow -> moves(force, glow)).max(java.util.Comparator.comparingDouble(FineMana.Glow::light)).orElse(null);
            if (ball == null) continue;
            int room = HeatBand.HANDED_ON * ManaGlowBlock.CHECK_TICKS / 20 - handed.getOrDefault(ball, 0);
            int paid = (int) Math.min(Math.min(carried, room), force.budgetLeft() / HeatBand.PUMPED);
            if (paid <= 0) continue;
            int taken = warm(world, new BlockPos(ball.x(), ball.y(), ball.z()), paid);
            force.spend(taken * HeatBand.PUMPED);
            handed.merge(ball, taken, Integer::sum);
            heated += taken;
        }
        swept.clear();
    }

    private static boolean moves(MotionCast.ManaForce force, FineMana.Glow at) {
        for (int axis = 0; axis < 3; axis++) if (force.speed(at.x() + .5, at.y() + .5, at.z() + .5, axis) != 0) return true;
        return false;
    }

    private static boolean clear(ServerLevel world, BlockPos pos) { return ManaGlowBlock.empty(world.getBlockState(pos)); }

    /** Less than one mana of rubbed off heat, kept until there is a whole one. */
    private double rubbed;

    /** Motion that was braked away warms what is around it. */
    void rub(ServerLevel world, BlockPos pos, double heat) {
        rubbed += heat;
        int whole = (int) rubbed;
        rubbed -= whole;
        if (whole > 0) warm(world, pos, whole);
    }

    /** Solid blocks around the place share the heat. In open air it blows away. */
    static int warm(ServerLevel world, BlockPos pos, int heat) {
        var solid = java.util.Arrays.stream(net.minecraft.core.Direction.values()).map(pos::relative)
                .filter(p -> world.hasChunkAt(p) && CarvedShape.solid(world.getBlockState(p), world, p)).toList();
        int taken = 0;
        for (int i = 0; i < solid.size(); i++)
            taken += ThermalStorage.get(world).warm(world, solid.get(i), heat / solid.size() + (i < heat % solid.size() ? 1 : 0));
        return taken;
    }

    /** The cubes' own exchange, except between two cubes whose detail already did it. */
    private LooseManaPockets.Medium outsideDetail() {
        var all = medium;
        return new LooseManaPockets.Medium() {
            private boolean done(Cell from, Cell to) { return detail.covers(from) && detail.covers(to); }
            @Override public boolean loaded(Cell cell) { return all.loaded(cell); }
            @Override public Vector3 current(Cell cell) { return all.current(cell); }
            @Override public double openness(Cell from, Cell to) { return done(from, to) ? 0 : all.openness(from, to); }
            @Override public double through(Cell from, Cell to) { return done(from, to) ? 0 : all.through(from, to); }
            @Override public double seep(Cell from, Cell to, double pressure) { return done(from, to) ? 0 : all.seep(from, to, pressure); }
        };
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !player.isCrouching()
                || player.tickCount % GATHER_INTERVAL != 0) return;
        double gained = gather(player);
        if (gained > 0) {
            player.displayClientMessage(Component.translatable("message.vector_regnum.gathered_loose_mana",
                    amount(gained), amount(get(player.serverLevel()).at(player.position())))
                    .withStyle(ChatFormatting.AQUA), true);
        }
    }

    static String amount(double mana) {
        return mana == Math.rint(mana) ? Long.toString((long) mana) : String.format(Locale.ROOT, "%.1f", mana);
    }

    static boolean loaded(ServerLevel world, Cell cell) {
        int size = LooseManaPockets.CELL_BLOCKS;
        int x = cell.x() * size, y = cell.y() * size, z = cell.z() * size;
        return y + size > world.getMinBuildHeight() && y < world.getMaxBuildHeight()
                && world.getChunkSource().getChunkNow(x >> 4, z >> 4) != null;
    }

    private static Cell cell(Vec3 point) { return Cell.containing(point.x, point.y, point.z); }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var cells = pockets.view().entrySet().stream()
                .sorted(java.util.Map.Entry.comparingByKey(Cell.ORDER)).toList();
        long[] saved = new long[cells.size() * 2];
        for (int i = 0; i < cells.size(); i++) {
            var cell = cells.get(i).getKey();
            saved[2 * i] = BlockPos.asLong(cell.x(), cell.y(), cell.z());
            saved[2 * i + 1] = cells.get(i).getValue();
        }
        tag.putLongArray("pockets", saved);
        tag.putDouble("from_ley", fromLey);
        return tag;
    }

    static LooseMana load(CompoundTag tag, HolderLookup.Provider registries) {
        var loose = new LooseMana();
        loose.fromLey = Math.max(0, tag.getDouble("from_ley"));
        long[] saved = tag.getLongArray("pockets");
        for (int i = 0; i + 1 < saved.length; i += 2) {
            if (saved[i + 1] <= 0) continue;
            loose.pockets.add(new Cell(BlockPos.getX(saved[i]), BlockPos.getY(saved[i]), BlockPos.getZ(saved[i])), saved[i + 1]);
        }
        return loose;
    }
}
