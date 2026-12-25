package subvoid.dev;

import com.mojang.logging.LogUtils;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import subvoid.mod.Subvoid;

/** Every block and item in a grid on a plain ground, blocks first, for pictures. The log says what is in each place. */
final class ItemSheet extends Screen {
    static final int COLUMNS = 8, ROWS = 4, PAGES = 7, WIDE = 160, HIGH = 176;
    /** Width of an icon in pixels, of the 16 that the game draws. */
    private static final int SIZE = 112;
    private static final Logger LOG = LogUtils.getLogger();
    private final List<Item> items;

    ItemSheet(int page) {
        super(Component.empty());
        List<Item> all = BuiltInRegistries.ITEM.stream().filter(item -> BuiltInRegistries.ITEM.getKey(item).getNamespace().equals(Subvoid.ID))
                .sorted(Comparator.comparing(item -> !(item instanceof BlockItem))).toList();
        if (all.size() > COLUMNS * ROWS * PAGES) throw new IllegalStateException("The sheets have no room for " + all.size() + " items");
        items = all.stream().skip((long) page * COLUMNS * ROWS).limit(COLUMNS * ROWS).toList();
        for (int i = 0; i < items.size(); i++) LOG.info("SHEET {} {} {} {} {}", page, i, items.get(i) instanceof BlockItem ? "block" : "item", BuiltInRegistries.ITEM.getKey(items.get(i)).getPath(), new ItemStack(items.get(i)).getHoverName().getString());
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, width, height, 0xFF737A82);
        // The same size in pixels, whatever the scale of the menus.
        float pixel = (float) (1 / minecraft.getWindow().getGuiScale());
        for (int i = 0; i < items.size(); i++) {
            graphics.pose().pushPose();
            graphics.pose().scale(pixel, pixel, pixel);
            graphics.pose().translate(i % COLUMNS * WIDE + (WIDE - SIZE) / 2f, i / COLUMNS * HIGH + (HIGH - SIZE) / 2f, 0);
            // The same in depth too, or the light falls on it another way.
            graphics.pose().scale(SIZE / 16f, SIZE / 16f, SIZE / 16f);
            graphics.renderItem(new ItemStack(items.get(i)), 0, 0);
            graphics.pose().popPose();
        }
    }
}
