package subvoid.dev;

import com.mojang.logging.LogUtils;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import subvoid.mod.Subvoid;

/** Opens containers and the creative menu, and uses them with the real handling of the mouse and the keys. The log says what came of it. */
final class Screens {
    static final String PREFIX = "screens-";
    static final List<String> VIEWS = List.of("loot", "loot-large", "loot-small", "loot-narrow", "sections", "scroll", "search", "worn", "bars", "narrow", "tooltip");
    private static final Logger LOG = LogUtils.getLogger();
    private static final List<String> LOOT = List.of("ammo_5_56mm", "ammo_9mm", "bandage", "canned_food", "kd_ar14", "medkit", "water", "lithium_cell", "crowbar", "hdd_disk", "cs_p04", "painkillers");

    private Screens() {}

    /** On the server, before the picture. */
    static void prepare(ServerLevel level, String name) {
        ServerPlayer player = level.players().getFirst();
        level.getServer().tickRateManager().setFrozen(false);
        if (!name.startsWith("loot")) {
            player.setGameMode(GameType.CREATIVE);
            return;
        }
        Showcase.equip(level);
        int rows = name.equals("loot-large") ? 6 : name.equals("loot-small") ? 2 : 3;
        SimpleContainer container = new SimpleContainer(rows * 9);
        for (int i = 0; i < LOOT.size(); i++) container.setItem(i * 5 % container.getContainerSize(), full(LOOT.get(i), i % 3 == 0));
        MenuType<ChestMenu> type = rows == 6 ? MenuType.GENERIC_9x6 : rows == 2 ? MenuType.GENERIC_9x2 : MenuType.GENERIC_9x3;
        player.openMenu(new SimpleMenuProvider((id, inventory, someone) -> new ChestMenu(type, id, inventory, container, rows), Component.literal(rows == 6 ? "Loot of someone with a very long name indeed" : rows == 2 ? "Ammo Case" : "Olive Cargo Crate")));
    }

    private static ItemStack full(String id, boolean full) {
        ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.get(Subvoid.id(id)));
        return full ? stack.copyWithCount(stack.getMaxStackSize()) : stack;
    }

    /** @param since ticks since the camera arrived */
    static void run(Minecraft mc, ServerPlayer player, String name, int since) {
        if (name.endsWith("narrow") && since == 30) mc.getWindow().setWindowed(960, 720);
        if (name.endsWith("narrow") && since == 75) mc.getWindow().setWindowed(1280, 720);
        if (since == 20 && !name.startsWith("loot")) mc.setScreen(new CreativeModeInventoryScreen(mc.player, mc.player.connection.enabledFeatures(), true));
        if (since == 45 && mc.screen != null) LOG.info("SCREENS {}: {} at {} by {}", name, mc.screen.getClass().getSimpleName(), mc.screen.width, mc.screen.height);
        if (!(mc.screen instanceof AbstractContainerScreen<?> screen) || since < 22) return;
        switch (name) {
            case "loot" -> loot(mc, player, screen, since);
            case "sections" -> {
                if (since == 24) click(screen, 20, 52);
                if (since == 28) click(screen, 20, 39);
                if (since == 30) point(mc, screen, 110, 60);
            }
            case "scroll" -> {
                if (since == 24) click(screen, 20, 52);
                if (since == 26) { screen.mouseClicked(screen.getGuiLeft() + 338, screen.getGuiTop() + 40, 0); screen.mouseDragged(screen.getGuiLeft() + 338, screen.getGuiTop() + 78, 0, 0, 38); screen.mouseReleased(screen.getGuiLeft() + 338, screen.getGuiTop() + 78, 0); }
                if (since == 28) screen.mouseScrolled(screen.getGuiLeft() + 200, screen.getGuiTop() + 60, 0, -1);
                if (since == 30) { slot(screen, 3); slot(screen, 46); }
                if (since == 40) LOG.info("SCREENS scroll: the server has {} at hand", player.getInventory().getItem(1));
            }
            case "search" -> {
                if (since == 24) click(screen, 360, 26);
                if (since == 26) for (char c : "crystal".toCharArray()) screen.charTyped(c, 0);
                if (since == 27) screen.keyPressed(GLFW.GLFW_KEY_BACKSPACE, 0, 0);
                if (since == 30) LOG.info("SCREENS search: first is {}", screen.getMenu().slots.getFirst().getItem());
            }
            case "worn" -> {
                if (since == 24) click(screen, 360, 46);
                // Something from the hands into the bin, then the mouse over the bin
                if (since == 28) { slot(screen, 36); slot(screen, screen.getMenu().slots.size() - 1); }
                if (since == 30) { var bin = screen.getMenu().slots.getLast(); point(mc, screen, bin.x + 8, bin.y + 8); }
                if (since == 40) LOG.info("SCREENS worn: the server has {} at hand, the mouse holds {}", player.getInventory().getItem(0), screen.getMenu().getCarried());
            }
            case "bars" -> { if (since == 24) click(screen, 360, 66); }
            case "tooltip" -> {
                if (since == 24) click(screen, 20, 39);
                if (since == 28) point(mc, screen, 178, 43);
            }
            default -> {}
        }
    }

    /** Takes a stack with the mouse, another with a click on the shift key, and points at a third. */
    private static void loot(Minecraft mc, ServerPlayer player, AbstractContainerScreen<?> screen, int since) {
        if (since == 24) { slot(screen, 0); slot(screen, 26 + 27); }
        if (since == 27) mc.gameMode.handleInventoryMouseClick(screen.getMenu().containerId, 5, 0, ClickType.QUICK_MOVE, mc.player);
        if (since == 30) point(mc, screen, screen.getMenu().slots.get(20).x + 8, screen.getMenu().slots.get(20).y + 8);
        if (since == 40) LOG.info("SCREENS loot: the server has {} in the last place and {} left of the first", player.getInventory().getItem(35), player.containerMenu.slots.getFirst().getItem());
    }

    private static void slot(AbstractContainerScreen<?> screen, int slot) {
        var at = screen.getMenu().slots.get(slot);
        click(screen, at.x + 8, at.y + 8);
    }

    private static void click(AbstractContainerScreen<?> screen, int x, int y) {
        screen.mouseClicked(screen.getGuiLeft() + x, screen.getGuiTop() + y, 0);
        screen.mouseReleased(screen.getGuiLeft() + x, screen.getGuiTop() + y, 0);
    }

    private static void point(Minecraft mc, AbstractContainerScreen<?> screen, int x, int y) {
        try {
            var move = MouseHandler.class.getDeclaredMethod("onMove", long.class, double.class, double.class);
            move.setAccessible(true);
            double scale = mc.getWindow().getGuiScale();
            move.invoke(mc.mouseHandler, mc.getWindow().getWindow(), (screen.getGuiLeft() + x) * scale, (screen.getGuiTop() + y) * scale);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
