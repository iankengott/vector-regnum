package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import java.util.UUID;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WritableBookContent;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.entity.LecternBlockEntity;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.multiplayer.ClaimLedger;
import vectorregnum.neoforge.multiplayer.SpellGroundTrial;
import vectorregnum.neoforge.multiplayer.MultiplayerLifecycleService;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class InscriptionDeskGameTests {
    private static final BlockPos DESK = new BlockPos(5, 3, 3);
    private static final BlockPos NEAR = new BlockPos(2, 2, 3);
    private static final BlockPos FAR = new BlockPos(0, 2, 3);
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;

    @GameTest(template = "empty", batch = "inscription_desk_claim_isolated")
    public void signedDeskJournalCanBeCopiedOnlyFromNearbyVisiblePermittedLectern(GameTestHelper t) {
        var p = survival(t);
        var level = t.getLevel();
        var data = SpellGroundTrial.get(level);
        var initialClaims = data.ledger();
        try {
            t.setBlock(DESK, Blocks.LECTERN);
            var absolute = t.absolutePos(DESK);
            var journal = recordedJournal(t, p);
            var design = CircleAuthoringService.session(p).current();
            var written = signedCopy(journal);
            t.assertTrue(LecternBlock.tryPlaceBook(p, level, absolute, t.getBlockState(DESK), written),
                    "ordinary vanilla book placement succeeded");
            LecternBlockEntity lectern = t.getBlockEntity(DESK);
            var beforeBook = lectern.getBook().copy();
            var beforeState = t.getBlockState(DESK);
            int beforePage = lectern.getPage();
            p.setItemInHand(HAND, ItemStack.EMPTY);
            CircleAuthoringService.newCircle(p, "prior-desk-draft");
            var prior = CircleAuthoringService.session(p).current();
            ManaData.setForTesting(p, 100, 37);

            aim(t, p, FAR);
            t.assertValueEqual(0, command(t, p, "desk"), "outside reach");
            aim(t, p, NEAR);
            t.setBlock(DESK.west(), Blocks.STONE);
            t.assertValueEqual(0, command(t, p, "desk"), "the first solid obstruction hides the desk");
            t.setBlock(DESK.west(), Blocks.AIR);
            var key = MultiplayerLifecycleService.key(level, absolute);
            var claim = initialClaims.claim(key, UUID.randomUUID(), "", ClaimLedger.Access.OWNER_ONLY);
            t.assertTrue(data.replace(claim.ledger()), "a different owner exclusively claims this chunk");
            t.assertValueEqual(0, command(t, p, "desk"), "a visible but private desk cannot disclose its design");
            t.assertValueEqual(prior, CircleAuthoringService.session(p).current(), "all failures preserve draft");
            t.assertValueEqual(0, CircleAuthoringService.session(p).undoDepth(), "denials create no edit");

            data.replace(initialClaims);
            t.assertValueEqual(1, command(t, p, "desk"), "unclaimed visible signed desk journal can teach");
            var copy = CircleAuthoringService.session(p).current();
            t.assertValueEqual(design.sigils(), copy.sigils(), "copied exact typed design");
            t.assertTrue(!copy.id().equals(design.id()), "copy is independent of public source");
            t.assertTrue(p.getMainHandItem().isEmpty(), "desk does not give or move an item");
            t.assertValueEqual(37.0, ManaData.available(p), "studying is not a cast");
            t.assertTrue(ItemStack.matches(beforeBook, lectern.getBook()), "the exact signed book remains");
            t.assertValueEqual(beforeState, t.getBlockState(DESK), "no block or redstone state mutation");
            t.assertValueEqual(beforePage, lectern.getPage(), "study does not turn the public page");
            t.assertTrue(CircleAuthoringService.undo(p), "desk study is one undoable edit");
            t.assertValueEqual(prior, CircleAuthoringService.session(p).current(), "Undo restores prior draft");
        } finally {
            data.replace(initialClaims);
            level.getServer().getPlayerList().remove(p);
        }
        t.succeed();
    }

    @GameTest(template = "empty", batch = "inscription_desk_held_isolated")
    public void ownHeldJournalCanBeStudiedAtAnEmptyDeskWithoutPuttingItDown(GameTestHelper t) {
        var level = t.getLevel();
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "desk" + id.toString().substring(0, 8)), false);
        var link = new Connection(PacketFlow.SERVERBOUND);
        var transport = new EmbeddedChannel(link);
        var p = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
        level.getServer().getPlayerList().placeNewPlayer(link, p, cookie);
        try {
            p.setGameMode(GameType.SURVIVAL);
            p.setNoGravity(true);
            t.assertTrue(!p.isCreative() && !p.hasPermissions(2)
                    && level.getServer().getPlayerList().getPlayer(id) == p, "current ordinary survival actor");
            var station = fitHeldDesk(t, p);
            t.setBlock(station.desk(), Blocks.LECTERN);
            var journal = recordedJournal(t, p);
            var design = CircleAuthoringService.session(p).current();
            CircleAuthoringService.newCircle(p, "previous");
            var prior = CircleAuthoringService.session(p).current();

            var feet = station.feet();
            p.moveTo(feet.x, feet.y, feet.z, 0, 0);
            p.lookAt(EntityAnchorArgument.Anchor.EYES, station.pointer());
            p.connection.teleport(feet.x, feet.y, feet.z, p.getYRot(), p.getXRot());
            p.setDeltaMovement(Vec3.ZERO);
            p.setKnownMovement(Vec3.ZERO);
            assertHeldDesk(t, p, station.desk());
            t.assertValueEqual(command(t, p, "desk"), 0, "empty desk never silently substitutes a held book");
            t.assertValueEqual(CircleAuthoringService.session(p).current(), prior, "implicit denial preserves the draft");
            var before = journal.copy();
            t.assertValueEqual(command(t, p, "desk held"), 1, "explicit personal study works at a vacant desk");
            t.assertValueEqual(CircleAuthoringService.session(p).current().sigils(), design.sigils(), "held design copied");
            t.assertTrue(p.getMainHandItem() == journal && ItemStack.matches(before, p.getMainHandItem()),
                    "the exact writable original stays in hand");
            t.assertBlockProperty(station.desk(), LecternBlock.HAS_BOOK, false);
        } finally {
            level.getServer().getPlayerList().remove(p);
            transport.finishAndReleaseAll();
        }
        t.succeed();
    }

    private record HeldDesk(BlockPos desk, Vec3 feet, Vec3 pointer) { }

    private static HeldDesk fitHeldDesk(GameTestHelper t, ServerPlayer player) {
        var level = t.getLevel();
        double range = Math.min(4.5, player.blockInteractionRange());
        // Try the small owned template interior, not neighboring terrain or forced columns.
        // Reserve the whole padded 4.5-block look, including the region past the first hit.
        for (int x = 2; x <= 6; x++) for (int z = 2; z <= 6; z++) {
            var desk = new BlockPos(x, 3, z);
            var abs = t.absolutePos(desk);
            // The central lectern outline contains this point for the default facing.
            var pointer = Vec3.atBottomCenterOf(abs).add(0, .74, 0);
            for (var side : Direction.Plane.HORIZONTAL) {
                var feet = Vec3.atBottomCenterOf(t.absolutePos(desk.relative(side).below()));
                var eye = feet.add(0, player.getEyeHeight(), 0);
                if (!t.getBounds().contains(pointer) || !t.getBounds().contains(eye)) continue;
                var from = BlockPos.containing(eye);
                var to = BlockPos.containing(eye.add(pointer.subtract(eye).normalize().scale(range)));
                int cx = (Math.min(from.getX(), to.getX()) - 1) >> 4;
                int cz = (Math.min(from.getZ(), to.getZ()) - 1) >> 4;
                if (cx != (Math.max(from.getX(), to.getX()) + 1) >> 4
                        || cz != (Math.max(from.getZ(), to.getZ()) + 1) >> 4) continue;
                if (level.getChunkSource().getChunkNow(cx, cz) != null
                        && !level.isOutsideBuildHeight(from) && !level.isOutsideBuildHeight(to)
                        && level.getWorldBorder().isWithinBounds(from)
                        && level.getWorldBorder().isWithinBounds(to)) return new HeldDesk(desk, feet, pointer);
            }
        }
        throw new IllegalStateException("No in-template lectern and gaze fit one already loaded padded column");
    }

    private static void assertHeldDesk(GameTestHelper t, ServerPlayer p, BlockPos desk) {
        var level = t.getLevel();
        var eye = p.getEyePosition();
        var end = eye.add(p.getViewVector(1).scale(Math.min(4.5, p.blockInteractionRange())));
        var from = BlockPos.containing(eye);
        var to = BlockPos.containing(end);
        int minX = (Math.min(from.getX(), to.getX()) - 1) >> 4;
        int maxX = (Math.max(from.getX(), to.getX()) + 1) >> 4;
        int minZ = (Math.min(from.getZ(), to.getZ()) - 1) >> 4;
        int maxZ = (Math.max(from.getZ(), to.getZ()) + 1) >> 4;
        t.assertTrue(minX == maxX && minZ == maxZ && level.getChunkSource().getChunkNow(minX, minZ) != null,
                "actual pinned eye and head use the full already-loaded one-block-fringe prism");
        var hit = level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
        var abs = t.absolutePos(desk);
        t.assertTrue(hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(abs),
                "ordinary production outline geometry first hits the exact desk, got " + hit.getType()
                        + " at " + hit.getBlockPos() + " from " + eye + " to " + end);
        var state = t.getBlockState(desk);
        t.assertTrue(p.canInteractWithBlock(abs, 0) && SpellSecurityPolicy.canModifyBlock(p, abs, state)
                        && state.is(Blocks.LECTERN) && !state.getValue(LecternBlock.HAS_BOOK)
                        && t.getBlockEntity(desk) instanceof LecternBlockEntity book && book.getBook().isEmpty(),
                "real reachable permitted vacant desk before the isolated held-book command");
    }

    private static ItemStack recordedJournal(GameTestHelper t, ServerPlayer p) {
        CircleAuthoringService.loadVmStarter(p);
        var journal = new ItemStack(Items.WRITABLE_BOOK);
        p.setItemInHand(HAND, journal);
        t.assertValueEqual(1, command(t, p, "record"), "make a real bounded design journal");
        return journal;
    }

    private static ItemStack signedCopy(ItemStack journal) {
        var written = new ItemStack(Items.WRITTEN_BOOK);
        List<Filterable<Component>> pages = journal.getOrDefault(DataComponents.WRITABLE_BOOK_CONTENT,
                WritableBookContent.EMPTY).pages().stream()
                .map(page -> page.map(text -> (Component) Component.literal(text))).toList();
        written.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(
                Filterable.passThrough("Workshop notes"), "Fixture author", 0, pages, true));
        return written;
    }

    private static void aim(GameTestHelper t, ServerPlayer p, BlockPos local) {
        var stand = Vec3.atBottomCenterOf(t.absolutePos(local));
        p.moveTo(stand.x, stand.y, stand.z, -90, 0);
        p.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(t.absolutePos(DESK)).add(0, .24, 0));
    }

    private static int command(GameTestHelper t, ServerPlayer p, String action) {
        try {
            return t.getLevel().getServer().getCommands().getDispatcher()
                    .execute("vectorregnum journal " + action, p.createCommandSourceStack().withPermission(0));
        } catch (CommandSyntaxException exception) {
            t.fail("journal desk command did not dispatch: " + exception.getMessage());
            return 0;
        }
    }

    private static ServerPlayer survival(GameTestHelper t) {
        var p = t.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        return p;
    }
}
