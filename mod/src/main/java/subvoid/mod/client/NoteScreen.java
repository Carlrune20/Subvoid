package subvoid.mod.client;

import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

/** A piece of paper from close by. */
final class NoteScreen extends Screen {
    private static final int PAPER = 0xFFD9D2BE, EDGE = 0xFF8E8671, INK = 0xFF2B2D33;
    private static final int WIDTH = 190, MARGIN = 14, LINE = 11, SHORTEST = 90;

    private final String text;
    private List<FormattedCharSequence> lines = List.of();

    NoteScreen(String text) {
        super(Component.translatable("item.subvoid.note"));
        this.text = text;
    }

    @Override protected void init() { lines = font.split(Component.literal(text), WIDTH - 2 * MARGIN); }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderTransparentBackground(g);
        int high = high(), x = (width - WIDTH) / 2, y = (height - high) / 2;
        g.fill(x - 1, y - 1, x + WIDTH + 1, y + high + 1, EDGE);
        g.fill(x, y, x + WIDTH, y + high, PAPER);
        for (int i = 0; i < lines.size(); i++) g.drawString(font, lines.get(i), x + MARGIN, y + MARGIN + i * LINE, INK, false);
    }

    private int high() { return Math.max(SHORTEST, 2 * MARGIN + lines.size() * LINE); }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (key != GLFW.GLFW_KEY_ESCAPE && !minecraft.options.keyInventory.matches(key, scan)) return super.keyPressed(key, scan, modifiers);
        onClose();
        return true;
    }
}
