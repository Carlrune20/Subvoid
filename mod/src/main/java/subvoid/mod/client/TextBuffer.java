package subvoid.mod.client;

import java.util.ArrayList;
import java.util.List;

/** Text being edited, with a cursor. */
final class TextBuffer {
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

    void home() { column = 0; }

    void end() { column = lines.get(row).length(); }
}
