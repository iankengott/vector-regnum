package vectorregnum.neoforge;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.DoubleUnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import vectorregnum.core.physics.BlockStress;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.LooseManaPockets;
import vectorregnum.core.physics.ManaSeam;
import vectorregnum.core.physics.Matter;
import vectorregnum.core.physics.Motion;
import vectorregnum.core.physics.Strike;
import vectorregnum.neoforge.multiplayer.ClaimSavedData;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;

/**
 * Damage that heat, mana pressure and blows have left in the blocks of one dimension. The law is {@link BlockStress}.
 * Only heat that {@link ThermalStorage} keeps can strain a block, so lava and cold land never do, and only walls that
 * mana seeps through are pressed hard enough to look at. What pulls bonds apart is taken out of that heat or mana, and
 * bonds that close again give it back as heat.
 */
public final class BlockStrain extends SavedData {
    private static final String FILE = "vector_regnum_block_strain";
    private static final SavedData.Factory<BlockStrain> FACTORY = new SavedData.Factory<>(BlockStrain::new, BlockStrain::load);
    /** Damaged blocks remembered. Beyond that the least damaged one closes its cracks. */
    public static final int LIMIT = 4096;
    /** Warm places tested in one tick, and positions looked at to find them. */
    static final int CHECKS = 64, LOOKS = 2048;
    private static final int SECOND = 20;
    /** Cracks sent again in one tick, and ticks between two rounds. All have their turn well before a client drops them after 400. */
    private static final int SHOWN = 48, ROUND = 100;
    private static final double NOTHING = 1e-6;
    /** How far one landing reaches into the ground. The energy mostly ends it sooner. */
    private static final int DENT = 5;
    private static final int STAGES = 10;
    private static final double FINE = .05;
    private static final int CUBE = LooseManaPockets.CELL_BLOCKS, CUBE_BLOCKS = CUBE * CUBE * CUBE;
    /** Clients tell cracks apart by number. These are far from those of players and other mods, and differ between dimensions. */
    private static int cracks = Integer.MIN_VALUE;

    /** @param looked the tick at which its healing was last worked out */
    private record Site(String block, double damage, int crack, long looked) {}
    private record Rank(double damage, long pos) implements Comparable<Rank> {
        public int compareTo(Rank other) {
            int least = Double.compare(damage, other.damage);
            return least != 0 ? least : Long.compare(pos, other.pos);
        }
    }

    /**
     * Where the work of a blow went. The first three add up to it.
     *
     * @param heat what warmed the block, in whole units
     * @param left what found nothing to do. The caller lets it go on or spills it
     */
    public record Struck(double fracture, int heat, double left, boolean broke) {}

    private final Map<Long, Site> sites = new HashMap<>();
    private final TreeSet<Rank> ranks = new TreeSet<>();
    private final ArrayDeque<Long> round = new ArrayDeque<>();
    private long roundBegan;
    /** Less than one heat that cracks still have to pay, or to give back when negative. */
    private double owed;
    /** Loose mana that has gone into cracks since the server started. */
    private double fromMana;
    private List<LooseManaPockets.Cell> warm = List.of();
    private int next;
    private long searchBegan;

    public static BlockStrain get(ServerLevel world) { return world.getDataStorage().computeIfAbsent(FACTORY, FILE); }

    /** The step PRESS: this much work goes into one block. The caster has paid for it. */
    public static Struck press(ServerPlayer caster, BlockPos pos, int mana) {
        return get(caster.serverLevel()).strike(caster.serverLevel(), pos, caster, mana);
    }

    /**
     * A body that magic drove down lands with more than its fall gave it. The body and the ground push on each other
     * equally, so each takes half of that. The fall itself stays the game's, so nothing changes for whoever only falls.
     * How fast players move is known to their own game alone, and here they count as falling.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLanding(LivingFallEvent event) {
        var body = event.getEntity();
        if (!(body.level() instanceof ServerLevel world) || body instanceof Player) return;
        double mass = SpellStrikes.mass(body), speed = -body.getDeltaMovement().y;
        if (speed <= 0) return;
        // The distance ends at the ground, somewhere within the last tick's way, so that whole way counts as fallen.
        double more = Motion.kinetic(mass, speed) - Motion.kinetic(mass, Motion.fallen(body.getGravity(), event.getDistance() + speed));
        if (more <= 0) return;
        // The game turns every block past the first few into a point of harm, or less on hay.
        double legs = body.getAttributeValue(Attributes.SAFE_FALL_DISTANCE);
        event.setDistance((float) (Math.max(event.getDistance(), legs) + more / 2 / Strike.HEALTH));
        get(world).dent(world, BlockPos.containing(body.getX(), body.getY() - .5, body.getZ()), more / 2);
    }

    /** Work that goes into the ground from one place. It breaks what is nearest and goes on from there, until a block holds. */
    double dent(ServerLevel world, BlockPos from, double work) {
        var near = BlockPos.betweenClosedStream(from.offset(-DENT, -DENT, -DENT), from.offset(DENT, 0, DENT)).map(BlockPos::immutable)
                .filter(p -> p.distSqr(from) <= DENT * DENT).sorted(Comparator.comparingDouble(p -> p.distSqr(from))).toList();
        var broken = new ArrayList<BlockPos>();
        for (var pos : near) {
            if (work < NOTHING) break;
            var went = strike(world, pos, null, work);
            work = went.left();
            if (went.broke() && broken.size() < vectorregnum.neoforge.presentation.SpellBurstPayload.MAX_BLOCKS)
                broken.add(pos);
            if (!went.broke() && went.fracture() + went.heat() > 0) break;
        }
        SpellBursts.blocks(world, vectorregnum.neoforge.presentation.SpellBurstPayload.Kind.BROKEN,
                vectorregnum.core.presentation.PresentationElement.EARTH, from, broken);
        return work;
    }

    /** What it still takes to break this block. Cracks have paid for a part of it. */
    public static double bonds(ServerLevel world, BlockPos pos, BlockState state) {
        return Matter.bonds(state.getDestroySpeed(world, pos)) * (1 - get(world).damage(pos, state));
    }

    /** From 0 for a sound block to 1 for a broken one. */
    double damage(BlockPos pos, BlockState state) {
        var site = sites.get(pos.asLong());
        return site == null || !site.block.equals(key(state)) ? 0 : site.damage;
    }

    int places() { return sites.size(); }
    double fromMana() { return fromMana; }

    private static String key(BlockState state) { return BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString(); }

    /** A sealed block of no known kind holds like obsidian, as in {@link ManaGround}. */
    private static Energy.Material material(BlockState state) {
        var material = ThermalStorage.material(state);
        return material.strength == 0 && state.is(ManaGround.SEALED) ? Energy.Material.OBSIDIAN : material;
    }

    /** Solid, breakable and nothing that keeps something inside. */
    private static boolean bears(ServerLevel world, BlockPos pos, BlockState state) {
        return !state.isAir() && !state.hasBlockEntity() && !state.is(ManaGround.UNYIELDING) && BlockStress.bears(material(state))
                && CarvedShape.solid(state, world, pos) && state.getDestroySpeed(world, pos) >= 0
                && !world.isOutsideBuildHeight(pos) && world.getWorldBorder().isWithinBounds(pos);
    }

    /**
     * Somebody's load may do what their spells may. A load that belongs to nobody is held back like a mob, by the game rule
     * and by every claim.
     */
    private static boolean allowed(ServerLevel world, BlockPos pos, BlockState state, ServerPlayer cause) {
        if (cause != null) return cause.serverLevel() == world && SpellSecurityPolicy.canModifyBlock(cause, pos, state);
        return world.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)
                && ClaimSavedData.get(world).ledger().at(MultiplayerLifecycleService.key(world, pos)).isEmpty();
    }

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel world && world.tickRateManager().runsNormally()) get(world).tick(world);
    }

    /** Whatever takes the place of a damaged block is new, even if it is the same kind. */
    @SubscribeEvent
    public static void onChange(BlockEvent.NeighborNotifyEvent event) {
        if (event.getLevel() instanceof ServerLevel world) get(world).changed(world, event.getPos(), event.getState());
    }

    void changed(ServerLevel world, BlockPos pos, BlockState now) {
        var site = sites.isEmpty() ? null : sites.get(pos.asLong());
        if (site != null && !site.block.equals(key(now))) forget(world, pos);
    }

    void tick(ServerLevel world) {
        long now = world.getGameTime();
        search(world, now);
        if (now % SECOND == 0) for (var seep : LooseMana.get(world).seeping()) pressed(world, new BlockPos(seep.x(), seep.y(), seep.z()),
                Direction.fromAxisAndDirection(Direction.Axis.VALUES[seep.axis()], seep.up() ? Direction.AxisDirection.POSITIVE : Direction.AxisDirection.NEGATIVE));
        if (round.isEmpty() && now - roundBegan >= ROUND) {
            roundBegan = now;
            round.addAll(sites.keySet());
        }
        for (int i = 0; i < SHOWN && !round.isEmpty(); i++) look(world, BlockPos.of(round.poll()), now);
    }

    /** Goes on through the warm places. A round takes a second or longer, and strains each of them for one second. */
    private void search(ServerLevel world, long now) {
        var heat = ThermalStorage.get(world);
        if (next >= warm.size() * CUBE_BLOCKS) {
            if (now - searchBegan < SECOND) return;
            searchBegan = now;
            next = 0;
            warm = List.copyOf(heat.cubes());
        }
        var pos = new BlockPos.MutableBlockPos();
        for (int looks = LOOKS, checks = CHECKS; next < warm.size() * CUBE_BLOCKS && looks > 0 && checks > 0; next++, looks--) {
            var cube = warm.get(next / CUBE_BLOCKS);
            int i = next % CUBE_BLOCKS;
            pos.set(cube.x() * CUBE + i % CUBE, cube.y() * CUBE + i / CUBE % CUBE, cube.z() * CUBE + i / CUBE / CUBE);
            if (!heat.holds(pos)) continue;
            checks--;
            heated(world, pos.immutable(), heat.owner(pos));
        }
    }

    /**
     * One second of the heat in and around a block.
     *
     * @param owner who put the heat there, or null when nobody did. Without them around it does nothing, as in {@link ThermalStorage}
     */
    void heated(ServerLevel world, BlockPos pos, UUID owner) {
        if (!world.hasChunkAt(pos)) return;
        var state = world.getBlockState(pos);
        if (!bears(world, pos, state)) return;
        var fall = fall(world, pos, state);
        if (fall.stress == 0) return;
        var cause = owner == null ? null : SpellCasters.find(world.getServer(), owner);
        if (owner == null || cause != null) stand(world, pos, state, fall.stress, cause, wanted -> trade(world, fall.warmer, wanted));
    }

    /** The strongest stress that heat makes in a block, and which of the two is the warmer one. */
    private record Fall(double stress, BlockPos warmer) {}

    private static Fall fall(ServerLevel world, BlockPos pos, BlockState state) {
        var heat = ThermalStorage.get(world);
        long now = world.getGameTime();
        var own = heat.read(pos, state, now);
        var material = material(state);
        double most = 0;
        var warmer = pos;
        if (own.insulatedUntil() == 0) for (var side : Direction.values()) {
            var other = pos.relative(side);
            if (!world.hasChunkAt(other)) continue;
            var beside = world.getBlockState(other);
            boolean wet = world.getFluidState(other).is(FluidTags.WATER) || side == Direction.UP && world.isRainingAt(other);
            var cell = wet ? Energy.Cell.ambient(now) : heat.read(other, beside, now);
            if (cell.insulatedUntil() != 0) continue;
            var touches = wet ? Energy.Material.WATER : CarvedShape.solid(beside, world, other) ? ThermalStorage.material(beside) : Energy.Material.AIR;
            double drop = BlockStress.drop(material, touches, own.heat() - cell.heat());
            if (drop <= most) continue;
            most = drop;
            warmer = own.heat() >= cell.heat() ? pos : other;
        }
        return new Fall(BlockStress.fromHeat(material, most), warmer);
    }

    /**
     * One second of the mana behind a sealed wall. It has no owner to ask.
     *
     * @param exit the first free block on the side where it is thin @param out the way that mana presses
     */
    void pressed(ServerLevel world, BlockPos exit, Direction out) {
        var heat = ThermalStorage.get(world);
        var loose = LooseMana.get(world);
        long now = world.getGameTime();
        var back = out.getOpposite();
        var line = new ArrayList<BlockPos>();
        double strength = 0;
        boolean sealed = false;
        var at = exit.relative(back);
        for (; line.size() <= ManaSeam.MAX_BLOCKS && world.hasChunkAt(at); at = at.relative(back)) {
            var state = world.getBlockState(at);
            double here = ManaGround.strength(state, at, heat, now);
            if (here == 0) break;
            strength += here;
            sealed |= state.is(ManaGround.SEALED);
            line.add(at);
        }
        if (!sealed || Double.isInfinite(strength) || line.size() > ManaSeam.MAX_BLOCKS) return;
        var dense = at;
        double pressure = loose.inBlock(dense) - loose.inBlock(exit);
        if (pressure == 0) {
            // Without one-block detail both may lie in one cube. The cubes that press are those half a cube further out.
            dense = dense.relative(back, CUBE / 2);
            pressure = loose.inBlock(dense) - loose.inBlock(exit.relative(out, CUBE / 2));
        }
        if (pressure <= 0) return;
        var from = Vec3.atCenterOf(dense);
        for (var pos : line) {
            var state = world.getBlockState(pos);
            if (!bears(world, pos, state)) continue;
            double stress = BlockStress.fromPressure(material(state), pressure, strength) + fall(world, pos, state).stress;
            stand(world, pos, state, stress, null, wanted -> {
                // Whole quanta, rounded up so that the last bond can be paid for.
                double taken = Math.min(loose.at(from), Math.ceil(wanted * LooseManaPockets.QUANTA_PER_MANA) / LooseManaPockets.QUANTA_PER_MANA);
                if (taken > 0) loose.take(from, taken);
                fromMana += taken;
                return taken;
            });
        }
    }

    /** One second of a load that stays. It pays for the bonds that it pulls apart. */
    private void stand(ServerLevel world, BlockPos pos, BlockState state, double stress, ServerPlayer cause, DoubleUnaryOperator pay) {
        double had = damage(pos, state), over = BlockStress.excess(material(state), had, stress);
        if (over <= 0 || !allowed(world, pos, state, cause)) return;
        double bonds = Matter.bonds(state.getDestroySpeed(world, pos)), paid = bonds == 0 ? 0 : pay.applyAsDouble(Math.min(over, (1 - had) * bonds));
        if (bonds == 0 || paid > 0) crack(world, pos, state, BlockStress.cracked(bonds, had, paid), cause);
    }

    /** One blow with this much work behind it. Without a cause it counts as nobody's. */
    Struck strike(ServerLevel world, BlockPos pos, ServerPlayer cause, double work) {
        if (!world.hasChunkAt(pos)) return new Struck(0, 0, work, false);
        var state = world.getBlockState(pos);
        if (!bears(world, pos, state) || !allowed(world, pos, state, cause)) return new Struck(0, 0, work, false);
        var material = material(state);
        var wall = ManaGround.wall(world, pos);
        double stress = fall(world, pos, state).stress + (wall == null ? 0 : BlockStress.fromPressure(material, wall.pressure(), wall.strength()));
        double had = damage(pos, state);
        var blow = BlockStress.blow(material, Matter.bonds(state.getDestroySpeed(world, pos)), had, stress, work);
        // It rings out before the block goes, so that this heat ends where the block's own does.
        int heat = ThermalStorage.get(world).warm(world, pos, (int) blow.spring());
        boolean broke = blow.damage() > had && crack(world, pos, state, blow.damage(), cause);
        return new Struck(blow.fracture(), heat, blow.left() + blow.spring() - heat, broke);
    }

    /** Sets the damage of a block, and breaks it at 1. */
    private boolean crack(ServerLevel world, BlockPos pos, BlockState state, double damage, ServerPlayer cause) {
        if (damage >= 1) {
            var heat = ThermalStorage.get(world);
            int own = -heat.warm(world, pos, Energy.AMBIENT - heat.read(pos, state, world.getGameTime()).heat());
            if (world.destroyBlock(pos, true, cause)) {
                forget(world, pos);
                share(world, pos, own);
                return true;
            }
            heat.warm(world, pos, own);
            damage = Math.nextDown(1.0);
        }
        put(world, pos, state, damage);
        return false;
    }

    /** What a broken block had more or less than its surroundings goes to the solid blocks around it. In open air it blows away. */
    private static void share(ServerLevel world, BlockPos pos, int units) {
        var solid = Arrays.stream(Direction.values()).map(pos::relative)
                .filter(p -> world.hasChunkAt(p) && CarvedShape.solid(world.getBlockState(p), world, p)).toList();
        for (int i = 0; i < solid.size(); i++)
            ThermalStorage.get(world).warm(world, solid.get(i), units / solid.size() + (i < Math.abs(units % solid.size()) ? Integer.signum(units) : 0));
    }

    /**
     * Moves heat from a block into bonds, or back when negative. Blocks count heat in whole units, so the rest waits for the
     * next one. Returns what the bonds got.
     */
    private double trade(ServerLevel world, BlockPos from, double wanted) {
        double all = owed + wanted;
        int whole = (int) all, moved = whole == 0 ? 0 : -ThermalStorage.get(world).warm(world, from, -whole);
        double got = wanted - (whole - moved);
        got = wanted > 0 ? Math.max(0, got) : Math.min(0, got);
        owed += got - moved;
        setDirty();
        return got;
    }

    /** Heat near its melting point closes the cracks in metal. */
    void mend(ServerLevel world, BlockPos pos, BlockState state, double seconds) {
        double had = damage(pos, state), bonds = Matter.bonds(Math.max(0, state.getDestroySpeed(world, pos)));
        double now = BlockStress.healed(material(state), had, ThermalStorage.get(world).read(pos, state, world.getGameTime()).heat(), seconds);
        if (now >= had || bonds == 0) return;
        put(world, pos, state, had + trade(world, pos, (now - had) * bonds) / bonds);
    }

    /** Heals a block and shows its cracks again. */
    private void look(ServerLevel world, BlockPos pos, long now) {
        var site = sites.get(pos.asLong());
        if (site == null || !world.hasChunkAt(pos)) return;
        var state = world.getBlockState(pos);
        if (!site.block.equals(key(state))) {
            forget(world, pos);
            return;
        }
        // Nobody watched an unloaded block, so it counts for no more than two rounds.
        mend(world, pos, state, Math.clamp(now - site.looked, 0, 2 * ROUND) / (double) SECOND);
        site = sites.get(pos.asLong());
        if (site == null) return;
        sites.put(pos.asLong(), new Site(site.block, site.damage, site.crack, now));
        show(world, pos, site);
    }

    void put(ServerLevel world, BlockPos pos, BlockState state, double damage) {
        var old = sites.get(pos.asLong());
        if (old != null && !old.block.equals(key(state))) {
            forget(world, pos);
            old = null;
        }
        if (damage < NOTHING) {
            if (old != null) forget(world, pos);
            return;
        }
        if (old != null) ranks.remove(new Rank(old.damage, pos.asLong()));
        var site = new Site(key(state), damage, old == null ? cracks++ : old.crack, old == null ? world.getGameTime() : old.looked);
        sites.put(pos.asLong(), site);
        ranks.add(new Rank(damage, pos.asLong()));
        setDirty();
        if (old == null || stage(old) != stage(site)) show(world, pos, site);
        if (sites.size() > LIMIT) close(world, BlockPos.of(ranks.first().pos));
    }

    /** No room for this one any more. Its bonds close and give back what they took. */
    private void close(ServerLevel world, BlockPos pos) {
        if (world.hasChunkAt(pos)) {
            var state = world.getBlockState(pos);
            trade(world, pos, -damage(pos, state) * Matter.bonds(Math.max(0, state.getDestroySpeed(world, pos))));
        }
        forget(world, pos);
    }

    private void forget(ServerLevel world, BlockPos pos) {
        var site = sites.remove(pos.asLong());
        if (site == null) return;
        ranks.remove(new Rank(site.damage, pos.asLong()));
        world.destroyBlockProgress(site.crack, pos, -1);
        setDirty();
    }

    /** Fine cracks do not show, which is what -1 means to the client. */
    private static int stage(Site site) { return site.damage < FINE ? -1 : Math.min(STAGES - 1, (int) (site.damage * STAGES)); }

    /** The game sends this only to players within 32 blocks. */
    private static void show(ServerLevel world, BlockPos pos, Site site) { world.destroyBlockProgress(site.crack, pos, stage(site)); }

    static BlockStrain load(CompoundTag tag, HolderLookup.Provider registries) {
        var strain = new BlockStrain();
        double owed = tag.getDouble("owed");
        if (Math.abs(owed) < 2) strain.owed = owed;
        var list = tag.getList("blocks", Tag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(list.size(), LIMIT); i++) {
            var row = list.getCompound(i);
            long pos = row.getLong("pos");
            double damage = row.getDouble("damage");
            if (!(damage >= NOTHING && damage < 1) || strain.sites.containsKey(pos)) continue;
            strain.sites.put(pos, new Site(row.getString("block"), damage, cracks++, Math.max(0, row.getLong("looked"))));
            strain.ranks.add(new Rank(damage, pos));
        }
        return strain;
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var list = new ListTag();
        sites.forEach((pos, site) -> {
            var row = new CompoundTag();
            row.putLong("pos", pos);
            row.putString("block", site.block);
            row.putDouble("damage", site.damage);
            row.putLong("looked", site.looked);
            list.add(row);
        });
        tag.put("blocks", list);
        tag.putDouble("owed", owed);
        return tag;
    }
}
