package vectorregnum.neoforge.editor;

/** Bounded scrolling shared by mouse, keyboard and the compact inspector. */
final class CircleEditorViewport {
    private CircleEditorViewport() {}

    static int offset(int wanted, int size, int rows) {
        return Math.clamp(wanted, 0, Math.max(0, size - Math.max(0, rows)));
    }

    static int reveal(int current, int selected, int size, int rows) {
        if (size <= 0 || rows <= 0) return 0;
        int begin = offset(current, size, rows);
        int item = Math.clamp(selected, 0, size - 1);
        if (item < begin) return item;
        if (item - begin >= rows) return offset(item - rows + 1, size, rows);
        return begin;
    }
}
