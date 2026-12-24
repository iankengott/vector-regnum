package vectorregnum.neoforge.progression;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import vectorregnum.core.physics.Alloy;
import vectorregnum.core.physics.Energy;

/**
 * An alloy on a handle. It is still that lump: it holds, leaks, passes and weaves in mana, and answers to
 * whoever it was bound to, exactly as it did before. A head that strikes hits as hard as its metal is hard
 * and lasts as long as its metal is tough, so a rushed quench makes a hammer that hits harder and cracks sooner.
 */
public final class AlloyTool extends AlloyItem {
    /** What a stack without a lump counts as, matching its colour. */
    private static final Alloy PLAIN = new Alloy(4, 0, 0, 0, 0, 0, Energy.AMBIENT);
    /** Harder metal than this bites no deeper. Provisional, as every number of the hammers. */
    private static final double HARDEST = 5;
    /** Strikes for each unit of toughness. Iron then lasts as long as a vanilla iron tool. */
    private static final int STRIKES = 125;
    /** A player's height in blocks at scale 1, standing. */
    private static final double STANDING = 1.8;

    /**
     * @param damage attack damage before the metal's hardness counts
     * @param speed strikes a second
     * @param ingots the lightest lump that makes this head
     * @param work the most work one blow does on a lump of metal, in the units of heat
     * @param height the smallest body, in blocks, that holds it without strain
     */
    public record Head(double damage, double speed, int ingots, double work, double height) {
        public static final Head STAFF = new Head(0, 0, 1, 0, 0), HAMMER = new Head(3, 1.2, 1, 8, 0), MAUL = new Head(5, .8, 8, 24, 3);
        boolean strikes() { return damage > 0; }
    }

    private final Head head;

    AlloyTool(Head head, Properties properties) {
        super((head.strikes() ? properties.durability(STRIKES) : properties.stacksTo(1)).setNoRepair());
        this.head = head;
    }

    public Head head() { return head; }

    private static Alloy metal(ItemStack stack) {
        var lump = lump(stack);
        return lump == null ? PLAIN : lump.metal();
    }

    /** Whether this lump can be put on the handle. Liquid metal does not stay on one. */
    @Override public boolean takes(Lump lump) { return lump.metal().ingots() >= head.ingots && !lump.metal().molten(); }

    /** A body too small for the head is slowed for as long as either hand holds it. */
    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity holder, int slot, boolean selected) {
        super.inventoryTick(stack, level, holder, slot, selected);
        if (level.isClientSide || !(holder instanceof Player player)
                || stack != player.getMainHandItem() && stack != player.getOffhandItem()) return;
        // Size from the attribute, not the bounding box, so that crouching or swimming changes nothing.
        if (STANDING * player.getAttributeValue(Attributes.SCALE) >= head.height - 1e-6) return;
        var slowed = player.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
        // A stronger one is left alone: adding a weaker effect would still overwrite how it is shown.
        if (slowed == null || slowed.getAmplifier() == 0 && slowed.endsWithin(9))
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 20, 0, true, false, true));
    }

    @Override
    public int getMaxDamage(ItemStack stack) {
        return head.strikes() ? Math.max(1, (int) Math.round(STRIKES * metal(stack).toughness())) : 0;
    }

    @Override
    public ItemAttributeModifiers getDefaultAttributeModifiers(ItemStack stack) {
        if (!head.strikes()) return ItemAttributeModifiers.EMPTY;
        var metal = metal(stack);
        double bite = metal.molten() ? 0 : Math.min(HARDEST, metal.hardness());
        return strikes(Math.round(10 * (head.damage + bite)) / 10.0, head.speed);
    }

    /** As the tooltip will show them: a bare hand has 1 damage and 4 strikes a second. */
    static ItemAttributeModifiers strikes(double damage, double speed) {
        return ItemAttributeModifiers.builder()
                .add(Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_ATTACK_DAMAGE_ID, damage - 1, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .add(Attributes.ATTACK_SPEED, new AttributeModifier(BASE_ATTACK_SPEED_ID, speed - 4, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .build();
    }

    @Override public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) { return head.strikes(); }

    @Override
    public void postHurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        HammerBlow.wear(stack, 1, attacker, InteractionHand.MAIN_HAND);
    }

    /** On a lump that lies on a block, a hammer works the metal. A molten head does nothing. */
    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        var metal = metal(stack);
        return head.strikes() && !metal.molten() ? HammerBlow.strike(context, head.work, head.speed, metal.hardness()) : InteractionResult.PASS;
    }

    /** On something hot enough to melt the metal, the handle burns away and the lump is left. */
    @Override
    public boolean onEntityItemUpdate(ItemStack stack, ItemEntity entity) {
        super.onEntityItemUpdate(stack, entity);
        var lump = lump(entity.getItem());
        if (entity.level() instanceof ServerLevel && lump != null && lump.metal().molten()) {
            var left = new ItemStack(ProgressionContent.ALLOY_INGOT.get());
            left.set(ProgressionContent.ALLOY, lump);
            entity.setItem(left);
        }
        return false;
    }

    /** Wear, once there is any. Until then the mana, as on a lump. */
    @Override public boolean isBarVisible(ItemStack stack) { return stack.isDamaged() || super.isBarVisible(stack); }
    @Override public int getBarWidth(ItemStack stack) {
        return stack.isDamaged() ? Math.clamp(Math.round(13 - 13F * stack.getDamageValue() / stack.getMaxDamage()), 0, 13) : super.getBarWidth(stack);
    }
    @Override public int getBarColor(ItemStack stack) {
        return stack.isDamaged() ? net.minecraft.util.Mth.hsvToRgb(Math.max(0, 1 - (float) stack.getDamageValue() / stack.getMaxDamage()) / 3, 1, 1)
                : super.getBarColor(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> lines, TooltipFlag flag) {
        super.appendHoverText(stack, context, lines, flag);
        if (head.height > 0) lines.add(Component.translatable("tooltip.vector_regnum.heavy").withStyle(ChatFormatting.GRAY));
        if (head.strikes()) lines.add(Component.translatable("tooltip.vector_regnum.hammer_use").withStyle(ChatFormatting.DARK_GRAY));
        if (head.strikes()) lines.add(Component.translatable("tooltip.vector_regnum.strikes_left",
                stack.getMaxDamage() - stack.getDamageValue(), stack.getMaxDamage()).withStyle(ChatFormatting.GRAY));
    }
}
