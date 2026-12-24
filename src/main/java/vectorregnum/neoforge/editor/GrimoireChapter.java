package vectorregnum.neoforge.editor;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import vectorregnum.neoforge.editor.SigilPalette.Category;

/** The tabs of the grimoire. Together the chapters after the first hold every kind of sigil. */
public enum GrimoireChapter {
    ALL("ui:all", 0xff5b4636),
    PLACES("ORIGIN_TARGET", 0xff6b5a2f, Category.ORIGIN, Category.DIRECTION),
    ELEMENTS("ELEMENT_FIRE", 0xff8a3b22, Category.ELEMENT, Category.SHAPE, Category.MODIFIER),
    VALUES("PUSH_NUMBER", 0xff2f5d6b, Category.VALUE, Category.MEMORY, Category.VARIABLE),
    LOGIC("LOOP", 0xff3f4f7a, Category.LOGIC, Category.CONTROL, Category.ITERATION, Category.TERMINAL),
    PHYSICS("RADIATE", 0xff7a5a1c, Category.PHYSICS),
    WORLD("SELECT_RADIUS", 0xff3f6b3c, Category.CREATION, Category.SIGNAL, Category.OUTPUT, Category.PERCEPTION,
            Category.COLLISION, Category.WATCHER),
    BRANCHES("FORK", 0xff67437a, Category.PARALLEL);

    final String mark;
    final int color;
    private final List<Category> holds;

    GrimoireChapter(String mark, int color, Category... holds) {
        this.mark = mark;
        this.color = color;
        this.holds = List.of(holds);
    }

    boolean holds(SigilPalette.Entry entry) { return this == ALL || holds.contains(entry.category()); }

    static GrimoireChapter of(SigilPalette.Entry entry) {
        return Arrays.stream(values()).filter(chapter -> chapter != ALL && chapter.holds(entry)).findFirst().orElse(ALL);
    }

    private static final class Listed {
        static final SigilPalette PALETTE = SigilPalette.defaults();
    }

    /** The ink of the chapter a sigil is listed under, so the same sigil has one color everywhere. */
    public static int inkOf(String sigil) {
        return Listed.PALETTE.entry(sigil).map(entry -> of(entry).color).orElse(ALL.color);
    }

    String key() { return "chapter." + name().toLowerCase(Locale.ROOT); }
}
