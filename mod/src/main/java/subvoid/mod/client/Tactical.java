package subvoid.mod.client;

import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import subvoid.mod.Subvoid;

/** The look that the inventory, the hotbar and the corners of the screen share. Everything is on one sheet. */
final class Tactical {
    static final int GREEN = 0xFF6CE896, DIM = 0xFF4E8A66, FAINT = 0xFF3A4650, WARNING = 0xFFE0705A, STEEL = 0xFF8C97A6;
    /** How large icons are, and how high the two sizes of numbers. */
    static final int ICON = 9, SMALL = 7, BIG = 12;

    private static final ResourceLocation SHEET = Subvoid.id("textures/gui/tactical.png");
    private static final Style SMALL_FONT = Style.EMPTY.withFont(Subvoid.id("tactical")), BIG_FONT = Style.EMPTY.withFont(Subvoid.id("tactical_big"));
    private static final int SHEET_WIDTH = 512, SHEET_HEIGHT = 256, ICONS = 170, ICON_STEP = 10;
    /** Counts are drawn above the items, which stick out of the screen. */
    private static final int ABOVE_ITEMS = 200;

    /** In the order of the sheet. */
    enum Icon { PISTOL, BLADE, BLUNT, SHIELD, HEALTH, FOOD, BREATH, PULSE, GRID, BLOOD, PILL, WEIGHT, MAGAZINE }

    private Tactical() {}

    static void sheet(GuiGraphics g, int x, int y, int u, int v, int width, int height) { g.blit(SHEET, x, y, u, v, width, height, SHEET_WIDTH, SHEET_HEIGHT); }

    static void icon(GuiGraphics g, Icon icon, int x, int y, int color) {
        g.setColor((color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f, 1);
        sheet(g, x, y, icon.ordinal() * ICON_STEP, ICONS, ICON, ICON);
        g.setColor(1, 1, 1, 1);
    }

    static Component small(String text) { return Component.literal(text.toUpperCase(Locale.ROOT)).withStyle(SMALL_FONT); }

    static Component big(String digits) { return Component.literal(digits).withStyle(BIG_FONT); }

    static int width(Component text) { return Minecraft.getInstance().font.width(text); }

    /** Writes something, and returns where the next thing can go. */
    static int write(GuiGraphics g, Component text, int x, int y, int color, boolean shadow) {
        g.drawString(Minecraft.getInstance().font, text, x, y, color, shadow);
        return x + width(text);
    }

    /** The count, the wear and the cooldown of an item in a slot. @param count what to write instead of the count */
    static void decorate(GuiGraphics g, ItemStack stack, int x, int y, @Nullable String count) {
        g.renderItemDecorations(Minecraft.getInstance().font, stack, x, y, "");
        if (stack.isEmpty() || count == null && stack.getCount() == 1) return;
        Component text = small(count == null ? String.valueOf(stack.getCount()) : count);
        g.pose().pushPose();
        g.pose().translate(0, 0, ABOVE_ITEMS);
        write(g, text, x + 17 - width(text), y + 10, GREEN, true);
        g.pose().popPose();
    }
}
