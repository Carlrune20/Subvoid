package subvoid.mod.client;

import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import subvoid.mod.content.PartsMenu;
import subvoid.sim.hardware.Rig;
import subvoid.sim.hardware.Socket;

/** The inside of a computer: its parts, its temperature and its power. */
final class PartsScreen extends AbstractContainerScreen<PartsMenu> {
    private static final int PANEL = 0xFF1E2226, EDGE = 0xFF3A4148, SLOT = 0xFF0F1214, UNUSED = 0xFF2A2020, TEXT = 0xFFC8D0D4, DIM = 0xFF7C868C, WARNING = 0xFFE0705A;

    private Button power;

    PartsScreen(PartsMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = PartsMenu.WIDTH;
        imageHeight = PartsMenu.INVENTORY_Y + 82;
        inventoryLabelX = PartsMenu.INVENTORY_X;
        inventoryLabelY = PartsMenu.INVENTORY_Y - 11;
    }

    @Override
    protected void init() {
        super.init();
        power = addRenderableWidget(Button.builder(Component.empty(), b -> minecraft.gameMode.handleInventoryButtonClick(menu.containerId, PartsMenu.POWER_BUTTON))
                .bounds(leftPos + imageWidth - 72, topPos + 118, 64, 16).build());
    }

    @Override
    protected void containerTick() { power.setMessage(Component.translatable(menu.switchedOn() ? "subvoid.computer.switch_off" : "subvoid.computer.switch_on")); }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        g.fill(leftPos - 1, topPos - 1, leftPos + imageWidth + 1, topPos + imageHeight + 1, EDGE);
        g.fill(leftPos, topPos, leftPos + imageWidth, topPos + imageHeight, PANEL);
        for (Slot slot : menu.slots) {
            int x = leftPos + slot.x, y = topPos + slot.y;
            boolean unused = slot.index < menu.housing.places.size() && !menu.connected(slot.index);
            g.fill(x - 1, y - 1, x + 17, y + 17, EDGE);
            g.fill(x, y, x + 16, y + 16, unused ? UNUSED : SLOT);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, title, 8, 6, TEXT, false);
        g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, DIM, false);
        labels(g, PartsMenu.LEFT, 8);
        labels(g, PartsMenu.RIGHT, PartsMenu.LEFT_X + 4 * 18 + 6);
        boolean bad = menu.state() != Rig.State.RUNNING && menu.state() != Rig.State.SWITCHED_OFF;
        String problem = menu.build().problem();
        Component state = menu.state() == Rig.State.INCOMPLETE && problem != null ? Component.translatable("subvoid.computer.missing." + problem.replace("no ", "").replace(' ', '_'))
                : Component.translatable("subvoid.computer." + menu.state().name().toLowerCase(Locale.ROOT));
        g.drawString(font, state, 8, 129, bad ? WARNING : TEXT, false);
        long supply = menu.build().supply() / 1000;
        Component used = menu.housing.open() ? Component.translatable("subvoid.computer.watts_of", menu.watts(), supply) : Component.translatable("subvoid.computer.watts", menu.watts());
        g.drawString(font, Component.translatable("subvoid.computer.temperature", menu.temperature()), 8, 117, menu.temperature() > 80 ? WARNING : TEXT, false);
        g.drawString(font, used, 58, 117, TEXT, false);
    }

    private void labels(GuiGraphics g, List<Socket> sockets, int x) {
        for (int i = 0; i < sockets.size(); i++)
            if (menu.housing.places.contains(sockets.get(i))) g.drawString(font, name(sockets.get(i)), x, PartsMenu.TOP + i * PartsMenu.ROW + 4, DIM, false);
    }

    private static Component name(Socket socket) { return Component.translatable("subvoid.socket." + socket.name().toLowerCase(Locale.ROOT)); }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
        Slot slot = getSlotUnderMouse();
        if (slot != null && !slot.hasItem() && slot.index < menu.housing.places.size() && menu.getCarried().isEmpty())
            g.renderTooltip(font, menu.connected(slot.index) ? name(menu.housing.places.get(slot.index)) : Component.translatable(menu.housing.places.get(slot.index) == Socket.MEDIA ? "subvoid.computer.no_drive" : "subvoid.computer.not_connected"), mouseX, mouseY);
    }
}
