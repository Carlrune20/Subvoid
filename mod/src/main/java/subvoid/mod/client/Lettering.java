package subvoid.mod.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;

/**
 * The letters and numbers of our displays, in three sizes. The game draws its letters from coarse pictures, so these have sheets of
 * their own that are as sharp as the screen. Text with letters that they lack is written the way the game does it.
 */
enum Lettering {
    SMALL(5, 9, 11, 0, 0.145), NORMAL(6, 10, 12, 88, 0.16), BIG(12, 16, 20, 184, 0.19);

    /** In the order of the sheets, and how wide each letter is in hundredths of the height. */
    private static final String LETTERS = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ.,:/\u2014-+%\u00D7\u221E()!?&=[]\"#\u00B0*_'";
    private static final int[] WIDTHS = {
        50, 30, 50, 50, 56, 50, 50, 48, 50, 50, 56, 50, 50, 50, 42, 41, 50, 50, 0, 44, 49, 40, 66, 52, 54, 48, 54, 50, 49, 48, 51, 54, 80, 52, 52, 48,
        2, 2, 2, 36, 60, 26, 44, 80, 34, 70, 18, 18, 2, 46, 56, 44, 17, 17, 20, 54, 22, 30, 50, 2};
    private static final int COLUMNS = 16, ROWS = Math.ceilDiv(LETTERS.length(), COLUMNS), SHEET_WIDTH = 256, SHEET_HEIGHT = 344;
    /** The room around each letter on the sheet, and between two of them as a part of the height. */
    private static final int ROOM = 2;
    private static final double GAP = 0.17, SPACE = 0.42;

    /** How high capitals and numbers are. */
    final int height;
    private final int cellWidth, cellHeight, top;
    private final double stroke;

    /** @param top where they begin on the sheet @param stroke how thick lines are, as a part of the height */
    Lettering(int height, int cellWidth, int cellHeight, int top, double stroke) {
        this.height = height;
        this.cellWidth = cellWidth;
        this.cellHeight = cellHeight;
        this.top = top;
        this.stroke = stroke * height;
    }

    private static boolean known(String text) { return text.chars().allMatch(c -> c == ' ' || LETTERS.indexOf(c) >= 0); }

    private double advance(char c) { return c == ' ' ? SPACE * height : WIDTHS[LETTERS.indexOf(c)] / 100.0 * (height - stroke) + stroke + GAP * height; }

    double width(String words) {
        String text = words.toUpperCase(Locale.ROOT);
        return known(text) ? text.chars().mapToDouble(c -> advance((char) c)).sum() - GAP * height : Minecraft.getInstance().font.width(text);
    }

    /** @param edge if there is a dark edge around it, for text in front of other things @return where the next thing can go */
    double write(GuiGraphics g, String words, double x, double y, int color, boolean edge) {
        String text = words.toUpperCase(Locale.ROOT);
        if (!known(text)) {
            Font font = Minecraft.getInstance().font;
            return g.drawString(font, text, (float) x, (float) (y + (height - font.lineHeight + 2) / 2.0), color, edge);
        }
        g.flush();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, Tactical.sharp("tactical_text"));
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        Matrix4f place = g.pose().last().pose();
        if (edge) letters(buffer, place, text, x, y, 0xFFFFFFFF, top + ROWS * cellHeight);
        letters(buffer, place, text, x, y, color, top);
        var mesh = buffer.build();
        if (mesh != null) BufferUploader.drawWithShader(mesh);
        return x + width(text);
    }

    private void letters(BufferBuilder buffer, Matrix4f place, String text, double x, double y, int color, int sheet) {
        // Letters are sharp only at whole pixels of the screen.
        double scale = Minecraft.getInstance().getWindow().getGuiScale(), at = x;
        float up = (float) (Math.round(y * scale) / scale - ROOM), down = up + cellHeight;
        for (char c : text.toCharArray()) {
            int index = LETTERS.indexOf(c);
            if (index >= 0) {
                float left = (float) (Math.round(at * scale) / scale - ROOM), right = left + cellWidth;
                float u = (float) (index % COLUMNS * cellWidth) / SHEET_WIDTH, v = (float) (sheet + index / COLUMNS * cellHeight) / SHEET_HEIGHT;
                float u2 = u + (float) cellWidth / SHEET_WIDTH, v2 = v + (float) cellHeight / SHEET_HEIGHT;
                buffer.addVertex(place, left, up, 0).setUv(u, v).setColor(color);
                buffer.addVertex(place, left, down, 0).setUv(u, v2).setColor(color);
                buffer.addVertex(place, right, down, 0).setUv(u2, v2).setColor(color);
                buffer.addVertex(place, right, up, 0).setUv(u2, v).setColor(color);
            }
            at += advance(c);
        }
    }
}
