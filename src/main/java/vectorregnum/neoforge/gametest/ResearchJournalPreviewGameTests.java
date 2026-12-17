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
public final class ResearchJournalPreviewGameTests {
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;
    private static final String SECRET_VALUE = "private operand";
    private static final String UNKNOWN = "CUSTOM_PRIVATE_SIGIL";
    private static final String SIGNER = "Private signer";

    @GameTest(template = "empty", batch = "research_journal_preview_isolated")
    public void heldJournalPreviewIsPrivatePagedAndReadOnlyAcrossMediaAndRefusals(GameTestHelper t) {
        var reader = join(t);
        var other = join(t);
        try {
            var encoded = new CircleCoordinate(0, 0);
            var sigils = new ArrayList<PlacedSigil>();
            sigils.add(new PlacedSigil(new CircleCoordinate(0, 8), UNKNOWN));
            sigils.add(new PlacedSigil(encoded, "VM_PUSH_TEXT", List.of(CircleValue.text(SECRET_VALUE))));
            for (int i = 7; i >= 1; i--) {
                sigils.add(new PlacedSigil(new CircleCoordinate(0, i), "VM_POP"));
            }
            var design = new MagicCircle(1, "private-design-id", "Private design title", 1, 16, sigils);
            CircleAuthoringService.session(reader).replaceDraft(design);
            var unsigned = new ItemStack(Items.WRITABLE_BOOK);
            reader.setItemInHand(HAND, unsigned);
            t.assertValueEqual(1, cmd(t, reader, "record"), "real book pages written by existing journal route");
            var pages = new ArrayList<>(unsigned.getOrDefault(
                    DataComponents.WRITABLE_BOOK_CONTENT, WritableBookContent.EMPTY).pages());
            pages.set(0, Filterable.passThrough("Private handwritten notes"));
            unsigned.set(DataComponents.WRITABLE_BOOK_CONTENT, new WritableBookContent(List.copyOf(pages)));
            CircleAuthoringService.newCircle(reader, "actual-retained-draft");
            t.assertTrue(CircleAuthoringService.place(reader, 0, 0, "EXECUTE"), "retain an actual undoable draft");
            var session = CircleAuthoringService.session(reader);
            var prior = session.current();
            var persisted = reader.getData(PlayerAttachmentContent.AUTHORED_CIRCLE);
            int undo = session.undoDepth();
            ManaData.setForTesting(reader, 100, 11);

            var first = preview(t, reader, other, unsigned, "inspect");
            t.assertTrue(first.contains("clockwise, page 1/2"), "first bounded layout page");
            t.assertTrue(first.contains("slot 0: VM_PUSH_TEXT")
                            && first.indexOf("slot 0: VM_PUSH_TEXT") < first.indexOf("slot 1: VM_POP")
                            && first.contains("slot 7: VM_POP") && !first.contains("slot 8:"),
                    "clockwise over exactly eight public sigil positions");
            for (String secret : List.of(SECRET_VALUE, UNKNOWN, SIGNER, "private-design-id",
                    "Private design title", "Private handwritten notes")) {
                t.assertFalse(first.contains(secret), "preview omits user-authored content");
            }
            String second = preview(t, reader, other, unsigned, "inspect 2");
            t.assertTrue(second.contains("page 2/2") && second.contains("slot 8: UNRECOGNIZED")
                            && !second.contains(UNKNOWN), "unknown identifiers use a fixed placeholder");

            var signed = new ItemStack(Items.WRITTEN_BOOK);
            List<Filterable<Component>> signedPages = pages.stream()
                    .map(page -> page.map(value -> (Component) Component.literal(value))).toList();
            signed.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(
                    Filterable.passThrough("Private signing title"), SIGNER, 0, signedPages, true));
            t.assertValueEqual(first, preview(t, reader, other, signed, "inspect"),
                    "signing identity and title do not change the private rendering");

            reader.setItemInHand(HAND, signed);
            t.assertValueEqual(0, cmd(t, reader, "inspect 3"), "out of range refused");
            var corruptPages = new ArrayList<>(pages);
            corruptPages.set(1, Filterable.passThrough("Corrupt design page"));
            var corrupt = unsigned.copy();
            corrupt.set(DataComponents.WRITABLE_BOOK_CONTENT, new WritableBookContent(corruptPages));
            CustomData.update(DataComponents.CUSTOM_DATA, corrupt,
                    nbt -> nbt.putString("hidden_design", CirclePersistence.encode(design)));
            var savedCorrupt = corrupt.copy();
            reader.setItemInHand(HAND, corrupt);
            reader.messages.clear();
            other.messages.clear();
            t.assertValueEqual(0, cmd(t, reader, "inspect"), "corrupt held pages cannot fall back to hidden NBT");
            t.assertValueEqual(List.of("Hold a journal with intact visible design pages."), reader.messages,
                    "failure is fixed, private and non-sensitive");
            t.assertTrue(other.messages.isEmpty(), "failure is not broadcast");
            t.assertTrue(ItemStack.matches(savedCorrupt, reader.getMainHandItem()), "refusal doesn't alter the held book");
            t.assertValueEqual(prior, session.current(), "all preview paths preserve the existing draft");
            t.assertValueEqual(persisted, reader.getData(PlayerAttachmentContent.AUTHORED_CIRCLE), "no saved draft changes");
            t.assertValueEqual(undo, session.undoDepth(), "preview creates no editor action");
            t.assertValueEqual(11.0, ManaData.available(reader), "preview never spends or grants mana");
        } finally {
            var players = t.getLevel().getServer().getPlayerList();
            players.remove(other);
            players.remove(reader);
        }
        t.succeed();
    }

    private static String preview(GameTestHelper t, Reader reader, Reader other, ItemStack held, String input) {
        reader.setItemInHand(HAND, held);
        var before = held.copy();
        reader.messages.clear();
        other.messages.clear();
        t.assertValueEqual(1, cmd(t, reader, input), "ordinary player can inspect a valid held journal");
        t.assertTrue(ItemStack.matches(before, reader.getMainHandItem()), "the journal is unchanged");
        t.assertTrue(other.messages.isEmpty(), "the preview is not broadcast");
        t.assertValueEqual(1, reader.messages.size(), "one bounded preview message is sent to the reader only");
        return reader.messages.getFirst();
    }

    private static int cmd(GameTestHelper t, ServerPlayer player, String input) {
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
                new GameProfile(id, "journal" + id.toString().substring(0, 8)), false);
        var level = t.getLevel();
        var p = new Reader(t, cookie);
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, p, cookie);
        p.setGameMode(GameType.SURVIVAL);
        t.assertTrue(!p.isCreative() && !p.hasPermissions(2), "live nonoperator survival player");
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
