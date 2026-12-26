package vectorregnum.neoforge;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.StainedGlassBlock;
import net.minecraft.world.level.block.StainedGlassPaneBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import vectorregnum.core.physics.Optics;
import vectorregnum.core.semantic.CreationMaterial;
import vectorregnum.core.vm2.Vector3;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;

/**
 * Server-side read set for one optical path. The trace owns its origin and range;
 * this adapter never loads a chunk, changes a block or publishes a visual.
 */
public final class OpticalWorld implements Optics.World {
    // Includes corner checks and repeated visits after reflection.
    private static final int MAX_SAMPLES = 192;
    private final ServerPlayer owner;
    private final ServerLevel level;
    private final Map<BlockPos, BlockState> visited = new LinkedHashMap<>();
    private int samples;
    private boolean blocked;

    public OpticalWorld(ServerPlayer owner) {
        this.owner = owner;
        this.level = owner.serverLevel();
    }

    @Override public Optics.Material at(int x, int y, int z) { return sample(x, y, z); }

    /** Sample a checked cell. Dry pane geometry is resolved separately, not as a full cube. */
    public Optics.Material sample(int x, int y, int z) {
        if (blocked || ++samples > MAX_SAMPLES || !ownerReady()) return deny();
        var pos = new BlockPos(x, y, z);
        BlockState state = permittedState(pos);
        if (state == null) return deny();
        BlockState previous = visited.putIfAbsent(pos, state);
        if (previous != null && previous != state) return deny();
        return paneMaterial(state) != null ? Optics.Material.AIR : material(state);
    }

    @Override public Optics.PanelContact panel(int x, int y, int z, Vector3 from, Vector3 to) {
        if (blocked) return null;
        var state = visited.get(new BlockPos(x, y, z));
        if (state == null) return null;
        var plate = paneMaterial(state);
        if (plate == null) return null;
        // The vanilla pane's collision geometry comes entirely from its stored
        // connection properties. Give the query no actual world access.
        var shape = state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        double first = Double.POSITIVE_INFINITY;
        for (var box : shape.toAabbs()) {
            first = Math.min(first, Optics.boxEntry(from, to,
                    new Vector3(x + box.minX, y + box.minY, z + box.minZ),
                    new Vector3(x + box.maxX, y + box.maxY, z + box.maxZ)));
        }
        return first < 1 ? new Optics.PanelContact(first, plate) : null;
    }

    @Override public double mana(int x, int y, int z) {
        if (blocked) return 0;
        var pos = new BlockPos(x, y, z);
        return Optics.shaded(LooseMana.get(level).inBlock(pos), DarkSpell.dimming(level, pos));
    }

    /** Recheck the entire path, including air and reflective surfaces, before settlement. */
    public boolean validate() {
        if (blocked || visited.isEmpty() || !ownerReady()) return false;
        for (var entry : visited.entrySet()) {
            if (permittedState(entry.getKey()) != entry.getValue()) return false;
        }
        return true;
    }

    private Optics.Material deny() {
        blocked = true;
        return Optics.Material.BLOCKED;
    }

    private boolean ownerReady() {
        return level.getServer().isSameThread() && owner.serverLevel() == level
                && owner.isAlive() && !owner.isRemoved() && !owner.isSpectator()
                && SpellCasters.isCurrent(owner)
                && level.hasChunkAt(owner.blockPosition());
    }

    private BlockState permittedState(BlockPos pos) {
        if (level.isOutsideBuildHeight(pos) || !level.getWorldBorder().isWithinBounds(pos)) return null;
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) return null;
        var state = chunk.getBlockState(pos);
        return SpellSecurityPolicy.canModifyBlock(owner, pos, state) ? state : null;
    }

    private static Optics.Material paneMaterial(BlockState state) {
        if (!state.getFluidState().isEmpty()) return null;
        if (state.is(Blocks.GLASS_PANE)) return Optics.Material.GLASS;
        return state.getBlock().getClass() == StainedGlassPaneBlock.class
                ? Optics.Material.FILTERED_GLASS : null;
    }

    /** The light a solid block keeps as heat, by the colour it has on a map. */
    static int absorbed(int units, ServerLevel level, BlockPos pos, BlockState state) {
        var color = state.getMapColor(level, pos);
        return color == MapColor.NONE ? 0 : Optics.absorbed(units, color.col);
    }

    // Instruments describe the struck material; only dry panes opt into thin
    // geometry. Waterlogged solids and unrecognized shapes remain opaque.
    static Optics.Material material(BlockState state) {
        var plate = paneMaterial(state);
        if (plate != null) return plate;
        if (state.isAir() || state.is(Blocks.LIGHT) || state.getBlock() instanceof MageLightBlock
                || state.getBlock() instanceof ManaGlowBlock)
            return Optics.Material.AIR;
        if (state.getBlock() instanceof LiquidBlock && state.getFluidState().is(FluidTags.WATER)
                || state.is(Blocks.BUBBLE_COLUMN)
                || state.is(TemporarySpellContent.createdForm(CreationMaterial.WATER)))
            return Optics.Material.WATER;
        if (state.getBlock() instanceof StainedGlassBlock)
            return Optics.Material.FILTERED_GLASS;
        if (state.is(Blocks.GLASS)) return Optics.Material.GLASS;
        if (state.is(Blocks.ICE) || state.is(Blocks.FROSTED_ICE)
                || state.is(TemporarySpellContent.createdForm(CreationMaterial.ICE)))
            return Optics.Material.ICE;
        return switch (ThermalStorage.material(state)) {
            case IRON, GOLD -> Optics.Material.MIRROR;
            default -> Optics.Material.OPAQUE;
        };
    }
}
