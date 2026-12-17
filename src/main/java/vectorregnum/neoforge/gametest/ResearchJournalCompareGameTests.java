package vectorregnum.neoforge.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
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
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.WritableBookContent;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CirclePersistence;
import vectorregnum.core.circle.CircleValue;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.neoforge.CircleAuthoringService;
import vectorregnum.neoforge.ManaData;
import vectorregnum.neoforge.PlayerAttachmentContent;

@GameTestHolder("vector_regnum")
@PrefixGameTestTemplate(false)
public final class ResearchJournalCompareGameTests {
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;

    @GameTest(template = "empty", batch = "journal_compare_isolated")
    public void privateComparisonOfHeldJournalDoesNotImportOrRevealValues(GameTestHelper t) {
        var reader = join(t);
        var other = join(t);
        try {
            var journalCircle = journalCircle();
            var session = CircleAuthoringService.session(reader);
            session.replaceDraft(journalCircle);
            var book = new ItemStack(Items.WRITABLE_BOOK);
            reader.setItemInHand(HAND, book);
            t.assertValueEqual(1, command(t, reader, "record"), "player writes real visible journal pages");
            var pages = new ArrayList<>(book.getOrDefault(
                    DataComponents.WRITABLE_BOOK_CONTENT, WritableBookContent.EMPTY).pages());
            pages.set(0, Filterable.passThrough("private notes"));
            List<Filterable<Component>> written = pages.stream()
                    .map(page -> page.map(text -> (Component) Component.literal(text))).toList();
            var signed = new ItemStack(Items.WRITTEN_BOOK);
            signed.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(
                    Filterable.passThrough("private sign title"), "private signer", 0, written, true));
            ManaData.setForTesting(reader, 100, 15);

            var identical = inspect(t, reader, other, signed, "compare");
            t.assertTrue(identical.contains("11 same") && identical.contains("No changed occupied slots."),
                    "same slot totals are explicit and zero changes need no rows");

            reader.setItemInHand(HAND, book);
            var draft = new MagicCircle(1, "private-local-draft", "private current title", 2, 16, List.of(
                    sigil(0, "VM_EXECUTE"), sigil(1, "VM_PUSH_TEXT", "private draft operand"),
                    sigil(2, "VM_PUSH_SELF"), sigil(11, "VM_PUSH_NUMBER"), sigil(12, "VM_POP")));
            t.assertTrue(session.replaceDraft(draft).changed(), "local draft has edits independent of signed book");
            t.assertTrue(CircleAuthoringService.place(reader, 1, 0, "EXECUTE"), "one public edit persists the draft");
            var active = session.current();
            var attachment = reader.getData(PlayerAttachmentContent.AUTHORED_CIRCLE);
            int undo = session.undoDepth();

            var first = inspect(t, reader, other, signed, "compare");
            t.assertTrue(first.contains("page 1/2") && first.contains("13 changed slot(s) total")
                            && first.contains("3 added | 8 removed | 1 sigil changed | 1 parameters changed | 1 same"),
                    "global counts are relative to the journal, not just this page");
            t.assertTrue(first.contains("Grid sizes differ")
                            && first.contains("Ring 0, slot 1: parameters changed")
                            && first.contains("Ring 0, slot 2: sigil changed")
                            && first.contains("Ring 0, slot 8: removed") && !first.contains("slot 9:"),
                    "first eight differing slots follow geometry order");
            t.assertValueEqual(8L, first.lines().filter(line -> line.startsWith("Ring ")).count(),
                    "first page contains exactly eight rows");
            var second = inspect(t, reader, other, signed, "compare 2");
            t.assertTrue(second.contains("Ring 0, slot 9: removed") && second.contains("Ring 0, slot 12: added")
                            && second.contains("Ring 1, slot 0: added") && !second.contains("slot 8:"),
                    "second page aligns remaining positions across both rings");
            var expectedUnsigned = inspect(t, reader, other, book, "compare 2");
            t.assertValueEqual(second, expectedUnsigned, "same visible design when unsigned");
            for (String withheld : List.of("private", "VM_", "custom design", "source-design")) {
                t.assertFalse((first + second).contains(withheld), "no raw names, sigil IDs or freeform values");
            }

            reader.setItemInHand(HAND, signed);
            t.assertValueEqual(0, command(t, reader, "compare 3"), "pages beyond actual changes are refused");
            var broken = new ItemStack(Items.WRITABLE_BOOK);
            broken.set(DataComponents.WRITABLE_BOOK_CONTENT, new WritableBookContent(List.of(
                    Filterable.passThrough("private notes"), Filterable.passThrough("Not a design page"))));
            CustomData.update(DataComponents.CUSTOM_DATA, broken,
                    nbt -> nbt.putString("hidden_design", CirclePersistence.encode(journalCircle)));
            reader.setItemInHand(HAND, broken);
            reader.messages.clear();
            other.messages.clear();
            t.assertValueEqual(0, command(t, reader, "compare"), "corrupt visible pages can't fall back to hidden data");
            t.assertValueEqual(List.of("Hold a journal with intact visible design pages."), reader.messages,
                    "corrupt private response does not echo its content");
            t.assertTrue(other.messages.isEmpty(), "other players saw no diagnostic");
            t.assertValueEqual(active, session.current(), "every comparison preserves the real editor");
            t.assertValueEqual(attachment, reader.getData(PlayerAttachmentContent.AUTHORED_CIRCLE),
                    "comparison never overwrites saved draft");
            t.assertValueEqual(undo, session.undoDepth(), "comparison adds no undo history");
            t.assertValueEqual(15.0, ManaData.available(reader), "comparison neither spends nor grants mana");
        } finally {
            var players = t.getLevel().getServer().getPlayerList();
            players.remove(other);
            players.remove(reader);
        }
        t.succeed();
    }

    private static MagicCircle journalCircle() {
        var sigils = new ArrayList<PlacedSigil>();
        sigils.add(sigil(0, "VM_EXECUTE"));
        sigils.add(sigil(1, "VM_PUSH_TEXT", "private journal operand"));
        sigils.add(sigil(2, "VM_POP"));
        for (int i = 3; i <= 10; i++) sigils.add(sigil(i, "VM_POP"));
        return new MagicCircle(1, "source-design", "custom design", 1, 16, sigils);
    }

    private static PlacedSigil sigil(int slot, String type, String... values) {
        return new PlacedSigil(new CircleCoordinate(0, slot), type,
                List.of(values).stream().map(CircleValue::text).toList());
    }

    private static String inspect(GameTestHelper t, Reader reader, Reader other, ItemStack held, String input) {
        reader.setItemInHand(HAND, held);
        var before = held.copy();
        reader.messages.clear();
        other.messages.clear();
        t.assertValueEqual(1, command(t, reader, input), "valid comparison dispatches");
        t.assertTrue(ItemStack.matches(before, reader.getMainHandItem()), "held book unchanged");
        t.assertTrue(other.messages.isEmpty(), "comparison not broadcast");
        t.assertValueEqual(1, reader.messages.size(), "one private message");
        return reader.messages.getFirst();
    }

    private static int command(GameTestHelper t, ServerPlayer player, String input) {
        try {
            return t.getLevel().getServer().getCommands().getDispatcher()
                    .execute("vectorregnum journal " + input, player.createCommandSourceStack().withPermission(0));
        } catch (CommandSyntaxException failure) {
            t.fail("journal command failed to dispatch: " + failure.getMessage());
            return 0;
        }
    }

    private static Reader join(GameTestHelper t) {
        var id = UUID.randomUUID();
        var cookie = CommonListenerCookie.createInitial(
                new GameProfile(id, "compare" + id.toString().substring(0, 8)), false);
        var level = t.getLevel();
        var p = new Reader(t, cookie);
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, p, cookie);
        p.setGameMode(GameType.SURVIVAL);
        t.assertTrue(!p.isCreative() && !p.hasPermissions(2), "actual nonoperator survival character");
        return p;
    }

    private static final class Reader extends ServerPlayer {
        private final List<String> messages = new ArrayList<>();

        private Reader(GameTestHelper t, CommonListenerCookie cookie) {
            super(t.getLevel().getServer(), t.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        }

        @Override
        public void sendSystemMessage(Component message, boolean overlay) {
            messages.add(message.getString());
            super.sendSystemMessage(message, overlay);
        }
    }
}
