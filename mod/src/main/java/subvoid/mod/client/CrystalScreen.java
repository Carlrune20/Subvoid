package subvoid.mod.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import subvoid.mod.content.CrystalMenu;

/** The crystals in a field case or a block, and the charge that they hold together. */
final class CrystalScreen extends AbstractContainerScreen<CrystalMenu> {
    private static final int PANEL = 0xFF1E2226, EDGE = 0xFF3A4148, SLOT = 0xFF0F1214, TEXT = 0xFFC8D0D4, DIM = 0xFF7C868C, FULL = 0xFF6FCF7C, LOW = 0xFFE0705A;
    private static final int LINE = 11, BAR = 6;

    CrystalScreen(CrystalMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = CrystalMenu.WIDTH;
        imageHeight = menu.inventoryY() + 82;
        inventoryLabelX = CrystalMenu.LEFT;
        inventoryLabelY = menu.inventoryY() - 11;
    }

    private int textX() { return CrystalMenu.LEFT + menu.across * CrystalMenu.PITCH + 8; }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        g.fill(leftPos - 1, topPos - 1, leftPos + imageWidth + 1, topPos + imageHeight + 1, EDGE);
        g.fill(leftPos, topPos, leftPos + imageWidth, topPos + imageHeight, PANEL);
        for (Slot slot : menu.slots) {
            int x = leftPos + slot.x, y = topPos + slot.y;
            g.fill(x - 1, y - 1, x + 17, y + 17, EDGE);
            g.fill(x, y, x + 16, y + 16, SLOT);
        }
        int x = leftPos + textX(), y = topPos + CrystalMenu.TOP + 2 * LINE, end = leftPos + imageWidth - CrystalMenu.LEFT;
        g.fill(x - 1, y - 1, end + 1, y + BAR + 1, EDGE);
        g.fill(x, y, end, y + BAR, SLOT);
        if (menu.stored() > 0) g.fill(x, y, x + Math.max(1, (int) ((end - x) * menu.stored() / menu.capacity())), y + BAR, menu.stored() * 5 > menu.capacity() ? FULL : LOW);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, title, CrystalMenu.LEFT, 6, TEXT, false);
        g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, DIM, false);
        g.drawString(font, Component.translatable("subvoid.crystal.stored", menu.charge()), textX(), CrystalMenu.TOP, TEXT, false);
        g.drawString(font, Component.translatable("subvoid.crystal.of", menu.most()), textX(), CrystalMenu.TOP + LINE, DIM, false);
        if (menu.watts() != 0)
            g.drawString(font, Component.translatable(menu.watts() > 0 ? "subvoid.crystal.charging" : "subvoid.crystal.giving", Math.abs(menu.watts())), textX(), CrystalMenu.TOP + 3 * LINE, DIM, false);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
    }
}
