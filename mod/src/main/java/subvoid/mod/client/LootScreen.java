package subvoid.mod.client;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.jetbrains.annotations.Nullable;
import subvoid.mod.Subvoid;

/** What is in a crate, a locker or a loot bag, next to what the player carries. It looks like {@link FieldInventory}. */
@EventBusSubscriber(modid = Subvoid.ID, value = Dist.CLIENT)
final class LootScreen extends AbstractContainerScreen<ChestMenu> {
    private static final int WIDTH = 347, PANEL = 167, TOP = 18, LOOT = 5, CARRIED = 175, ITEMS = 3, FIRST_ROW = 34, ACROSS = 9;
    /** How far the bottom of the panels is below the first row at least, which leaves room for what the player carries. */
    private static final int LEAST = 100;

    private final int bottom;
    private final List<Slot> loot, carried;
    /** Where the game has the slots, for windows that are too small for this screen. */
    private final int[][] places;

    private LootScreen(ChestMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        int size = menu.getRowCount() * ACROSS;
        loot = menu.slots.subList(0, size);
        carried = menu.slots.subList(size, size + Inventory.INVENTORY_SIZE);
        bottom = FIRST_ROW + Math.max(LEAST, menu.getRowCount() * Frames.STEP + 4);
        imageWidth = WIDTH;
        imageHeight = bottom + 6;
        places = menu.slots.stream().map(slot -> new int[] {slot.x, slot.y}).toArray(int[][]::new);
    }

    @SubscribeEvent
    static void onOpen(ScreenEvent.Opening event) {
        Screen screen = event.getNewScreen();
        Minecraft minecraft = Minecraft.getInstance();
        if (screen == null || screen.getClass() != ContainerScreen.class || minecraft.player == null || minecraft.getWindow().getGuiScaledWidth() < WIDTH) return;
        event.setNewScreen(new LootScreen(((ContainerScreen) screen).getMenu(), minecraft.player.getInventory(), screen.getTitle()));
    }

    @Override
    protected void init() {
        if (width < WIDTH) {
            // Someone made the window smaller. The container stays open.
            for (int i = 0; i < places.length; i++) put(menu.slots.get(i), places[i][0], places[i][1]);
            minecraft.setScreen(new ContainerScreen(menu, minecraft.player.getInventory(), title));
            return;
        }
        super.init();
        for (int i = 0; i < loot.size(); i++) put(loot.get(i), LOOT + ITEMS + i % ACROSS * Frames.STEP, FIRST_ROW + i / ACROSS * Frames.STEP);
        for (int i = 0; i < carried.size(); i++) put(carried.get(i), CARRIED + ITEMS + i % ACROSS * Frames.STEP, i < 27 ? FIRST_ROW + i / ACROSS * Frames.STEP : bottom - 22);
    }

    private static void put(Slot slot, int x, int y) {
        slot.x = x;
        slot.y = y;
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        Frames.window(g, "subvoid.container.title", leftPos, topPos, WIDTH, imageHeight);
        Frames.panel(g, title.getString(), Frames.room(loot), leftPos + LOOT, topPos + TOP, PANEL, bottom - TOP);
        Frames.panel(g, I18n.get("subvoid.inventory.storage"), Frames.room(carried), leftPos + CARRIED, topPos + TOP, PANEL, bottom - TOP);
        for (Slot slot : menu.slots) Frames.slot(g, leftPos + slot.x, topPos + slot.y);
        Frames.divider(g, leftPos + CARRIED + ITEMS, topPos + bottom - 36);
    }

    @Override protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {}

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
    }

    /** Some items, such as bundles, show pictures there. Those stay the game's own. */
    @Override
    protected void renderTooltip(GuiGraphics g, int mouseX, int mouseY) {
        if (hoveredSlot == null || !hoveredSlot.hasItem() || !menu.getCarried().isEmpty()) return;
        ItemStack stack = hoveredSlot.getItem();
        if (stack.getTooltipImage().isPresent()) super.renderTooltip(g, mouseX, mouseY);
        else Tactical.tooltip(g, getTooltipFromContainerItem(stack), mouseX, mouseY);
    }

    @Override protected void renderSlotHighlight(GuiGraphics g, Slot slot, int mouseX, int mouseY, float partialTick) { Frames.highlight(g, slot); }

    @Override
    protected void renderSlotContents(GuiGraphics g, ItemStack stack, Slot slot, @Nullable String count) {
        g.renderItem(stack, slot.x, slot.y, slot.x + slot.y * imageWidth);
        Tactical.decorate(g, stack, slot.x, slot.y, count);
    }
}
