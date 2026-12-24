package vectorregnum.neoforge;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import vectorregnum.core.circle.SpellArtifact;
import vectorregnum.neoforge.progression.ProgressionContent;

/** A damaged tablet keeps its carved spell but cannot go back into the world until repaired. */
public final class CarvedTabletItem extends BlockItem {
    public CarvedTabletItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public InteractionResult place(BlockPlaceContext context) {
        if (CircleAuthoringService.readArtifact(context.getItemInHand())
                .filter(artifact -> artifact.state() == SpellArtifact.State.DAMAGED).isPresent()) {
            return context.getPlayer() == null ? InteractionResult.FAIL : mend(context.getPlayer(), context.getHand());
        }
        return super.place(context);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var held = player.getItemInHand(hand);
        if (CircleAuthoringService.readArtifact(held)
                .filter(artifact -> artifact.state() == SpellArtifact.State.DAMAGED).isEmpty()) return super.use(level, player, hand);
        var result = mend(player, hand);
        return new InteractionResultHolder<>(result, player.getItemInHand(hand));
    }

    /** One strand of mana thread from the other hand closes the cracks. Its mana is the work. */
    private static InteractionResult mend(Player player, InteractionHand hand) {
        var other = hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        var thread = player.getItemInHand(other);
        if (!thread.is(ProgressionContent.MANA_THREAD.get())) {
            if (!player.level().isClientSide()) player.displayClientMessage(
                    Component.translatable("message.vector_regnum.damaged_tablet").withStyle(ChatFormatting.RED), true);
            return InteractionResult.FAIL;
        }
        if (player.level().isClientSide()) return InteractionResult.SUCCESS;
        var tablet = player.getItemInHand(hand);
        var mended = CircleAuthoringService.createArtifactStack(
                CircleAuthoringService.readArtifact(tablet).orElseThrow().repair().artifact());
        thread.consume(1, player);
        tablet.shrink(1);
        if (tablet.isEmpty()) player.setItemInHand(hand, mended);
        else if (!player.getInventory().add(mended)) player.drop(mended, false);
        player.level().playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, .7F * vectorregnum.core.physics.Strike.loudness(vectorregnum.neoforge.progression.ManaThreadItem.HELD), 1.2F);
        player.displayClientMessage(Component.translatable("message.vector_regnum.tablet_mended")
                .withStyle(ChatFormatting.AQUA), true);
        if (player instanceof net.minecraft.server.level.ServerPlayer mender)
            TutorialProgress.awardForSurvival(mender, TutorialProgress.Step.MENDING);
        return InteractionResult.CONSUME;
    }
}
