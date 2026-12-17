package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.neoforge.VectorRegnumContent;

/** Tests a genuine held-to-head equipment interaction rather than setting the slot directly. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class ManaGogglesGameTests {
    @GameTest(template = "empty", batch = "mana_goggles_equipment_isolated")
    public void gogglesEquipAndSwapInTheRealHeadSlotWithoutArmorOrBuffs(GameTestHelper test) {
        var level = test.getLevel();
        var id = ResourceLocation.fromNamespaceAndPath("vector_regnum", "mana_goggles");
        var recipe = level.getRecipeManager().byKey(id).orElseThrow();
        var item = VectorRegnumContent.MANA_GOGGLES.get();
        var result = recipe.value().getResultItem(level.registryAccess());
        test.assertTrue(result.is(item) && result.getCount() == 1, "real survival recipe makes one registered pair");

        var uuid = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(new GameProfile(uuid,
                "goggle" + uuid.toString().substring(0, 8)), false);
        var player = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        try {
            player.setGameMode(GameType.SURVIVAL);
            var goggles = new ItemStack(item);
            test.assertValueEqual(goggles.getMaxStackSize(), 1, "the crafted pair is one wearable");
            test.assertTrue(goggles.canEquip(EquipmentSlot.HEAD, player), "accepts the actual helmet slot");
            test.assertFalse(goggles.canEquip(EquipmentSlot.CHEST, player), "not a chest piece");
            test.assertTrue(goggles.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY)
                    .modifiers().isEmpty(), "no armor, toughness or other equipment attributes");
            player.setItemInHand(InteractionHand.MAIN_HAND, goggles);
            test.assertTrue(player.gameMode.useItem(player, level, goggles, InteractionHand.MAIN_HAND).consumesAction(),
                    "normal server item interaction equipped the goggles");
            test.assertTrue(player.getItemBySlot(EquipmentSlot.HEAD).is(item) && player.getMainHandItem().isEmpty(),
                    "equipped the one item without doubling it");
            test.assertValueEqual(player.getArmorValue(), 0, "the goggles supply no armor");
            test.assertFalse(player.hasEffect(MobEffects.NIGHT_VISION), "no vanilla night vision granted");

            var helmet = new ItemStack(Items.LEATHER_HELMET);
            player.setItemInHand(InteractionHand.MAIN_HAND, helmet);
            test.assertTrue(player.gameMode.useItem(player, level, helmet, InteractionHand.MAIN_HAND).consumesAction(),
                    "a normal helmet can replace the goggles");
            test.assertTrue(player.getItemBySlot(EquipmentSlot.HEAD).is(Items.LEATHER_HELMET)
                            && player.getMainHandItem().is(item) && player.getMainHandItem().getCount() == 1,
                    "standard swap returns the goggles to hand with no duplication");
            test.assertFalse(player.hasEffect(MobEffects.NIGHT_VISION), "swap grants no vision effect either");
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }
}
