package vectorregnum.neoforge;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.netty.channel.embedded.EmbeddedChannel;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundEditBookPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WritableBookContent;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.Element;
import vectorregnum.core.NaturalElementSelector;
import vectorregnum.core.casting.CastingMethod;
import vectorregnum.core.physics.Energy;
import vectorregnum.neoforge.progression.ManaAffinity;
import vectorregnum.neoforge.progression.ManaCrystalNodeBlock;
import vectorregnum.neoforge.progression.ManaDrawRules;
import vectorregnum.neoforge.progression.ProgressionContent;

/** A guided, one-player first field experiment without any fixture-funded mana. */
@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class FreshSurvivalFieldworkGameTests {
    private static final BlockPos NODE = new BlockPos(5, 2, 5);
    private static final BlockPos PLATE = new BlockPos(5, 2, 2);
    private static final BlockPos LAMP = PLATE.west();
    private static final int HEAT = 16;
    private static final int RADIATE = 5;
    private static final String NOTE = "Field observation: one finite charge funded the copper trial. "
            + "The plate kept 11 heat above ambient and the face lamp lit.";

    @GameTest(template = "empty", batch = "fresh_survival_fieldwork_isolated", timeoutTicks = 110)
    public void freshSurvivalFindsFiniteManaAuthorsPaidLightAndWritesAFieldNote(GameTestHelper test) {
        var f = new Fieldwork(test);
        f.guard(() -> {
            f.install();
            test.assertValueEqual(ManaData.naturalElement(f.player), Element.FIRE,
                    "aligned disposable identity was assigned naturally at login");
            f.balance(0, "normal login has no accessible mana");
            test.assertValueEqual(ManaData.capacity(f.player), 0.0, "normal login has no usable mana capacity");
            test.assertTrue(ManaData.attunedSource(f.player) == null, "no pre-attuned source");
            f.aimPlate();
            for (String command : List.of("circle new first-field-lamp", "circle place 0 0 VM_HEAT",
                    "circle parameter 0 0 " + HEAT, "circle place 0 1 VM_INSULATE",
                    "circle parameter 0 1 120", "circle place 0 2 VM_RADIATE",
                    "circle parameter 0 2 " + RADIATE, "circle place 0 3 EXECUTE", "circle compile")) {
                f.expect(1, command);
            }
            var draft = CircleAuthoringService.session(f.player).current();
            var quote = f.quote();
            test.assertTrue(quote.mana() > 0 && quote.mana() + quote.upkeep() < ManaDrawRules.CAPACITY_PER_SHARD,
                    "normal authored quote fits one ordinary capacity shard and one full draw: " + quote);
            f.expect(0, "circle cast");
            f.assertRefusal("fresh zero capacity");

            var shard = f.craft(ProgressionContent.manaCrystalShard(),
                    Items.AMETHYST_SHARD, Items.LAPIS_LAZULI, Items.GLOWSTONE_DUST);
            f.stowHands();
            f.player.setItemInHand(InteractionHand.MAIN_HAND, shard);
            f.approachNode();
            test.assertTrue(f.useNode() && shard.isEmpty(), "one actually crafted shard consumed on the node");
            test.assertValueEqual(ManaData.capacity(f.player), (double) ManaDrawRules.CAPACITY_PER_SHARD,
                    "ordinary shard only opened capacity");
            f.balance(0, "capacity is not a grant of mana");
            test.assertTrue(ManaData.attunedSource(f.player) == null, "capacity interaction did not supply a source link");
            f.aimPlate();
            f.expect(0, "circle cast");
            f.assertRefusal("expanded but still empty and unattuned");

            f.approachNode();
            test.assertTrue(f.player.getMainHandItem().isEmpty() && f.player.getOffhandItem().isEmpty(),
                    "ordinary draw has genuinely empty hands");
            double distance = f.player.position().distanceTo(Vec3.atCenterOf(test.absolutePos(NODE)));
            int earned = ManaDrawRules.offeredMana(ManaCrystalNodeBlock.MANA_PER_CHARGE, distance,
                    ManaAffinity.ARCANE, ManaData.channelAffinity(f.player));
            test.assertValueEqual(earned, 100, "normal in-reach matched draw offers one full charge");
            test.assertTrue(f.useNode(), "vanilla survival use draws from the actual ray-hit finite node");
            test.assertValueEqual(f.charges(), 0, "actual final finite charge spent");
            f.balance(earned, "only the real draw credited this same player");
            test.assertValueEqual(ManaData.attunedSource(f.player), test.absolutePos(NODE), "normal draw sets the real link");
            f.aimPlate();
            test.assertValueEqual(f.quote(), quote, "identical authored quote before and after earning mana");
            f.expect(1, "circle cast");
            test.assertValueEqual(CastingResourceService.activeCount(f.player.getUUID()), 1, "one admitted paid escrow");
            f.balance(earned - quote.mana() - quote.upkeep(), "full quoted amount reserved for real output");
            test.assertBlockPresent(Blocks.AIR, LAMP);
            test.assertValueEqual(f.heat(), Energy.AMBIENT, "no heat before settlement");

            int afterCast = Math.max(1, (int) Math.ceil(quote.castingTime())) + 15;
            test.runAfterDelay(afterCast, () -> f.guard(() -> {
                test.assertValueEqual(CastingResourceService.activeCount(f.player.getUUID()), 0, "no open cast reservation");
                test.assertFalse(NeoForgeVmService.hasActiveSpell(f.player.getUUID()), "the actual VM completed");
                test.assertBlockPresent(Blocks.COPPER_BLOCK, PLATE);
                test.assertBlockPresent(TemporarySpellContent.mageLight(), LAMP);
                test.assertValueEqual(f.heat(), Energy.AMBIENT + HEAT - RADIATE, "real heat retained after light conversion");
                double remaining = earned - quote.mana() - quote.upkeep();
                f.balance(remaining, "settled exactly the original live price including the light lease");
                test.assertValueEqual(f.charges(), 0, "no extra node charge from casting");

                var journal = f.craft(Items.WRITABLE_BOOK, Items.BOOK, Items.FEATHER, Items.INK_SAC);
                f.player.setItemInHand(InteractionHand.MAIN_HAND, journal);
                f.expect(1, "journal record");
                var pages = f.pages(journal);
                test.assertTrue(pages.size() > 1 && pages.getFirst().contains("Observations"),
                        "an actual Book and Quill now holds the ordinary recorded design and cover");
                var revision = new ArrayList<>(pages);
                revision.set(0, pages.getFirst() + "\n\n" + NOTE);
                // Edit through the actual vanilla book packet; text filtering may complete on a later server turn.
                f.player.connection.handleEditBook(new ServerboundEditBookPacket(
                        f.player.getInventory().selected, revision, Optional.empty()));
                f.awaitNote(journal, List.copyOf(revision), draft.sigils(), remaining, 20);
            }));
        });
    }

    /**
     * Keep one finite draw sufficient even when this fixture runs at a new
     * origin. Actual login still assigns identity; no affinity attachment or
     * price is overwritten. Include arena origin and tick to avoid reusing a
     * saved synthetic profile across different test origins.
     */
    private static UUID alignedIdentity(GameTestHelper test) {
        String location = test.absolutePos(NODE).asLong() + ":" + test.getLevel().getGameTime();
        for (int attempt = 0; attempt < 128; attempt++) {
            var bytes = ("regnum:fresh-fieldwork:" + location + ":" + attempt).getBytes(StandardCharsets.UTF_8);
            var candidate = UUID.nameUUIDFromBytes(bytes);
            if (NaturalElementSelector.select(candidate) == Element.FIRE) return candidate;
        }
        throw new IllegalStateException("No Fire-aligned disposable identity in bounded fixture search");
    }

    private static final class Fieldwork {
        final GameTestHelper test;
        final ServerPlayer player;
        final EmbeddedChannel transport;
        private boolean closed;

        Fieldwork(GameTestHelper test) {
            this.test = test;
            var level = test.getLevel();
            var id = alignedIdentity(test);
            var cookie = CommonListenerCookie.createInitial(
                    new GameProfile(id, "fieldwork" + id.toString().substring(0, 7)), false);
            var link = new Connection(PacketFlow.SERVERBOUND);
            transport = new EmbeddedChannel(link);
            player = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
            level.getServer().getPlayerList().placeNewPlayer(link, player, cookie);
        }

        void install() {
            player.setGameMode(GameType.SURVIVAL);
            player.setNoGravity(true);
            test.assertTrue(player.serverLevel().getServer().getPlayerList().getPlayer(player.getUUID()) == player
                    && !player.hasPermissions(2) && !player.getAbilities().instabuild, "real nonoperator survival login");
            for (int x = 1; x <= 6; x++) {
                for (int dy = 2; dy <= 4; dy++) {
                    fixture(new BlockPos(x, dy, PLATE.getZ()), Blocks.AIR.defaultBlockState());
                    fixture(new BlockPos(x, dy, NODE.getZ()), Blocks.AIR.defaultBlockState());
                }
            }
            fixture(PLATE, Blocks.COPPER_BLOCK.defaultBlockState());
            fixture(PLATE.below(), Blocks.OBSIDIAN.defaultBlockState());
            fixture(NODE.below(), Blocks.DEEPSLATE.defaultBlockState());
            fixture(NODE, ProgressionContent.manaCrystalNode().defaultBlockState()
                    .setValue(ManaCrystalNodeBlock.AFFINITY, ManaAffinity.ARCANE)
                    .setValue(ManaCrystalNodeBlock.CHARGE, 1)
                    .setValue(ManaCrystalNodeBlock.NATURAL, true));
            test.assertValueEqual(charges(), 1, "installed specimen is a naturally typed node with one finite charge");
        }

        void fixture(BlockPos relative, net.minecraft.world.level.block.state.BlockState state) {
            var p = test.absolutePos(relative);
            test.assertTrue(test.getLevel().getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) != null,
                    "all fixture cells are in the already loaded GameTest template");
            test.setBlock(relative, state);
        }

        ItemStack craft(Item expected, Item... ordinaryIngredients) {
            // Only raw materials are fixture supplied. The real vanilla player grid
            // resolves the datapack/vanilla recipe and the result click consumes each input.
            var menu = player.inventoryMenu;
            test.assertTrue(player.containerMenu == menu && menu.getCarried().isEmpty(), "ordinary inventory crafting menu");
            var grid = menu.getCraftSlots();
            for (int i = 0; i < ordinaryIngredients.length; i++) grid.setItem(i, new ItemStack(ordinaryIngredients[i]));
            test.assertTrue(menu.getSlot(InventoryMenu.RESULT_SLOT).getItem().is(expected),
                    "registered survival recipe produced " + expected);
            menu.clicked(InventoryMenu.RESULT_SLOT, 0, ClickType.PICKUP, player);
            var created = menu.getCarried();
            test.assertTrue(created.is(expected) && created.getCount() == 1 && grid.isEmpty(),
                    "ordinary result pickup consumed the real recipe inputs");
            menu.setCarried(ItemStack.EMPTY);
            return created;
        }

        void stowHands() {
            for (var hand : InteractionHand.values()) {
                ItemStack original = player.getItemInHand(hand);
                if (!original.isEmpty()) {
                    int free = player.getInventory().getFreeSlot();
                    test.assertTrue(free >= 0, "preserve any first-join materials or books");
                    player.getInventory().setItem(free, original);
                    player.setItemInHand(hand, ItemStack.EMPTY);
                }
            }
        }

        void approachNode() {
            var p = test.absolutePos(NODE);
            var near = new Vec3(p.getX() - .35, p.getY(), p.getZ() + .5);
            move(near, Vec3.atCenterOf(p));
            test.assertTrue(player.canInteractWithBlock(p, 0), "after approach the finite source is within real reach");
            var hit = aimed();
            test.assertValueEqual(hit.getBlockPos(), p, "normal looking discovers the actual first collider");
            test.assertTrue(test.getBlockState(NODE).getValue(ManaCrystalNodeBlock.NATURAL), "real natural node state");
        }

        boolean useNode() {
            var hit = aimed();
            test.assertValueEqual(hit.getBlockPos(), test.absolutePos(NODE), "use the actual ray from this player");
            return player.gameMode.useItemOn(player, test.getLevel(), player.getMainHandItem(),
                    InteractionHand.MAIN_HAND, hit).consumesAction();
        }

        void aimPlate() {
            var p = test.absolutePos(PLATE);
            move(Vec3.atBottomCenterOf(test.absolutePos(PLATE.west(3))), Vec3.atCenterOf(p));
            var hit = aimed();
            test.assertTrue(p.equals(hit.getBlockPos()) && hit.getDirection() == Direction.WEST,
                    "first real target is the copper west face, with the intended exposed lamp position");
        }

        private BlockHitResult aimed() {
            var eye = player.getEyePosition();
            var end = eye.add(player.getViewVector(1).scale(4));
            test.assertTrue(InstrumentSight.allSightlineChunksLoaded(eye, end,
                    (x, z) -> test.getLevel().getChunkSource().getChunkNow(x, z) != null),
                    "normal local pick reaches only already loaded neighboring columns");
            var hit = player.pick(4, 1, false);
            test.assertTrue(hit instanceof BlockHitResult && hit.getType() == HitResult.Type.BLOCK,
                    "current gaze really contacts a block before any interaction");
            return (BlockHitResult) hit;
        }

        private void move(Vec3 feet, Vec3 aim) {
            player.moveTo(feet.x, feet.y, feet.z, 0, 0);
            player.lookAt(EntityAnchorArgument.Anchor.EYES, aim);
            player.connection.teleport(feet.x, feet.y, feet.z, player.getYRot(), player.getXRot());
            player.setDeltaMovement(Vec3.ZERO);
            player.setKnownMovement(Vec3.ZERO);
        }

        vectorregnum.core.casting.CastCost quote() {
            return CircleAuthoringService.quote(player, CastingMethod.BARE).orElseThrow().finalCost();
        }

        void expect(int expected, String command) {
            try {
                int actual = test.getLevel().getServer().getCommands().getDispatcher().execute(
                        "vectorregnum " + command, player.createCommandSourceStack().withPermission(0));
                test.assertValueEqual(actual, expected, "ordinary survival command: " + command);
            } catch (CommandSyntaxException failure) {
                throw new IllegalStateException("survival command unavailable: " + command, failure);
            }
        }

        void assertRefusal(String stage) {
            balance(0, stage + ": no mana from quoting or refusing");
            test.assertValueEqual(CastingResourceService.activeCount(player.getUUID()), 0, stage + ": no admitted escrow");
            test.assertTrue(!NeoForgeVmService.hasActiveSpell(player.getUUID()), stage + ": no running spell");
            test.assertValueEqual(heat(), Energy.AMBIENT, stage + ": no heat gained");
            test.assertValueEqual(charges(), 1, stage + ": finite source unchanged");
            test.assertBlockPresent(Blocks.AIR, LAMP);
        }

        int charges() {
            return test.getBlockState(NODE).getValue(ManaCrystalNodeBlock.CHARGE);
        }

        int heat() {
            var pos = test.absolutePos(PLATE);
            var world = test.getLevel();
            return ThermalStorage.get(world).read(pos, world.getBlockState(pos), world.getGameTime()).heat();
        }

        void balance(double expected, String stage) {
            double actual = ManaData.available(player);
            test.assertTrue(Math.abs(actual - expected) < 1e-6, stage + ": expected " + expected + ", got " + actual);
        }

        List<String> pages(ItemStack book) {
            return book.getOrDefault(DataComponents.WRITABLE_BOOK_CONTENT, WritableBookContent.EMPTY)
                    .pages().stream().map(page -> page.raw()).toList();
        }

        void awaitNote(ItemStack book, List<String> expected, List<vectorregnum.core.circle.PlacedSigil> design,
                double balance, int ticks) {
            if (!pages(book).equals(expected)) {
                test.assertTrue(ticks > 0, "real vanilla edit must write the field note while preserving encoded pages");
                test.runAfterDelay(1, () -> guard(() -> awaitNote(book, expected, design, balance, ticks - 1)));
                return;
            }
            test.assertTrue(player.getMainHandItem() == book && book.is(Items.WRITABLE_BOOK),
                    "measured field note is stored in the exact physical journal");
            expect(1, "circle new field-note-readback");
            expect(1, "journal study");
            test.assertValueEqual(CircleAuthoringService.session(player).current().sigils(), design,
                    "existing validated readback preserves the independently authored design");
            test.assertValueEqual(pages(book), expected, "study never changes the field note or immutable source pages");
            balance(balance, "recording, writing and studying never grant or spend mana");
            test.assertValueEqual(charges(), 0, "observation never recreates the source charge");
            close();
            test.succeed();
        }

        void guard(Runnable step) {
            try {
                step.run();
            } catch (RuntimeException | Error failure) {
                close();
                throw failure;
            }
        }

        void close() {
            if (closed) return;
            closed = true;
            test.getLevel().getServer().getPlayerList().remove(player);
            transport.finishAndReleaseAll();
        }
    }
}
