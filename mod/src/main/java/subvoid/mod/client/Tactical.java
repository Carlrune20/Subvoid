package subvoid.mod.client;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import subvoid.mod.Subvoid;

/** The look that the inventory, the hotbar and the corners of the screen share. Everything is on one sheet, which exists for several interface sizes. */
final class Tactical {
    static final int GREEN = 0xFF6CE28E, PALE = 0xFF96CFAE, DIM = 0xFF5F8A74, FAINT = 0xFF454E55, WARNING = 0xFFE8705A;
    /** The two sizes of icons. */
    static final int ICON = 9, LARGE_ICON = 12;

    /** How many pixels of the screen one of the interface has on each sheet. */
    private static final int[] SHARP = {2, 3, 4, 6};
    private static final int SHEET_WIDTH = 480, SHEET_HEIGHT = 216, ICONS = 170, LARGE_ICONS = 182;
    /** Counts are drawn above the items, which stick out of the screen. */
    private static final int ABOVE_ITEMS = 200;

    private static final int EDGE = 5, LINE = 10, PANEL = 0xF4141619, FRAME = 0xFF424A50, LIGHT = 0xFFB4BEB9;
    private static final Set<TextColor> PLAIN = Stream.of(ChatFormatting.WHITE, ChatFormatting.GRAY).map(TextColor::fromLegacyFormat).collect(Collectors.toSet());

    /** In the order of the sheet. */
    enum Icon { PISTOL, BLADE, BLAST, SHIELD, HEALTH, FOOD, BREATH, PULSE, GRID, BLOOD, PILL, WEIGHT, MAGAZINE, SHOCK }

    private Tactical() {}

    /** The picture that is sharp at the current interface size, or the next larger one. */
    static ResourceLocation sharp(String name) {
        double scale = Minecraft.getInstance().getWindow().getGuiScale();
        int best = SHARP[SHARP.length - 1];
        for (int i = SHARP.length - 1; i >= 0 && SHARP[i] >= scale; i--) best = SHARP[i];
        return Subvoid.id("textures/gui/" + name + "_" + best + ".png");
    }

    static void sheet(GuiGraphics g, int x, int y, int u, int v, int width, int height) { g.blit(sharp("tactical"), x, y, u, v, width, height, SHEET_WIDTH, SHEET_HEIGHT); }

    static void icon(GuiGraphics g, Icon icon, int x, int y, int color) { icon(g, icon, x, y, color, ICON, ICONS); }

    static void largeIcon(GuiGraphics g, Icon icon, int x, int y, int color) { icon(g, icon, x, y, color, LARGE_ICON, LARGE_ICONS); }

    private static void icon(GuiGraphics g, Icon icon, int x, int y, int color, int size, int v) {
        g.setColor((color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f, 1);
        sheet(g, x, y, icon.ordinal() * (size + 2), v, size, size);
        g.setColor(1, 1, 1, 1);
    }

    /** Describes something next to the mouse. The first line stands out. */
    static void tooltip(GuiGraphics g, List<Component> lines, int mouseX, int mouseY) {
        int width = (int) Math.ceil(lines.stream().mapToDouble(line -> Lettering.NORMAL.width(line.getString())).max().orElse(0)), height = lines.size() * LINE - LINE + Lettering.NORMAL.height;
        int x = mouseX + 10 + width + EDGE > g.guiWidth() ? Math.max(EDGE, mouseX - 10 - width) : mouseX + 10, y = Math.clamp(mouseY - 8, EDGE, Math.max(EDGE, g.guiHeight() - EDGE - height));
        g.pose().pushPose();
        g.pose().translate(0, 0, 2 * ABOVE_ITEMS);
        g.fill(x - EDGE, y - EDGE, x + width + EDGE, y + height + EDGE, PANEL);
        g.renderOutline(x - EDGE, y - EDGE, width + 2 * EDGE, height + 2 * EDGE, FRAME);
        g.fill(x - EDGE, y - EDGE, x - EDGE + 1, y + height + EDGE, GREEN);
        for (int i = 0; i < lines.size(); i++) Lettering.NORMAL.write(g, lines.get(i).getString(), x, y + i * LINE, color(lines.get(i), i == 0 ? GREEN : LIGHT), false);
        g.pose().popPose();
    }

    /** Lines keep a color that means something. Gray ones and plain ones get ours. */
    private static int color(Component line, int ours) {
        return line.visit((style, text) -> text.isBlank() ? Optional.<TextColor>empty() : Optional.ofNullable(style.getColor()), Style.EMPTY)
                .filter(color -> !PLAIN.contains(color)).map(color -> 0xFF000000 | color.getValue()).orElse(ours);
    }

    /** The count, the wear and the cooldown of an item in a slot. @param count what to write instead of the count */
    static void decorate(GuiGraphics g, ItemStack stack, int x, int y, @Nullable String count) {
        g.renderItemDecorations(Minecraft.getInstance().font, stack, x, y, "");
        if (stack.isEmpty() || count == null && stack.getCount() == 1) return;
        String text = count == null ? String.valueOf(stack.getCount()) : count;
        g.pose().pushPose();
        g.pose().translate(0, 0, ABOVE_ITEMS);
        Lettering.SMALL.write(g, text, x + 15.7 - Lettering.SMALL.width(text), y + 10.4, GREEN, true);
        g.pose().popPose();
    }
}
