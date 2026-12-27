package subvoid.mod.client;

import java.util.Arrays;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import subvoid.mod.content.ReactorMenu;
import subvoid.sim.steam.Core;

/** The parts in a reactor, what it is doing, and what its layout would do at full power. */
final class ReactorScreen extends AbstractContainerScreen<ReactorMenu> {
    private static final int PANEL = 0xFF1E2226, EDGE = 0xFF3A4148, SLOT = 0xFF0F1214, SHUT = 0xFF24292E, TEXT = 0xFFC8D0D4, DIM = 0xFF7C868C, GOOD = 0xFF6FCF7C, WARM = 0xFFE8B04A, BAD = 0xFFE0705A;
    private static final int LINE = 11, SIDE = 160, WIDTH = 288;

    ReactorScreen(ReactorMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = WIDTH;
        imageHeight = ReactorMenu.INVENTORY + 82;
        inventoryLabelX = ReactorMenu.LEFT;
        inventoryLabelY = ReactorMenu.INVENTORY - 11;
    }

    @Override
    protected void init() {
        super.init();
        int y = topPos + ReactorMenu.INVENTORY + 40, x = leftPos + 180;
        button("subvoid.reactor.in", ReactorMenu.IN, x, y, 46);
        button("subvoid.reactor.out", ReactorMenu.OUT, x + 52, y, 46);
        button("subvoid.reactor.drop", ReactorMenu.DROP, x, y + 20, 98);
    }

    private void button(String text, int id, int x, int y, int width) { addRenderableWidget(Button.builder(Component.translatable(text), button -> minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id)).bounds(x, y, width, 16).build()); }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        g.fill(leftPos - 1, topPos - 1, leftPos + imageWidth + 1, topPos + imageHeight + 1, EDGE);
        g.fill(leftPos, topPos, leftPos + imageWidth, topPos + imageHeight, PANEL);
        for (Slot slot : menu.slots) {
            int x = leftPos + slot.x, y = topPos + slot.y;
            g.fill(x - 1, y - 1, x + 17, y + 17, slot.isActive() ? EDGE : PANEL);
            g.fill(x, y, x + 16, y + 16, slot.isActive() ? SLOT : SHUT);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, title, ReactorMenu.LEFT, 6, TEXT, false);
        g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, DIM, false);
        int degrees = menu.number(ReactorMenu.TEMPERATURE), water = menu.number(ReactorMenu.WATER), steam = menu.number(ReactorMenu.STEAM);
        int y = ReactorMenu.TOP;
        y = line(g, y, "temperature", degrees, degrees > Core.ALARM ? BAD : degrees > Core.HOT ? WARM : GOOD);
        y = line(g, y, "heat", 10 * menu.number(ReactorMenu.HEAT), TEXT);
        y = line(g, y, "boiling", 10 * menu.number(ReactorMenu.BOILING), TEXT);
        y = line(g, y, "water", water, water < 100 * Core.DRY ? BAD : TEXT);
        y = line(g, y, "steam", steam, steam > 95 ? WARM : TEXT);
        y = line(g, y, "rods", menu.number(ReactorMenu.RODS), TEXT);
        Core.Part[] grid = menu.grid();
        double heat = Core.heat(grid), cooled = Core.CHANNEL * Arrays.stream(grid).filter(part -> part == Core.Part.CHANNEL).count();
        y += LINE;
        y = line(g, y, "full", Math.round(heat), DIM);
        line(g, y, "cooled", Math.round(cooled), heat > cooled ? BAD : DIM);
    }

    private int line(GuiGraphics g, int y, String name, Object value, int color) {
        g.drawString(font, Component.translatable("subvoid.reactor." + name, value), SIDE, y, color, false);
        return y + LINE;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
    }
}
