package vectorregnum.neoforge;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.Linework;
import vectorregnum.core.casting.Reflected;
import vectorregnum.core.casting.ResourceEscrow;
import vectorregnum.core.physics.HeldMana;
import vectorregnum.core.physics.Strike;

/** What a body does with much mana, and with mana that does not suit it. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class HeldManaGameTests {
    private static final BlockPos STAND = new BlockPos(3, 2, 3);

    private static ServerPlayer body(GameTestHelper t, double mana) {
        var player = SpellLinkGameTests.join(t, STAND).player();
        ManaData.setForTesting(player, Math.max(5_000, mana), mana);
        return player;
    }

    private static void leave(GameTestHelper t, ServerPlayer player) { t.getLevel().getServer().getPlayerList().remove(player); }

    private static void near(GameTestHelper t, double wanted, double found, double by, String why) {
        t.assertTrue(Math.abs(wanted - found) <= by, why + ": wanted " + wanted + ", found " + found);
    }

    @GameTest(template = "empty", batch = "held_mana_no_wall")
    public void capacityHasNoWall(GameTestHelper t) {
        var player = body(t, 5_000);
        try {
            for (int shard = 1; shard <= 30; shard++) t.assertTrue(ManaData.growCapacity(player, 300), "every shard still adds room");
            t.assertValueEqual(ManaData.capacity(player), 14_000.0, "all of it");
            t.assertTrue(ManaData.tryCreditExact(player, 9_000) && ManaData.available(player) == 14_000, "and it can be filled");
            var saved = player.saveWithoutId(new net.minecraft.nbt.CompoundTag());
            var other = body(t, 0);
            try {
                other.load(saved);
                t.assertTrue(ManaData.available(other) == 14_000 && ManaData.capacity(other) == 14_000, "nothing is cut off or leaks while it is saved");
            } finally { leave(t, other); }
        } finally { leave(t, player); }
        t.succeed();
    }

    /** Twenty thousand shine at once, fill the body with heat within seconds, and then burn it. */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "held_mana_burns")
    public void muchManaShinesAndThenBurns(GameTestHelper t) {
        var player = body(t, 20_000);
        float health = player.getHealth();
        double shone = LooseMana.get(t.getLevel()).shone();
        for (int second = 1; second <= 2; second++) t.runAfterDelay(second * 20, () -> BodyHeat.second(player));
        t.runAfterDelay(41, () -> {
            double gone = 20_000 - ManaData.available(player);
            near(t, 20_000 - HeldMana.left(20_000, 2), gone, .01, "it leaves by the law");
            near(t, gone, LooseMana.get(t.getLevel()).shone() - shone, .01, "all of it is counted");
            near(t, gone / 2 - HeldMana.IN_AIR, BodyHeat.of(player), .2, "half is heat in the body, less what the air took");
            t.assertTrue(player.getHealth() == health, "which it can still hold");
            int light = t.getLevel().getBrightness(net.minecraft.world.level.LightLayer.BLOCK, BlockPos.containing(player.getEyePosition()));
            t.assertTrue(light == 15, "it lights up what is around it: " + light);
        });
        t.runAfterDelay(60, () -> {
            double before = BodyHeat.of(player), held = ManaData.available(player);
            BodyHeat.second(player);
            double heat = before + (held - ManaData.available(player)) / 2;
            near(t, (heat - HeldMana.ROOM) / Strike.HEALTH, health - player.getHealth(), .01, "what is beyond that burns at the usual price");
            leave(t, player);
            t.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 200, batch = "held_mana_water")
    public void waterCoolsABody(GameTestHelper t) {
        var wet = body(t, 0);
        var dry = SpellLinkGameTests.join(t, new BlockPos(6, 2, 6)).player();
        ManaData.setForTesting(dry, 0, 0);
        for (var pos : BlockPos.betweenClosed(STAND.offset(-1, 0, -1), STAND.offset(1, 2, 1))) t.setBlock(pos, pos.getX() == 3 && pos.getZ() == 3 ? Blocks.WATER : Blocks.GLASS);
        t.runAfterDelay(5, () -> {
            wet.baseTick();
            t.assertTrue(wet.isInWater() && !dry.isInWater(), "one of them stands in water");
            for (var player : new ServerPlayer[] {wet, dry}) near(t, 50, BodyHeat.take(player, 50), 0, "a cool body has room");
            near(t, 10, BodyHeat.take(dry, 50), 0, "but only so much");
        });
        t.runAfterDelay(45, () -> {
            near(t, 50 - 2 * HeldMana.IN_WATER, BodyHeat.of(wet), 1e-6, "in water");
            near(t, 60 - 2 * HeldMana.IN_AIR, BodyHeat.of(dry), 1e-6, "in air");
            leave(t, wet);
            leave(t, dry);
            t.succeed();
        });
    }

    private static CastingResourceService.Reservation begin(GameTestHelper t, ServerPlayer player, double mana, double delivered, Reflected back) {
        var cast = CastingResourceService.begin(player, CastingMethod.SCROLL, CastingResourceService.integratedBaseline(player, "test",
                vectorregnum.core.Element.ARCANE, CastingMethod.SCROLL, mana - delivered, 0, 0, 0), true, false,
                new ItemStack(SpellMediaContent.SPELL_SCROLL.get()), delivered, false, Linework.NONE, back);
        t.assertTrue(cast.isPresent(), "admitted");
        return cast.orElseThrow();
    }

    /** A page carries this mana, so no hand takes part of it. */
    @GameTest(template = "empty", batch = "held_mana_reflected")
    public void whatDoesNotSuitTheCasterComesBack(GameTestHelper t) {
        var player = body(t, 5_000);
        var loose = LooseMana.get(t.getLevel());
        try {
            // A spell of 25 with 15 delivered, at a quarter: 75 of the 85 around its energy come back.
            var back = Reflected.of(100, 15, .25, false);
            double before = loose.accounted(), ran = loose.ranOff();
            var fits = begin(t, player, 100, 15, Reflected.NONE);
            CastingResourceService.settle(player, fits, ResourceEscrow.Outcome.SUCCESS);
            t.assertTrue(loose.accounted() == before && loose.ranOff() == ran && BodyHeat.of(player) == 0, "nothing comes back from a spell that fits");

            var called = begin(t, player, 100, 15, back);
            CastingResourceService.settle(player, called, ResourceEscrow.Outcome.POLICY_REJECTED);
            t.assertTrue(loose.accounted() == before && loose.ranOff() == ran && BodyHeat.of(player) == 0, "nor from one that never went off");

            var first = begin(t, player, 100, 15, back);
            CastingResourceService.settle(player, first, ResourceEscrow.Outcome.SUCCESS);
            near(t, 37.5, BodyHeat.of(player), 1e-6, "half warms the body");
            near(t, 37.5, loose.ranOff() - ran, .01, "half runs off");

            var second = begin(t, player, 100, 15, back);
            CastingResourceService.settle(player, second, ResourceEscrow.Outcome.SUCCESS);
            near(t, HeldMana.ROOM, BodyHeat.of(player), 1e-6, "until the body is full");
            near(t, 150 - HeldMana.ROOM, loose.ranOff() - ran, .01, "then the rest runs off too");
            t.assertTrue(player.getHealth() == player.getMaxHealth(), "and it burns nobody");
        } finally { leave(t, player); }
        t.succeed();
    }

    /** The same fire, cast by somebody at home in it and by somebody far from it. */
    @GameTest(template = "empty", timeoutTicks = 900, batch = "held_mana_far_from_fire")
    public void aSpellFarFromTheCasterWarmsThem(GameTestHelper t) {
        var player = body(t, 5_000);
        var loose = LooseMana.get(t.getLevel());
        t.setBlock(STAND.below(), Blocks.STONE);
        double[] seen = new double[4];
        Runnable[] cast = {null, null};
        cast[0] = () -> {
            player.setData(PlayerAttachmentContent.NATURAL_ELEMENT, "FIRE");
            seen[0] = ManaData.available(player);
            seen[1] = loose.ranOff();
            player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, player.position().add(0, -.5, 0));
            t.assertTrue(CircleAuthoringService.activateCircleAt(player, ManaFocusGameTests.circle("HEAT 40"), true, player.getEyePosition()), "cast admitted");
            AfterCast.run(t, player, 20, cast[1]);
        };
        cast[1] = () -> {
            double paid = seen[0] - ManaData.available(player), ran = loose.ranOff() - seen[1];
            t.assertTrue(BodyHeat.of(player) == 0 && ran < .5, "at home in it: " + BodyHeat.of(player) + " and " + ran);
            player.setData(PlayerAttachmentContent.NATURAL_ELEMENT, "TIME");
            seen[2] = ManaData.available(player);
            seen[3] = loose.ranOff();
            t.assertTrue(CircleAuthoringService.activateCircleAt(player, ManaFocusGameTests.circle("HEAT 40"), true, player.getEyePosition()), "cast admitted");
            AfterCast.run(t, player, 20, () -> {
                double more = seen[2] - ManaData.available(player) - paid, off = loose.ranOff() - seen[3];
                t.assertTrue(more > 100, "it costs up to four times as much: " + more + " on top of " + paid);
                t.assertTrue(BodyHeat.of(player) > HeldMana.ROOM - 5, "the body is full of heat: " + BodyHeat.of(player));
                // A little of both is lost in the hand, which is warm from it.
                near(t, more, off + HeldMana.ROOM, 8, "and what was paid on top is all still there");
                leave(t, player);
                t.succeed();
            });
        };
        t.runAfterDelay(5, cast[0]);
    }
}
