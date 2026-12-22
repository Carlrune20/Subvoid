package subvoid.mod.client;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import org.lwjgl.glfw.GLFW;

/** Text being edited, with a cursor. */
final class TextBuffer {
    private static final int MAX_UNDO = 100;
    /** Milliseconds between changes that are undone together. */
    private static final int TOGETHER = 700;

    private final int limit;
    private final List<StringBuilder> lines = new ArrayList<>();
    int row, column;

    /** @param limit most letters it takes, counting line breaks */
    TextBuffer(String text, int limit) {
        this.limit = limit;
        for (String line : text.split("\n", -1)) lines.add(new StringBuilder(line));
    }

    List<StringBuilder> lines() { return lines; }

    String text() { return String.join("\n", lines); }

    void insert(String text) {
        int room = limit - text().length();
        for (char c : text.toCharArray()) {
            if (room-- <= 0) return;
            StringBuilder line = lines.get(row);
            if (c == '\n') {
                lines.add(row + 1, new StringBuilder(line.substring(column)));
                line.setLength(column);
                row++;
                column = 0;
            } else if (c == '\t') {
                line.insert(column, "  ");
                column += 2;
            } else if (c >= ' ' && c != 0x7F && c != 0xA7) line.insert(column++, c);
        }
    }

    /** Deletes the letter before the cursor, or the one after it. */
    void delete(boolean after) {
        if (after) {
            int beforeRow = row, beforeColumn = column;
            move(0, 1);
            if (row == beforeRow && column == beforeColumn) return;
        }
        if (column > 0) lines.get(row).deleteCharAt(--column);
        else if (row > 0) {
            StringBuilder line = lines.remove(row--);
            column = lines.get(row).length();
            lines.get(row).append(line);
        }
    }

    /** Moves up or down, or along the text and across line breaks. */
    void move(int down, int right) {
        if (down != 0) {
            row = Math.clamp(row + down, 0, lines.size() - 1);
            column = Math.min(column, lines.get(row).length());
        } else if (right > 0 && column < lines.get(row).length()) column++;
        else if (right > 0 && row < lines.size() - 1) {
            row++;
            column = 0;
        } else if (right < 0 && column > 0) column--;
        else if (right < 0 && row > 0) column = lines.get(--row).length();
    }

    /** Handles the keys that work the same everywhere. */
    void press(int key) {
        switch (key) {
            case GLFW.GLFW_KEY_BACKSPACE -> delete(false);
            case GLFW.GLFW_KEY_DELETE -> delete(true);
            case GLFW.GLFW_KEY_LEFT -> move(0, -1);
            case GLFW.GLFW_KEY_RIGHT -> move(0, 1);
            case GLFW.GLFW_KEY_HOME -> home();
            case GLFW.GLFW_KEY_END -> end();
            default -> {}
        }
    }

    /** Puts the cursor somewhere, or as close to it as there is text. */
    void go(int row, int column) {
        this.row = Math.clamp(row, 0, lines.size() - 1);
        this.column = Math.clamp(column, 0, lines.get(this.row).length());
    }

    /** Goes to the next place with this text, whatever the case, and starts over at the end. Returns whether there is one. */
    boolean find(String wanted) {
        String small = wanted.toLowerCase(Locale.ROOT);
        for (int i = 0; i <= lines.size(); i++) {
            int at = (row + i) % lines.size(), found = lines.get(at).toString().toLowerCase(Locale.ROOT).indexOf(small, i == 0 ? column + 1 : 0);
            if (found < 0) continue;
            go(at, found);
            return true;
        }
        return false;
    }

    /** Takes out the line with the cursor. Returns it with its line break. */
    String cutLine() {
        String line = lines.get(row) + "\n";
        if (lines.size() > 1) lines.remove(row);
        else lines.getFirst().setLength(0);
        go(row, 0);
        return line;
    }

    // Undoing.

    private record State(String text, int row, int column) {}

    private final Deque<State> before = new ArrayDeque<>(), after = new ArrayDeque<>();
    private long kept;

    /** Remembers how it is now, before a change. Letters typed in one go count as one change. */
    void keep() {
        long now = System.currentTimeMillis();
        boolean same = now - kept < TOGETHER && !before.isEmpty() && before.peek().row == row;
        kept = now;
        after.clear();
        if (same) return;
        before.push(new State(text(), row, column));
        if (before.size() > MAX_UNDO) before.removeLast();
    }

    void undo() { swap(before, after); }

    void redo() { swap(after, before); }

    private void swap(Deque<State> from, Deque<State> to) {
        if (from.isEmpty()) return;
        to.push(new State(text(), row, column));
        State state = from.pop();
        lines.clear();
        for (String line : state.text.split("\n", -1)) lines.add(new StringBuilder(line));
        go(state.row, state.column);
        kept = 0;
    }

    void home() { column = 0; }

    void end() { column = lines.get(row).length(); }
}
