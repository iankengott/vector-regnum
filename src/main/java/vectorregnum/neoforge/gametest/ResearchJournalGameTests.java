package vectorregnum.neoforge.gametest;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.WritableBookContent;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.circle.CirclePersistence;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.PlayerAttachmentContent;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class ResearchJournalGameTests {
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;

    @GameTest(template = "empty")
    public void playersCanTeachAnEditableDesignByHandingOverTheJournal(GameTestHelper t) {
        var author = survival(t);
        var reader = survival(t);
        try {
            CircleAuthoringService.loadVmStarter(author);
            var design = CircleAuthoringService.session(author).current();
            ManaData.setForTesting(author, 100, 0);
            ManaData.setForTesting(reader, 100, 0);
            var book = new ItemStack(Items.WRITABLE_BOOK);
            author.setItemInHand(HAND, book);
            t.assertValueEqual(1, command(t, author, "record"), "survival author records to a blank real book");
            List<Filterable<String>> pages = new ArrayList<>(book.getOrDefault(
                    DataComponents.WRITABLE_BOOK_CONTENT, WritableBookContent.EMPTY).pages());
            t.assertTrue(pages.size() >= 2 && pages.get(1).raw().startsWith("VR DESIGN V1 1/"),
                    "the transfer design is visible in ordinary book pages");
            t.assertTrue(!book.has(DataComponents.CUSTOM_DATA), "record writes no hidden item metadata");
            pages.set(0, Filterable.passThrough("I think the delay controls when the force is released."));
            pages.add(Filterable.passThrough("Try a longer delay next."));
            book.set(DataComponents.WRITABLE_BOOK_CONTENT, new WritableBookContent(List.copyOf(pages)));
            var original = book.copy();
            t.assertValueEqual(0, command(t, author, "record"), "record refuses to overwrite observations");
            t.assertTrue(ItemStack.matches(original, book), "the author's pages stay unchanged");

            author.setItemInHand(HAND, ItemStack.EMPTY);
            reader.setItemInHand(HAND, book);
            CircleAuthoringService.newCircle(reader, "previous-draft");
            var prior = CircleAuthoringService.session(reader).current();
            t.assertValueEqual(1, command(t, reader, "study"), "a different player studies the passed book");
            var learned = CircleAuthoringService.session(reader).current();
            t.assertTrue(!learned.id().equals(design.id()), "new independent draft identity");
            t.assertValueEqual(design.sigils(), learned.sigils(), "exact geometry and typed operands copied");
            t.assertTrue(CircleAuthoringService.parameterize(reader, 0, 1, "25"),
                    "reader can test their hypothesis by editing the copied delay");
            t.assertTrue(!CircleAuthoringService.compile(reader).hasErrors(), "reader's changed design compiles");
            t.assertValueEqual(design, CircleAuthoringService.session(author).current(), "teacher is unaffected");
            t.assertTrue(ItemStack.matches(original, book), "study and editing do not change the shared book");
            t.assertValueEqual(0.0, ManaData.available(reader), "study requires no mana and does not grant mana");
            t.assertValueEqual(0.0, ManaData.available(author), "record is not a cast");
            t.assertTrue(CircleAuthoringService.undo(reader) && CircleAuthoringService.undo(reader),
                    "edit and study undo independently");
            t.assertValueEqual(prior, CirclePersistence.decode(reader.getData(PlayerAttachmentContent.AUTHORED_CIRCLE)),
                    "the prior draft is restored and persisted");
        } finally {
            remove(t, reader);
            remove(t, author);
        }
        t.succeed();
    }

    @GameTest(template = "empty")
    public void studyTrustsOnlyIntactVisiblePagesNotHiddenDataOrSigningIdentity(GameTestHelper t) {
        var p = survival(t);
        try {
            CircleAuthoringService.loadVmStarter(p);
            var design = CircleAuthoringService.session(p).current();
            var source = new ItemStack(Items.WRITABLE_BOOK);
            p.setItemInHand(HAND, source);
            t.assertValueEqual(1, command(t, p, "record"), "fixture has a recorded design");
            var pages = source.getOrDefault(DataComponents.WRITABLE_BOOK_CONTENT, WritableBookContent.EMPTY).pages();
            var corrupted = new ArrayList<>(pages);
            String first = corrupted.get(1).raw();
            int offset = first.indexOf('\n') + 1;
            char changed = first.charAt(offset) == 'A' ? 'B' : 'A';
            corrupted.set(1, Filterable.passThrough(first.substring(0, offset) + changed + first.substring(offset + 1)));
            source.set(DataComponents.WRITABLE_BOOK_CONTENT, new WritableBookContent(corrupted));
            CustomData.update(DataComponents.CUSTOM_DATA, source,
                    nbt -> nbt.putString("hidden_design", CirclePersistence.encode(design)));
            t.assertValueEqual(0, command(t, p, "study"), "corrupt public pages cannot be rescued by hidden data");
            t.assertValueEqual(design, CircleAuthoringService.session(p).current(), "failed study leaves the draft intact");
            t.assertValueEqual(0, CircleAuthoringService.session(p).undoDepth(), "failed study adds no undo step");

            // A normal signed book has literal public pages. The server never treats its author field as permission.
            List<Filterable<Component>> signedPages = pages.stream()
                    .map(page -> page.map(value -> (Component) Component.literal(value))).toList();
            var signed = new ItemStack(Items.WRITTEN_BOOK);
            signed.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(
                    Filterable.passThrough("A shared design"), "an author", 0, signedPages, true));
            p.setItemInHand(HAND, signed);
            var original = signed.copy();
            t.assertValueEqual(1, command(t, p, "study"), "the same visible design is studyable after signing");
            t.assertValueEqual(design.sigils(), CircleAuthoringService.session(p).current().sigils(), "signed geometry");
            t.assertTrue(ItemStack.matches(original, signed), "signed pages and metadata unchanged");
        } finally {
            remove(t, p);
        }
        t.succeed();
    }

    private static int command(GameTestHelper t, ServerPlayer p, String action) {
        try {
            return t.getLevel().getServer().getCommands().getDispatcher()
                    .execute("vectorregnum journal " + action, p.createCommandSourceStack().withPermission(0));
        } catch (CommandSyntaxException failure) {
            t.fail("journal command did not dispatch: " + failure.getMessage());
            return 0;
        }
    }

    private static ServerPlayer survival(GameTestHelper t) {
        var p = t.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        return p;
    }

    private static void remove(GameTestHelper t, ServerPlayer p) {
        t.getLevel().getServer().getPlayerList().remove(p);
    }
}
