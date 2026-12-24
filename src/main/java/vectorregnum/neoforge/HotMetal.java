package vectorregnum.neoforge;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import vectorregnum.core.physics.Alloy;
import vectorregnum.core.physics.Energy;
import vectorregnum.neoforge.progression.AlloyItem;

/**
 * Metal that is not a block shares its heat with everything around it: the block it lies on, the air or the
 * blocks on its other sides, or the water it is in. What it gives, they get. Water carries the heat off.
 */
@EventBusSubscriber(modid = VectorRegnumMod.MOD_ID)
public final class HotMetal {
    /** Heat a second for each degree of difference, for a lump of four ingots. A bigger one has more surface, but not as much more. Provisional. */
    private static final double WATER = 1, TOUCH = .3, AIR = .009;
    private static final int SECOND = 20;
    /** Air carries heat up best and down worst, as {@link Energy#diffuse} has it. */
    private static final double RISING = 16 / 33.0, BESIDE = 4 / 33.0, SINKING = 1 / 33.0;

    /** Heat of plain ingots on the ground, or of those that somebody carries. */
    public record Warmth(double heat, int count) {
        static final Warmth NONE = new Warmth(Energy.AMBIENT, 1);
        static final Codec<Warmth> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.doubleRange(0, Energy.CAPACITY).fieldOf("heat").forGetter(Warmth::heat),
                Codec.intRange(1, Integer.MAX_VALUE).fieldOf("count").forGetter(Warmth::count)).apply(i, Warmth::new));
        /** Cold ingots that joined the heap share in its heat. */
        double of(int now) { return now <= count ? heat : Energy.AMBIENT + (heat - Energy.AMBIENT) * count / now; }
        /** One heap made of two. */
        Warmth with(Warmth other) { return new Warmth((heat * count + other.heat * other.count) / ((double) count + other.count), count + other.count); }
    }

    private HotMetal() {}

    /** Which metal a plain ingot is, in the order of {@link Alloy.Metal}, or -1. */
    private static int metal(ItemStack stack) {
        int metal = stack.is(Items.COPPER_INGOT) ? 0 : stack.is(Items.GOLD_INGOT) ? 1 : stack.is(Items.IRON_INGOT) ? 2
                : stack.is(Items.NETHERITE_INGOT) ? 3 : -1;
        return metal < 0 || !stack.isComponentsPatchEmpty() ? -1 : metal;
    }

    static double warmth(ItemEntity drop) {
        return drop.hasData(PlayerAttachmentContent.INGOT_WARMTH) ? drop.getData(PlayerAttachmentContent.INGOT_WARMTH).of(drop.getItem().getCount()) : Energy.AMBIENT;
    }

    /** A plain ingot that has just come out of a fire. */
    static void heated(ItemEntity drop, double heat) {
        if (metal(drop.getItem()) >= 0) drop.setData(PlayerAttachmentContent.INGOT_WARMTH, new Warmth(heat, drop.getItem().getCount()));
    }

    /** Forgets the heat of drops whose heat has gone elsewhere. */
    static void spent(ItemEntity drop) { drop.removeData(PlayerAttachmentContent.INGOT_WARMTH); }

    /** Ingots that are picked up take their heat along. */
    @SubscribeEvent
    public static void pickedUp(ItemEntityPickupEvent.Post event) {
        var drop = event.getItemEntity();
        int taken = event.getOriginalStack().getCount() - event.getCurrentStack().getCount();
        if (taken <= 0 || !drop.hasData(PlayerAttachmentContent.INGOT_WARMTH) || !(event.getPlayer() instanceof ServerPlayer player)) return;
        missed(player.serverLevel(), drop, event.getOriginalStack().getCount());
        double heat = drop.getData(PlayerAttachmentContent.INGOT_WARMTH).of(event.getOriginalStack().getCount());
        carry(player, new Warmth(heat, taken));
        if (event.getCurrentStack().isEmpty()) spent(drop);
        else drop.setData(PlayerAttachmentContent.INGOT_WARMTH, new Warmth(heat, event.getCurrentStack().getCount()));
    }

    /** Nobody tells when only some of a heap is taken. Their heat stays where they lay. */
    private static void missed(ServerLevel world, ItemEntity drop, int now) {
        var warm = drop.getData(PlayerAttachmentContent.INGOT_WARMTH);
        if (warm.count <= now) return;
        leave(world, drop.blockPosition(), (warm.heat - Energy.AMBIENT) * Alloy.mass(warm.count - now));
        drop.setData(PlayerAttachmentContent.INGOT_WARMTH, new Warmth(warm.heat, now));
    }

    private static void carry(ServerPlayer player, Warmth more) {
        player.setData(PlayerAttachmentContent.INGOT_WARMTH,
                player.hasData(PlayerAttachmentContent.INGOT_WARMTH) ? player.getData(PlayerAttachmentContent.INGOT_WARMTH).with(more) : more);
    }

    /** What somebody carries shares its heat with the air and the blocks around them, as a lump in the pack does. */
    @SubscribeEvent
    public static void carried(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.serverLevel().getGameTime() % SECOND != 0
                || !player.hasData(PlayerAttachmentContent.INGOT_WARMTH)) return;
        var warm = player.getData(PlayerAttachmentContent.INGOT_WARMTH);
        double heat = shared(player.serverLevel(), player.position(), null, player.isInWater(), warm.count, warm.heat);
        if (heat == Energy.AMBIENT) player.removeData(PlayerAttachmentContent.INGOT_WARMTH);
        else player.setData(PlayerAttachmentContent.INGOT_WARMTH, new Warmth(heat, warm.count));
    }

    /**
     * Ingots that are gone for any other reason, into a hopper, onto another heap or in a fire, leave their heat with the
     * heap beside them or with the place where they lay. So does somebody who dies.
     */
    @SubscribeEvent
    public static void gone(EntityLeaveLevelEvent event) {
        var entity = event.getEntity();
        if (!(event.getLevel() instanceof ServerLevel world) || !(entity instanceof ItemEntity || entity instanceof ServerPlayer)
                || entity.getRemovalReason() == null || !entity.getRemovalReason().shouldDestroy()
                || !entity.hasData(PlayerAttachmentContent.INGOT_WARMTH)) return;
        var warm = entity.getData(PlayerAttachmentContent.INGOT_WARMTH);
        entity.removeData(PlayerAttachmentContent.INGOT_WARMTH);
        leave(world, entity.blockPosition(), (warm.heat - Energy.AMBIENT) * Alloy.mass(warm.count));
    }

    /** Puts heat into the block below this place, then the place itself, then those around it. What they cannot hold leaves with the air. */
    private static void leave(ServerLevel world, BlockPos at, double units) {
        int left = (int) Math.floor(units + world.random.nextDouble());
        var storage = ThermalStorage.get(world);
        for (var pos : List.of(at.below(), at, at.north(), at.south(), at.east(), at.west(), at.above())) {
            if (left == 0) return;
            if (!world.isOutsideBuildHeight(pos)) left -= storage.warm(world, pos, left);
        }
    }

    @SubscribeEvent
    public static void tick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof ItemEntity drop) || drop.tickCount % SECOND != 0 || !(drop.level() instanceof ServerLevel world)
                || metal(drop.getItem()) < 0) return;
        var under = drop.onGround() ? drop.getOnPos() : null;
        if (drop.hasData(PlayerAttachmentContent.INGOT_WARMTH)) missed(world, drop, drop.getItem().getCount());
        double before = warmth(drop);
        if (before == Energy.AMBIENT && (under == null || !ThermalStorage.get(world).holds(under))) return;
        double heat = shared(world, drop.position(), under, drop.isInWater(), drop.getItem().getCount(), before);
        if (heat == Energy.AMBIENT) drop.removeData(PlayerAttachmentContent.INGOT_WARMTH);
        else drop.setData(PlayerAttachmentContent.INGOT_WARMTH, new Warmth(heat, drop.getItem().getCount()));
    }

    /**
     * What is left of the heat of this much metal after a second.
     *
     * @param under the block it lies on, or null when it lies on none
     */
    public static double shared(ServerLevel world, Vec3 at, BlockPos under, boolean inWater, int ingots, double heat) {
        double surface = Math.pow(ingots / 4.0, 2 / 3.0), mass = Alloy.mass(ingots), left = heat;
        if (inWater) left -= Energy.conducted(left, Energy.AMBIENT, mass, Double.POSITIVE_INFINITY, WATER * surface) / mass;
        else {
            // Metal on a block passes heat as well as that block does. Obsidian lets none through.
            if (under != null) left -= given(world, under, left, mass, TOUCH * surface
                    * ThermalStorage.material(world.getBlockState(under)).throughput / Energy.Material.COPPER.throughput) / mass;
            var middle = BlockPos.containing(at);
            for (var side : Direction.values()) {
                if (side == Direction.DOWN && under != null) continue;
                double share = side.getStepY() == 0 ? BESIDE : side == Direction.UP == left > Energy.AMBIENT ? RISING : SINKING;
                left -= given(world, middle.relative(side), left, mass, AIR * surface * share) / mass;
            }
        }
        // Blocks count heat in whole units, so less than half of one is none.
        return Math.abs(left - Energy.AMBIENT) * mass < .5 ? Energy.AMBIENT : Math.clamp(left, 0, Energy.CAPACITY);
    }

    /** Heat that goes into one block, or out of it when that is the hotter one. */
    private static double given(ServerLevel world, BlockPos pos, double heat, double mass, double conductance) {
        if (conductance == 0) return 0;
        var chunk = world.isOutsideBuildHeight(pos) ? null : world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        // Water, the open sky and land that sleeps take it and stay as they are.
        if (chunk == null || chunk.getFluidState(pos).is(FluidTags.WATER))
            return Energy.conducted(heat, Energy.AMBIENT, mass, Double.POSITIVE_INFINITY, conductance);
        var storage = ThermalStorage.get(world);
        int there = storage.read(pos, chunk.getBlockState(pos), world.getGameTime()).heat();
        // A fraction of a unit passes as a whole one, but only that often. Nothing is lost to rounding.
        int whole = (int) Math.floor(Energy.conducted(heat, there, mass, 1, conductance) + world.random.nextDouble());
        if (whole == 0 || Math.abs(whole) / mass > Math.abs(heat - there)) return 0;
        int fitted = storage.warm(world, pos, whole);
        // Where no more places are kept warm, the heat still leaves with the air.
        return whole > 0 ? whole : fitted;
    }

    /** What metals on a hot surface have become, the heat that is left in the surface, and the mana that a remelted lump let go. */
    record Melted(Alloy metal, int surface, double freed) {}

    /**
     * Drops that lie together and the surface under them come to one heat. If the mix melts at that heat, it
     * does. Null when they are not all metal, or it is not hot enough. The surface pays for warming them too.
     */
    static Melted melt(List<ItemEntity> drops, int surface) {
        int[] ingots = new int[4];
        double mana = 0, held = surface;
        for (var drop : drops) {
            var stack = drop.getItem();
            var lump = stack.getItem() instanceof AlloyItem ? AlloyItem.lump(stack) : null;
            if (lump != null) {
                var metal = lump.metal();
                ingots[0] += metal.copper();
                ingots[1] += metal.gold();
                ingots[2] += metal.iron();
                ingots[3] += metal.netherite();
                mana += lump.mana() + metal.woven();
                held += metal.heat() * metal.mass() - (1 - metal.liquid()) * metal.ingots() * Alloy.MELTING;
                continue;
            }
            int metal = metal(stack);
            if (metal < 0) return null;
            ingots[metal] += stack.getCount();
            held += warmth(drop) * Alloy.mass(stack.getCount()) - stack.getCount() * Alloy.MELTING;
        }
        int all = ingots[0] + ingots[1] + ingots[2] + ingots[3];
        if (all < 2 || all > Alloy.MAX_INGOTS) return null;
        double heat = Math.min(Energy.CAPACITY, held / (1 + Alloy.mass(all)));
        if (heat < 0) return null;
        var melted = Alloy.melted(ingots[0], ingots[1], ingots[2], ingots[3], heat);
        // A block counts heat in whole units. The metal keeps the rest.
        return melted.molten() ? new Melted(melted.warmed(heat - (int) heat), (int) heat, mana) : null;
    }
}
