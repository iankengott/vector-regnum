package vectorregnum.neoforge.progression;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;

/** Player-operated mana devices. Passive conduit routing has no acting player. */
public final class ManaDeviceAccess {
    private ManaDeviceAccess() {}

    public record LinkedSource(BlockPos position, BlockState state) {}

    private static boolean current(ServerPlayer player, Level level) {
        if (player == null || !(level instanceof ServerLevel world) || !world.getServer().isSameThread())
            return false;
        return player.serverLevel() == world && player.isAlive() && !player.isRemoved()
                && !player.isSpectator() && !player.hasDisconnected()
                && world.getServer().getPlayerList().getPlayer(player.getUUID()) == player;
    }

    // Call only for a current actor. Resolve the actual block entity from a loaded
    // column, not from a saved handle or a caller's possibly stale interaction state.
    private static BlockEntity permitted(ServerPlayer player, BlockPos pos) {
        var world = player.serverLevel();
        if (pos == null || world.isOutsideBuildHeight(pos) || !world.getWorldBorder().isWithinBounds(pos))
            return null;
        var chunk = world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) return null;
        var state = chunk.getBlockState(pos);
        if (!SpellSecurityPolicy.canModifyBlock(player, pos, state)) return null;
        var device = chunk.getBlockEntity(pos);
        return device != null && !device.isRemoved() && device.getLevel() == world
                && device.getBlockPos().equals(pos) && device.getBlockState() == state ? device : null;
    }

    static boolean direct(ServerPlayer player, Level level, BlockPos pos,
            BlockState expected, BlockEntity instance) {
        return instance != null && current(player, level) && pos != null
                && player.canInteractWithBlock(pos, 0) && permitted(player, pos) == instance
                && instance.getBlockState() == expected;
    }

    static boolean directNode(ServerPlayer player, Level level, BlockPos pos, BlockState expected) {
        return current(player, level) && pos != null && player.canInteractWithBlock(pos, 0)
                && permitted(player, pos) instanceof ManaCrystalNodeBlockEntity crystal
                && crystal.getBlockState() == expected;
    }

    /** Attunement substitutes for physical reach, never for current permission. */
    public static Optional<LinkedSource> linkedSource(ServerPlayer player) {
        if (player == null || !current(player, player.serverLevel())) return Optional.empty();
        if (!player.serverLevel().dimension().location().toString().equals(ManaData.attunedDimension(player)))
            return Optional.empty();
        BlockPos pos = ManaData.attunedSource(player);
        if (!(permitted(player, pos) instanceof ManaCrystalNodeBlockEntity crystal)
                || !crystal.getBlockState().is(ProgressionContent.manaCrystalNode())) return Optional.empty();
        return Optional.of(new LinkedSource(pos, crystal.getBlockState()));
    }
}
