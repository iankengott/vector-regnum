package vectorregnum.neoforge;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.api.v1.ActionResult;
import vectorregnum.api.v1.VectorRegnumApiV1;
import vectorregnum.core.casting.CastCost;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.casting.CastingType;
import vectorregnum.core.casting.Conduit;
import vectorregnum.core.casting.ResourceEscrow;
import vectorregnum.core.physics.Energy;
import vectorregnum.neoforge.api.v1.VectorRegnumApi;
import vectorregnum.neoforge.channel.CastingOrbItem;
import vectorregnum.neoforge.channel.Channels;
import vectorregnum.neoforge.progression.AlloyItem;
import vectorregnum.neoforge.progression.ProgressionContent;
import vectorregnum.neoforge.progression.SmithContent;

/** Fingers, hands, staffs and orbs: the choice, what it needs, and what mana does on its way through. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class CastingTypeGameTests {
    private static final BlockPos STAND = new BlockPos(3, 2, 3);

    private static ServerPlayer caster(GameTestHelper t, CastingType type) {
        var player = SpellLinkGameTests.join(t, STAND).player();
        ManaData.setForTesting(player, 5_000, 5_000);
        if (type != null) t.assertTrue(Channels.choose(player, type), "a first choice stands");
        return player;
    }

    private static void leave(GameTestHelper t, ServerPlayer player) { t.getLevel().getServer().getPlayerList().remove(player); }

    private static ItemStack metal(net.minecraft.world.item.Item item, int copper, int gold) {
        var stack = new ItemStack(item);
        stack.set(ProgressionContent.ALLOY, new AlloyItem.Lump(Conduit.plain(copper, gold, 0, 0), 0));
        return stack;
    }

    private static CastCost cost(ServerPlayer player, CastingMethod method, double mana) {
        return CastingResourceService.integratedBaseline(player, "test", vectorregnum.core.Element.ARCANE, method, mana, 0, 0, 0);
    }

    private static CastingResourceService.Reservation begin(ServerPlayer player, CastingMethod method, double mana) {
        return CastingResourceService.begin(player, method, cost(player, method, mana), true, false,
                method == CastingMethod.SCROLL ? new ItemStack(SpellMediaContent.SPELL_SCROLL.get()) : ItemStack.EMPTY).orElse(null);
    }

    /** Ticks of a cast of this much mana, which is then called off. */
    private static double ticks(GameTestHelper t, ServerPlayer player, double mana) {
        var cast = begin(player, CastingMethod.BARE, mana);
        t.assertTrue(cast != null, "the cast is admitted");
        CastingResourceService.settle(player, cast, ResourceEscrow.Outcome.POLICY_REJECTED);
        return cast.castingTicks();
    }

    @GameTest(template = "empty", batch = "casting_type_choice")
    public void theChoiceIsForGood(GameTestHelper t) {
        var player = caster(t, null);
        try {
            t.assertTrue(VectorRegnumApi.castingType(player).isEmpty(), "nobody starts with a choice");
            t.assertValueEqual(VectorRegnumApi.chooseCastingType(player, "wand"), ActionResult.UNKNOWN_ID, "no such way");
            t.assertValueEqual(VectorRegnumApi.chooseCastingType(player, "orb"), ActionResult.APPLIED, "chosen");
            t.assertValueEqual(VectorRegnumApi.chooseCastingType(player, "finger"), ActionResult.ALREADY_PRESENT, "no second choice");
            t.assertValueEqual(VectorRegnumApi.offerCastingType(player), ActionResult.ALREADY_PRESENT, "not asked again");
            t.assertTrue(!player.getInventory().hasAnyMatching(stack -> stack.is(SmithContent.CASTING_ORB.get())), "whoever needs an orb starts without one");
            var saved = player.saveWithoutId(new net.minecraft.nbt.CompoundTag());
            var other = caster(t, null);
            try {
                other.load(saved);
                t.assertValueEqual(VectorRegnumApi.castingType(other).orElse(""), "orb", "saved with the player");
            } finally { leave(t, other); }
            var again = new ServerPlayer(t.getLevel().getServer(), t.getLevel(), player.getGameProfile(), player.clientInformation());
            again.restoreFrom(player, false);
            t.assertValueEqual(VectorRegnumApi.castingType(again).orElse(""), "orb", "death does not undo it");
        } finally { leave(t, player); }
        t.succeed();
    }

    @GameTest(template = "empty", batch = "casting_type_provider")
    public void aCompanionCanBringTheChoice(GameTestHelper t) {
        try (var broken = VectorRegnumApiV1.registry().registerCastingTypeProvider("vectorregnum_test:a_broken", id -> { throw new IllegalStateException("broken companion"); });
                var odd = VectorRegnumApiV1.registry().registerCastingTypeProvider("vectorregnum_test:a_odd", id -> "wand");
                var handle = VectorRegnumApiV1.registry().registerCastingTypeProvider("vectorregnum_test:b", id -> "finger")) {
            var player = caster(t, null);
            try { t.assertValueEqual(VectorRegnumApi.castingType(player).orElse(""), "finger", "taken over when they join"); }
            finally { leave(t, player); }
        }
        t.assertValueEqual(VectorRegnumApiV1.registry().castingTypeProviderCount(), 0, "gone again");
        t.succeed();
    }

    @GameTest(template = "empty", batch = "casting_type_needs")
    public void staffsAndOrbsHaveToBeInHand(GameTestHelper t) {
        var staff = caster(t, CastingType.STAFF);
        var orb = caster(t, CastingType.ORB);
        var none = caster(t, null);
        try {
            for (var player : List.of(staff, orb)) {
                t.assertTrue(begin(player, CastingMethod.BARE, 30) == null, "nothing to cast with");
                t.assertValueEqual(ManaData.available(player), 5_000.0, "and nothing paid");
            }
            var scroll = begin(staff, CastingMethod.SCROLL, 30);
            t.assertTrue(scroll != null, "a scroll carries its own mana");
            CastingResourceService.settle(staff, scroll, ResourceEscrow.Outcome.POLICY_REJECTED);
            t.assertTrue(ticks(t, none, 30) > 0, "whoever has not chosen casts by hand");
            staff.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM
                    .get(net.minecraft.resources.ResourceLocation.parse("vector_regnum:starfall_staff"))));
            t.assertTrue(ticks(t, staff, 30) > 0, "a wooden staff in the other hand will do");
            staff.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            staff.setItemInHand(InteractionHand.MAIN_HAND, metal(SmithContent.SMITH_HAMMER.get(), 4, 0));
            t.assertTrue(begin(staff, CastingMethod.BARE, 30) == null, "a hammer is no staff");
            staff.setItemInHand(InteractionHand.MAIN_HAND, metal(SmithContent.ALLOY_STAFF.get(), 4, 0));
            t.assertTrue(ticks(t, staff, 30) > 0, "a forged one is");
            orb.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(SmithContent.CASTING_ORB.get()));
            t.assertTrue(ticks(t, orb, 30) > 0, "an empty orb still shapes the spell");
        } finally { for (var player : List.of(staff, orb, none)) leave(t, player); }
        t.succeed();
    }

    @GameTest(template = "empty", batch = "casting_type_times")
    public void eachWayIsQuickestForItsOwnSpells(GameTestHelper t) {
        var finger = caster(t, CastingType.FINGER);
        var hand = caster(t, CastingType.HAND);
        var staff = caster(t, CastingType.STAFF);
        try {
            staff.setItemInHand(InteractionHand.MAIN_HAND, metal(SmithContent.ALLOY_STAFF.get(), 4, 0));
            double snap = ticks(t, finger, 20), push = ticks(t, hand, 20), swing = ticks(t, staff, 20);
            t.assertTrue(snap < push && push < swing, "small: " + snap + " " + push + " " + swing);
            double much = ticks(t, finger, 1_500), more = ticks(t, hand, 1_500), most = ticks(t, staff, 1_500);
            t.assertTrue(most < more && more < much, "large: " + much + " " + more + " " + most);
            // What is worn is a second path for the mana.
            finger.setItemInHand(InteractionHand.MAIN_HAND, metal(SmithContent.CASTING_RING.get(), 0, 2));
            hand.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(SmithContent.CASTING_GLOVES.get()));
            for (var player : List.of(finger, hand)) {
                var item = player.getMainHandItem();
                var left = item.use(t.getLevel(), player, InteractionHand.MAIN_HAND);
                player.setItemInHand(InteractionHand.MAIN_HAND, left.getObject());
                t.assertTrue(player.getMainHandItem().isEmpty() && !Channels.of(player).worn().isEmpty(), "worn, not held");
            }
            t.assertTrue(ticks(t, finger, 1_500) < much / 2, "a gold ring: " + ticks(t, finger, 1_500));
            t.assertTrue(ticks(t, hand, 1_500) < more, "gloves: " + ticks(t, hand, 1_500));
            // Neither fits the other.
            staff.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(SmithContent.CASTING_GLOVES.get()));
            staff.getOffhandItem().use(t.getLevel(), staff, InteractionHand.OFF_HAND);
            t.assertTrue(Channels.of(staff).worn().isEmpty() && !staff.getOffhandItem().isEmpty(), "a staff caster has no use for gloves");
            Channels.takeOff(hand);
            t.assertTrue(Channels.of(hand).worn().isEmpty() && hand.getInventory().contains(new ItemStack(SmithContent.CASTING_GLOVES.get())), "taken off again");
        } finally { for (var player : List.of(finger, hand, staff)) leave(t, player); }
        t.succeed();
    }

    @GameTest(template = "empty", batch = "casting_type_linked")
    public void linkedRingsCarryMoreOnlyBecauseTheyAreMoreMetal(GameTestHelper t) {
        var one = caster(t, CastingType.FINGER);
        var four = caster(t, CastingType.FINGER);
        var hand = caster(t, CastingType.HAND);
        try {
            double bare = ticks(t, one, 1_500);
            one.setItemInHand(InteractionHand.MAIN_HAND, metal(SmithContent.CASTING_RING.get(), 0, 2));
            four.setItemInHand(InteractionHand.MAIN_HAND, metal(SmithContent.LINKED_RINGS.get(), 0, 4));
            for (var player : List.of(one, four))
                player.setItemInHand(InteractionHand.MAIN_HAND, player.getMainHandItem().use(t.getLevel(), player, InteractionHand.MAIN_HAND).getObject());
            t.assertTrue(Channels.of(four).worn().is(SmithContent.LINKED_RINGS.get()), "worn");
            double ring = ticks(t, one, 1_500), rings = ticks(t, four, 1_500);
            t.assertTrue(rings < ring && ring < bare, "more gold, quicker: " + rings + " " + ring + " " + bare);
            var worn = Channels.of(four).worn();
            t.assertTrue(AlloyItem.lump(worn).metal().ingots() == 4, "still four ingots: " + worn);
            hand.setItemInHand(InteractionHand.MAIN_HAND, metal(SmithContent.LINKED_RINGS.get(), 0, 4));
            hand.getMainHandItem().use(t.getLevel(), hand, InteractionHand.MAIN_HAND);
            t.assertTrue(Channels.of(hand).worn().isEmpty(), "they are for finger casters");
        } finally { for (var player : List.of(one, four, hand)) leave(t, player); }
        t.succeed();
    }

    @GameTest(template = "empty", batch = "casting_type_orb")
    public void anOrbPaysFirstAndSparesTheHand(GameTestHelper t) {
        var player = caster(t, CastingType.ORB);
        try {
            var orb = new ItemStack(SmithContent.CASTING_ORB.get());
            player.setItemInHand(InteractionHand.MAIN_HAND, orb);
            double empty = ticks(t, player, 2_000);
            CastingOrbItem.hold(orb, 400);
            t.assertTrue(ticks(t, player, 2_000) < empty, "a full one is quicker than " + empty);
            t.assertValueEqual(CastingOrbItem.held(orb), 0, "a cast that is called off gives its mana to the body");
            ManaData.setForTesting(player, 5_000, 5_000);
            CastingOrbItem.hold(orb, 400);
            var loose = LooseMana.get(t.getLevel());
            double before = loose.accounted();
            var cast = begin(player, CastingMethod.BARE, 350);
            double price = cast.quote().finalCost().mana() + cast.quote().finalCost().upkeep();
            t.assertValueEqual(ManaData.available(player), 5_000.0, "the body paid nothing");
            double out = 400 - CastingOrbItem.held(orb), spilled = loose.accounted() - before;
            t.assertTrue(Math.abs(out - spilled - price) < .01, "the orb paid it all: " + out + " for " + price + ", loose " + spilled);
            CastingResourceService.settle(player, cast, ResourceEscrow.Outcome.SUCCESS);
            int left = CastingOrbItem.held(orb);
            double body = ManaData.available(player);
            var next = begin(player, CastingMethod.BARE, 200);
            double due = next.quote().finalCost().mana() + next.quote().finalCost().upkeep();
            t.assertValueEqual(CastingOrbItem.held(orb), 0, "then it is empty");
            t.assertTrue(Math.abs(body - ManaData.available(player) - (due - left)) < .01, "and the body pays the rest");
        } finally { leave(t, player); }
        t.succeed();
    }

    @GameTest(template = "empty", batch = "casting_type_heat")
    public void whatIsLostOnTheWayIsHeatThere(GameTestHelper t) {
        var player = caster(t, CastingType.STAFF);
        try {
            player.setItemInHand(InteractionHand.MAIN_HAND, metal(SmithContent.ALLOY_STAFF.get(), 4, 0));
            double cold = ticks(t, player, 4_000);
            t.assertValueEqual(AlloyItem.lump(player.getMainHandItem()).metal().heat(), (double) Energy.AMBIENT, "a cast that never happened leaves it cold");
            double lost = Channels.pass(player, CastingMethod.BARE, CastingResourceService.quote(player, CastingMethod.BARE, cost(player, CastingMethod.BARE, 2_000), false), 1_000).heat();
            var cast = begin(player, CastingMethod.BARE, 2_000);
            CastingResourceService.settle(player, cast, ResourceEscrow.Outcome.SUCCESS);
            var metal = AlloyItem.lump(player.getMainHandItem()).metal();
            double gained = (metal.heat() - Energy.AMBIENT) * metal.mass();
            t.assertTrue(lost > 1 && Math.abs(gained - lost) < .01 * lost, "all of it is in the metal: " + gained + " of " + lost);
            ManaData.setForTesting(player, 5_000, 5_000);
            double second = ticks(t, player, 4_000);
            t.assertTrue(second > cold, "a hot staff needs longer: " + second + " instead of " + cold);
        } finally { leave(t, player); }
        t.succeed();
    }

    @GameTest(template = "empty", batch = "casting_type_death")
    public void whatIsWornFallsWithTheBody(GameTestHelper t) {
        var player = caster(t, CastingType.FINGER);
        try {
            player.setItemInHand(InteractionHand.MAIN_HAND, metal(SmithContent.CASTING_RING.get(), 1, 0));
            player.getMainHandItem().use(t.getLevel(), player, InteractionHand.MAIN_HAND);
            t.assertTrue(!Channels.of(player).worn().isEmpty(), "worn");
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            player.kill();
            var fell = t.getLevel().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(3), e -> e.getItem().is(SmithContent.CASTING_RING.get()));
            t.assertValueEqual(fell.size(), 1, "rings on the ground");
            t.assertTrue(Channels.of(player).worn().isEmpty() && Channels.of(player).type().isPresent(), "the ring is gone, the choice is not");
            fell.forEach(ItemEntity::discard);
        } finally { leave(t, player); }
        t.succeed();
    }

    @GameTest(template = "empty", batch = "casting_type_recipes")
    public void ringsKeepTheMetalTheyAreMadeOf(GameTestHelper t) {
        var alloy = AlloyItem.stack(Conduit.plain(1, 1, 0, 0), 5);
        var ring = craft(t, List.of(new ItemStack(Items.AMETHYST_SHARD), alloy), 1, 2);
        t.assertTrue(ring.is(SmithContent.CASTING_RING.get()) && AlloyItem.lump(ring).equals(AlloyItem.lump(alloy)), "the same lump, bent: " + ring);
        var big = craft(t, List.of(new ItemStack(Items.AMETHYST_SHARD), AlloyItem.stack(Conduit.plain(4, 0, 0, 0), 0)), 1, 2);
        t.assertTrue(big.isEmpty(), "four ingots go around no finger: " + big);
        for (int ingots = 1; ingots <= 6; ingots++) {
            var lump = AlloyItem.stack(Conduit.plain(0, ingots, 0, 0), 0);
            var linked = craft(t, List.of(new ItemStack(Items.CHAIN), new ItemStack(Items.AMETHYST_SHARD), new ItemStack(Items.CHAIN), ItemStack.EMPTY, lump, ItemStack.EMPTY), 3, 2);
            if (ingots < 3 || ingots > 4) t.assertTrue(linked.isEmpty(), ingots + " ingots make no linked rings: " + linked);
            else t.assertTrue(linked.is(SmithContent.LINKED_RINGS.get()) && AlloyItem.lump(linked).equals(AlloyItem.lump(lump)), ingots + " ingots, the same lump: " + linked);
        }
        var thread = new ItemStack(ProgressionContent.MANA_THREAD.get());
        t.assertTrue(craft(t, List.of(thread, thread, new ItemStack(Items.LEATHER), new ItemStack(Items.LEATHER)), 2, 2).is(SmithContent.CASTING_GLOVES.get()), "gloves");
        var grid = new ArrayList<ItemStack>();
        for (int i = 0; i < 9; i++) grid.add(i == 4 ? new ItemStack(ProgressionContent.MANA_CRYSTAL_SHARD.get()) : i % 2 == 1 ? new ItemStack(Blocks.GLASS) : ItemStack.EMPTY);
        t.assertTrue(craft(t, grid, 3, 3).is(SmithContent.CASTING_ORB.get()), "an orb");
        t.succeed();
    }

    private static ItemStack craft(GameTestHelper t, List<ItemStack> grid, int width, int height) {
        var input = CraftingInput.of(width, height, grid);
        return t.getLevel().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, t.getLevel())
                .map(r -> r.value().assemble(input, t.getLevel().registryAccess())).orElse(ItemStack.EMPTY);
    }
}
