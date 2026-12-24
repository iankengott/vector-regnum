package vectorregnum.neoforge;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.physics.Alloy;
import vectorregnum.neoforge.progression.AlloyItem;
import vectorregnum.neoforge.progression.ProgressionContent;
import vectorregnum.neoforge.progression.SmithContent;

/** The maul slows whoever holds it with a body under three blocks tall. */
@GameTestHolder(VectorRegnumMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MaulWeightGameTests {
    @GameTest(template = "empty")
    public void eitherHandSlowsASmallBody(GameTestHelper t) {
        var player = player(t);
        try {
            double free = speed(player);
            t.assertTrue(free > 0 && !player.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "nothing slows empty hands");
            for (var hand : InteractionHand.values()) {
                player.setItemInHand(hand, maul());
                tick(player, 40);
                slowedByTheMaul(t, player, free, "in the " + hand);
                if (hand == InteractionHand.MAIN_HAND) {
                    double damage = player.getAttributeValue(Attributes.ATTACK_DAMAGE), swings = player.getAttributeValue(Attributes.ATTACK_SPEED);
                    t.assertTrue(Math.abs(damage - 7) < 1e-6 && Math.abs(swings - .8) < 1e-6, "a small body still swings it: " + damage + ", " + swings);
                }
                player.setItemInHand(hand, ItemStack.EMPTY);
                tick(player, 21);
                t.assertTrue(!player.hasEffect(MobEffects.MOVEMENT_SLOWDOWN) && Math.abs(speed(player) - free) < 1e-6,
                        "gone about a second after putting it away: " + player.getEffect(MobEffects.MOVEMENT_SLOWDOWN));
            }
            player.setItemInHand(InteractionHand.MAIN_HAND, maul());
            player.setItemInHand(InteractionHand.OFF_HAND, maul());
            tick(player, 40);
            slowedByTheMaul(t, player, free, "one in each hand");
        } finally {
            done(t, player);
        }
        t.succeed();
    }

    @GameTest(template = "empty")
    public void onlyAHeldMaulSlows(GameTestHelper t) {
        var player = player(t);
        try {
            double free = speed(player);
            var inventory = player.getInventory();
            inventory.setItem(1, maul());
            inventory.setItem(9, maul());
            tick(player, 5);
            t.assertTrue(!player.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "carried on the hotbar or in the pack");
            inventory.selected = 1;
            tick(player, 2);
            slowedByTheMaul(t, player, free, "once it is taken in hand");
            inventory.selected = 0;
            for (Item other : new Item[] {SmithContent.ALLOY_STAFF.get(), SmithContent.SMITH_HAMMER.get()})
                for (var hand : InteractionHand.values()) {
                    player.removeAllEffects();
                    player.setItemInHand(hand, tool(other));
                    tick(player, 5);
                    t.assertTrue(!player.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), other + " in the " + hand);
                    player.setItemInHand(hand, ItemStack.EMPTY);
                }
        } finally {
            done(t, player);
        }
        t.succeed();
    }

    @GameTest(template = "empty")
    public void aBodyOfThreeBlocksCarriesIt(GameTestHelper t) {
        var player = player(t);
        try {
            player.setItemInHand(InteractionHand.MAIN_HAND, maul());
            var scale = player.getAttribute(Attributes.SCALE);
            for (double size : new double[] {1.6, 5.0 / 3, 2}) {
                scale.setBaseValue(size);
                player.removeAllEffects();
                tick(player, 3);
                t.assertValueEqual(player.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), size == 1.6, "slowed at scale " + size);
            }
            // Crouching makes the box lower than three blocks, not the body smaller.
            scale.setBaseValue(5.0 / 3);
            player.setShiftKeyDown(true);
            tick(player, 3);
            t.assertTrue(player.getPose() == Pose.CROUCHING && player.getBbHeight() < 3, "crouched: " + player.getPose() + ", " + player.getBbHeight());
            t.assertTrue(!player.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "a crouching giant");
        } finally {
            done(t, player);
        }
        t.succeed();
    }

    @GameTest(template = "empty")
    public void aStrongerSlownessStaysAsItWas(GameTestHelper t) {
        var player = player(t);
        try {
            double free = speed(player);
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 600, 3));
            player.setItemInHand(InteractionHand.MAIN_HAND, maul());
            tick(player, 30);
            var slowed = player.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
            t.assertTrue(slowed != null && slowed.getAmplifier() == 3 && slowed.getDuration() == 570
                    && !slowed.isAmbient() && slowed.isVisible() && slowed.showIcon(), "a long one: " + slowed);
            // One about to run out is not touched either, and the maul's own follows it.
            player.removeAllEffects();
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 5, 3));
            player.setItemInHand(InteractionHand.MAIN_HAND, maul());
            tick(player, 2);
            slowed = player.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
            t.assertTrue(slowed != null && slowed.getAmplifier() == 3 && slowed.getDuration() == 3 && slowed.isVisible(), "a short one: " + slowed);
            tick(player, 5);
            slowedByTheMaul(t, player, free, "after the stronger one");
        } finally {
            done(t, player);
        }
        t.succeed();
    }

    private static void slowedByTheMaul(GameTestHelper t, ServerPlayer player, double free, String when) {
        var slowed = player.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
        t.assertTrue(slowed != null && slowed.getAmplifier() == 0 && slowed.getDuration() <= 20
                && slowed.isAmbient() && !slowed.isVisible() && slowed.showIcon(), when + ": " + slowed);
        t.assertTrue(Math.abs(speed(player) - .85 * free) < 1e-6, when + ", speed " + speed(player) + " of " + free);
    }

    private static ItemStack maul() { return tool(SmithContent.GOLIATH_MAUL.get()); }

    private static ItemStack tool(Item item) {
        var stack = new ItemStack(item);
        stack.set(ProgressionContent.ALLOY, new AlloyItem.Lump(new Alloy(0, 0, 4, 0, 0, 0, 256), 0));
        return stack;
    }

    private static double speed(ServerPlayer player) { return player.getAttributeValue(Attributes.MOVEMENT_SPEED); }

    /** A mock player's tick() leaves its inventory and equipment alone; doTick() does not. */
    private static void tick(ServerPlayer player, int ticks) {
        for (int i = 0; i < ticks; i++) player.doTick();
    }

    private static ServerPlayer player(GameTestHelper t) {
        var player = t.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        player.setNoGravity(true);
        var at = Vec3.atBottomCenterOf(t.absolutePos(new BlockPos(3, 2, 2)));
        player.moveTo(at.x, at.y, at.z, 0, 0);
        player.getInventory().clearContent();
        player.getInventory().selected = 0;
        tick(player, 2);
        return player;
    }

    private static void done(GameTestHelper t, ServerPlayer player) { t.getLevel().getServer().getPlayerList().remove(player); }
}
