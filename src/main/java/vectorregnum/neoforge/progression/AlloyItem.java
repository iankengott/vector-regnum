package vectorregnum.neoforge.progression;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.physics.Alloy;
import vectorregnum.core.physics.Energy;
import vectorregnum.core.physics.LooseManaPockets;
import vectorregnum.core.physics.MetalBond;
import vectorregnum.core.physics.VesselLeak;
import vectorregnum.core.presentation.PresentationElement;
import vectorregnum.neoforge.LooseMana;
import vectorregnum.neoforge.HotMetal;
import vectorregnum.neoforge.presentation.ServerTraces;
import vectorregnum.neoforge.presentation.WorldSignPayload;

/**
 * Metals melted together on a hot surface. What the lump can do follows from {@link Alloy}: its shares and
 * how it cooled. It shares its heat with the block it lies on and all around it, is quenched by water and cools slowly in air.
 * It holds some mana, as a staff core would, and what lets mana through also lets it out again.
 */
public class AlloyItem extends Item {
    private static final int SECOND = 20;

    /** The metal, the mana in it, and whom it has set for. */
    public record Lump(Alloy metal, double mana, MetalBond bond) {
        public Lump(Alloy metal, double mana) { this(metal, mana, MetalBond.NONE); }
        private static final Codec<Double> UNIT = Codec.doubleRange(0, 1);
        private static final Codec<Integer> COUNT = Codec.intRange(0, Alloy.MAX_INGOTS);
        private static final Codec<Alloy> METAL = RecordCodecBuilder.<int[]>create(i -> i.group(
                COUNT.optionalFieldOf("copper", 0).forGetter(m -> m[0]), COUNT.optionalFieldOf("gold", 0).forGetter(m -> m[1]),
                COUNT.optionalFieldOf("iron", 0).forGetter(m -> m[2]), COUNT.optionalFieldOf("netherite", 0).forGetter(m -> m[3]))
                .apply(i, (c, g, f, n) -> new int[] {c, g, f, n}))
                .validate(m -> m[0] + m[1] + m[2] + m[3] >= 1 && m[0] + m[1] + m[2] + m[3] <= Alloy.MAX_INGOTS
                        ? com.mojang.serialization.DataResult.success(m)
                        : com.mojang.serialization.DataResult.error(() -> "An alloy has 1 to " + Alloy.MAX_INGOTS + " ingots"))
                .xmap(m -> new Alloy(m[0], m[1], m[2], m[3], 0, 0, Energy.AMBIENT), a -> new int[] {a.copper(), a.gold(), a.iron(), a.netherite()});
        private record Whose(Optional<UUID> who, double much) {
            static Codec<Whose> codec(double most) {
                return RecordCodecBuilder.<Whose>create(i -> i.group(UUIDUtil.CODEC.optionalFieldOf("who").forGetter(Whose::who),
                        Codec.doubleRange(0, most).optionalFieldOf("much", 0.0).forGetter(Whose::much)).apply(i, Whose::new));
            }
            boolean sound() { return who.isPresent() && much > 0; }
        }
        private static final Whose NOBODY = new Whose(Optional.empty(), 0);
        private static final int MOST = 50 * Alloy.MAX_INGOTS;
        public static final Codec<Lump> CODEC = RecordCodecBuilder.create(i -> i.group(
                METAL.fieldOf("ingots").forGetter(Lump::metal),
                UNIT.optionalFieldOf("order", 0.0).forGetter(l -> l.metal.order()),
                UNIT.optionalFieldOf("stress", 0.0).forGetter(l -> l.metal.stress()),
                Codec.doubleRange(0, Energy.CAPACITY).optionalFieldOf("heat", (double) Energy.AMBIENT).forGetter(l -> l.metal.heat()),
                Codec.doubleRange(0, MOST).optionalFieldOf("mana", 0.0).forGetter(Lump::mana),
                UNIT.optionalFieldOf("grain", 0.0).forGetter(l -> l.metal.grain()),
                Whose.codec(MOST).optionalFieldOf("own_mana", NOBODY).forGetter(l -> new Whose(l.bond.giver(), l.bond.given())),
                Whose.codec(1).optionalFieldOf("bound", NOBODY).forGetter(l -> new Whose(l.bond.owner(), l.bond.strength())),
                // Only a lump at its melting heat can be part liquid. Any other is as its heat says.
                UNIT.optionalFieldOf("liquid", 1.0).forGetter(l -> l.metal.heat() == l.metal.melts() ? l.metal.liquid() : 1.0))
                .apply(i, (metal, order, stress, heat, mana, grain, own, bound, liquid) -> {
                    var whole = new Alloy(metal.copper(), metal.gold(), metal.iron(), metal.netherite(), order, stress, heat, grain, liquid);
                    var given = own.sound() ? own : NOBODY;
                    var owner = bound.sound() ? bound : NOBODY;
                    return new Lump(whole, Math.min(mana, whole.capacity()), new MetalBond(given.who, given.much, owner.who, owner.much));
                }));
        public static final StreamCodec<ByteBuf, Lump> STREAM_CODEC = ByteBufCodecs.fromCodec(CODEC);

        /** Mana that leaves takes everyone's share alike. */
        Lump with(double mana) { return new Lump(metal, mana, mana < this.mana ? bond.keep(mana / this.mana) : bond); }
        Lump poured(UUID who, double much) { return new Lump(metal, mana + much, bond.pour(who, much)); }
    }

    /** Who reads the tooltip. Only the client knows, and sets it at startup. */
    public static java.util.function.Supplier<UUID> reader = () -> null;

    protected AlloyItem(Properties properties) { super(properties); }

    public static Lump lump(ItemStack stack) { return stack.get(ProgressionContent.ALLOY); }

    public static ItemStack stack(Alloy metal, double mana) {
        var stack = new ItemStack(ProgressionContent.ALLOY_INGOT.get());
        stack.set(ProgressionContent.ALLOY, new Lump(metal, mana));
        return stack;
    }

    /** A second among whatever is around, in whatever mana is there. */
    private static void feel(ServerLevel world, Vec3 at, BlockPos under, boolean inWater, ItemStack stack) {
        var lump = lump(stack);
        if (lump == null) return;
        double heat = HotMetal.shared(world, at, under, inWater, lump.metal.ingots(), lump.metal.heat());
        if (heat == Energy.AMBIENT && lump.metal.heat() == heat) return;
        stack.set(ProgressionContent.ALLOY, settle(world, at, lump, (heat - lump.metal.heat()) * lump.metal.mass()));
    }

    /** The atoms move, and what they weave in or let go is exactly what the surroundings lose or gain. */
    private static Lump settle(ServerLevel world, Vec3 at, Lump lump, double gained) {
        var next = lump.metal.warmed(gained).rest(1, LooseMana.get(world).inBlock(BlockPos.containing(at)));
        return reworked(world, at, lump, next, next.settling(next.heat(), 1), 0);
    }

    /** One blow with this much work on a lump lying here. */
    static Lump struck(ServerLevel world, Vec3 at, Lump lump, double work) {
        var metal = lump.metal;
        double part = metal.molten() ? 0 : metal.shifted(work), lands = metal.landing(metal.heat());
        return part == 0 ? lump : reworked(world, at, lump, metal.struck(work, LooseMana.get(world).inBlock(BlockPos.containing(at))), part * lands, part * (1 - lands));
    }

    private static Lump reworked(ServerLevel world, Vec3 at, Lump lump, Alloy next, double settled, double strained) {
        var loose = LooseMana.get(world);
        double whole = LooseManaPockets.QUANTA_PER_MANA;
        double taken = Math.min(Math.rint((next.woven() - lump.metal.woven()) * whole) / whole, loose.at(at));
        next = next.withGrain(next.grainOf(lump.metal.woven() + taken));
        // Rounding at either end of the scale must not make or lose any.
        taken = next.woven() - lump.metal.woven();
        loose.exchange(at, -taken);
        double over = Math.max(0, lump.mana - next.capacity());
        loose.exchange(at, over);
        var kept = lump.with(lump.mana - over);
        return new Lump(next, kept.mana, next.molten() ? kept.bond.melted() : kept.bond.strained(strained).set(settled, next.capacity()));
    }

    /** The same slow exchange as a vial's, in fractions of a mana as a lump holds little. */
    private static void leak(ServerLevel world, Vec3 at, ItemStack stack) {
        var lump = lump(stack);
        if (lump == null) return;
        var loose = LooseMana.get(world);
        int capacity = lump.metal.capacity(), whole = (int) lump.mana;
        int out = VesselLeak.outflow(whole, capacity, lump.metal.leak(), loose.potential(at), loose.at(at), world.random.nextDouble());
        if (out == 0) return;
        double mana = lump.mana - out;
        if (mana > capacity) return;
        loose.exchange(at, out);
        stack.set(ProgressionContent.ALLOY, lump.with(mana));
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity holder, int slot, boolean selected) {
        if (!(level instanceof ServerLevel world)) return;
        if (world.getGameTime() % SECOND == 0) feel(world, holder.position(), null, holder.isInWater(), stack);
        if (world.getGameTime() % ManaVesselItem.LEAK_INTERVAL == 0) leak(world, holder.position(), stack);
    }

    @Override
    public boolean onEntityItemUpdate(ItemStack stack, ItemEntity entity) {
        if (!(entity.level() instanceof ServerLevel world)) return false;
        if (entity.getY() < world.getMinBuildHeight() - 32) spill(entity);
        if (entity.tickCount % ManaVesselItem.LEAK_INTERVAL == ManaVesselItem.LEAK_INTERVAL - 1) leak(world, entity.position(), stack);
        if (entity.tickCount % SECOND != 0) return false;
        // An item shares its stack with the last packet, so a change needs a copy to be seen.
        var next = stack.copy();
        double hot = lump(next) == null ? 0 : lump(next).metal.heat();
        feel(world, entity.position(), entity.onGround() ? entity.getOnPos() : null, entity.isInWater(), next);
        if (entity.isInWater() && hot > 400) {
            double lost = (hot - lump(next).metal.heat()) * lump(next).metal.mass();
            ServerTraces.sign(world, WorldSignPayload.Kind.HISSED, PresentationElement.WATER, entity.position(), net.minecraft.core.Direction.UP, lost / 24);
            world.playSound(null, entity.blockPosition(), SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, vectorregnum.neoforge.ThermalStorage.STEAM * vectorregnum.core.physics.Strike.loudness(lost), 1.2F);
        }
        if (!ItemStack.matches(stack, next)) entity.setItem(next);
        return false;
    }

    private static void spill(ItemEntity entity) {
        var lump = lump(entity.getItem());
        if (lump == null || lump.mana + lump.metal.woven() == 0 || !(entity.level() instanceof ServerLevel world)) return;
        entity.getItem().set(ProgressionContent.ALLOY, new Lump(lump.metal.withGrain(0), 0));
        LooseMana.get(world).spill(new Vec3(entity.getX(), Math.max(entity.getY(), world.getMinBuildHeight()), entity.getZ()),
                lump.mana + lump.metal.woven());
    }

    @Override
    public void onDestroyed(ItemEntity entity) {
        spill(entity);
        super.onDestroyed(entity);
    }

    /** Fills from a crystal that has already given up one charge. What does not fit escapes there. */
    static void charge(ServerPlayer player, ItemStack stack, BlockPos source) {
        var lump = lump(stack);
        double taken = Math.min(ManaCrystalNodeBlock.MANA_PER_CHARGE, lump.metal.capacity() - lump.mana);
        stack.set(ProgressionContent.ALLOY, lump.with(lump.mana + taken));
        LooseMana.get(player.serverLevel()).spill(Vec3.atCenterOf(source), ManaCrystalNodeBlock.MANA_PER_CHARGE - taken);
        player.serverLevel().playSound(null, source, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, .7F * vectorregnum.core.physics.Strike.loudness(taken), .8F);
        player.displayClientMessage(Component.translatable("message.vector_regnum.alloy_charged", number(lump.mana + taken), lump.metal.capacity()), true);
    }

    /** Heat that mana left in it. */
    public static void warm(ItemStack stack, double heat) {
        var lump = lump(stack);
        stack.set(ProgressionContent.ALLOY, new Lump(lump.metal.warmed(heat), lump.mana, lump.bond));
    }

    /** Whether a recipe can make this item out of such a lump. */
    public boolean takes(Lump lump) { return false; }

    static boolean canCharge(ItemStack stack) {
        var lump = lump(stack);
        return lump != null && lump.mana < lump.metal.capacity();
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        var lump = lump(stack);
        if (lump == null) return InteractionResultHolder.pass(stack);
        // Held beside a lens, the metal shows what it can do.
        var other = player.getItemInHand(hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
        if (other.is(vectorregnum.neoforge.VectorRegnumContent.RESONANCE_LENS.get())) {
            if (!level.isClientSide()) player.displayClientMessage(reading(lump, player.getUUID()), true);
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
        }
        if (player.isSecondaryUseActive() ? lump.mana >= lump.metal.capacity() : lump.mana < 1) return InteractionResultHolder.fail(stack);
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    /** As it answers to this person. */
    static Component reading(Lump lump, UUID who) {
        var metal = lump.metal;
        return Component.translatable("message.vector_regnum.alloy_reading", percent(lump.bond.openness(metal.openness(), who)),
                percent(metal.conduction()), number(metal.hardness()), number(metal.toughness()));
    }

    /**
     * While it is held to the chest its mana runs into the wielder. Crouching, the wielder's own runs into it.
     * What the metal holds back turns into its own heat.
     */
    @Override
    public void onUseTick(Level level, LivingEntity user, ItemStack stack, int left) {
        if (!(user instanceof ServerPlayer player) || left % 5 != 0) return;
        var lump = lump(stack);
        double open = lump == null ? 0 : lump.bond.openness(lump.metal.openness(), player.getUUID()), most = lump == null ? 0 : lump.metal.flow(open) / 4;
        double lost = (1 - open) / 4;
        if (lump != null && player.isSecondaryUseActive()) {
            double sent = Math.min(most, Math.min(vectorregnum.neoforge.ManaData.available(player), (lump.metal.capacity() - lump.mana) / (1 - lost)));
            if (sent < 1e-3 || !vectorregnum.neoforge.ManaData.trySpend(player, sent)) {
                player.stopUsingItem();
                return;
            }
            var full = lump.poured(player.getUUID(), Math.min(sent * (1 - lost), lump.metal.capacity() - lump.mana));
            stack.set(ProgressionContent.ALLOY, new Lump(lump.metal.warmed(sent * lost), full.mana, full.bond));
            return;
        }
        double given = Math.min(lump == null ? 0 : lump.mana, most), resisted = given * lost;
        if (given <= 0 || !vectorregnum.neoforge.ManaData.tryCreditExact(player, given - resisted)) {
            player.stopUsingItem();
            return;
        }
        var rest = lump.with(lump.mana - given);
        stack.set(ProgressionContent.ALLOY, new Lump(lump.metal.warmed(resisted), rest.mana, rest.bond));
    }

    @Override public int getUseDuration(ItemStack stack, LivingEntity user) { return 72_000; }
    @Override public UseAnim getUseAnimation(ItemStack stack) { return UseAnim.BLOCK; }
    @Override public boolean shouldCauseReequipAnimation(ItemStack before, ItemStack after, boolean changed) {
        return changed || !before.is(after.getItem());
    }
    @Override public boolean isBarVisible(ItemStack stack) { return lump(stack) != null && lump(stack).mana > 0; }
    @Override public int getBarWidth(ItemStack stack) {
        var lump = lump(stack);
        return lump == null ? 0 : (int) Math.clamp(Math.round(13 * lump.mana / lump.metal.capacity()), 1, 13);
    }
    @Override public int getBarColor(ItemStack stack) { return 0x59D9E6; }

    /** The metals' own colours by share, giving way to the glow of their heat. */
    public static int color(ItemStack stack) {
        var lump = lump(stack);
        if (lump == null) return 0xFFB87A5A;
        int[] base = {0xE0835F, 0xF7D35A, 0xD9D9DE, 0x5E5560};
        double glow = vectorregnum.core.physics.Incandescence.glow(lump.metal.heat());
        int hot = vectorregnum.core.physics.Incandescence.color(lump.metal.heat()), color = 0xFF;
        for (int shift = 16; shift >= 0; shift -= 8) {
            double sum = 0;
            for (var metal : Alloy.Metal.values()) sum += lump.metal.share(metal) * (base[metal.ordinal()] >> shift & 255);
            color = color << 8 | (int) Math.round(sum + ((hot >> shift & 255) - sum) * glow);
        }
        return color;
    }

    /** Light the hot metal gives off itself, seen also in the dark. Its alpha is how bright it looks. */
    public static int glow(ItemStack stack) {
        var lump = lump(stack);
        if (lump == null) return 0;
        double heat = lump.metal.heat();
        return (int) Math.round(255 * vectorregnum.core.physics.Incandescence.glow(heat)) << 24
                | vectorregnum.core.physics.Incandescence.color(heat);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        var lump = lump(stack);
        if (lump == null) return;
        for (var metal : Alloy.Metal.values()) {
            long count = Math.round(lump.metal.share(metal) * lump.metal.ingots());
            if (count > 0) lines.add(Component.translatable("tooltip.vector_regnum.alloy_" + metal.name().toLowerCase(Locale.ROOT), count).withStyle(ChatFormatting.GRAY));
        }
        lines.add(Component.translatable("tooltip.vector_regnum.alloy_mana", number(lump.mana), lump.metal.capacity()).withStyle(ChatFormatting.AQUA));
        if (lump.metal.grain() >= .01) lines.add(Component.translatable("tooltip.vector_regnum.alloy_grain", percent(lump.metal.grain())).withStyle(ChatFormatting.LIGHT_PURPLE));
        lump.bond.giver().ifPresent(who -> lines.add(Component.translatable("tooltip.vector_regnum.alloy_given." + whose(who),
                number(Math.round(lump.bond.given()))).withStyle(ChatFormatting.AQUA)));
        if (lump.bond.strength() >= .01) lines.add(Component.translatable("tooltip.vector_regnum.alloy_bound." + whose(lump.bond.owner().orElseThrow()),
                percent(lump.bond.strength())).withStyle(ChatFormatting.LIGHT_PURPLE));
        if (lump.metal.heat() > 400) lines.add(Component.translatable("tooltip.vector_regnum.alloy_" + (lump.metal.molten() ? "molten" : "hot")).withStyle(ChatFormatting.GOLD));
        lines.add(Component.translatable("tooltip.vector_regnum.alloy_use").withStyle(ChatFormatting.DARK_GRAY));
        if (lump.mana < lump.metal.capacity()) lines.add(Component.translatable("tooltip.vector_regnum.alloy_pour").withStyle(ChatFormatting.DARK_GRAY));
    }

    private static String whose(UUID who) { return who.equals(reader.get()) ? "you" : "other"; }

    private static String number(double value) { return String.format(Locale.ROOT, value == Math.rint(value) ? "%.0f" : "%.1f", value); }
    private static String percent(double value) { return Math.round(100 * value) + "%"; }
}
