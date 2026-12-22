package subvoid.mod.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;
import subvoid.mod.content.Terminal;
import subvoid.mod.content.TerminalInput;
import subvoid.sim.shell.Computer;

/** A terminal up close. The line being typed and the file being edited live here until they are sent. */
final class TerminalScreen extends Screen {
    static final int CELL = 5, LINE = 10, WIDTH = Computer.COLUMNS * CELL, HEIGHT = Computer.ROWS * LINE;
    private static final int MARGIN = 8, GLASS = 0xFF0A0D0B, MAX_LINE = 400, HISTORY = 50;
    /** Its letters all fit in one cell. */
    private static final Style FONT = Style.EMPTY.withFont(Minecraft.UNIFORM_FONT);
    /** Lines typed at any terminal, oldest first. */
    private static final List<String> TYPED = new ArrayList<>();

    private final Terminal terminal;
    private TextBuffer typing = new TextBuffer("", MAX_LINE);
    private int recalled = TYPED.size();
    /** The file that is open here, and its text. */
    private Computer.Edit opened;
    private TextBuffer editing;
    private int top;
    private String saved = "";

    TerminalScreen(Terminal terminal) {
        super(terminal.getBlockState().getBlock().getName());
        this.terminal = terminal;
    }

    interface Pen {
        void draw(Component letter, float x);
    }

    /** Draws letters in the middle of equally wide cells, so that columns line up. */
    static void write(Font font, String text, Pen pen) {
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == ' ') continue;
            Component letter = Component.literal(text.substring(i, i + 1)).setStyle(FONT);
            // A letter's width counts the gap after it.
            pen.draw(letter, i * CELL + (CELL - font.width(letter)) / 2f);
        }
    }

    private void write(GuiGraphics g, String text, int x, int y, int color) {
        write(font, text, (letter, at) -> g.drawString(font, letter.getVisualOrderText(), x + at, y, color, false));
    }

    /** The last lines on screen, with the prompt and what is typed after it. */
    static List<String> lines(Terminal.View view, String typed) {
        List<String> lines = new ArrayList<>(view.lines());
        if (view.prompt() != null) {
            String line = view.prompt() + typed;
            lines.add(line.length() < Computer.COLUMNS ? line : line.substring(line.length() - Computer.COLUMNS + 1));
        }
        return lines.subList(Math.max(0, lines.size() - Computer.ROWS), lines.size());
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    public void tick() {
        if (terminal.isRemoved() || minecraft.player == null || !minecraft.player.canInteractWithBlock(terminal.getBlockPos(), 2)) {
            onClose();
            return;
        }
        Computer.Edit edit = terminal.view().edit();
        if (edit == null) {
            editing = null;
            opened = null;
        } else if (opened == null || !opened.path().equals(edit.path())) {
            opened = edit;
            editing = new TextBuffer(edit.text(), Computer.MAX_EDIT);
            saved = edit.text();
            top = 0;
        }
    }

    private void send(Terminal.Action action, String text) { PacketDistributor.sendToServer(new TerminalInput(terminal.getBlockPos(), action, text)); }

    @Override
    public boolean charTyped(char c, int modifiers) {
        (editing != null ? editing : typing).insert(String.valueOf(c));
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        TextBuffer buffer = editing != null ? editing : typing;
        if (Screen.isPaste(key)) {
            String text = minecraft.keyboardHandler.getClipboard().replace("\r", "");
            buffer.insert(editing != null ? text : text.replace("\n", " "));
            return true;
        }
        if (hasControlDown()) switch (key) {
            case GLFW.GLFW_KEY_C -> {
                if (editing == null) {
                    typing = new TextBuffer("", MAX_LINE);
                    send(Terminal.Action.INTERRUPT, "");
                }
            }
            case GLFW.GLFW_KEY_S, GLFW.GLFW_KEY_O -> {
                if (editing != null) {
                    saved = editing.text();
                    send(Terminal.Action.SAVE, saved);
                }
            }
            case GLFW.GLFW_KEY_X -> { if (editing != null) send(Terminal.Action.CLOSE_EDITOR, ""); }
            default -> {}
        }
        switch (key) {
            case GLFW.GLFW_KEY_ESCAPE -> onClose();
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> {
                if (editing != null) editing.insert("\n");
                else if (terminal.view().prompt() != null) enter();
            }
            case GLFW.GLFW_KEY_BACKSPACE -> buffer.delete(false);
            case GLFW.GLFW_KEY_DELETE -> buffer.delete(true);
            case GLFW.GLFW_KEY_TAB -> buffer.insert("\t");
            case GLFW.GLFW_KEY_LEFT -> buffer.move(0, -1);
            case GLFW.GLFW_KEY_RIGHT -> buffer.move(0, 1);
            case GLFW.GLFW_KEY_HOME -> buffer.home();
            case GLFW.GLFW_KEY_END -> buffer.end();
            case GLFW.GLFW_KEY_UP -> vertical(-1);
            case GLFW.GLFW_KEY_DOWN -> vertical(1);
            case GLFW.GLFW_KEY_PAGE_UP -> vertical(-Computer.ROWS / 2);
            case GLFW.GLFW_KEY_PAGE_DOWN -> vertical(Computer.ROWS / 2);
            default -> {}
        }
        return true;
    }

    private void enter() {
        String line = typing.text();
        send(Terminal.Action.TYPE, line);
        if (!line.isBlank() && (TYPED.isEmpty() || !TYPED.getLast().equals(line))) TYPED.add(line);
        if (TYPED.size() > HISTORY) TYPED.removeFirst();
        recalled = TYPED.size();
        typing = new TextBuffer("", MAX_LINE);
    }

    /** Moves in the file, or through earlier lines at the prompt. */
    private void vertical(int down) {
        if (editing != null) {
            editing.move(down, 0);
            return;
        }
        recalled = Math.clamp(recalled + Integer.signum(down), 0, TYPED.size());
        typing = new TextBuffer(recalled < TYPED.size() ? TYPED.get(recalled) : "", MAX_LINE);
        typing.end();
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderTransparentBackground(g);
        int x = (width - WIDTH) / 2 - MARGIN, y = (height - HEIGHT) / 2 - MARGIN;
        g.fill(x - 2, y - 2, x + WIDTH + 2 * MARGIN + 2, y + HEIGHT + 2 * MARGIN + 2, 0xFF000000 | terminal.phosphor().color >> 2 & 0x3F3F3F);
        g.fill(x, y, x + WIDTH + 2 * MARGIN, y + HEIGHT + 2 * MARGIN, GLASS);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        int x = (width - WIDTH) / 2, y = (height - HEIGHT) / 2, color = 0xFF000000 | terminal.phosphor().color;
        if (editing != null) {
            drawEditor(g, x, y, color);
            return;
        }
        List<String> lines = lines(terminal.view(), typing.text());
        for (int i = 0; i < lines.size(); i++) write(g, lines.get(i), x, y + i * LINE, color);
        if (terminal.view().prompt() == null) return;
        int behind = typing.text().length() - typing.column;
        cursor(g, x, y, Math.max(0, lines.getLast().length() - behind), lines.size() - 1, color);
    }

    private void drawEditor(GuiGraphics g, int x, int y, int color) {
        int rows = Computer.ROWS - 2, left = Math.max(0, editing.column - Computer.COLUMNS + 1);
        top = Math.clamp(top, Math.max(0, editing.row - rows + 1), editing.row);
        bar(g, x, y, "/" + opened.path() + (editing.text().equals(saved) ? "" : " *"), color);
        for (int i = 0; i < rows && top + i < editing.lines().size(); i++) {
            StringBuilder line = editing.lines().get(top + i);
            if (line.length() > left) write(g, line.substring(left, Math.min(line.length(), left + Computer.COLUMNS)), x, y + (i + 1) * LINE, color);
        }
        cursor(g, x, y, editing.column - left, editing.row - top + 1, color);
        bar(g, x, y + (Computer.ROWS - 1) * LINE, "^S Save   ^X Exit", color);
    }

    private void bar(GuiGraphics g, int x, int y, String text, int color) {
        g.fill(x, y, x + WIDTH, y + LINE, color);
        write(g, text, x + CELL, y, GLASS);
    }

    private static void cursor(GuiGraphics g, int x, int y, int column, int row, int color) {
        if (System.currentTimeMillis() / 500 % 2 == 0) g.fill(x + column * CELL, y + row * LINE + LINE - 2, x + (column + 1) * CELL, y + row * LINE + LINE - 1, color);
    }

}
