package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.FieldSight;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.VectorRegnumContent;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class ThaumometerGameTests {
    private static final BlockPos START = new BlockPos(1, 3, 2);
    private static final BlockPos SUPPORT = new BlockPos(6, 3, 2);
    private static final String KEY = "message.vector_regnum.thaumometer.";

    @GameTest(template = "empty", timeoutTicks = 65, batch = "thaumometer_visibility")
    public void noviceReadsOnlyAVisibleLocalActivityBit(GameTestHelper test) {
        List<Component> status = new ArrayList<>();
        ServerPlayer player = connect(test, status);
        var server = test.getLevel().getServer();
        boolean awaiting = false;
        try {
            var item = VectorRegnumContent.THAUMOMETER.get();
            var stack = new ItemStack(item);
            var original = stack.copy();
            player.setItemInHand(InteractionHand.MAIN_HAND, stack);
            test.assertTrue(!player.hasPermissions(2) && !FieldSight.hasSkill(player),
                    "beginner without admin permissions or learned sight can use the instrument");
            test.assertTrue(use(player), "the initial reading is accepted on the normal item path");
            expect(test, status, "quiet", 1, "before casting");
            int firstMessages = status.size();
            use(player);
            test.assertValueEqual(firstMessages, status.size(), "cooldown suppresses repeated reads");

            cast(test, player);
            test.runAfterDelay(35, () -> {
                try {
                    double manaBefore = ManaData.available(player);
                    CompoundTag practiceBefore = player.getPersistentData()
                            .getCompound(Player.PERSISTED_NBT_TAG).copy();
                    // Advance the embedded player's item cooldown, which does not
                    // necessarily tick with this GameTest's server/world clock.
                    for (int i = 0; i < 16; i++) player.getCooldowns().tick();
                    test.assertTrue(!player.getCooldowns().isOnCooldown(item), "reading cooldown is at most 16 ticks");
                    // A viewer below the support cannot see its top face. Sample
                    // the actual settled eye and exact field center from above.
                    Vec3 eye = player.getEyePosition();
                    Vec3 center = Vec3.atCenterOf(test.absolutePos(SUPPORT)).add(0, .5, 0);
                    test.assertTrue(eye.y > center.y, "observer can look down at the support face: " + eye + " to " + center);
                    var beforeScreen = clip(player, center);
                    test.assertValueEqual(beforeScreen.getType(), HitResult.Type.MISS,
                            "clear field ray " + eye + " to " + center + "; clip point " + beforeScreen.getLocation()
                                    + " in " + beforeScreen.getBlockPos());
                    test.assertTrue(use(player), "read the freshly settled paid field");
                    expect(test, status, "activity", 2, "paid field visible");
                    BlockPos screen = BlockPos.containing(eye.lerp(center, .42));
                    test.assertTrue(!screen.equals(BlockPos.containing(eye))
                                    && !screen.equals(BlockPos.containing(center)),
                            "the screen is between the observer and the field");
                    var world = player.serverLevel();
                    var previous = world.getBlockState(screen);
                    test.assertTrue(previous.isAir(), "test screen occupies a clear path cell " + screen);
                    try {
                        world.setBlockAndUpdate(screen, Blocks.STONE.defaultBlockState());
                        var hit = clip(player, center);
                        test.assertValueEqual(hit.getType(), HitResult.Type.BLOCK,
                                "the inserted screen intersects the actual field ray");
                        test.assertValueEqual(hit.getBlockPos(), screen,
                                "the inserted screen is the first collision");
                        player.getCooldowns().removeCooldown(item);
                        test.assertTrue(use(player), "obstructing the field still gives an ordinary reading");
                        expect(test, status, "quiet", 3, "paid field hidden by its first ray collision");
                    } finally {
                        world.setBlockAndUpdate(screen, previous);
                    }

                    test.assertValueEqual(clip(player, center).getType(), HitResult.Type.MISS,
                            "removing the screen opens the same ray");
                    player.getCooldowns().removeCooldown(item);
                    test.assertTrue(use(player), "unobstructed reading works again");
                    expect(test, status, "activity", 4, "paid field visible again");
                    test.assertValueEqual(manaBefore, ManaData.available(player), "observing is free");
                    test.assertValueEqual(practiceBefore, player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG),
                            "the observation does not teach innate sight");
                    test.assertTrue(ItemStack.matches(original, stack), "observation never mutates the item");
                } finally {
                    server.getPlayerList().remove(player);
                }
                test.succeed();
            });
            awaiting = true;
        } finally {
            if (!awaiting) server.getPlayerList().remove(player);
        }
    }

    @GameTest(template = "empty")
    public void thaumometerHasAnAccessibleSurvivalRecipe(GameTestHelper test) {
        var id = ResourceLocation.fromNamespaceAndPath("vector_regnum", "thaumometer");
        var recipe = test.getLevel().getRecipeManager().byKey(id);
        test.assertTrue(recipe.isPresent(), "the server loads the instrument recipe");
        var result = recipe.orElseThrow().value().getResultItem(test.getLevel().registryAccess());
        test.assertTrue(result.is(VectorRegnumContent.THAUMOMETER.get()) && result.getCount() == 1,
                "shapeless recipe produces one beginner instrument");
        test.succeed();
    }

    private static boolean use(ServerPlayer player) {
        return player.gameMode.useItem(player, player.serverLevel(), player.getMainHandItem(),
                InteractionHand.MAIN_HAND).consumesAction();
    }

    private static BlockHitResult clip(ServerPlayer player, Vec3 target) {
        return player.serverLevel().clip(new ClipContext(player.getEyePosition(), target,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
    }

    private static void expect(GameTestHelper test, List<Component> status, String key,
            int count, String stage) {
        test.assertValueEqual(status.size(), count, stage + ": exactly one new private reading per use");
        test.assertTrue(status.getLast().getContents() instanceof TranslatableContents,
                stage + ": the observer received a localizable, private reading");
        var reading = (TranslatableContents) status.getLast().getContents();
        test.assertValueEqual(reading.getKey(), KEY + key, stage + ": field activity reading");
        test.assertValueEqual(reading.getArgs().length, 0,
                stage + ": no locations, direction, exact strength, or source data is disclosed");
    }

    private static void cast(GameTestHelper test, ServerPlayer player) {
        var steps = List.of(
                new PlacedSigil(new CircleCoordinate(0, 0), "VM_ANCHOR", List.of(CircleValue.number(1))),
                new PlacedSigil(new CircleCoordinate(0, 1), "VM_FIELD_RADIUS", List.of(CircleValue.number(8))),
                new PlacedSigil(new CircleCoordinate(0, 2), "VM_AXIS", List.of(CircleValue.number(1))),
                new PlacedSigil(new CircleCoordinate(0, 3), "VM_THRUST", List.of(CircleValue.number(50))),
                new PlacedSigil(new CircleCoordinate(0, 4), "EXECUTE"));
        var circle = new MagicCircle(1, "field_probe_case", "Paid field probe fixture", 1, 8, steps);
        test.assertTrue(CircleAuthoringService.activateCircleAt(player, circle, true,
                player.getEyePosition()), "fixture starts a normal paid shaped field");
    }

    private static ServerPlayer connect(GameTestHelper test, List<Component> status) {
        var level = test.getLevel();
        var server = level.getServer();
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "thaum" + id.toString().substring(0, 8)), false);
        var player = new ServerPlayer(server, level, cookie.gameProfile(), cookie.clientInformation()) {
            @Override
            public void sendSystemMessage(Component message, boolean overlay) {
                if (overlay && message.getContents() instanceof TranslatableContents text
                        && text.getKey().startsWith(KEY)) status.add(message);
                super.sendSystemMessage(message, overlay);
            }
        };
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        test.setBlock(START.below(), Blocks.STONE);
        test.setBlock(SUPPORT, Blocks.AMETHYST_BLOCK);
        Vec3 feet = Vec3.atBottomCenterOf(test.absolutePos(START));
        player.moveTo(feet.x, feet.y, feet.z, 0, 0);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(test.absolutePos(SUPPORT)).add(0, .5, 0));
        ManaData.setForTesting(player, 5_000, 5_000);
        return player;
    }
}
