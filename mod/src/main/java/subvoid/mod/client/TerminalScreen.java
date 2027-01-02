package subvoid.mod.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;
import subvoid.mod.content.ComputerMachine;
import subvoid.mod.content.Content;
import subvoid.mod.content.MachineBlockEntity;
import subvoid.mod.content.ScreenView;
import subvoid.mod.content.TabletView;
import subvoid.mod.content.TerminalInput;
import subvoid.sim.shell.Computer;
import subvoid.sim.shell.Ink;

/** A computer's screen up close. The line being typed and the file being edited live here until they are sent. */
final class TerminalScreen extends Screen {
    static final int CELL = 5, LINE = 10;
    private static final int MARGIN = 8, GLASS = 0xFF000000, MAX_LINE = 400;
    /** Its letters all fit in one cell. */
    private static final Style FONT = Style.EMPTY.withFont(Minecraft.UNIFORM_FONT);
    /** Keys that a program knows by name. */
    private static final Map<Integer, String> NAMES = Map.ofEntries(Map.entry(GLFW.GLFW_KEY_ENTER, "enter"), Map.entry(GLFW.GLFW_KEY_KP_ENTER, "enter"), Map.entry(GLFW.GLFW_KEY_BACKSPACE, "backspace"),
            Map.entry(GLFW.GLFW_KEY_DELETE, "delete"), Map.entry(GLFW.GLFW_KEY_TAB, "tab"), Map.entry(GLFW.GLFW_KEY_LEFT, "left"), Map.entry(GLFW.GLFW_KEY_RIGHT, "right"), Map.entry(GLFW.GLFW_KEY_UP, "up"),
            Map.entry(GLFW.GLFW_KEY_DOWN, "down"), Map.entry(GLFW.GLFW_KEY_HOME, "home"), Map.entry(GLFW.GLFW_KEY_END, "end"), Map.entry(GLFW.GLFW_KEY_PAGE_UP, "pageup"), Map.entry(GLFW.GLFW_KEY_PAGE_DOWN, "pagedown"));
    /** Every letter drawn so far, because a wall of screens draws thousands in each frame. */
    private static final Map<Character, Letter> LETTERS = new HashMap<>();

    private record Letter(Component text, float gap) {}

    private final ScreenView.Source source;
    /** Where the computer is, or nothing for the tablet in the player's hand. */
    private final Optional<BlockPos> pos;
    /** Whether the player can still see it. */
    private final Predicate<Player> near;
    private TextBuffer typing = new TextBuffer("", MAX_LINE);
    /** How often the computer had put text on the line being typed when this last looked, and whether it was asked to. */
    private int fills;
    private boolean asked;
    /** The file that is open here, and where it is being edited. */
    private Computer.Edit opened;
    private Editor editor;

    <T extends MachineBlockEntity & ScreenView.Source> TerminalScreen(T machine) {
        this(machine.getBlockState().getBlock().getName(), machine, Optional.of(machine.getBlockPos()), player -> !machine.isRemoved() && !machine.shattered() && player.canInteractWithBlock(machine.getBlockPos(), 2));
    }

    private TerminalScreen(Component title, ScreenView.Source source, Optional<BlockPos> pos, Predicate<Player> near) {
        super(title);
        this.source = source;
        this.pos = pos;
        this.near = near;
        fills = view().fills();
    }

    /** The screen of the tablet that the player holds. */
    static TerminalScreen tablet() {
        TabletView.latest = ScreenView.OFF;
        return new TerminalScreen(Content.TABLET.get().getDescription(), () -> TabletView.latest, Optional.empty(), player -> player.isHolding(Content.TABLET.get()));
    }

    @Override
    public void removed() {
        super.removed();
        if (pos.isEmpty()) send(ComputerMachine.Action.CLOSE, "");
    }

    private ScreenView view() { return source.view(); }

    interface Pen {
        void draw(Component letter, float x, int color);
    }

    /** Draws letters in the middle of equally wide cells, so that columns line up. @param color where the text has none of its own */
    static void write(Font font, String text, int color, Pen pen) {
        int column = -1, ink = color;
        for (int i = 0; i < text.length(); i++) {
            if (Ink.marks(text.charAt(i))) {
                ink = 0xFF000000 | Ink.after(text.charAt(i), color);
                continue;
            }
            column++;
            if (text.charAt(i) == ' ') continue;
            Letter letter = LETTERS.computeIfAbsent(text.charAt(i), c -> {
                Component one = Component.literal(String.valueOf(c)).setStyle(FONT);
                // A letter's width counts the gap after it.
                return new Letter(one, (CELL - font.width(one)) / 2f);
            });
            pen.draw(letter.text, column * CELL + letter.gap, ink);
        }
    }

    void write(GuiGraphics g, String text, int x, int y, int color) {
        write(font, text, color, (letter, at, ink) -> g.drawString(font, letter.getVisualOrderText(), x + at, y, ink, false));
    }

    /** The last lines on screen, with the prompt and what is typed after it. */
    static List<String> lines(ScreenView view, String typed) {
        List<String> lines = new ArrayList<>(view.lines());
        if (view.prompt() != null) {
            String line = view.prompt() + (view.secret() ? "*".repeat(typed.length()) : typed);
            lines.add(Ink.skip(line, Ink.length(line) - view.columns() + 1));
        }
        return lines.subList(Math.max(0, lines.size() - view.rows()), lines.size());
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    public void tick() {
        if (minecraft.player == null || !near.test(minecraft.player)) {
            onClose();
            return;
        }
        Computer.Edit edit = view().edit();
        if (edit == null) {
            editor = null;
            opened = null;
        } else if (opened == null || !opened.path().equals(edit.path())) {
            opened = edit;
            editor = new Editor(this, edit);
        }
        if (view().fills() == fills) return;
        fills = view().fills();
        if (!asked) return;
        asked = false;
        typing = new TextBuffer(view().fill(), MAX_LINE);
        typing.end();
    }

    void send(ComputerMachine.Action action, String text) { PacketDistributor.sendToServer(new TerminalInput(pos, action, text)); }

    private void ask(ComputerMachine.Action action, String text) {
        asked = true;
        send(action, text);
    }

    @Override
    public boolean charTyped(char c, int modifiers) {
        if (editor != null) editor.type(String.valueOf(c));
        else if (view().keys()) send(ComputerMachine.Action.KEY, String.valueOf(c));
        else typing.insert(String.valueOf(c));
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_ESCAPE) onClose();
        else if (Screen.isPaste(key)) {
            String text = minecraft.keyboardHandler.getClipboard().replace("\r", "");
            if (editor != null) editor.type(text);
            else if (!view().keys()) typing.insert(text.replace("\n", " "));
        } else if (editor != null) editor.press(key, hasControlDown());
        else if (hasControlDown() && key == GLFW.GLFW_KEY_C) {
            typing = new TextBuffer("", MAX_LINE);
            send(ComputerMachine.Action.INTERRUPT, "");
        } else if (view().keys()) {
            if (NAMES.containsKey(key)) send(ComputerMachine.Action.KEY, NAMES.get(key));
        } else switch (key) {
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> {
                if (view().prompt() == null) return true;
                send(ComputerMachine.Action.TYPE, typing.text());
                typing = new TextBuffer("", MAX_LINE);
            }
            case GLFW.GLFW_KEY_TAB -> { if (!view().secret() && typing.column == typing.text().length()) ask(ComputerMachine.Action.COMPLETE, typing.text()); }
            case GLFW.GLFW_KEY_UP -> ask(ComputerMachine.Action.RECALL, "older");
            case GLFW.GLFW_KEY_DOWN -> ask(ComputerMachine.Action.RECALL, "newer");
            default -> typing.press(key);
        }
        return true;
    }

    /** Where the mouse is, in letters from the top left of the screen. */
    private int[] cell(double mouseX, double mouseY) {
        ScreenView view = view();
        double x = (mouseX - width / 2f) / scale(view) + view.columns() * CELL / 2, y = (mouseY - height / 2f) / scale(view) + view.rows() * LINE / 2;
        return new int[] {(int) Math.floor(x / CELL), (int) Math.floor(y / LINE)};
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!view().on() || editor == null && view().picture() == null) return super.mouseClicked(mouseX, mouseY, button);
        int[] at = cell(mouseX, mouseY);
        if (editor == null) {
            if (at[0] >= 0 && at[1] >= 0 && at[0] < view().columns() && at[1] < view().rows()) send(ComputerMachine.Action.KEY, "click " + at[0] + " " + at[1]);
            return true;
        }
        editor.click(at[0], at[1], view());
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (editor != null) editor.scroll(scrollY > 0 ? -3 : 3);
        else if (view().keys()) send(ComputerMachine.Action.KEY, (view().picture() != null ? "wheel" : "") + (scrollY > 0 ? "up" : "down"));
        return true;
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
        if (view.picture() != null && editor == null) Pictures.draw(g, view.picture(), wide, high);
        Shine.onScreen(g, () -> writing(g, view, color));
        g.pose().popPose();
    }

    private void writing(GuiGraphics g, ScreenView view, int color) {
        if (editor != null) {
            editor.draw(g, view, color);
            return;
        }
        List<String> lines = lines(view, typing.text());
        for (int i = 0; i < lines.size(); i++) write(g, lines.get(i), 0, i * LINE, color);
        int behind = typing.text().length() - typing.column;
        if (view.prompt() != null) cursor(g, Math.max(0, Ink.length(lines.getLast()) - behind), lines.size() - 1, color);
    }

    void bar(GuiGraphics g, ScreenView view, int row, String text, int color) {
        g.fill(0, row * LINE, view.columns() * CELL, (row + 1) * LINE, color);
        write(g, text, CELL, row * LINE, GLASS);
    }

    static void cursor(GuiGraphics g, int column, int row, int color) {
        if (System.currentTimeMillis() / 500 % 2 == 0) g.fill(column * CELL, row * LINE + LINE - 2, (column + 1) * CELL, row * LINE + LINE - 1, color);
    }
}
