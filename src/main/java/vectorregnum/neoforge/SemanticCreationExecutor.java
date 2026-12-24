package vectorregnum.neoforge;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.casting.ResourceEscrow;
import vectorregnum.core.semantic.CreationForm;
import vectorregnum.core.semantic.CreationMaterial;
import vectorregnum.core.semantic.CreationSpec;
import vectorregnum.core.semantic.SemanticInstruction;
import vectorregnum.core.semantic.SemanticOpcode;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;
import vectorregnum.neoforge.effect.PersistentEffectService;

/** Server-authoritative bounded material/form placement for executable CREATE_FORM. */
public final class SemanticCreationExecutor {
    private static final int MAX_AXIS = 8;
    private static final double MAX_CAST_RANGE = 32.0;

    private SemanticCreationExecutor() { }

    static boolean permanentForm(SemanticInstruction instruction) {
        return instruction.opcode() == SemanticOpcode.CREATE_FORM && instruction.creationSpec().permanent();
    }

    private static PlacementRefused permanentRefusal() {
        return new PlacementRefused(ResourceEscrow.Outcome.POLICY_REJECTED,
                "Permanent creation requires a matter source and is not available");
    }

    public static void execute(ServerPlayer player, List<SemanticInstruction> steps) {
        if (steps.stream().anyMatch(SemanticCreationExecutor::permanentForm)) throw permanentRefusal();
        for (SemanticInstruction instruction : steps) {
            if (instruction.opcode() == SemanticOpcode.CREATE_FORM) {
                create(player, instruction.creationSpec());
            }
        }
    }

    static int create(ServerPlayer player, CreationSpec spec) {
        return create(player, spec, null);
    }

    static int create(ServerPlayer player, CreationSpec spec,
            PersistentEffectService.Batch persistentEffects) {
        if (spec.permanent()) throw permanentRefusal();
        ServerLevel world = player.serverLevel();
        boolean strict = persistentEffects != null;
        BlockPos anchor = anchor(player);
        if (anchor == null) {
            if (strict) throw new PlacementRefused(ResourceEscrow.Outcome.UNLOADED_TARGET,
                    "Creation aim crosses unloaded terrain");
            return 0;
        }
        int requested = Math.min((int) Math.ceil(spec.volume()),
                (int) Math.floor(spec.material().maximumVolume()));
        List<BlockPos> positions = positions(anchor, player.getViewVector(1.0F), spec.form(), requested);
        BlockState state = TemporarySpellContent.createdForm(spec.material()).defaultBlockState();
        var plan = new ArrayList<BlockPos>(positions.size());
        for (BlockPos pos : positions) {
            if (!available(player, pos, strict)) continue;
            if (persistentEffects != null) {
                persistentEffects.prepareBlock(pos, state.getBlock(), spec.durationTicks());
            }
            plan.add(pos);
        }

        // Plan every cell before any world write. Also recheck each at publication: an
        // earlier placement can notify blocks or mod listeners that change a later cell.
        var attempted = new ArrayList<BlockPos>(plan.size());
        var placed = new ArrayList<BlockPos>(plan.size());
        try {
            for (BlockPos pos : plan) {
                if (!available(player, pos, strict)) continue;
                attempted.add(pos);
                if (!world.setBlock(pos, state, Block.UPDATE_ALL)) {
                    if (strict) throw new PlacementRefused(ResourceEscrow.Outcome.POLICY_REJECTED,
                            "The world declined a planned creation cell");
                    continue;
                }
                placed.add(pos);
                if (persistentEffects != null) {
                    persistentEffects.trackBlock(pos, state.getBlock(), spec.durationTicks());
                }
            }
            for (BlockPos pos : placed) world.scheduleTick(pos, state.getBlock(), spec.durationTicks());
            return placed.size();
        } catch (RuntimeException failure) {
            // Every original cell was air. Never remove a different replacement made
            // by a neighbor callback or another effect while this one was publishing.
            for (BlockPos pos : attempted.reversed()) {
                try {
                    var chunk = world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
                    if (chunk != null && chunk.getBlockState(pos).equals(state)) {
                        world.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                    }
                } catch (RuntimeException cleanupFailure) {
                    if (failure != cleanupFailure) failure.addSuppressed(cleanupFailure);
                }
            }
            throw failure;
        }
    }

    static final class PlacementRefused extends RuntimeException {
        private final ResourceEscrow.Outcome outcome;

        PlacementRefused(ResourceEscrow.Outcome outcome, String detail) {
            super(detail);
            this.outcome = outcome;
        }

        ResourceEscrow.Outcome outcome() { return outcome; }
    }

    private static boolean available(ServerPlayer player, BlockPos pos, boolean strict) {
        ServerLevel world = player.serverLevel();
        if (pos.distToCenterSqr(player.position()) > MAX_CAST_RANGE * MAX_CAST_RANGE
                || world.isOutsideBuildHeight(pos) || !world.getWorldBorder().isWithinBounds(pos)) {
            if (strict) throw new PlacementRefused(ResourceEscrow.Outcome.POLICY_REJECTED,
                    "Creation shape extends outside the permitted bounds");
            return false;
        }
        var chunk = world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) {
            if (strict) throw new PlacementRefused(ResourceEscrow.Outcome.UNLOADED_TARGET,
                    "Creation shape extends into unloaded terrain");
            return false;
        }
        BlockState old = chunk.getBlockState(pos);
        if (!ManaGlowBlock.empty(old) || !SpellSecurityPolicy.canModifyBlock(player, pos, old)) {
            if (strict) throw new PlacementRefused(ResourceEscrow.Outcome.POLICY_REJECTED,
                    "Creation shape needs empty, permitted cells");
            return false;
        }
        return true;
    }

    private static BlockPos anchor(ServerPlayer player) {
        ServerLevel world = player.serverLevel();
        Vec3 eye = player.getEyePosition();
        Vec3 forward = player.getViewVector(1.0F).normalize();
        Vec3 start = eye;
        // Guard each short part of the ray before clipping it. A nearby valid
        // wall still works if chunks beyond that wall are not loaded.
        for (double distance = 4; distance <= MAX_CAST_RANGE; distance += 4) {
            Vec3 end = eye.add(forward.scale(distance));
            if (!loadedRayEnvelope(world, start, end)) return null;
            HitResult hit = world.clip(new ClipContext(start, end, ClipContext.Block.OUTLINE,
                    ClipContext.Fluid.NONE, player));
            if (hit instanceof BlockHitResult blockHit && hit.getType() == HitResult.Type.BLOCK) {
                return blockHit.getBlockPos().relative(blockHit.getDirection());
            }
            start = end;
        }
        return BlockPos.containing(eye.add(forward.scale(3.0)));
    }

    private static boolean loadedRayEnvelope(ServerLevel world, Vec3 start, Vec3 end) {
        BlockPos from = BlockPos.containing(start);
        BlockPos to = BlockPos.containing(end);
        int minX = (Math.min(from.getX(), to.getX()) - 1) >> 4;
        int maxX = (Math.max(from.getX(), to.getX()) + 1) >> 4;
        int minZ = (Math.min(from.getZ(), to.getZ()) - 1) >> 4;
        int maxZ = (Math.max(from.getZ(), to.getZ()) + 1) >> 4;
        for (int x = minX; x <= maxX; ++x) {
            for (int z = minZ; z <= maxZ; ++z) {
                if (world.getChunkSource().getChunkNow(x, z) == null) return false;
            }
        }
        return true;
    }

    static List<BlockPos> positions(BlockPos anchor, Vec3 look,
            CreationForm form, int count) {
        List<BlockPos> candidates = new ArrayList<>();
        int radius = Math.min(MAX_AXIS, Math.max(1, (int) Math.ceil(Math.cbrt(count)) + 1));
        boolean xFacing = Math.abs(look.x) >= Math.abs(look.z);
        for (int y = -radius; y <= radius; y++) {
            for (int x = -radius; x <= radius; x++) {
                for (int z = -radius; z <= radius; z++) {
                    boolean include = switch (form) {
                        case PROJECTILE -> y == 0 && z == 0 && x >= 0;
                        case FIELD -> y == 0 && x * x + z * z <= radius * radius;
                        case BARRIER -> xFacing ? x == 0 : z == 0;
                        case CONSTRUCT -> Math.abs(x) + Math.abs(y) + Math.abs(z) <= radius;
                        case SURFACE -> y == 0;
                        case VOLUME -> true;
                    };
                    if (include) candidates.add(anchor.offset(x, y, z));
                }
            }
        }
        candidates.sort(Comparator.<BlockPos>comparingInt(pos -> Math.abs(pos.getX() - anchor.getX())
                + Math.abs(pos.getY() - anchor.getY()) + Math.abs(pos.getZ() - anchor.getZ()))
                .thenComparingInt(BlockPos::getY).thenComparingInt(BlockPos::getX)
                .thenComparingInt(BlockPos::getZ));
        return List.copyOf(candidates.subList(0, Math.min(count, candidates.size())));
    }
}
