package subvoid.mod.client;

import com.mojang.blaze3d.systems.RenderSystem;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.EffectRenderingInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.jetbrains.annotations.Nullable;
import subvoid.mod.Subvoid;
import subvoid.mod.arms.Protection;
import subvoid.mod.body.Backpacks;
import subvoid.mod.body.Body;
import subvoid.mod.body.Pack;
import subvoid.mod.client.Tactical.Icon;
import subvoid.sim.arms.Armor;
import subvoid.sim.body.Vitals;

/** The inventory of survival mode. What it holds and how it is used is the game's own. */
@EventBusSubscriber(modid = Subvoid.ID, value = Dist.CLIENT)
final class FieldInventory extends EffectRenderingInventoryScreen<InventoryMenu> {
    private static final int WIDTH = 360, HEIGHT = 140, STEP = 18, AWAY = Backpacks.AWAY;
    private static final int LEFT = 5, RIGHT = 166, HEADER = 21, ITEMS = 169;
    private static final int WORN_X = 11, FIGURE = 33, STATS = 67, STATS_STEP = 23, TOTAL = 117;
    private static final int QUICK = 112, SHIELD = 11, BODY = 27;
    private static final int[] WORN_Y = {33, 52, 71, 90};
    private static final int GRID_X = 76, GRID_Y = 48, RESULT_X = 136, ARROW_X = 115;
    private static final int RAIL = 336, TAB = 20, FIRST_TAB = 18, READOUTS = 61, READOUT_STEP = 26;
    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    /** What each column of numbers is about. */
    private static final Icon[] COLUMNS = {Icon.PISTOL, Icon.SHOCK, Icon.BLAST, Icon.BLADE};
    private static final String[] COLUMN_NAMES = {"bullets", "insulation", "blasts", "blades"};
    private static final int LINE = 0xFF1A1D20;

    /** The backpack is below the rest, on a sheet that is as high as the backpack needs. It is made of strips of the one above. */
    private static final int BELOW = HEIGHT + 2, INSET = 5, HEAD = 15, FOOT = 4, PER_ROW = 9, MOST_ROWS = Math.ceilDiv(Pack.MOST, PER_ROW);
    private static final int PACK_ROWS = BELOW + INSET + HEAD, PACK_X = 11, PACK_NAME = 34;
    /** Where the strips are on the sheet. The plain row has no slots, and any number of it makes a panel. */
    private static final int RIM = 2, PANEL_TOP = 18, PLAIN_ROW = 31, ROW_TOP = 33, PANEL_FOOT = 131;

    /** The tab that was open last. */
    private static boolean crafting;

    /** Where the game has the slots, which the creative menu and small windows still need. */
    private final int[][] places;

    FieldInventory(Player player) {
        super(player.inventoryMenu, player.getInventory(), Component.translatable("subvoid.inventory.title"));
        imageWidth = WIDTH;
        // Always the room for the largest backpack, so that nothing jumps away from the mouse when someone puts one on.
        imageHeight = below(MOST_ROWS);
        places = menu.slots.stream().map(slot -> new int[] {slot.x, slot.y}).toArray(int[][]::new);
    }

    @SubscribeEvent
    static void onOpen(ScreenEvent.Opening event) {
        Screen screen = event.getNewScreen();
        if (screen == null || screen.getClass() != InventoryScreen.class) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null && minecraft.gameMode != null && !minecraft.gameMode.hasInfiniteItems() && minecraft.getWindow().getGuiScaledWidth() >= WIDTH) event.setNewScreen(new FieldInventory(minecraft.player));
    }

    @Override
    protected void init() {
        // Someone made the window smaller.
        if (width < WIDTH) minecraft.setScreen(new InventoryScreen(minecraft.player));
        else {
            super.init();
            place();
        }
    }

    @Override
    protected void containerTick() { if (minecraft.gameMode.hasInfiniteItems()) minecraft.setScreen(new CreativeModeInventoryScreen(minecraft.player, minecraft.player.connection.enabledFeatures(), minecraft.options.operatorItemsTab().get())); }

    @Override
    public void removed() {
        super.removed();
        for (int i = 0; i < places.length; i++) put(i, places[i][0], places[i][1]);
    }

    private static int below(int rows) { return PACK_ROWS + STEP * rows + FOOT + INSET; }

    private Pack pack() { return Backpacks.pack(minecraft.player); }

    /** The rows of the backpack. There is one without any too, for the slot to put it in. */
    private int rows() { return Math.max(1, Math.ceilDiv(pack().slots(), PER_ROW)); }

    @Override protected boolean hasClickedOutside(double mouseX, double mouseY, int left, int top, int button) { return mouseX < left || mouseX >= left + WIDTH || mouseY < top || mouseY >= top + below(rows()); }

    private void put(int slot, int x, int y) {
        menu.slots.get(slot).x = x;
        menu.slots.get(slot).y = y;
    }

    private void place() {
        put(InventoryMenu.RESULT_SLOT, crafting ? RESULT_X : AWAY, GRID_Y + STEP / 2);
        for (int i = 0; i < 4; i++) put(InventoryMenu.CRAFT_SLOT_START + i, crafting ? GRID_X + i % 2 * STEP : AWAY, GRID_Y + i / 2 * STEP);
        for (int i = 0; i < ARMOR.length; i++) put(InventoryMenu.ARMOR_SLOT_START + i, WORN_X, WORN_Y[i]);
        for (int i = 0; i < 27; i++) put(InventoryMenu.INV_SLOT_START + i, ITEMS + i % 9 * STEP, 34 + i / 9 * STEP);
        for (int i = 0; i < 9; i++) put(InventoryMenu.USE_ROW_SLOT_START + i, ITEMS + i * STEP, QUICK);
        put(Backpacks.SLOT, PACK_X, PACK_ROWS + 1);
        for (int i = 0; i < Pack.MOST; i++) put(Backpacks.SLOT + 1 + i, i < pack().slots() ? ITEMS + i % PER_ROW * STEP : Backpacks.AWAY, PACK_ROWS + 1 + i / PER_ROW * STEP);
    }

    // Drawing

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        place(); // Someone may have changed their backpack
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
        Component about = about(mouseX - leftPos, mouseY - topPos);
        if (about != null && menu.getCarried().isEmpty()) Tactical.tooltip(g, List.of(about), mouseX, mouseY);
    }

    /** Some items, such as bundles, show pictures there. Those stay the game's own. */
    @Override
    protected void renderTooltip(GuiGraphics g, int mouseX, int mouseY) {
        if (hoveredSlot == null || !hoveredSlot.hasItem() || !menu.getCarried().isEmpty()) return;
        ItemStack stack = hoveredSlot.getItem();
        if (stack.getTooltipImage().isPresent()) super.renderTooltip(g, mouseX, mouseY);
        else Tactical.tooltip(g, getTooltipFromContainerItem(stack), mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        Player player = minecraft.player;
        int x = leftPos, y = topPos;
        RenderSystem.enableBlend();
        Tactical.sheet(g, x, y, 0, 0, WIDTH, HEIGHT);
        Lettering.NORMAL.write(g, title.getString() + " - V" + ModList.get().getModContainerById(Subvoid.ID).orElseThrow().getModInfo().getVersion(), x + LEFT + 1, y + 4.5, Tactical.PALE, false);
        Lettering.NORMAL.write(g, player.getScoreboardName(), x + LEFT + 6, y + HEADER, Tactical.PALE, false);
        long used = player.getInventory().items.stream().filter(stack -> !stack.isEmpty()).count();
        String room = used + " / " + player.getInventory().items.size();
        Lettering.NORMAL.write(g, I18n.get("subvoid.inventory.storage"), x + RIGHT + 6, y + HEADER, Tactical.PALE, false);
        Lettering.SMALL.write(g, room, x + RIGHT + 155 - Lettering.SMALL.width(room), y + HEADER + 0.5, Tactical.DIM, false);
        for (int i = 0; i < WORN_Y.length; i++) if (menu.slots.get(InventoryMenu.ARMOR_SLOT_START + i).getItem().isEmpty()) Tactical.sheet(g, x + WORN_X, y + WORN_Y[i], STEP * i, 198, 16, 16);
        if (crafting) grid(g, x, y);
        else for (int i = 0; i < ARMOR.length; i++) {
            stats(g, player.getItemBySlot(ARMOR[i]), x + STATS, y + WORN_Y[i] + 4);
            if (i > 0) g.fill(x + STATS, y + WORN_Y[i] - 2, x + STATS + 4 * STATS_STEP, y + WORN_Y[i] - 1, LINE);
        }
        Tactical.largeIcon(g, Icon.SHIELD, x + SHIELD, y + TOTAL - 2, Tactical.GREEN);
        Lettering.NORMAL.write(g, I18n.get("subvoid.inventory.body"), x + BODY, y + TOTAL + 1, Tactical.PALE, false);
        total(g, player, x + STATS, y + TOTAL);
        rail(g, player, x + RAIL, y);
        backpack(g, x, y);
        InventoryScreen.renderEntityInInventoryFollowsMouse(g, x + FIGURE, y + 32, x + FIGURE + 33, y + 110, 31, 0.0625f, mouseX, mouseY, player);
    }

    private void backpack(GuiGraphics g, int x, int y) {
        Pack pack = pack();
        int rows = rows(), top = y + BELOW, body = y + PACK_ROWS, end = body + STEP * rows, left = x + LEFT, right = x + RIGHT;
        Tactical.sheet(g, x, top, 0, 0, WIDTH, RIM);
        Tactical.sheet(g, x, top + RIM, 0, PANEL_TOP - INSET + RIM, WIDTH, PLAIN_ROW - PANEL_TOP + INSET - RIM);
        for (int at = top + INSET + PLAIN_ROW - PANEL_TOP; at < end; at++) Tactical.sheet(g, x, at, 0, PLAIN_ROW, WIDTH, 1);
        Tactical.sheet(g, x, end, 0, PANEL_FOOT, WIDTH, FOOT + INSET);
        // Without the last line between the numbers on the right
        Tactical.sheet(g, x + RAIL, end, RAIL, PANEL_FOOT - FOOT - INSET, TAB, FOOT + INSET - RIM);
        Tactical.sheet(g, x + PACK_X - 1, body, ITEMS - 1, ROW_TOP, STEP, STEP);
        for (int row = 0; row < rows; row++) {
            int slots = Math.clamp(pack.slots() - row * PER_ROW, 0, PER_ROW);
            if (slots > 0) Tactical.sheet(g, x + ITEMS - 1, body + STEP * row, ITEMS - 1, ROW_TOP, slots * STEP, STEP);
        }
        Lettering.NORMAL.write(g, I18n.get("subvoid.inventory.backpack"), left + 6, top + INSET + 3, Tactical.PALE, false);
        String name = I18n.get(pack.isEmpty() ? "subvoid.inventory.backpack.none" : pack.worn().getDescriptionId());
        Lettering.NORMAL.write(g, name, x + PACK_NAME, body + 6, pack.isEmpty() ? Tactical.DIM : Tactical.GREEN, false);
        if (pack.isEmpty()) return;
        Lettering.NORMAL.write(g, I18n.get("subvoid.inventory.backpack.contents"), right + 6, top + INSET + 3, Tactical.PALE, false);
        String room = pack.used() + " / " + pack.slots();
        Lettering.SMALL.write(g, room, right + 155 - Lettering.SMALL.width(room), top + INSET + 3.5, Tactical.DIM, false);
    }

    private static void grid(GuiGraphics g, int x, int y) {
        for (int i = 0; i < 4; i++) Tactical.sheet(g, x + GRID_X - 1 + i % 2 * STEP, y + GRID_Y - 1 + i / 2 * STEP, 384, 0, STEP, STEP);
        Tactical.sheet(g, x + ARROW_X, y + GRID_Y + 9, 404, 0, 14, 14);
        Tactical.sheet(g, x + RESULT_X - 1, y + GRID_Y + STEP / 2 - 1, 384, 0, STEP, STEP);
    }

    /** How much of each kind of hit one piece stops. */
    private static void stats(GuiGraphics g, ItemStack stack, int x, int y) {
        Armor armor = Protection.armor(stack);
        numbers(g, armor == null ? null : new Protection.Overall(armor.bullets(), armor.blades(), armor.blunt()), x, y);
    }

    /** The same for the whole body. */
    private static void total(GuiGraphics g, Player player, int x, int y) { numbers(g, Protection.pieces(player).isEmpty() ? null : Protection.overall(player), x, y); }

    private static void numbers(GuiGraphics g, @Nullable Protection.Overall stops, int x, int y) {
        // Explosions count as blunt hits. Nothing insulates yet.
        Double[] shares = stops == null ? new Double[COLUMNS.length] : new Double[] {stops.bullets(), null, stops.blunt(), stops.blades()};
        for (int i = 0; i < COLUMNS.length; i++) {
            int color = shares[i] == null ? Tactical.FAINT : Tactical.GREEN, at = x + STATS_STEP * i;
            Tactical.icon(g, COLUMNS[i], at, y - 1, color);
            Lettering.SMALL.write(g, shares[i] == null ? "\u2014" : String.valueOf(Math.round(100 * shares[i])), at + Tactical.ICON + 1.5, y + 1, color, false);
        }
    }

    private static void rail(GuiGraphics g, Player player, int x, int y) {
        Vitals vitals = Body.vitals(player);
        boolean hurt = vitals.bleeding() > 0 || player.getHealth() * 4 <= player.getMaxHealth();
        for (int i = 0; i < 2; i++) Tactical.sheet(g, x, y + FIRST_TAB + TAB * i, 362, crafting == (i == 1) ? 20 : 0, 20, STEP);
        Tactical.icon(g, Icon.PULSE, x + 6, y + FIRST_TAB + 5, hurt ? Tactical.WARNING : crafting ? Tactical.DIM : Tactical.GREEN);
        Tactical.icon(g, Icon.GRID, x + 6, y + FIRST_TAB + TAB + 5, crafting ? Tactical.GREEN : Tactical.DIM);
        int pills = vitals.painkillers() / 20;
        readout(g, Icon.BLOOD, String.valueOf(vitals.bleeding()), vitals.bleeding() > 0 ? Tactical.WARNING : Tactical.GREEN, x, y + READOUTS);
        readout(g, Icon.PILL, pills == 0 ? "\u2014" : "%d:%02d".formatted(pills / 60, pills % 60), pills == 0 ? Tactical.DIM : Tactical.GREEN, x, y + READOUTS + READOUT_STEP);
        readout(g, Icon.WEIGHT, Math.round(Protection.weight(player)) + "KG", Tactical.GREEN, x, y + READOUTS + 2 * READOUT_STEP);
    }

    private static void readout(GuiGraphics g, Icon icon, String value, int color, int x, int y) {
        Tactical.icon(g, icon, x + 6, y, color);
        Lettering.SMALL.write(g, value, x + (TAB - Lettering.SMALL.width(value)) / 2, y + 12, color, false);
    }

    /** Explains the icons. */
    private @Nullable Component about(int x, int y) {
        if (x >= RAIL && x < RAIL + TAB) {
            for (int i = 0; i < 2; i++) if (y >= FIRST_TAB + TAB * i && y < FIRST_TAB + TAB * i + STEP) return Component.translatable("subvoid.inventory.tab." + (i == 0 ? "body" : "crafting"));
            int readout = Math.floorDiv(y - READOUTS + 2, READOUT_STEP);
            return switch (readout) {
                case 0 -> Component.translatable("subvoid.inventory.bleeding");
                case 1 -> Component.translatable("subvoid.inventory.painkillers");
                case 2 -> Component.translatable("subvoid.inventory.weight");
                default -> null;
            };
        }
        boolean total = y >= TOTAL - 5 && y < TOTAL + 12;
        if (x < STATS || x >= STATS + 4 * STATS_STEP || !total && (crafting || y < WORN_Y[0] || y >= WORN_Y[3] + STEP)) return null;
        Component what = Component.translatable("subvoid.inventory." + COLUMN_NAMES[(x - STATS) / STATS_STEP]);
        return total ? what.copy().append(CommonComponents.SPACE).append(Component.translatable("subvoid.inventory.total")) : what;
    }

    @Override protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {}

    /** The outlines of empty armor slots are on our own sheet. */
    @Override
    protected void renderSlot(GuiGraphics g, Slot slot) {
        boolean worn = slot.index >= InventoryMenu.ARMOR_SLOT_START && slot.index < InventoryMenu.ARMOR_SLOT_END;
        if (!worn || slot.hasItem() || isQuickCrafting) super.renderSlot(g, slot);
    }

    @Override
    protected void renderSlotHighlight(GuiGraphics g, Slot slot, int mouseX, int mouseY, float partialTick) {
        if (!slot.isHighlightable()) return;
        RenderSystem.enableBlend();
        Tactical.sheet(g, slot.x - 1, slot.y - 1, 424, 0, STEP, STEP);
    }

    @Override
    protected void renderSlotContents(GuiGraphics g, ItemStack stack, Slot slot, @Nullable String count) {
        g.renderItem(stack, slot.x, slot.y, slot.x + slot.y * imageWidth);
        Tactical.decorate(g, stack, slot.x, slot.y, count);
    }

    // Tabs

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        double x = mouseX - leftPos - RAIL, y = mouseY - topPos - FIRST_TAB;
        if (button != 0 || x < 0 || x >= TAB || y < 0 || y >= 2 * TAB) return super.mouseClicked(mouseX, mouseY, button);
        crafting = y >= TAB;
        place();
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1));
        return true;
    }
}
