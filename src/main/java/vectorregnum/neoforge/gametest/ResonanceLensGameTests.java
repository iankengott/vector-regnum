package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.ResonanceLensItem;
import vectorregnum.neoforge.ResonanceLensItem.HeatResponse;
import vectorregnum.neoforge.ResonanceLensItem.LightResponse;
import vectorregnum.neoforge.ResonanceLensItem.ManaResponse;
import vectorregnum.neoforge.VectorRegnumContent;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class ResonanceLensGameTests {
    private static final BlockPos SAMPLE = new BlockPos(5, 3, 3);
    private static final BlockPos SCREEN = new BlockPos(3, 3, 3);

    @GameTest(template = "empty", batch = "resonance_lens_claim_isolated")
    public void passiveLensMeasuresOnlyTheVisiblePermittedSurface(GameTestHelper test) {
        var world = test.getLevel();
        var server = world.getServer();
        var player = connect(test);
        var data = SpellGroundTrial.get(world);
        var original = data.ledger();
        try {
            test.assertTrue(!player.hasPermissions(2), "the lens requires no operator privileges");
            ManaData.setForTesting(player, 100, 40);
            ItemStack lens = new ItemStack(VectorRegnumContent.RESONANCE_LENS.get());
            ItemStack before = lens.copy();
            player.setItemInHand(InteractionHand.MAIN_HAND, lens);

            test.setBlock(SAMPLE, Blocks.GLASS);
            expect(test, player, HeatResponse.SLOW, LightResponse.TRANSMITS, ManaResponse.SLOWS);
            test.assertTrue(use(test, player).consumesAction(), "the actual held item can sample a visible face");

            test.setBlock(SAMPLE, Blocks.BLUE_STAINED_GLASS);
            expect(test, player, HeatResponse.SLOW, LightResponse.FILTERS, ManaResponse.SLOWS);
            test.setBlock(SAMPLE, Blocks.GOLD_BLOCK);
            expect(test, player, HeatResponse.FAST, LightResponse.REFLECTS, ManaResponse.PASSES);
            test.setBlock(SAMPLE, Blocks.IRON_BLOCK);
            expect(test, player, HeatResponse.STEADY, LightResponse.REFLECTS, ManaResponse.HOLDS);
            test.setBlock(SAMPLE, Blocks.OBSIDIAN);
            expect(test, player, HeatResponse.BLOCKS, LightResponse.ABSORBS, ManaResponse.BLOCKS);

            BlockPos target = test.absolutePos(SAMPLE);
            test.setBlock(SCREEN, Blocks.STONE);
            test.assertTrue(ResonanceLensItem.read(player, target).isEmpty(), "a hidden target cannot be read");
            test.assertValueEqual(InteractionResult.FAIL, use(test, player), "a forged hidden hit gives no reading");
            test.setBlock(SCREEN, Blocks.AIR);

            var key = MultiplayerLifecycleService.key(world, target);
            var claim = original.claim(key, UUID.randomUUID(), "", ClaimLedger.Access.OWNER_ONLY);
            test.assertTrue(data.replace(claim.ledger()), "create a foreign claim for the denied-read scenario");
            test.assertTrue(ResonanceLensItem.read(player, target).isEmpty(), "no report on a refused claim");
            test.assertValueEqual(InteractionResult.FAIL, use(test, player), "claim refusal halts item interaction");

            test.assertValueEqual(40.0, ManaData.available(player), "passive readings do not cost mana");
            test.assertTrue(ItemStack.matches(before, lens), "readings do not consume or write to the lens");
            test.assertTrue(world.getBlockState(target).is(Blocks.OBSIDIAN), "reading never changes the material");
        } finally {
            data.replace(original);
            server.getPlayerList().remove(player);
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public void resonanceLensHasASurvivalRecipe(GameTestHelper test) {
        var id = ResourceLocation.fromNamespaceAndPath("vector_regnum", "resonance_lens");
        var recipe = test.getLevel().getRecipeManager().byKey(id);
        test.assertTrue(recipe.isPresent(), "the server loads the survival recipe");
        var result = recipe.orElseThrow().value().getResultItem(test.getLevel().registryAccess());
        test.assertTrue(result.is(VectorRegnumContent.RESONANCE_LENS.get()) && result.getCount() == 1,
                "the recipe produces one lens");
        test.succeed();
    }

    private static void expect(GameTestHelper test, ServerPlayer player, HeatResponse heat, LightResponse light,
            ManaResponse mana) {
        var current = ResonanceLensItem.read(player, test.absolutePos(SAMPLE)).orElseThrow();
        test.assertValueEqual(new ResonanceLensItem.Reading(heat, light, mana), current,
                "compare the sample using the spell engine's material rules");
    }

    private static InteractionResult use(GameTestHelper test, ServerPlayer player) {
        var target = test.absolutePos(SAMPLE);
        var face = new BlockHitResult(Vec3.atCenterOf(target).add(-.5, 0, 0), Direction.WEST, target, false);
        return player.gameMode.useItemOn(player, test.getLevel(), player.getMainHandItem(),
                InteractionHand.MAIN_HAND, face);
    }

    private static ServerPlayer connect(GameTestHelper test) {
        var level = test.getLevel();
        var server = level.getServer();
        var uuid = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(new GameProfile(uuid,
                "lens" + uuid.toString().substring(0, 8)), false);
        var player = new ServerPlayer(server, level, cookie.gameProfile(), cookie.clientInformation());
        var client = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(client);
        server.getPlayerList().placeNewPlayer(client, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        var feet = new BlockPos(2, 2, 3);
        test.setBlock(feet.below(), Blocks.STONE);
        var center = Vec3.atBottomCenterOf(test.absolutePos(feet));
        player.moveTo(center.x, center.y, center.z, 0, 0);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(test.absolutePos(SAMPLE)));
        return player;
    }
}
