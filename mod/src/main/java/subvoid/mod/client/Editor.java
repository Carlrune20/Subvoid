package subvoid.mod.client;

import java.util.Locale;
import net.minecraft.client.gui.GuiGraphics;
import org.lwjgl.glfw.GLFW;
import subvoid.mod.content.ComputerMachine;
import subvoid.mod.content.ScreenView;
import subvoid.sim.shell.Computer;
import subvoid.sim.shell.Ink;

/** Edits a file on a computer's screen. The text lives here until it is saved. */
final class Editor {
    private static final String KEYS = "^S Save ^X Exit ^F Find ^G Line ^Z Undo ^K Cut ^U Paste";
    /** Columns for the number of a line. */
    private static final int GUTTER = 5;

    /** What the bottom line asks for. */
    private enum Question { FIND, LINE }

    private final TerminalScreen screen;
    private final String path;
    private final TextBuffer text;
    private Question question;
    private TextBuffer answer = new TextBuffer("", 40);
    private String saved, wanted = "", cut = "", note = "";
    private int top;
    /** Whether the last key tried to leave without saving. */
    private boolean warned;

    Editor(TerminalScreen screen, Computer.Edit file) {
        this.screen = screen;
        path = file.path();
        saved = file.text();
        text = new TextBuffer(file.text(), Computer.MAX_EDIT);
    }

    private boolean changed() { return !text.text().equals(saved); }

    void type(String typed) {
        note = "";
        if (question != null) answer.insert(typed.replace("\n", " "));
        else {
            text.keep();
            text.insert(typed);
        }
    }

    void press(int key, boolean control) {
        boolean again = warned;
        if (key != GLFW.GLFW_KEY_LEFT_CONTROL && key != GLFW.GLFW_KEY_RIGHT_CONTROL) {
            warned = false;
            note = "";
        }
        if (question != null) {
            answer(key, control);
            return;
        }
        if (control) switch (key) {
            case GLFW.GLFW_KEY_S, GLFW.GLFW_KEY_O -> save();
            case GLFW.GLFW_KEY_X -> {
                if (changed() && !again) {
                    warned = true;
                    note = "Not saved. ^S saves, ^X again leaves without";
                } else screen.send(ComputerMachine.Action.CLOSE_EDITOR, "");
            }
            case GLFW.GLFW_KEY_Z -> text.undo();
            case GLFW.GLFW_KEY_Y -> text.redo();
            case GLFW.GLFW_KEY_F -> ask(Question.FIND, wanted);
            case GLFW.GLFW_KEY_G -> ask(Question.LINE, "");
            case GLFW.GLFW_KEY_K -> {
                text.keep();
                cut = text.cutLine();
            }
            case GLFW.GLFW_KEY_U -> {
                text.keep();
                text.home();
                text.insert(cut);
            }
            default -> {}
        } else switch (key) {
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> {
                text.keep();
                // The next line starts as far in as this one.
                String line = text.lines().get(text.row).substring(0, text.column);
                text.insert("\n" + line.substring(0, line.length() - line.stripLeading().length()));
            }
            case GLFW.GLFW_KEY_TAB -> {
                text.keep();
                text.insert("\t");
            }
            case GLFW.GLFW_KEY_UP -> text.move(-1, 0);
            case GLFW.GLFW_KEY_DOWN -> text.move(1, 0);
            case GLFW.GLFW_KEY_PAGE_UP -> text.move(-10, 0);
            case GLFW.GLFW_KEY_PAGE_DOWN -> text.move(10, 0);
            default -> {
                if (key == GLFW.GLFW_KEY_BACKSPACE || key == GLFW.GLFW_KEY_DELETE) text.keep();
                text.press(key);
            }
        }
    }

    private void ask(Question question, String usual) {
        this.question = question;
        answer = new TextBuffer(usual, 40);
        answer.end();
    }

    private void answer(int key, boolean control) {
        if (control && key == GLFW.GLFW_KEY_X) question = null;
        else if (key != GLFW.GLFW_KEY_ENTER && key != GLFW.GLFW_KEY_KP_ENTER) answer.press(key);
        else {
            Question asked = question;
            question = null;
            if (asked == Question.LINE) {
                if (answer.text().matches("\\d{1,6}")) text.go(Integer.parseInt(answer.text()) - 1, 0);
            } else {
                wanted = answer.text();
                if (!wanted.isEmpty() && !text.find(wanted)) note = "Not found: " + wanted;
            }
        }
    }

    private void save() {
        saved = text.text();
        screen.send(ComputerMachine.Action.SAVE, saved);
        String mistake = script() ? Computer.mistake(saved) : null;
        note = mistake == null ? "Saved" : "Saved, but " + mistake;
    }

    /** Whether the file looks like something that runs. */
    private boolean script() { return path.endsWith(".sh") || path.matches("(.*/)?(bin|service)/.*|etc/(startup|profile)|boot") || saved.startsWith("# "); }

    void click(int column, int row, ScreenView view) {
        if (row < 1 || row > view.rows() - 2 || question != null) return;
        text.go(top + row - 1, Math.max(0, column - GUTTER + left(view)));
    }

    void scroll(int down) { text.move(down, 0); }

    /** How many letters are out of sight on the left. */
    private int left(ScreenView view) { return Math.max(0, text.column - (view.columns() - GUTTER) + 1); }

    void draw(GuiGraphics g, ScreenView view, int color) {
        int rows = view.rows() - 2, wide = view.columns() - GUTTER, left = left(view), dim = 0xFF000000 | color >> 1 & 0x7F7F7F;
        top = Math.clamp(top, Math.max(0, text.row - rows + 1), text.row);
        String place = (text.row + 1) + ":" + (text.column + 1), name = "/" + path + (changed() ? " *" : "");
        screen.bar(g, view, 0, name + " ".repeat(Math.max(1, view.columns() - 2 - name.length() - place.length())) + place, color);
        for (int i = 0; i < rows && top + i < text.lines().size(); i++) {
            StringBuilder line = text.lines().get(top + i);
            int y = (i + 1) * TerminalScreen.LINE;
            screen.write(g, String.format(Locale.ROOT, "%" + (GUTTER - 1) + "d", top + i + 1), 0, y, dim);
            // Remarks are darker than what runs.
            if (line.length() > left) screen.write(g, Ink.shown(line.substring(left, Math.min(line.length(), left + wide))), GUTTER * TerminalScreen.CELL, y, line.toString().stripLeading().startsWith("#") ? dim : color);
        }
        String ask = question == Question.FIND ? "Find: " : "Go to line: ";
        screen.bar(g, view, view.rows() - 1, question != null ? ask + answer.text() + "_" : note.isEmpty() ? KEYS : note, color);
        if (question == null) TerminalScreen.cursor(g, GUTTER + text.column - left, text.row - top + 1, color);
    }
}
