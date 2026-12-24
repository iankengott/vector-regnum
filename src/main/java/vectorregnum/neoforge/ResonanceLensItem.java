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
    public enum LightResponse { TRANSMITS, FILTERS, REFLECTS, ABSORBS, PARTLY, SCATTERS, BLOCKS }
    /** At the block's present heat, which changes how open it is. */
    public enum ManaResponse { PASSES, SLOWS, HOLDS, BLOCKS }
    public record Reading(HeatResponse heat, LightResponse light, ManaResponse mana) {}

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
                label("heat.", value.heat()), label("light.", value.light()), mana(player, context.getClickedPos(), value.mana())))
                .orElseGet(() -> Component.translatable(MESSAGE + "denied"));
        long gates = reading.isPresent() ? gates(player, context.getClickedPos()) : 0;
        player.sendSystemMessage(gates == 0 ? message : Component.translatable(MESSAGE + "inscription",
                String.format(Locale.ROOT, "%,d", gates)), true);
        return reading.isPresent() ? InteractionResult.CONSUME : InteractionResult.FAIL;
    }

    /** Quantum sigils in the lines of a carved spell, or 0 where no working spell is carved. */
    public static long gates(ServerPlayer player, BlockPos carving) {
        var circle = player.serverLevel().getBlockEntity(carving) instanceof SpellTabletBlockEntity carved
                ? carved.inscription() : null;
        return circle == null ? 0 : CircleAuthoringService.quantumSigils(player, circle);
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
            case OPAQUE -> CarvedShape.solid(state, player.serverLevel(), surface)
                    ? darkness(OpticalWorld.absorbed(100, player.serverLevel(), surface, state)) : LightResponse.BLOCKS;
            case BLOCKED -> LightResponse.BLOCKS;
        };
        double open = ManaGround.open(state, surface, ThermalStorage.get(player.serverLevel()), player.serverLevel().getGameTime());
        ManaResponse mana = open >= .7 ? ManaResponse.PASSES : open >= .4 ? ManaResponse.SLOWS
                : open > 0 ? ManaResponse.HOLDS : ManaResponse.BLOCKS;
        return Optional.of(new Reading(heat, light, mana));
    }

    /** A sealed block also tells how much its whole wall holds and what presses on it now. */
    static Component mana(ServerPlayer player, BlockPos surface, ManaResponse response) {
        var wall = response == ManaResponse.BLOCKS ? ManaGround.wall(player.serverLevel(), surface) : null;
        if (wall == null) return label("mana.", response);
        return Component.translatable(MESSAGE + "mana." + (wall.pressure() > wall.strength() ? "seeps" : "wall"),
                Math.round(wall.strength()), LooseMana.amount(wall.pressure()));
    }

    private static LightResponse darkness(int percent) {
        return percent >= 67 ? LightResponse.ABSORBS : percent > 33 ? LightResponse.PARTLY : LightResponse.SCATTERS;
    }

    private static Component label(String category, Enum<?> response) {
        return Component.translatable(MESSAGE + category + response.name().toLowerCase(Locale.ROOT));
    }
}
