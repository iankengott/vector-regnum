package vectorregnum.neoforge;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.IntFunction;
import java.util.regex.Pattern;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WritableBookContent;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.entity.LecternBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import vectorregnum.core.circle.CircleCoordinate;
import vectorregnum.core.circle.CirclePersistence;
import vectorregnum.core.circle.MagicCircle;
import vectorregnum.core.circle.PlacedSigil;
import vectorregnum.neoforge.editor.SigilPalette;
import vectorregnum.neoforge.multiplayer.SpellSecurityPolicy;

/** A player-held vanilla journal; only its public design pages contain the transferred design. */
public final class ResearchJournal {
    private static final String COVER = "Research journal\n\nObservations:\n\nHypotheses:";
    private static final String PAGE = "VR DESIGN V1 ";
    private static final Pattern FIRST = Pattern.compile("VR DESIGN V1 1/([1-9][0-9]?)");
    private static final Pattern DATA = Pattern.compile("[A-Za-z0-9_-]{1,16}");
    private static final int MAX_DESIGN_PAGES = 48;
    private static final double MAX_DESK_RANGE = 4.5;
    private static final int LINE_LENGTH = 16;
    private static final int LINES_PER_PAGE = 10;
    private static final int PAGE_DATA_LENGTH = LINE_LENGTH * LINES_PER_PAGE;
    private static final int PREVIEW_SLOTS = 8;
    private static final SigilPalette PUBLIC_SIGILS = SigilPalette.defaults();

    private ResearchJournal() { }

    public static void register(LiteralArgumentBuilder<CommandSourceStack> root) {
        root.then(Commands.literal("journal")
                .then(Commands.literal("record").executes(context -> record(context.getSource())))
                .then(Commands.literal("study").executes(context -> study(context.getSource())))
                .then(Commands.literal("inspect").executes(context -> inspect(context.getSource(), 1))
                        .then(Commands.argument("page", IntegerArgumentType.integer(1, 128))
                                .executes(context -> inspect(context.getSource(),
                                        IntegerArgumentType.getInteger(context, "page")))))
                .then(Commands.literal("compare").executes(context -> compare(context.getSource(), 1))
                        .then(Commands.argument("page", IntegerArgumentType.integer(1, 128))
                                .executes(context -> compare(context.getSource(),
                                        IntegerArgumentType.getInteger(context, "page")))))
                .then(Commands.literal("desk").executes(context -> desk(context.getSource(), false))
                        .then(Commands.literal("held").executes(context -> desk(context.getSource(), true)))));
    }

    private static int record(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (!CircleAuthoringService.mayReplaceDraft(player)) return 0;
        ItemStack book = player.getMainHandItem();
        var original = book.getOrDefault(DataComponents.WRITABLE_BOOK_CONTENT, WritableBookContent.EMPTY);
        if (!book.is(Items.WRITABLE_BOOK) || book.getCount() != 1 || original.pages().stream()
                .anyMatch(page -> !page.raw().isEmpty() || page.filtered().filter(text -> !text.isEmpty()).isPresent())) {
            source.sendFailure(Component.literal("Hold one blank Book and Quill to record a journal."));
            return 0;
        }
        var pages = encode(CircleAuthoringService.session(player).current());
        if (pages.isEmpty()) {
            source.sendFailure(Component.literal("This design is too large to record in a journal."));
            return 0;
        }
        book.set(DataComponents.WRITABLE_BOOK_CONTENT, new WritableBookContent(pages));
        source.sendSuccess(() -> Component.literal(
                "Design recorded. Open the journal to write your notes on the first page. Leave the design pages intact."), false);
        return 1;
    }

    private static int study(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (!CircleAuthoringService.mayReplaceDraft(player)) return 0;
        if (!copyFrom(player, player.getMainHandItem())) {
            source.sendFailure(Component.literal(
                    "Hold a journal with intact design pages. Your current draft was not changed."));
            return 0;
        }
        source.sendSuccess(() -> Component.literal(
                "Design copied into your editor. The journal and your mana are unchanged. Undo restores your previous draft."), false);
        return 1;
    }

    private static int inspect(CommandSourceStack source, int page) {
        ServerPlayer player = source.getPlayer();
        if (!CircleAuthoringService.mayReplaceDraft(player)) return 0;
        var decoded = decodeBook(player.getMainHandItem(), player.isTextFilteringEnabled());
        if (decoded.isEmpty()) {
            player.sendSystemMessage(Component.literal("Hold a journal with intact visible design pages."));
            return 0;
        }
        // Only public sigil identifiers and circle coordinates leave the decoder.
        // The book and the active editor are not modified or even opened.
        var design = decoded.orElseThrow();
        var order = design.executionOrder();
        int pages = Math.max(1, (order.size() + PREVIEW_SLOTS - 1) / PREVIEW_SLOTS);
        if (page > pages) {
            player.sendSystemMessage(Component.literal("This journal preview has " + pages + " page(s)."));
            return 0;
        }
        var preview = new StringBuilder("Journal layout (clockwise, page ")
                .append(page).append('/').append(pages).append(")")
                .append("\n").append(design.ringCount()).append(" ring(s), ")
                .append(design.slotsPerRing()).append(" slot(s) per ring");
        int start = (page - 1) * PREVIEW_SLOTS;
        int end = Math.min(start + PREVIEW_SLOTS, order.size());
        for (int index = start; index < end; index++) {
            var sigil = order.get(index);
            String label = PUBLIC_SIGILS.entry(sigil.type()).isPresent() ? sigil.type() : "UNRECOGNIZED";
            preview.append("\nRing ").append(sigil.coordinate().ring()).append(", slot ")
                    .append(sigil.coordinate().clockwiseSlot()).append(": ").append(label);
        }
        if (order.isEmpty()) preview.append("\nNo sigils recorded.");
        player.sendSystemMessage(Component.literal(preview.toString()));
        return 1;
    }

    private enum Change {
        ADDED("added"), REMOVED("removed"), SIGIL("sigil changed"),
        PARAMETERS("parameters changed"), SAME("same");

        final String label;

        Change(String label) {
            this.label = label;
        }
    }

    private record Difference(CircleCoordinate coordinate, Change change) {}

    private static int compare(CommandSourceStack source, int page) {
        ServerPlayer player = source.getPlayer();
        if (!CircleAuthoringService.mayReplaceDraft(player)) return 0;
        var held = decodeBook(player.getMainHandItem(), player.isTextFilteringEnabled());
        if (held.isEmpty()) {
            player.sendSystemMessage(Component.literal("Hold a journal with intact visible design pages."));
            return 0;
        }
        var journal = held.orElseThrow();
        var draft = CircleAuthoringService.session(player).current();
        var recorded = byCoordinate(journal);
        var editing = byCoordinate(draft);
        var slots = new TreeSet<>(Comparator.comparingInt(CircleCoordinate::ring)
                .thenComparingInt(CircleCoordinate::clockwiseSlot));
        slots.addAll(recorded.keySet());
        slots.addAll(editing.keySet());
        var changes = new ArrayList<Difference>();
        var totals = new EnumMap<Change, Integer>(Change.class);
        for (var pos : slots) {
            var before = recorded.get(pos);
            var after = editing.get(pos);
            Change change = before == null ? Change.ADDED : after == null ? Change.REMOVED
                    : !before.type().equals(after.type()) ? Change.SIGIL
                    : !before.parameters().equals(after.parameters()) ? Change.PARAMETERS : Change.SAME;
            totals.merge(change, 1, Integer::sum);
            if (change != Change.SAME) changes.add(new Difference(pos, change));
        }

        int pages = Math.max(1, (changes.size() + PREVIEW_SLOTS - 1) / PREVIEW_SLOTS);
        if (page > pages) {
            player.sendSystemMessage(Component.literal("This journal comparison has " + pages + " page(s)."));
            return 0;
        }
        var preview = new StringBuilder("Draft compared with journal (changed slots, page ")
                .append(page).append('/').append(pages).append(")");
        preview.append("\n").append(changes.size()).append(" changed slot(s) total");
        for (var change : Change.values()) {
            preview.append(" | ").append(totals.getOrDefault(change, 0)).append(' ').append(change.label);
        }
        if (journal.ringCount() != draft.ringCount() || journal.slotsPerRing() != draft.slotsPerRing())
            preview.append("\nGrid sizes differ; matched by ring and slot number.");
        int start = (page - 1) * PREVIEW_SLOTS;
        int end = Math.min(start + PREVIEW_SLOTS, changes.size());
        for (int index = start; index < end; index++) {
            var entry = changes.get(index);
            preview.append("\nRing ").append(entry.coordinate().ring()).append(", slot ")
                    .append(entry.coordinate().clockwiseSlot()).append(": ").append(entry.change().label);
        }
        if (changes.isEmpty()) preview.append("\nNo changed occupied slots.");
        player.sendSystemMessage(Component.literal(preview.toString()));
        return 1;
    }

    private static Map<CircleCoordinate, PlacedSigil> byCoordinate(MagicCircle circle) {
        var index = new HashMap<CircleCoordinate, PlacedSigil>();
        for (var sigil : circle.sigils()) index.put(sigil.coordinate(), sigil);
        return index;
    }

    private static int desk(CommandSourceStack source, boolean held) {
        ServerPlayer player = source.getPlayer();
        if (!CircleAuthoringService.mayReplaceDraft(player)) return 0;
        var lectern = mayUseDesk(player);
        if (lectern.isEmpty()) {
            source.sendFailure(Component.literal("Look at a nearby lectern you are allowed to use."));
            return 0;
        }
        LecternBlockEntity station = lectern.orElseThrow();
        ItemStack book = held ? player.getMainHandItem()
                : station.getBlockState().getValue(LecternBlock.HAS_BOOK) ? station.getBook() : ItemStack.EMPTY;
        if ((!held && !book.is(Items.WRITTEN_BOOK)) || !copyFrom(player, book)) {
            source.sendFailure(Component.literal(held
                    ? "Hold a journal with intact design pages to study at the lectern."
                    : "The lectern must hold a signed journal with intact design pages."));
            return 0;
        }
        source.sendSuccess(() -> Component.literal(held
                ? "Held journal copied into your editor. The original is unchanged."
                : "Lectern journal copied into your editor. The original stays on the lectern."), false);
        return 1;
    }

    private static boolean copyFrom(ServerPlayer player, ItemStack book) {
        var design = decodeBook(book, player.isTextFilteringEnabled());
        return design.isPresent() && CircleAuthoringService.installStudiedDesign(player, design.orElseThrow());
    }

    /** Find the first visible lectern without forcing chunks or disclosing protected book data. */
    private static Optional<LecternBlockEntity> mayUseDesk(ServerPlayer player) {
        var world = player.serverLevel();
        var eye = player.getEyePosition();
        var end = eye.add(player.getViewVector(1).scale(Math.min(MAX_DESK_RANGE, player.blockInteractionRange())));
        var from = BlockPos.containing(eye);
        var to = BlockPos.containing(end);
        if (world.isOutsideBuildHeight(from) || world.isOutsideBuildHeight(to)
                || !world.getWorldBorder().isWithinBounds(from)
                || !world.getWorldBorder().isWithinBounds(to)) return Optional.empty();

        var contact = deskOutlineHit(eye, end,
                (x, z) -> world.getChunkSource().getChunkNow(x, z) != null,
                (a, b) -> world.clip(new ClipContext(a, b, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player)));
        if (contact.isEmpty()) return Optional.empty();
        var pos = contact.orElseThrow();
        if (world.isOutsideBuildHeight(pos) || !world.getWorldBorder().isWithinBounds(pos)) return Optional.empty();
        var chunk = world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) return Optional.empty();
        var state = chunk.getBlockState(pos);
        if (!state.is(Blocks.LECTERN) || !player.canInteractWithBlock(pos, 0)
                || !SpellSecurityPolicy.canModifyBlock(player, pos, state)) return Optional.empty();
        return chunk.getBlockEntity(pos) instanceof LecternBlockEntity lectern
                ? Optional.of(lectern) : Optional.empty();
    }

    static Optional<BlockPos> deskOutlineHit(Vec3 eye, Vec3 end, BiPredicate<Integer, Integer> loaded,
            BiFunction<Vec3, Vec3, BlockHitResult> outline) {
        return InstrumentSight.firstLoadedHit(eye, end, loaded, outline)
                .filter(hit -> hit.getType() == HitResult.Type.BLOCK)
                .map(BlockHitResult::getBlockPos);
    }

    private static List<Filterable<String>> encode(MagicCircle circle) {
        byte[] serial = CirclePersistence.encode(circle).getBytes(StandardCharsets.UTF_8);
        if ((serial.length * 4L + 2) / 3 > MAX_DESIGN_PAGES * PAGE_DATA_LENGTH) return List.of();
        String body = Base64.getUrlEncoder().withoutPadding().encodeToString(serial);
        int pageCount = (body.length() + PAGE_DATA_LENGTH - 1) / PAGE_DATA_LENGTH;
        var pages = new ArrayList<Filterable<String>>(pageCount + 1);
        pages.add(Filterable.passThrough(COVER));
        for (int page = 1; page <= pageCount; page++) {
            int start = (page - 1) * PAGE_DATA_LENGTH;
            int end = Math.min(start + PAGE_DATA_LENGTH, body.length());
            StringBuilder text = new StringBuilder(PAGE).append(page).append('/').append(pageCount);
            for (int i = start; i < end; i += LINE_LENGTH) {
                text.append('\n').append(body, i, Math.min(i + LINE_LENGTH, end));
            }
            pages.add(Filterable.passThrough(text.toString()));
        }
        return List.copyOf(pages);
    }

    private static Optional<MagicCircle> decodeBook(ItemStack book, boolean filtered) {
        if (book.is(Items.WRITABLE_BOOK)) {
            var pages = book.getOrDefault(DataComponents.WRITABLE_BOOK_CONTENT, WritableBookContent.EMPTY).pages();
            return decode(pages.size(), index -> pages.get(index).get(filtered));
        }
        if (book.is(Items.WRITTEN_BOOK)) {
            var pages = book.getOrDefault(DataComponents.WRITTEN_BOOK_CONTENT, WrittenBookContent.EMPTY).pages();
            return decode(pages.size(), index -> {
                Component page = pages.get(index).get(filtered);
                return page.getContents() instanceof PlainTextContents text && page.getSiblings().isEmpty()
                        ? text.text() : "";
            });
        }
        return Optional.empty();
    }

    private static Optional<MagicCircle> decode(int totalPages, IntFunction<String> visiblePage) {
        // Page zero is the owner's notes; neither notes nor signing metadata are interpreted as code.
        if (totalPages < 2) return Optional.empty();
        String first = visiblePage.apply(1);
        int newLine = first.indexOf('\n');
        if (newLine < 1 || newLine > 20) return Optional.empty();
        var header = FIRST.matcher(first.substring(0, newLine));
        if (!header.matches()) return Optional.empty();
        int pageCount = Integer.parseInt(header.group(1));
        if (pageCount > MAX_DESIGN_PAGES || totalPages <= pageCount) return Optional.empty();

        var body = new StringBuilder(pageCount * PAGE_DATA_LENGTH);
        for (int i = 1; i <= pageCount; i++) {
            String page = visiblePage.apply(i);
            if (page.length() > 20 + (LINE_LENGTH + 1) * LINES_PER_PAGE) return Optional.empty();
            String[] lines = page.split("\\n", -1);
            if (lines.length < 2 || lines.length > LINES_PER_PAGE + 1
                    || !lines[0].equals(PAGE + i + "/" + pageCount)) return Optional.empty();
            int start = body.length();
            for (int line = 1; line < lines.length; line++) {
                if (!DATA.matcher(lines[line]).matches()
                        || (i < pageCount || line < lines.length - 1) && lines[line].length() != LINE_LENGTH) {
                    return Optional.empty();
                }
                body.append(lines[line]);
            }
            if (i < pageCount && body.length() - start != PAGE_DATA_LENGTH) return Optional.empty();
        }
        try {
            byte[] serialized = Base64.getUrlDecoder().decode(body.toString());
            if (!Base64.getUrlEncoder().withoutPadding().encodeToString(serialized).contentEquals(body)) {
                return Optional.empty();
            }
            // Canonical CirclePersistence documents are ASCII; user-visible names and text are encoded.
            for (byte unit : serialized) {
                if (unit < 0) return Optional.empty();
            }
            return Optional.of(CirclePersistence.decode(new String(serialized, StandardCharsets.US_ASCII)));
        } catch (IllegalArgumentException invalid) {
            return Optional.empty();
        }
    }
}
