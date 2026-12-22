package subvoid.mod.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;
import subvoid.mod.content.ComputerMachine;
import subvoid.mod.content.MachineBlockEntity;
import subvoid.mod.content.ScreenView;
import subvoid.mod.content.TerminalInput;
import subvoid.sim.shell.Computer;

/** A computer's screen up close. The line being typed and the file being edited live here until they are sent. */
final class TerminalScreen extends Screen {
    static final int CELL = 5, LINE = 10;
    private static final int MARGIN = 8, GLASS = 0xFF000000, MAX_LINE = 400, HISTORY = 50;
    /** Its letters all fit in one cell. */
    private static final Style FONT = Style.EMPTY.withFont(Minecraft.UNIFORM_FONT);
    /** Lines typed at any terminal, oldest first. */
    private static final List<String> TYPED = new ArrayList<>();
    /** Every letter drawn so far, because a wall of screens draws thousands in each frame. */
    private static final Map<Character, Letter> LETTERS = new HashMap<>();

    private record Letter(Component text, float gap) {}

    private final MachineBlockEntity machine;
    private final ScreenView.Source source;
    private TextBuffer typing = new TextBuffer("", MAX_LINE);
    private int recalled = TYPED.size();
    /** The file that is open here, and its text. */
    private Computer.Edit opened;
    private TextBuffer editing;
    private int top;
    private String saved = "";

    <T extends MachineBlockEntity & ScreenView.Source> TerminalScreen(T machine) {
        super(machine.getBlockState().getBlock().getName());
        this.machine = machine;
        source = machine;
    }

    private ScreenView view() { return source.view(); }

    interface Pen {
        void draw(Component letter, float x);
    }

    /** Draws letters in the middle of equally wide cells, so that columns line up. */
    static void write(Font font, String text, Pen pen) {
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == ' ') continue;
            Letter letter = LETTERS.computeIfAbsent(text.charAt(i), c -> {
                Component one = Component.literal(String.valueOf(c)).setStyle(FONT);
                // A letter's width counts the gap after it.
                return new Letter(one, (CELL - font.width(one)) / 2f);
            });
            pen.draw(letter.text, i * CELL + letter.gap);
        }
    }

    private void write(GuiGraphics g, String text, int x, int y, int color) {
        write(font, text, (letter, at) -> g.drawString(font, letter.getVisualOrderText(), x + at, y, color, false));
    }

    /** The last lines on screen, with the prompt and what is typed after it. */
    static List<String> lines(ScreenView view, String typed) {
        List<String> lines = new ArrayList<>(view.lines());
        if (view.prompt() != null) {
            String line = view.prompt() + (view.secret() ? "*".repeat(typed.length()) : typed);
            lines.add(line.length() < view.columns() ? line : line.substring(line.length() - view.columns() + 1));
        }
        return lines.subList(Math.max(0, lines.size() - view.rows()), lines.size());
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    public void tick() {
        if (machine.isRemoved() || minecraft.player == null || !minecraft.player.canInteractWithBlock(machine.getBlockPos(), 2)) {
            onClose();
            return;
        }
        Computer.Edit edit = view().edit();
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

    private void send(ComputerMachine.Action action, String text) { PacketDistributor.sendToServer(new TerminalInput(machine.getBlockPos(), action, text)); }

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
                    send(ComputerMachine.Action.INTERRUPT, "");
                }
            }
            case GLFW.GLFW_KEY_S, GLFW.GLFW_KEY_O -> {
                if (editing != null) {
                    saved = editing.text();
                    send(ComputerMachine.Action.SAVE, saved);
                }
            }
            case GLFW.GLFW_KEY_X -> { if (editing != null) send(ComputerMachine.Action.CLOSE_EDITOR, ""); }
            default -> {}
        }
        switch (key) {
            case GLFW.GLFW_KEY_ESCAPE -> onClose();
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> {
                if (editing != null) editing.insert("\n");
                else if (view().prompt() != null) enter();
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
            case GLFW.GLFW_KEY_PAGE_UP -> vertical(-view().rows() / 2);
            case GLFW.GLFW_KEY_PAGE_DOWN -> vertical(view().rows() / 2);
            default -> {}
        }
        return true;
    }

    private void enter() {
        String line = typing.text();
        send(ComputerMachine.Action.TYPE, line);
        if (!line.isBlank() && !view().secret() && (TYPED.isEmpty() || !TYPED.getLast().equals(line))) TYPED.add(line);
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

    /** How much it has to shrink to fit in the window. */
    private float scale(ScreenView view) {
        return Math.min(1, Math.min((float) width / (view.columns() * CELL + 4 * MARGIN), (float) height / (view.rows() * LINE + 4 * MARGIN)));
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) { renderTransparentBackground(g); }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        ScreenView view = view();
        if (!view.on()) {
            g.drawCenteredString(font, Component.translatable("subvoid.computer.off"), width / 2, height / 2, 0xFFAAAAAA);
            return;
        }
        int wide = view.columns() * CELL, high = view.rows() * LINE, color = 0xFF000000 | view.color();
        g.pose().pushPose();
        g.pose().translate(width / 2f, height / 2f, 0);
        g.pose().scale(scale(view), scale(view), 1);
        g.pose().translate(-wide / 2, -high / 2, 0);
        g.fill(-MARGIN - 2, -MARGIN - 2, wide + MARGIN + 2, high + MARGIN + 2, 0xFF000000 | color >> 2 & 0x3F3F3F);
        g.fill(-MARGIN, -MARGIN, wide + MARGIN, high + MARGIN, GLASS);
        if (editing != null) drawEditor(g, view, color);
        else {
            List<String> lines = lines(view, typing.text());
            for (int i = 0; i < lines.size(); i++) write(g, lines.get(i), 0, i * LINE, color);
            int behind = typing.text().length() - typing.column;
            if (view.prompt() != null) cursor(g, Math.max(0, lines.getLast().length() - behind), lines.size() - 1, color);
        }
        g.pose().popPose();
    }

    private void drawEditor(GuiGraphics g, ScreenView view, int color) {
        int rows = view.rows() - 2, left = Math.max(0, editing.column - view.columns() + 1);
        top = Math.clamp(top, Math.max(0, editing.row - rows + 1), editing.row);
        bar(g, view, 0, "/" + opened.path() + (editing.text().equals(saved) ? "" : " *"), color);
        for (int i = 0; i < rows && top + i < editing.lines().size(); i++) {
            StringBuilder line = editing.lines().get(top + i);
            if (line.length() > left) write(g, line.substring(left, Math.min(line.length(), left + view.columns())), 0, (i + 1) * LINE, color);
        }
        cursor(g, editing.column - left, editing.row - top + 1, color);
        bar(g, view, view.rows() - 1, "^S Save   ^X Exit", color);
    }

    private void bar(GuiGraphics g, ScreenView view, int row, String text, int color) {
        g.fill(0, row * LINE, view.columns() * CELL, (row + 1) * LINE, color);
        write(g, text, CELL, row * LINE, GLASS);
    }

    private static void cursor(GuiGraphics g, int column, int row, int color) {
        if (System.currentTimeMillis() / 500 % 2 == 0) g.fill(column * CELL, row * LINE + LINE - 2, (column + 1) * CELL, row * LINE + LINE - 1, color);
    }
}
