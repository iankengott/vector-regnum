package vectorregnum.neoforge.progression;

import java.util.List;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/**
 * One first-chunk transport that committed during its fresh source-debit tick.
 * The path is source to receiver, not a record of independently simulated edges.
 */
record CommittedManaTransport(long tick, List<BlockPos> sourceToReceiver, Direction receiverEntryDirection,
                              int asked, int extracted, int delivered, int dissipated) {
    CommittedManaTransport {
        Objects.requireNonNull(sourceToReceiver, "transport path");
        if (sourceToReceiver.size() < 2
                || sourceToReceiver.size() > ManaTransportRules.ConduitTier.RESONANT.maximumDistance() + 2
                || tick < 0 || asked <= 0 || asked > ManaReservoirBlockEntity.INPUT_PER_PULL
                || delivered <= 0 || extracted < delivered || extracted > asked
                || dissipated != extracted - delivered || receiverEntryDirection == null) {
            throw new IllegalArgumentException("Invalid committed mana transport");
        }
        sourceToReceiver = sourceToReceiver.stream().map(BlockPos::immutable).toList();
        Direction last = null;
        for (int index = 1; index < sourceToReceiver.size(); index++) {
            BlockPos from = sourceToReceiver.get(index - 1), to = sourceToReceiver.get(index);
            last = Direction.fromDelta(to.getX() - from.getX(), to.getY() - from.getY(), to.getZ() - from.getZ());
            if (last == null || !from.relative(last).equals(to))
                throw new IllegalArgumentException("Invalid mana transport route edge");
        }
        if (last != receiverEntryDirection)
            throw new IllegalArgumentException("Invalid mana transport entry direction");
    }
}
