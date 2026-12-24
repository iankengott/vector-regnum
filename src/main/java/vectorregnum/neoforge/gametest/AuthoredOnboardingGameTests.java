package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.SpellMediaContent;
import vectorregnum.neoforge.ThermalStorage;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class AuthoredOnboardingGameTests {
    private static final BlockPos PLATE = new BlockPos(6, 3, 2);
    private static final double FUNDS = 5000;
    private static final String DRAFT = "first_paid_circle";
    private static final String BOUND = "bound_spellbook";
    private static final String BOOK = "paid_spellbook";

    @GameTest(template = "empty", batch = "authored_onboarding_draft_isolated", timeoutTicks = 60)
    public void firstDraftMilestoneRequiresPaidCompletedAuthoring(GameTestHelper t) {
        var p = learner(t);
        try {
            t.assertValueEqual(command(p, "circle cast"), 0, "unfunded draft cannot begin");
            t.assertFalse(earned(p, DRAFT), "compilation and insufficient mana did not earn a milestone");
            t.assertValueEqual(heat(t), 256, "plate was not warmed");
            ManaData.setForTesting(p, FUNDS, FUNDS);
            t.assertValueEqual(command(p, "circle cast"), 1, "funded draft begins");
            t.assertFalse(earned(p, DRAFT), "reservation before settlement is not a completed cast");
            t.runAfterDelay(45, () -> {
                try {
                    t.assertTrue(earned(p, DRAFT), "successful normal authored settlement earns first cast");
                    t.assertTrue(heat(t) > 256 && ManaData.available(p) < FUNDS, "actual paid heating published");
                    t.assertFalse(earned(p, BOUND) || earned(p, BOOK), "bare casting never earns a book milestone");
                } finally {
                    remove(p);
                }
                t.succeed();
            });
        } catch (RuntimeException | AssertionError problem) {
            remove(p);
            throw problem;
        }
    }

    @GameTest(template = "empty", batch = "authored_onboarding_book_isolated", timeoutTicks = 110)
    public void bindingAndReusableBookCastRequirePhysicalLifecycle(GameTestHelper t) {
        var p = learner(t);
        try {
            var item = SpellMediaContent.spellBook();
            t.assertValueEqual(command(p, "circle bind book"), 0, "no blank to bind");
            t.assertFalse(earned(p, BOUND), "cannot mint a book advancement");
            t.assertTrue(p.getInventory().add(new ItemStack(item)), "received one genuine test blank");
            t.assertFalse(earned(p, BOUND) || earned(p, BOOK), "owning a blank earns neither");
            t.assertValueEqual(command(p, "circle bind book"), 1, "author binds an actual blank");
            t.assertTrue(earned(p, BOUND), "the fresh bound book reached inventory");
            t.assertFalse(earned(p, BOOK), "binding is not casting");
            t.assertValueEqual(p.getInventory().countItem(item), 1, "binding exchanged one item for one item");
            var book = selectBook(p);
            var bound = CircleAuthoringService.readArtifact(book).orElseThrow();
            t.assertValueEqual(bound.circle(), CircleAuthoringService.session(p).current(), "bound exact valid draft");
            t.assertValueEqual(bound.successfulActivations(), 0L, "binding starts unused");
            useBook(t, p);
            t.assertFalse(earned(p, BOOK), "underfunded right click earns nothing");
            t.assertValueEqual(CircleAuthoringService.readArtifact(book).orElseThrow().successfulActivations(), 0L,
                    "underfunded book remains unused");
            ManaData.setForTesting(p, FUNDS, FUNDS);
            useBook(t, p);
            t.assertFalse(earned(p, BOOK), "spellbook windup is not a completed cast");
            t.runAfterDelay(45, () -> {
                try {
                    t.assertTrue(earned(p, BOOK), "successful funded use earns book milestone");
                    t.assertFalse(earned(p, DRAFT), "held spellbook does not earn bare draft milestone");
                    double remaining = ManaData.available(p);
                    int firstHeat = heat(t);
                    t.assertTrue(remaining < FUNDS && firstHeat > 256, "ordinary mana fee plus real heat");
                    t.assertValueEqual(CircleAuthoringService.readArtifact(book).orElseThrow().successfulActivations(),
                            1L, "completed physical lifecycle incremented once");
                    for (int i = 0; i < 20 && p.getCooldowns().isOnCooldown(item); ++i) {
                        p.getCooldowns().tick();
                    }
                    useBook(t, p);
                    t.runAfterDelay(45, () -> {
                        try {
                            var repeated = CircleAuthoringService.readArtifact(p.getMainHandItem()).orElseThrow();
                            t.assertValueEqual(repeated.id(), bound.id(), "the same book remains usable");
                            t.assertValueEqual(repeated.successfulActivations(), 2L, "another real completed use");
                            t.assertTrue(ManaData.available(p) < remaining && heat(t) > firstHeat, "another ordinary payment and output");
                            t.assertTrue(earned(p, BOOK), "the existing completion remains earned");
                        } finally {
                            remove(p);
                        }
                        t.succeed();
                    });
                } catch (RuntimeException | AssertionError problem) {
                    remove(p);
                    throw problem;
                }
            });
        } catch (RuntimeException | AssertionError problem) {
            remove(p);
            throw problem;
        }
    }

    @GameTest(template = "empty", batch = "survival_arc", timeoutTicks = 60)
    public void everyStepHangsFromOneRootAndMaterialsCountWhenHeld(GameTestHelper t) {
        var p = learner(t);
        try {
            var tree = t.getLevel().getServer().getAdvancements().tree();
            var root = ResourceLocation.fromNamespaceAndPath("vector_regnum", "progression/crystal_discovery");
            int steps = 0;
            for (var each : t.getLevel().getServer().getAdvancements().getAllAdvancements()) {
                if (!each.id().getNamespace().equals("vector_regnum") || !each.id().getPath().startsWith("progression/")) continue;
                steps++;
                var node = tree.get(each.id());
                t.assertTrue(node != null && node.root().holder().id().equals(root), each.id() + " can be reached from the first step");
            }
            t.assertValueEqual(steps, 18, "steps in the survival arc");
            t.assertFalse(earned(p, "mana_thread") || earned(p, "alloy"), "nothing held, nothing earned");
            p.getInventory().add(new ItemStack(vectorregnum.neoforge.progression.ProgressionContent.MANA_THREAD.get()));
            t.runAfterDelay(5, () -> {
                try {
                    t.assertTrue(earned(p, "mana_thread"), "a held thread counts");
                    t.assertFalse(earned(p, "alloy"), "a thread is no alloy");
                    p.getInventory().add(vectorregnum.neoforge.progression.AlloyItem.stack(
                            new vectorregnum.core.physics.Alloy(6, 2, 0, 0, 1, 0, vectorregnum.core.physics.Energy.AMBIENT), 0));
                    t.runAfterDelay(5, () -> {
                        try {
                            t.assertTrue(earned(p, "alloy"), "a held alloy counts");
                            t.assertFalse(earned(p, "mana_gathering") || earned(p, "tablet_mended") || earned(p, "shared_ritual"),
                                    "owning materials never stands in for the work");
                        } finally {
                            remove(p);
                        }
                        t.succeed();
                    });
                } catch (RuntimeException | AssertionError problem) {
                    remove(p);
                    throw problem;
                }
            });
        } catch (RuntimeException | AssertionError problem) {
            remove(p);
            throw problem;
        }
    }

    private static ServerPlayer learner(GameTestHelper t) {
        var level = t.getLevel();
        var uuid = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(uuid, "pupil" + uuid.toString().substring(0, 8)), false);
        var player = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        try {
            player.setGameMode(GameType.SURVIVAL);
            t.assertFalse(player.hasPermissions(2) || player.getAbilities().instabuild, "normal survival learner");
            var start = t.absolutePos(new BlockPos(1, 2, 2));
            player.moveTo(start.getX() + .5, start.getY(), start.getZ() + .5, -90, 0);
            t.setBlock(PLATE, Blocks.COPPER_BLOCK);
            player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(t.absolutePos(PLATE)));
            ManaData.setForTesting(player, FUNDS, 0);
            for (String command : new String[] {
                    "circle new my-first-heater",
                    "circle place 0 0 VM_HEAT", "circle parameter 0 0 24",
                    "circle place 0 1 VM_INSULATE", "circle parameter 0 1 200",
                    "circle place 0 2 EXECUTE", "circle compile"}) {
                t.assertValueEqual(command(player, command), 1, command);
            }
            return player;
        } catch (RuntimeException | AssertionError problem) {
            remove(player);
            throw problem;
        }
    }

    private static int command(ServerPlayer player, String body) {
        try {
            return player.serverLevel().getServer().getCommands().getDispatcher()
                    .execute("vectorregnum " + body, player.createCommandSourceStack().withPermission(0));
        } catch (CommandSyntaxException problem) {
            throw new IllegalStateException("Cannot invoke survival command: " + body, problem);
        }
    }

    private static boolean earned(ServerPlayer p, String id) {
        var advancement = p.serverLevel().getServer().getAdvancements()
                .get(ResourceLocation.fromNamespaceAndPath("vector_regnum", "progression/" + id));
        if (advancement == null) throw new IllegalStateException("Missing onboarding advancement: " + id);
        return p.getAdvancements().getOrStartProgress(advancement).isDone();
    }

    private static int heat(GameTestHelper t) {
        var level = t.getLevel();
        BlockPos at = t.absolutePos(PLATE);
        return ThermalStorage.get(level).read(at, level.getBlockState(at), level.getGameTime()).heat();
    }

    private static ItemStack selectBook(ServerPlayer p) {
        var inv = p.getInventory();
        for (int i = 0; i < inv.items.size(); i++) {
            var book = inv.getItem(i);
            if (book.is(SpellMediaContent.spellBook())) {
                if (i != inv.selected) {
                    var prior = p.getMainHandItem();
                    p.setItemInHand(InteractionHand.MAIN_HAND, book);
                    inv.setItem(i, prior);
                }
                return book;
            }
        }
        throw new IllegalStateException("Bound spellbook was not received");
    }

    private static void useBook(GameTestHelper t, ServerPlayer p) {
        t.assertTrue(p.gameMode.useItem(p, t.getLevel(), p.getMainHandItem(), InteractionHand.MAIN_HAND)
                .consumesAction(), "real held media interaction reached the router");
    }

    private static void remove(ServerPlayer p) {
        p.serverLevel().getServer().getPlayerList().remove(p);
    }
}
