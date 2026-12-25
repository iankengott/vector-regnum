package vectorregnum.neoforge;

import java.util.List;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.CastResult;
import vectorregnum.core.physics.HeldMana;
import vectorregnum.neoforge.progression.ManaAffinity;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ProgressionContent;

/** Room from iron: a quarter of the room, held a quarter as quietly. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class IronCapacityGameTests {
    private static final BlockPos STAND = new BlockPos(3, 2, 3), NODE = new BlockPos(3, 2, 5);

    private static ServerPlayer newcomer(GameTestHelper t) {
        var player = SpellLinkGameTests.join(t, STAND).player();
        ManaData.setForTesting(player, 0, 0);
        return player;
    }

    private static void leave(GameTestHelper t, ServerPlayer player) { t.getLevel().getServer().getPlayerList().remove(player); }

    private static void near(GameTestHelper t, double wanted, double found, double by, String why) {
        t.assertTrue(Math.abs(wanted - found) <= by, why + ": wanted " + wanted + ", found " + found);
    }

    private static void node(GameTestHelper t) {
        t.setBlock(NODE, ProgressionContent.manaCrystalNode().defaultBlockState()
                .setValue(ManaCrystalNodeBlock.CHARGE, 8)
                .setValue(ManaCrystalNodeBlock.AFFINITY, ManaAffinity.ARCANE)
                .setValue(ManaCrystalNodeBlock.NATURAL, false));
    }

    private static boolean click(GameTestHelper t, ServerPlayer player, ItemStack held) {
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        var at = t.absolutePos(NODE);
        var center = Vec3.atCenterOf(at);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, center);
        var hit = new BlockHitResult(center.add(0, 0, -.5), Direction.NORTH, at, false);
        return player.gameMode.useItemOn(player, t.getLevel(), player.getItemInHand(InteractionHand.MAIN_HAND),
                InteractionHand.MAIN_HAND, hit).consumesAction();
    }

    private static void useIron(GameTestHelper t, ServerPlayer player) {
        var shard = new ItemStack(ProgressionContent.IRON_SHARD.get());
        t.assertTrue(click(t, player, shard) && shard.isEmpty(), "the iron shard is used up on the crystal");
    }

    @GameTest(template = "empty", batch = "iron_capacity_recipe")
    public void ironShardIsCraftedFromAnIronIngot(GameTestHelper t) {
        var input = CraftingInput.of(3, 1, List.of(new ItemStack(Items.AMETHYST_SHARD),
                new ItemStack(Items.LAPIS_LAZULI), new ItemStack(Items.IRON_INGOT)));
        var made = t.getLevel().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, t.getLevel())
                .map(recipe -> recipe.value().assemble(input, t.getLevel().registryAccess())).orElse(ItemStack.EMPTY);
        t.assertTrue(made.is(ProgressionContent.IRON_SHARD.get()) && made.getCount() == 1, "made " + made);
        t.succeed();
    }

    @GameTest(template = "empty", batch = "iron_capacity_quality")
    public void ironGivesAQuarterAndIsRemembered(GameTestHelper t) {
        node(t);
        var player = newcomer(t);
        try {
            t.assertTrue(ManaData.quality(player) == 1, "a new body is as quiet as ever");
            useIron(t, player);
            t.assertValueEqual(ManaData.capacity(player), 75.0, "a quarter of the room");
            t.assertValueEqual(ManaData.quality(player), .25, "all of it iron");
            t.assertTrue(TutorialProgress.reached(player, "crystal_harvest"), "iron completes the capacity step");
            t.assertTrue(click(t, player, new ItemStack(ProgressionContent.MANA_CRYSTAL_SHARD.get())), "a crystal shard still works");
            t.assertValueEqual(ManaData.capacity(player), 375.0, "both together");
            near(t, 1 - 75 / 375.0 * .75, ManaData.quality(player), 1e-12, "weighed by what gave it");

            var reborn = t.getLevel().getServer().getPlayerList().respawn(player, false, Entity.RemovalReason.KILLED);
            player = reborn;
            t.assertValueEqual(ManaData.capacity(reborn), 375.0, "room is kept through death");
            t.assertValueEqual(ManaData.ironCapacity(reborn), 75.0, "and what gave it");

            var other = newcomer(t);
            try {
                other.load(player.saveWithoutId(new net.minecraft.nbt.CompoundTag()));
                t.assertValueEqual(ManaData.ironCapacity(other), 75.0, "saved through logout");
            } finally { leave(t, other); }
        } finally { leave(t, player); }
        t.succeed();
    }

    @GameTest(template = "empty", batch = "iron_capacity_leaks")
    public void ironRoomLeaksFasterIntoLightAndHeat(GameTestHelper t) {
        var player = newcomer(t);
        var loose = LooseMana.get(t.getLevel());
        try {
            ManaData.setForTesting(player, 5_000, 5_000);
            player.setData(PlayerAttachmentContent.IRON_CAPACITY, 5_000.0);
            double shone = loose.shone();
            BodyHeat.second(player);
            double gone = 5_000 - ManaData.available(player);
            near(t, 5_000 - HeldMana.left(5_000, 1, .25), gone, .01, "it leaves by the law for its quality");
            t.assertTrue(gone > 10 * (5_000 - HeldMana.left(5_000, 1)), "far faster than from crystal room: " + gone);
            near(t, gone, loose.shone() - shone, .01, "all of it is counted");
            near(t, gone / 2, BodyHeat.of(player), .01, "half is heat and half is light");
        } finally { leave(t, player); }
        t.succeed();
    }

    /** One iron shard has room for 75. A close charge brings more than that, and the rest lies at the player's feet. */
    @GameTest(template = "empty", batch = "iron_capacity_draw")
    public void aChargeThatDoesNotFitGivesWhatFits(GameTestHelper t) {
        node(t);
        var player = newcomer(t);
        var loose = LooseMana.get(t.getLevel());
        try {
            useIron(t, player);
            double before = loose.total();
            t.assertTrue(click(t, player, ItemStack.EMPTY), "the crystal is drawn from");
            t.assertValueEqual(t.getBlockState(NODE).getValue(ManaCrystalNodeBlock.CHARGE), 7, "one charge is spent");
            double held = ManaData.available(player);
            t.assertTrue(held > 0 && held <= 75, "the body fills: " + held);
            var center = Vec3.atCenterOf(t.absolutePos(NODE));
            int offered = vectorregnum.neoforge.progression.ManaDrawRules.offeredMana(ManaCrystalNodeBlock.MANA_PER_CHARGE,
                    player.position().distanceTo(center), ManaAffinity.ARCANE, ManaData.channelAffinity(player));
            t.assertValueEqual(held, (double) Math.min(75, offered), "with what fits");
            t.assertTrue(loose.total() - before <= ManaCrystalNodeBlock.MANA_PER_CHARGE - held + .01, "and nothing is made");
            ManaData.setForTesting(player, 75, 75);
            t.assertTrue(!click(t, player, ItemStack.EMPTY)
                    && t.getBlockState(NODE).getValue(ManaCrystalNodeBlock.CHARGE) == 7, "a full body takes nothing");
        } finally { leave(t, player); }
        t.succeed();
    }

    /** At home in fire, the starter Firebolt costs a little more than one iron shard holds. */
    @GameTest(template = "empty", batch = "iron_capacity_first_spell")
    public void twoIronShardsPayForTheFirstSpell(GameTestHelper t) {
        node(t);
        var player = newcomer(t);
        try {
            player.setData(PlayerAttachmentContent.NATURAL_ELEMENT, "FIRE");
            useIron(t, player);
            t.assertTrue(ManaData.tryCreditExact(player, 75), "one shard holds this much");
            player.lookAt(EntityAnchorArgument.Anchor.EYES, player.getEyePosition().add(0, 5, -1));
            var refused = CastService.cast(player, SpellPresets.FIREBOLT, true);
            t.assertTrue(!(refused instanceof CastResult.Success) && ManaData.available(player) == 75, "not enough: " + refused);
            useIron(t, player);
            t.assertTrue(click(t, player, ItemStack.EMPTY) && ManaData.available(player) > 75, "and there is room to draw");
            ManaData.tryCreditExact(player, 150 - ManaData.available(player));
            double before = ManaData.available(player);
            var cast = CastService.cast(player, SpellPresets.FIREBOLT, true);
            t.assertTrue(cast instanceof CastResult.Success, "two shards are enough: " + cast);
            t.assertTrue(before - ManaData.available(player) >= 85, "and the price was paid");
        } finally { leave(t, player); }
        t.succeed();
    }
}
