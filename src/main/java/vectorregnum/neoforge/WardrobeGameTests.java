package vectorregnum.neoforge;

import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.neoforge.wardrobe.WardrobeContent;

/** The wizard clothes go on like any others and give nothing, nor do the staffs that go with them. */
@GameTestHolder(VectorRegnumMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WardrobeGameTests {
    @GameTest(template = "empty")
    public void clothesGoOnAndGiveNothing(GameTestHelper t) {
        var world = t.getLevel();
        var player = t.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        ManaData.setForTesting(player, 1000, 500);
        player.doTick();
        var before = numbers(player);
        float hurt = blow(player);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(net.minecraft.world.item.Items.IRON_SWORD));
        player.doTick();
        t.assertFalse(numbers(player).equals(before), "a sword would show in these numbers");
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.doTick();
        var parts = java.util.Map.of("hat", EquipmentSlot.HEAD, "robe", EquipmentSlot.CHEST, "skirts", EquipmentSlot.LEGS, "boots", EquipmentSlot.FEET);
        for (var set : WardrobeContent.SETS) {
            for (var part : parts.entrySet()) {
                player.setItemSlot(part.getValue(), ItemStack.EMPTY);
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(WardrobeContent.get(set + "_" + part.getKey())));
                player.getMainHandItem().use(world, player, InteractionHand.MAIN_HAND);
                t.assertTrue(player.getItemBySlot(part.getValue()).is(WardrobeContent.get(set + "_" + part.getKey())), set + " " + part.getKey() + " goes on by hand");
            }
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(WardrobeContent.get(set + "_staff")));
            player.doTick();
            t.assertValueEqual(numbers(player), before, set + " numbers");
            t.assertTrue(blow(player) == hurt, set + " softens no blow");
        }
        for (var item : WardrobeContent.all()) {
            var stack = new ItemStack(item);
            t.assertTrue(!stack.isDamageableItem() && !stack.isEnchantable() && stack.getMaxStackSize() == 1
                    && stack.getAttributeModifiers().modifiers().isEmpty() && !stack.has(DataComponents.TOOL), stack + " has no numbers");
            t.assertTrue(world.getRecipeManager().getRecipes().stream().anyMatch(r -> r.value().getResultItem(world.registryAccess()).is(item)),
                    stack + " can be made");
        }
        world.getServer().getPlayerList().remove(player);
        t.succeed();
    }

    /** A staff rises while its holder casts, so clients must learn who cast, whichever way the spell runs. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public void everyKindOfCastNamesItsCaster(GameTestHelper t) {
        var server = t.getLevel().getServer();
        var player = t.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        ManaData.setForTesting(player, 1000, 1000);
        var told = new java.util.ArrayList<Object>();
        var real = player.connection;
        new net.minecraft.server.network.ServerGamePacketListenerImpl(server, real.getConnection(), player,
                net.minecraft.server.network.CommonListenerCookie.createInitial(player.getGameProfile(), false)) {
            @Override public void send(net.minecraft.network.protocol.Packet<?> packet, net.minecraft.network.PacketSendListener after) { note(packet); }
            @Override public void send(net.minecraft.network.protocol.Packet<?> packet) { note(packet); }
            @Override public boolean hasChannel(net.minecraft.resources.ResourceLocation id) { return true; }
            private void note(net.minecraft.network.protocol.Packet<?> packet) {
                if (packet instanceof net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket own) told.add(own.payload());
            }
        };
        // Other tests cast in the same ticks and the server limits how many may start, so a refused start is tried again.
        t.startSequence().thenWaitUntil(() -> {
            told.clear();
            t.assertTrue(CastService.cast(player, SpellPresets.FIREBOLT, false) instanceof vectorregnum.core.CastResult.Success, "the design casts");
        }).thenExecute(() -> {
            named(t, told, player, "a plain design");
            told.clear();
        }).thenWaitUntil(() -> t.assertTrue(NeoForgeVmService.launchVectorStep(player, true, 0, .1), "the program starts")).thenExecute(() ->
            t.assertFalse(told.isEmpty(), "a circle that is still being drawn already names its caster")
        ).thenIdle(60).thenExecute(() -> {
            try { named(t, told, player, "a program"); }
            finally { player.connection = real; server.getPlayerList().remove(player); }
        }).thenSucceed();
    }

    private static void named(GameTestHelper t, java.util.List<Object> told, net.minecraft.server.level.ServerPlayer player, String cast) {
        var starts = told.stream().filter(vectorregnum.neoforge.presentation.PresentationStartPayload.class::isInstance)
                .map(vectorregnum.neoforge.presentation.PresentationStartPayload.class::cast).filter(s -> s.casterId().equals(player.getUUID())).toList();
        t.assertValueEqual(starts.stream().map(s -> s.instanceId()).distinct().count(), 1L, cast + " says who cast it as one cast, in " + told);
        var last = told.reversed().stream().filter(vectorregnum.neoforge.presentation.PresentationSignalPayload.class::isInstance)
                .map(vectorregnum.neoforge.presentation.PresentationSignalPayload.class::cast)
                .filter(p -> p.instanceId() == starts.getFirst().instanceId()).findFirst();
        t.assertTrue(last.isPresent() && last.get().signal().kind() == vectorregnum.core.presentation.PresentationTrigger.Kind.HALT,
                cast + " says when it ends");
    }

    /** Every attribute a player has, and the mana they can hold. */
    private static String numbers(net.minecraft.server.level.ServerPlayer player) {
        var all = new java.util.TreeMap<String, Double>();
        net.minecraft.core.registries.BuiltInRegistries.ATTRIBUTE.holders().filter(player.getAttributes()::hasAttribute)
                .forEach(a -> all.put(a.key().location().toString(), player.getAttributeValue(a)));
        return all + " mana " + ManaData.capacity(player);
    }

    private static float blow(net.minecraft.server.level.ServerPlayer player) {
        player.setHealth(20);
        player.invulnerableTime = 0;
        player.hurt(player.damageSources().generic(), 6);
        return 20 - player.getHealth();
    }
}
