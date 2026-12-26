package subvoid.mod.client;

import com.mojang.blaze3d.systems.RenderSystem;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.Slot;
import net.neoforged.fml.ModList;
import subvoid.mod.Subvoid;

/** Windows and panels of any size, in the look of {@link FieldInventory}. They come from a sheet of their own, whose pieces stretch in the middle. */
final class Frames {
    /** From one slot to the next, how high the headers of panels are, and the size of a tab at the side of a window. */
    static final int STEP = 18, HEADER = 12, TAB = 20;

    private static final int SHEET_WIDTH = 480, SHEET_HEIGHT = 288, ICONS = 106, LINE = 161;
    private static final String CUT = "..";

    /** In the order of the sheet. */
    enum Sign { SEARCH, BIN, BACK, NEXT, PERSON, BARS }

    private Frames() {}

    /** A piece of the sheet whose corners keep their size. */
    private record Piece(int u, int v, int width, int height, int left, int top, int right, int bottom) {
        void draw(GuiGraphics g, int x, int y, int toWidth, int toHeight) {
            RenderSystem.enableBlend();
            ResourceLocation sheet = Tactical.sharp("tactical_frames");
            int[] us = {u, u + left, u + width - right, u + width}, vs = {v, v + top, v + height - bottom, v + height};
            int[] xs = {x, x + left, x + toWidth - right, x + toWidth}, ys = {y, y + top, y + toHeight - bottom, y + toHeight};
            for (int row = 0; row < 3; row++) for (int i = 0; i < 3; i++)
                g.blit(sheet, xs[i], ys[row], xs[i + 1] - xs[i], ys[row + 1] - ys[row], us[i], vs[row], us[i + 1] - us[i], vs[row + 1] - vs[row], SHEET_WIDTH, SHEET_HEIGHT);
        }
    }

    private static final Piece WINDOW = new Piece(0, 0, 360, 150, 10, 16, 76, 10), PANEL = new Piece(0, 154, 169, 128, 8, 15, 12, 8);
    private static final Piece ROW = new Piece(364, 0, 80, 18, 4, 4, 4, 4), POINTED = new Piece(364, 20, 80, 18, 4, 4, 4, 4), CHOSEN = new Piece(364, 40, 80, 18, 4, 4, 4, 4);
    private static final Piece TRACK = new Piece(364, 62, 8, 40, 2, 2, 2, 2), FIELD = new Piece(400, 62, 40, 11, 3, 3, 3, 3);

    /** @param title the key of what stands at the top */
    static void window(GuiGraphics g, String title, int x, int y, int width, int height) {
        WINDOW.draw(g, x, y, width, height);
        Lettering.NORMAL.write(g, I18n.get(title) + " - V" + ModList.get().getModContainerById(Subvoid.ID).orElseThrow().getModInfo().getVersion(), x + 6, y + 4.5, Tactical.PALE, false);
    }

    /** @param note what stands at the right end of the header, or nothing */
    static void panel(GuiGraphics g, String title, String note, int x, int y, int width, int height) {
        PANEL.draw(g, x - 1, y - 1, width + 2, height + 2);
        double end = x + width - 12 - Lettering.SMALL.width(note);
        Lettering.NORMAL.write(g, fit(Lettering.NORMAL, title, end - x - 12), x + 6, y + 3, Tactical.PALE, false);
        if (!note.isEmpty()) Lettering.SMALL.write(g, note, end, y + 3.5, Tactical.DIM, false);
    }

    /** Something to click, that can be chosen. */
    static void button(GuiGraphics g, int x, int y, int width, int height, boolean chosen, boolean pointed) { (chosen ? CHOSEN : pointed ? POINTED : ROW).draw(g, x, y, width, height); }

    static void field(GuiGraphics g, int x, int y, int width, int height) { FIELD.draw(g, x, y, width, height); }

    /** @param at from 0 to 1 @param moves if there is more than fits */
    static void scrollBar(GuiGraphics g, int x, int y, int height, float at, boolean moves) {
        TRACK.draw(g, x, y, 8, height);
        g.blit(Tactical.sharp("tactical_frames"), x, y + Math.round((height - 20) * at), moves ? 376 : 388, 62, 8, 20, SHEET_WIDTH, SHEET_HEIGHT);
    }

    static void sign(GuiGraphics g, Sign sign, int x, int y, int color) {
        g.setColor((color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f, 1);
        g.blit(Tactical.sharp("tactical_frames"), x, y, 364 + 12 * sign.ordinal(), ICONS, 9, 9, SHEET_WIDTH, SHEET_HEIGHT);
        g.setColor(1, 1, 1, 1);
    }

    /** Between what someone carries and what is at hand. */
    static void divider(GuiGraphics g, int x, int y) { g.blit(Tactical.sharp("tactical_frames"), x, y, 0, 284, LINE, 4, SHEET_WIDTH, SHEET_HEIGHT); }

    /** The box around an item that is drawn at this place. */
    static void slot(GuiGraphics g, int x, int y) { Tactical.sheet(g, x - 1, y - 1, 384, 0, STEP, STEP); }

    static void highlight(GuiGraphics g, Slot slot) {
        if (!slot.isHighlightable()) return;
        RenderSystem.enableBlend();
        Tactical.sheet(g, slot.x - 1, slot.y - 1, 424, 0, STEP, STEP);
    }

    /** How many of these places hold something. */
    static String room(List<Slot> slots) { return slots.stream().filter(Slot::hasItem).count() + " / " + slots.size(); }

    /** Cuts off the end of a text that is too long. */
    static String fit(Lettering letters, String text, double width) {
        if (letters.width(text) <= width) return text;
        int end = text.length();
        while (end > 0 && letters.width(text.substring(0, end).stripTrailing() + CUT) > width) end--;
        return text.substring(0, end).stripTrailing() + CUT;
    }

    static void tooltip(GuiGraphics g, Component line, int mouseX, int mouseY) { Tactical.tooltip(g, List.of(line), mouseX, mouseY); }
}
