package subvoid.mod.client;

import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.gui.CreativeTabsScreenPage;
import net.neoforged.neoforge.common.CreativeModeTabRegistry;
import org.jetbrains.annotations.Nullable;
import subvoid.mod.Subvoid;

/** The creative menu in the look of {@link FieldInventory}, with its sections as a list. How it is used is the game's own. */
@EventBusSubscriber(modid = Subvoid.ID, value = Dist.CLIENT)
final class CreativeScreen extends CreativeModeInventoryScreen {
    private static final int WIDTH = 375, HEIGHT = 164, AWAY = -10_000, TOP = 18, PANEL_HEIGHT = 140;
    private static final int LIST = 5, LIST_WIDTH = 158, ROW = 13, ROW_WIDTH = 75, ROWS = 9, COLUMNS = 2, ROWS_X = LIST + 3, ROWS_Y = 34;
    private static final int GOODS = 166, GOODS_WIDTH = 179, ITEMS = 169, FIRST_ROW = 34, ACROSS = 9, QUICK = 136, SCROLL_X = 334, SCROLL_HEIGHT = 90, THUMB = 20;
    /** The tab with the player: four pieces of armor around them, and the bin. */
    private static final int WORN_X = ITEMS + 2 * Frames.STEP, FIGURE = WORN_X + Frames.STEP + 2, FIGURE_WIDTH = 32, BIN_X = ITEMS + 8 * Frames.STEP, CARRIED_Y = FIRST_ROW + 2 * Frames.STEP + 2;
    private static final int RAIL = 350, FIRST_TAB = 18;
    private static final int FIELD_X = 247, FIELD_WIDTH = 86;
    private static final int ARROW = 9, ARROWS_X = LIST + LIST_WIDTH - 34;
    /** At the side, as in the inventory. All other tabs are in the list. */
    private static final List<CreativeModeTab.Type> SIDE = List.of(CreativeModeTab.Type.SEARCH, CreativeModeTab.Type.INVENTORY, CreativeModeTab.Type.HOTBAR);
    private static final List<Frames.Sign> SIDE_SIGNS = List.of(Frames.Sign.SEARCH, Frames.Sign.PERSON, Frames.Sign.BARS);
    private static final String OURS = "Subvoid: ";

    /** The part of the list that is shown, if there are too many sections. */
    private int page;
    /** Slots are done. The game would describe its bin after that, in its own look. */
    private boolean slotsDrawn;

    private CreativeScreen(LocalPlayer player, boolean operatorItems) { super(player, player.connection.enabledFeatures(), operatorItems); }

    @SubscribeEvent
    static void onOpen(ScreenEvent.Opening event) {
        Screen screen = event.getNewScreen();
        Minecraft minecraft = Minecraft.getInstance();
        if (screen == null || screen.getClass() != CreativeModeInventoryScreen.class || minecraft.player == null || minecraft.getWindow().getGuiScaledWidth() < WIDTH) return;
        event.setNewScreen(new CreativeScreen(minecraft.player, minecraft.options.operatorItemsTab().get()));
    }

    @Override
    protected void init() {
        if (width < WIDTH) {
            // Someone made the window smaller.
            minecraft.setScreen(new CreativeModeInventoryScreen(minecraft.player, minecraft.player.connection.enabledFeatures(), minecraft.options.operatorItemsTab().get()));
            return;
        }
        imageWidth = WIDTH;
        imageHeight = HEIGHT;
        super.init();
        if (!minecraft.gameMode.hasInfiniteItems()) return;
        // The game turns pages of ten tabs with two buttons. The list needs neither.
        children().stream().filter(Button.class::isInstance).toList().forEach(this::removeWidget);
        CreativeTabsScreenPage all = new CreativeTabsScreenPage(pages.stream().flatMap(each -> each.getVisibleTabs().stream()).distinct().filter(tab -> !isDefault(tab)).toList());
        pages.clear();
        pages.add(all);
        setCurrentPage(all);
        page = Math.max(0, sections().indexOf(selectedTab)) / (ROWS * COLUMNS);
        place();
    }

    /** These are on every page anyway. */
    private static boolean isDefault(CreativeModeTab tab) { return CreativeModeTabRegistry.getDefaultTabs().contains(tab); }

    // Where things are

    /** Those of the mod come first. */
    private List<CreativeModeTab> sections() {
        return getCurrentPage().getVisibleTabs().stream().filter(tab -> tab.getType() == CreativeModeTab.Type.CATEGORY).sorted(Comparator.comparing(tab -> !ours(tab))).toList();
    }

    private static boolean ours(CreativeModeTab tab) {
        var id = BuiltInRegistries.CREATIVE_MODE_TAB.getKey(tab);
        return id != null && id.getNamespace().equals(Subvoid.ID);
    }

    private int lastPage() { return Math.max(0, sections().size() - 1) / (ROWS * COLUMNS); }

    private record Box(int x, int y, int width, int height) {
        boolean holds(double atX, double atY) { return atX >= x && atY >= y && atX < x + width && atY < y + height; }
    }

    /** Where to click for a tab, from the corner of the window, or nothing if it is on another part of the list. */
    private @Nullable Box box(CreativeModeTab tab) {
        int side = SIDE.indexOf(tab.getType());
        if (side >= 0) return new Box(RAIL, FIRST_TAB + side * Frames.TAB, Frames.TAB, Frames.STEP);
        int place = sections().indexOf(tab) - page * ROWS * COLUMNS;
        return place < 0 || place >= ROWS * COLUMNS ? null : new Box(ROWS_X + place / ROWS * (ROW_WIDTH + 2), ROWS_Y + place % ROWS * ROW, ROW_WIDTH, ROW - 1);
    }

    /** The game puts its slots and its field for the search elsewhere whenever someone chooses a tab. */
    private void place() {
        boolean worn = isInventoryOpen();
        for (int i = 0; i < menu.slots.size(); i++) {
            Slot slot = menu.slots.get(i);
            if (!worn) put(slot, ITEMS + i % ACROSS * Frames.STEP, i < 45 ? FIRST_ROW + i / ACROSS * Frames.STEP : QUICK);
            else if (slot == destroyItemSlot) put(slot, BIN_X, FIRST_ROW + Frames.STEP / 2);
            else if (i >= InventoryMenu.ARMOR_SLOT_START && i < InventoryMenu.ARMOR_SLOT_END) put(slot, WORN_X + (i - InventoryMenu.ARMOR_SLOT_START) / 2 * (Frames.STEP + FIGURE_WIDTH + 4), FIRST_ROW + (i - InventoryMenu.ARMOR_SLOT_START) % 2 * Frames.STEP);
            else if (i >= InventoryMenu.INV_SLOT_START && i < InventoryMenu.INV_SLOT_END) put(slot, ITEMS + i % ACROSS * Frames.STEP, CARRIED_Y + (i / ACROSS - 1) * Frames.STEP);
            else if (i >= InventoryMenu.USE_ROW_SLOT_START && i < InventoryMenu.USE_ROW_SLOT_END) put(slot, ITEMS + i % ACROSS * Frames.STEP, QUICK);
            else put(slot, AWAY, AWAY);
        }
        searchBox.setX(leftPos + FIELD_X + 11);
        searchBox.setY(topPos + TOP + 1);
        searchBox.setWidth(FIELD_WIDTH - 13);
    }

    private static void put(Slot slot, int x, int y) {
        slot.x = x;
        slot.y = y;
    }

    // Input

    @Override
    protected boolean checkTabClicked(CreativeModeTab tab, double x, double y) {
        Box box = box(tab);
        return box != null && box.holds(x, y);
    }

    @Override
    protected boolean hasClickedOutside(double mouseX, double mouseY, int left, int top, int button) {
        hasClickedOutside = mouseX < left || mouseY < top || mouseX >= left + imageWidth || mouseY >= top + imageHeight;
        return hasClickedOutside;
    }

    @Override
    protected boolean insideScrollbar(double mouseX, double mouseY) { return new Box(SCROLL_X, FIRST_ROW - 1, 8, SCROLL_HEIGHT).holds(mouseX - leftPos, mouseY - topPos); }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        for (int step = -1; step <= 1 && button == 0 && lastPage() > 0; step += 2)
            if (arrow(step).holds(mouseX - leftPos, mouseY - topPos)) {
                turn(step);
                click();
                return true;
            }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        CreativeModeTab before = selectedTab;
        boolean used = super.mouseReleased(mouseX, mouseY, button);
        place();
        if (selectedTab != before) click();
        return used;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double byX, double byY) {
        if (!scrolling) return super.mouseDragged(mouseX, mouseY, button, byX, byY);
        scrollOffs = Mth.clamp((float) (mouseY - topPos - FIRST_ROW + 1 - THUMB / 2.0) / (SCROLL_HEIGHT - THUMB), 0, 1);
        menu.scrollTo(scrollOffs);
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double byX, double byY) {
        if (lastPage() == 0 || !new Box(LIST, TOP, LIST_WIDTH, PANEL_HEIGHT).holds(mouseX - leftPos, mouseY - topPos)) return super.mouseScrolled(mouseX, mouseY, byX, byY);
        turn(byY > 0 ? -1 : 1);
        return true;
    }

    /** The key for the chat opens the search. */
    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        boolean used = super.keyPressed(key, scan, modifiers);
        place();
        return used;
    }

    /** A section that became empty closes by itself. */
    @Override
    public void containerTick() {
        super.containerTick();
        if (minecraft.screen == this) place();
    }

    private static Box arrow(int step) { return new Box(ARROWS_X + (step < 0 ? 0 : ARROW + 2), TOP + 2, ARROW, ARROW); }

    private void turn(int by) { page = Mth.clamp(page + by, 0, lastPage()); }

    private void click() { minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1)); }

    // Drawing

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos, y = topPos;
        Frames.window(g, "subvoid.creative.title", x, y, WIDTH, HEIGHT);
        Frames.panel(g, I18n.get("subvoid.creative.sections"), "", x + LIST, y + TOP, LIST_WIDTH, PANEL_HEIGHT);
        for (int step = -1; step <= 1 && lastPage() > 0; step += 2) Frames.sign(g, step < 0 ? Frames.Sign.BACK : Frames.Sign.NEXT, x + arrow(step).x, y + arrow(step).y, page + step < 0 || page + step > lastPage() ? Tactical.FAINT : Tactical.GREEN);
        for (CreativeModeTab tab : getCurrentPage().getVisibleTabs()) tab(g, tab, mouseX, mouseY);
        Frames.panel(g, name(selectedTab), "", x + GOODS, y + TOP, GOODS_WIDTH, PANEL_HEIGHT);
        for (Slot slot : menu.slots) if (slot.x != AWAY) Frames.slot(g, x + slot.x, y + slot.y);
        Frames.divider(g, x + ITEMS, y + QUICK - 9);
        if (selectedTab.hasSearchBar()) search(g, x + FIELD_X, y + TOP + 1);
        if (isInventoryOpen()) {
            for (int i = 0; i < 4; i++) {
                Slot slot = menu.slots.get(InventoryMenu.ARMOR_SLOT_START + i);
                if (!slot.hasItem()) Tactical.sheet(g, x + slot.x, y + slot.y, 18 * i, 198, 16, 16);
            }
            Frames.sign(g, Frames.Sign.BIN, x + BIN_X + 4, y + FIRST_ROW + Frames.STEP / 2 + 4, Tactical.DIM);
            InventoryScreen.renderEntityInInventoryFollowsMouse(g, x + FIGURE, y + FIRST_ROW - 2, x + FIGURE + FIGURE_WIDTH, y + FIRST_ROW + 36, 17, 0.0625f, mouseX, mouseY, minecraft.player);
        } else if (selectedTab.canScroll()) Frames.scrollBar(g, x + SCROLL_X, y + FIRST_ROW - 1, SCROLL_HEIGHT, scrollOffs, menu.canScroll());
    }

    /** The mod's own ones need not say whose they are. */
    private static String name(CreativeModeTab tab) {
        String name = tab.getDisplayName().getString();
        if (name.startsWith(OURS)) return name.substring(OURS.length());
        // Both have building blocks
        return CreativeModeTabs.BUILDING_BLOCKS.location().equals(BuiltInRegistries.CREATIVE_MODE_TAB.getKey(tab)) ? I18n.get("subvoid.creative.other") : name;
    }

    private void tab(GuiGraphics g, CreativeModeTab tab, int mouseX, int mouseY) {
        Box box = box(tab);
        if (box == null) return;
        int x = leftPos + box.x, y = topPos + box.y, side = SIDE.indexOf(tab.getType());
        boolean chosen = tab == selectedTab, pointed = box.holds(mouseX - leftPos, mouseY - topPos);
        Frames.button(g, x, y, box.width, box.height, chosen, pointed);
        int color = chosen ? Tactical.GREEN : pointed ? Tactical.PALE : Tactical.DIM;
        if (side >= 0) {
            Frames.sign(g, SIDE_SIGNS.get(side), x + 6, y + 5, color);
            return;
        }
        g.pose().pushPose();
        g.pose().translate(x + 2, y + 1, 0);
        g.pose().scale(0.625f, 0.625f, 0.625f);
        g.renderItem(tab.getIconItem(), 0, 0);
        g.pose().popPose();
        Lettering.SMALL.write(g, Frames.fit(Lettering.SMALL, name(tab), box.width - 17), x + 15, y + 3.5, chosen ? Tactical.GREEN : pointed || ours(tab) ? Tactical.PALE : Tactical.DIM, false);
    }

    /** The words of the search, with the place where typing goes on. */
    private void search(GuiGraphics g, int x, int y) {
        Frames.field(g, x, y, FIELD_WIDTH, 10);
        g.pose().pushPose();
        g.pose().translate(x + 2, y + 1.5, 0);
        g.pose().scale(0.78f, 0.78f, 1);
        Frames.sign(g, Frames.Sign.SEARCH, 0, 0, Tactical.DIM);
        g.pose().popPose();
        String text = searchBox.getValue(), marked = searchBox.getHighlighted();
        int cursor = searchBox.getCursorPosition(), start = 0, left = x + 12, room = FIELD_WIDTH - 16;
        while (start < cursor && Lettering.SMALL.width(text.substring(start, cursor)) > room) start++;
        int end = text.length();
        while (end > cursor && Lettering.SMALL.width(text.substring(start, end)) > room) end--;
        if (!marked.isEmpty()) {
            int from = text.startsWith(marked, cursor) ? cursor : cursor - marked.length(), to = from + marked.length();
            g.fill(left - 1, y + 2, left + (int) Math.ceil(width(text, start, Math.min(to, end))) + 1, y + 8, 0xFF2A4A40);
            if (from > start) g.fill(left - 1, y + 2, left + (int) width(text, start, from), y + 8, 0xFF08090B);
        }
        if (text.isEmpty()) Lettering.SMALL.write(g, I18n.get("subvoid.creative.search"), left + 2, y + 2.5, Tactical.FAINT, false);
        else Lettering.SMALL.write(g, text.substring(start, end), left, y + 2.5, Tactical.GREEN, false);
        int at = left + (int) Math.ceil(width(text, start, cursor));
        if (System.currentTimeMillis() / 500 % 2 == 0) g.fill(at, y + 2, at + 1, y + 8, Tactical.PALE);
    }

    private static double width(String text, int from, int to) { return from >= to ? 0 : Lettering.SMALL.width(text.substring(from, to)); }

    @Override protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) { slotsDrawn = true; }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        slotsDrawn = false;
    }

    @Override
    protected boolean isHovering(int x, int y, int width, int height, double mouseX, double mouseY) { return !slotsDrawn && super.isHovering(x, y, width, height, mouseX, mouseY); }

    /** The names of tabs that are signs, or too long. */
    @Override
    protected boolean checkTabHovering(GuiGraphics g, CreativeModeTab tab, int mouseX, int mouseY) {
        Box box = box(tab);
        if (box == null || !box.holds(mouseX - leftPos, mouseY - topPos)) return false;
        if (SIDE.contains(tab.getType()) || Lettering.SMALL.width(name(tab)) > box.width - 17) Frames.tooltip(g, Component.literal(name(tab)), mouseX, mouseY);
        return true;
    }

    /** Some items, such as bundles, show pictures there. Those stay the game's own. */
    @Override
    protected void renderTooltip(GuiGraphics g, int mouseX, int mouseY) {
        if (hoveredSlot == null || !menu.getCarried().isEmpty()) return;
        if (isInventoryOpen() && hoveredSlot == destroyItemSlot) Frames.tooltip(g, Component.translatable("inventory.binSlot"), mouseX, mouseY);
        if (!hoveredSlot.hasItem()) return;
        ItemStack stack = hoveredSlot.getItem();
        if (stack.getTooltipImage().isPresent()) super.renderTooltip(g, mouseX, mouseY);
        else Tactical.tooltip(g, getTooltipFromContainerItem(stack), mouseX, mouseY);
    }

    /** The outlines of empty armor slots are on our own sheet. */
    @Override
    protected void renderSlot(GuiGraphics g, Slot slot) {
        boolean worn = isInventoryOpen() && slot.index >= InventoryMenu.ARMOR_SLOT_START && slot.index < InventoryMenu.ARMOR_SLOT_END;
        if (slot.x != AWAY && (!worn || slot.hasItem() || isQuickCrafting)) super.renderSlot(g, slot);
    }

    @Override protected void renderSlotHighlight(GuiGraphics g, Slot slot, int mouseX, int mouseY, float partialTick) { Frames.highlight(g, slot); }

    @Override
    protected void renderSlotContents(GuiGraphics g, ItemStack stack, Slot slot, @Nullable String count) {
        g.renderItem(stack, slot.x, slot.y, slot.x + slot.y * imageWidth);
        Tactical.decorate(g, stack, slot.x, slot.y, count);
    }
}
