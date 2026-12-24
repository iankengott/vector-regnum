package vectorregnum.neoforge.progression;

import java.util.Comparator;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.physics.Alloy;
import vectorregnum.neoforge.VectorRegnumContent;
import vectorregnum.neoforge.presentation.ServerTraces;

/**
 * A smith strikes a lump of alloy that lies on a block. {@link Alloy#struck} says what a blow does to metal. No mana
 * is spent: the work comes out of the smith's own body, as hunger. Whoever stands at the block can strike, so
 * two people can work one lump. Keeping strangers away from it is its owner's job (Ian, December 23).
 */
final class HammerBlow {
    /** Blows at full strength need something under them as hard as stone. Softer ground swallows the rest. */
    private static final float FIRM = 1.5F;
    /** A blow of a smith's hammer makes its owner as hungry as any other blow does. */
    private static final double HUNGER = .1 / 8;

    private HammerBlow() {}

    /** The lump lying on this block, the one closest to where it was struck. */
    private static ItemEntity target(UseOnContext context) {
        var pos = context.getClickedPos();
        return context.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(pos).expandTowards(0, .5, 0),
                        item -> item.getOnPos().equals(pos) && item.getItem().getItem() instanceof AlloyItem && AlloyItem.lump(item.getItem()) != null)
                .stream().min(Comparator.comparingDouble(item -> item.position().distanceToSqr(context.getClickLocation()))).orElse(null);
    }

    /**
     * @param work the most work a blow can do, in the same units as heat
     * @param speed blows a second
     * @param hardness of the hammer's own head. Against harder metal it dents itself instead
     */
    static InteractionResult strike(UseOnContext context, double work, double speed, double hardness) {
        var player = context.getPlayer();
        var level = context.getLevel();
        var pos = context.getClickedPos();
        var hammer = context.getItemInHand();
        if (player == null) return InteractionResult.PASS;
        var item = target(context);
        if (item == null) return InteractionResult.PASS;
        // Refusing here, not passing, keeps the other hand from striking or placing something meanwhile.
        if (player.getCooldowns().isOnCooldown(hammer.getItem()) || AlloyItem.lump(item.getItem()).metal().molten() || !level.mayInteract(player, pos) || !player.mayUseItemAt(pos, context.getClickedFace(), hammer))
            return InteractionResult.FAIL;
        // Hunger pays for the work, so there has to be some food left to pay with.
        if (player.getFoodData().getFoodLevel() == 0 && !player.hasInfiniteMaterials()) {
            if (!level.isClientSide()) player.displayClientMessage(Component.translatable("message.vector_regnum.too_hungry"), true);
            return InteractionResult.FAIL;
        }
        if (!(level instanceof ServerLevel world)) return InteractionResult.SUCCESS;

        var before = AlloyItem.lump(item.getItem());
        var metal = before.metal();
        float under = world.getBlockState(pos).getDestroySpeed(world, pos);
        double firm = under < 0 ? 1 : Math.min(1, under / FIRM), bite = Math.min(1, hardness / metal.hardness());
        var after = AlloyItem.struck(world, item.position(), before, work * firm * bite);
        // An item shares its stack with the last packet, so a change needs a copy to be seen.
        var worked = item.getItem().copy();
        worked.set(ProgressionContent.ALLOY, after);
        item.setItem(worked);

        player.causeFoodExhaustion((float) (HUNGER * work));
        // One arm swings them all, so changing hammers is no faster.
        for (var each : SmithContent.hammers()) player.getCooldowns().addCooldown(each, (int) Math.round(20 / speed));
        wear(hammer, (int) Math.clamp(Math.round(metal.hardness() / hardness), 1, 4), player, context.getHand());

        double glow = Math.clamp((metal.heat() - 400) / 400, 0, 1);
        // Hot metal gives a dull sound and cold, strained metal rings.
        world.playSound(null, pos, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 1.2F * vectorregnum.core.physics.Strike.loudness(work * firm * bite), (float) (1.7 - .7 * metal.landing(metal.heat())));
        // Sparks fly off glowing metal, a few more the hotter it is.
        var from = item.position().add(0, .12, 0);
        for (int i = 0; i < Math.ceil(4 * glow); i++) {
            double way = world.random.nextDouble() * Math.TAU, far = .25 + .35 * world.random.nextDouble();
            ServerTraces.heatFlow(world, from, from.add(far * Math.cos(way), .1 + .25 * world.random.nextDouble(), far * Math.sin(way)), new Vec3(0, 1, 0), 24, i);
        }
        var other = player.getItemInHand(context.getHand() == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
        if (other.is(VectorRegnumContent.RESONANCE_LENS.get())) player.displayClientMessage(Component.translatable("message.vector_regnum.alloy_struck",
                AlloyItem.reading(after, player.getUUID()), Math.round(after.metal().heat())), true);
        return InteractionResult.CONSUME;
    }

    /** The metal of a head that cracks is lost, as with any tool, but its mana is not. */
    static void wear(ItemStack hammer, int amount, net.minecraft.world.entity.LivingEntity holder, InteractionHand hand) {
        var lump = AlloyItem.lump(hammer);
        hammer.hurtAndBreak(amount, holder, net.minecraft.world.entity.LivingEntity.getSlotForHand(hand));
        if (hammer.isEmpty() && lump != null && holder.level() instanceof ServerLevel world)
            vectorregnum.neoforge.LooseMana.get(world).spill(holder.position(), lump.mana() + lump.metal().woven());
    }
}
