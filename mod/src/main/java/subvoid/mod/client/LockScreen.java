package subvoid.mod.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.world.entity.player.Inventory;
import org.lwjgl.glfw.GLFW;
import subvoid.mod.content.LockMenu;
import subvoid.sim.KeyLock;

/** The keys of a lock. People can click them or type. */
final class LockScreen extends AbstractContainerScreen<LockMenu> {
    private static final int PANEL = 0xFF1E2226, EDGE = 0xFF3A4148, SLOT = 0xFF0F1214, TEXT = 0xFFC8D0D4, DIM = 0xFF7C868C, SHUT = 0xFFF4A62C, OPEN = 0xFF7BE04A, WRONG = 0xFFE0705A, KEY = 0xFF2C3238, OVER = 0xFF414A52;
    private static final int KEY_SIZE = 26, GAP = 4, MARGIN = 14, KEYS_Y = 62, LAMP = 3;

    private final List<Key> keys = new ArrayList<>();
    private Key lock;

    LockScreen(LockMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 2 * MARGIN + 3 * KEY_SIZE + 2 * GAP;
        imageHeight = KEYS_Y + 5 * (KEY_SIZE + GAP) - GAP + 10;
    }

    private final class Key extends AbstractButton {
        private final int button, color;

        Key(int button, int x, int y, int width, Component label, int color) {
            super(x, y, width, KEY_SIZE, label);
            this.button = button;
            this.color = color;
        }

        @Override public void onPress() { press(button); }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            g.fill(getX(), getY(), getX() + width, getY() + height, EDGE);
            g.fill(getX() + 1, getY() + 1, getX() + width - 1, getY() + height - 2, active && isHovered() ? OVER : KEY);
            g.drawString(font, getMessage(), getX() + (width - font.width(getMessage())) / 2 + 1, getY() + (height - 8) / 2, active ? color : DIM, false);
        }

        @Override protected void updateWidgetNarration(NarrationElementOutput narration) { defaultButtonNarrationText(narration); }
    }

    @Override
    protected void init() {
        super.init();
        keys.clear();
        for (int i = 1; i <= 9; i++) key(i, (i - 1) % 3, (i - 1) / 3, Component.literal(String.valueOf(i)), TEXT);
        key(LockMenu.CLEAR, 0, 3, Component.literal("C"), WRONG);
        key(0, 1, 3, Component.literal("0"), TEXT);
        key(LockMenu.ENTER, 2, 3, Component.literal("OK"), OPEN);
        lock = addRenderableWidget(new Key(LockMenu.LOCK, leftPos + MARGIN, topPos + KEYS_Y + 4 * (KEY_SIZE + GAP), 3 * KEY_SIZE + 2 * GAP, Component.translatable("subvoid.lock.lock"), SHUT));
        containerTick();
    }

    private void key(int button, int column, int row, Component label, int color) {
        keys.add(addRenderableWidget(new Key(button, leftPos + MARGIN + column * (KEY_SIZE + GAP), topPos + KEYS_Y + row * (KEY_SIZE + GAP), KEY_SIZE, label, color)));
    }

    private void press(int button) { minecraft.gameMode.handleInventoryButtonClick(menu.containerId, button); }

    @Override
    protected void containerTick() {
        keys.forEach(key -> key.active = !menu.busy());
        lock.active = !menu.shut() && menu.hasCode() && !menu.busy();
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        int button = key >= GLFW.GLFW_KEY_0 && key <= GLFW.GLFW_KEY_9 ? key - GLFW.GLFW_KEY_0 : key >= GLFW.GLFW_KEY_KP_0 && key <= GLFW.GLFW_KEY_KP_9 ? key - GLFW.GLFW_KEY_KP_0
                : key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER ? LockMenu.ENTER : key == GLFW.GLFW_KEY_BACKSPACE || key == GLFW.GLFW_KEY_DELETE ? LockMenu.CLEAR : -1;
        if (button < 0) return super.keyPressed(key, scan, modifiers);
        if (menu.busy()) return true;
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1));
        press(button);
        return true;
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        g.fill(leftPos - 1, topPos - 1, leftPos + imageWidth + 1, topPos + imageHeight + 1, EDGE);
        g.fill(leftPos, topPos, leftPos + imageWidth, topPos + imageHeight, PANEL);
        int x = leftPos + MARGIN, end = leftPos + imageWidth - MARGIN;
        g.fill(x, topPos + 19, end, topPos + 19 + LAMP, menu.wrong() ? WRONG : menu.shut() ? SHUT : OPEN);
        g.fill(x, topPos + 25, end, topPos + 43, EDGE);
        g.fill(x + 1, topPos + 26, end - 1, topPos + 42, SLOT);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, title, (imageWidth - font.width(title)) / 2, 6, TEXT, false);
        String entered = menu.entered(), text = entered + "-".repeat(Math.max(0, KeyLock.SHORTEST - entered.length()));
        int spread = 9, x = (imageWidth - text.length() * spread) / 2 + 2;
        for (int i = 0; i < text.length(); i++) g.drawString(font, text.substring(i, i + 1), x + i * spread, 30, i < entered.length() ? menu.shut() ? SHUT : OPEN : DIM, false);
        Component state = Component.translatable("subvoid.lock." + (menu.wrong() ? "wrong" : menu.busy() ? "wait" : menu.shut() ? "enter" : menu.saved() ? "saved" : menu.hasCode() ? "change" : "choose"));
        g.drawString(font, state, (imageWidth - font.width(state)) / 2, 48, menu.wrong() ? WRONG : DIM, false);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
    }
}
