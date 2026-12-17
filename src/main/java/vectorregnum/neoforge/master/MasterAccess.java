package vectorregnum.neoforge.master;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import vectorregnum.neoforge.CastingResourceService;

public final class MasterAccess {
    // Match the title and body character limits in MasterPage.CODEC.
    private static final int MAX_TITLE_LENGTH = 128;
    private static final int MAX_BODY_LENGTH = 8192;

    private MasterAccess() {}

    private static final class Pages {
        static final List<MasterBook.Page> ALL = MasterBook.reference();
    }

    public static boolean allowed(CommandSourceStack source) {
        return source.hasPermission(2) && source.getPlayer() != null && source.getPlayer().hasPermissions(2);
    }

    public static int open(CommandSourceStack source, int page, String query) {
        if (!allowed(source) || !query.matches("[a-zA-Z0-9_ .:/-]{0,64}")) return 0;
        var player = source.getPlayer();
        if (source.getServer().getPlayerList().getPlayer(player.getUUID()) != player
                || player.connection == null) return 0;
        if (!player.connection.hasChannel(MasterPage.TYPE)) {
            source.sendFailure(Component.literal("This client needs the Master Book update."));
            return 0;
        }
        var dispatcher = source.getServer().getCommands().getDispatcher();
        var root = dispatcher.getRoot().getChild("vectorregnum");
        var commands = root.getChildren().stream().filter(node -> node.canUse(source)).flatMap(node -> {
            String prefix = "/vectorregnum " + node.getName();
            String usage = java.util.Arrays.stream(dispatcher.getAllUsage(node, source, true))
                    .map(tail -> tail.isBlank() ? prefix : prefix + " " + tail)
                    .collect(java.util.stream.Collectors.joining("\n"));
            return commandPages("Commands / " + node.getName(), usage).stream();
        });
        var matches = Stream.concat(Stream.of(MasterBook.policy(CastingResourceService.policy())),
                Stream.concat(Pages.ALL.stream(), commands)).filter(entry -> entry.matches(query)).toList();
        if (matches.isEmpty()) {
            player.connection.send(new MasterPage(0, 1, query, "No matching entries",
                    "Try a spell name or a sigil ID. Clear the search and press Enter to return."));
        } else {
            int index = Math.clamp(page, 0, matches.size() - 1);
            var entry = matches.get(index);
            player.connection.send(new MasterPage(index, matches.size(), query, entry.title(), entry.body()));
        }
        return 1;
    }

    /** Preserve every command and prefer line boundaries when splitting live usage. */
    static List<MasterBook.Page> commandPages(String title, String usage) {
        List<String> bodies = new ArrayList<>();
        int start = 0;
        do {
            int end = sliceEnd(usage, start, MAX_BODY_LENGTH);
            if (end < usage.length()) {
                int newline = usage.lastIndexOf('\n', end - 1);
                if (newline >= start) end = newline + 1;
            }
            bodies.add(usage.substring(start, end));
            start = end;
        } while (start < usage.length());

        List<MasterBook.Page> pages = new ArrayList<>(bodies.size());
        for (int i = 0; i < bodies.size(); i++) {
            String suffix = bodies.size() == 1 ? "" : " (" + (i + 1) + "/" + bodies.size() + ")";
            String heading = title.substring(0, sliceEnd(title, 0, MAX_TITLE_LENGTH - suffix.length()));
            pages.add(new MasterBook.Page(heading + suffix, bodies.get(i)));
        }
        return List.copyOf(pages);
    }

    private static int sliceEnd(String value, int start, int limit) {
        int end = start + Math.min(limit, value.length() - start);
        if (end < value.length() && Character.isSurrogatePair(value.charAt(end - 1), value.charAt(end))) {
            end--;
        }
        return end;
    }
}
