package vectorregnum.neoforge;

import java.util.Locale;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;

/** A passive material instrument. It observes the first visible surface, never hidden blocks or entities. */
public final class ResonanceLensItem extends Item {
    private static final String MESSAGE = "message.vector_regnum.resonance_lens.";

    public enum HeatResponse { BLOCKS, SLOW, STEADY, FAST }
    public enum LightResponse { TRANSMITS, FILTERS, REFLECTS, BLOCKS }
    public record Reading(HeatResponse heat, LightResponse light) {}

    public ResonanceLensItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        if (context.getLevel().isClientSide()) return InteractionResult.SUCCESS;
        if (!(context.getPlayer() instanceof ServerPlayer player) || player.isSpectator()) {
            return InteractionResult.FAIL;
        }
        var reading = read(player, context.getClickedPos());
        var message = reading.<Component>map(value -> Component.translatable(MESSAGE + "reading",
                label("heat.", value.heat()), label("light.", value.light())))
                .orElseGet(() -> Component.translatable(MESSAGE + "denied"));
        player.sendSystemMessage(message, true);
        return reading.isPresent() ? InteractionResult.CONSUME : InteractionResult.FAIL;
    }

    public static Optional<Reading> read(ServerPlayer player, BlockPos surface) {
        var chunk = InstrumentSight.visiblePermittedChunk(player, surface);
        if (chunk == null) return Optional.empty();
        var state = chunk.getBlockState(surface);

        int throughput = ThermalStorage.material(state).throughput;
        HeatResponse heat = throughput == 0 ? HeatResponse.BLOCKS : throughput >= 96 ? HeatResponse.FAST
                : throughput >= 32 ? HeatResponse.STEADY : HeatResponse.SLOW;
        LightResponse light = switch (OpticalWorld.material(state)) {
            case AIR, WATER, ICE, GLASS -> LightResponse.TRANSMITS;
            case FILTERED_GLASS -> LightResponse.FILTERS;
            case MIRROR -> LightResponse.REFLECTS;
            case OPAQUE, BLOCKED -> LightResponse.BLOCKS;
        };
        return Optional.of(new Reading(heat, light));
    }

    private static Component label(String category, Enum<?> response) {
        return Component.translatable(MESSAGE + category + response.name().toLowerCase(Locale.ROOT));
    }
}
