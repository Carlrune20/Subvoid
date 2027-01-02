package subvoid.mod.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import subvoid.mod.arms.Fitting;
import subvoid.mod.arms.GunInput;
import subvoid.mod.arms.Guns;
import subvoid.mod.arms.Mods;
import subvoid.mod.content.Arms;
import subvoid.sim.arms.Gun;
import subvoid.sim.arms.Mod;

/** The gun in the player's hand from the side, with everything that fits it. A click puts a part on or takes it off. */
final class GunScreen extends Screen {
    private static final int WIDTH = 330, HEIGHT = 216, SLOT = 22, STEP = 62, HEADER = 15, STATS = 188, MIDDLE = 98;
    private static final int PANEL = 0xE8141619, FRAME = 0xFF424A50, INSIDE = 0xFF0D0F11, SHADE = 0x90000000, LINE = 0xFF59636A;
    private static final float SIZE = 8.6f;

    /** One part, with its square and the place on the gun where it goes. */
    private record Place(Mod mod, int x, int y, double lineX, double lineY) {}

    private int left, top;

    GunScreen() { super(Component.translatable("key.subvoid.parts")); }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    protected void init() {
        left = (width - WIDTH) / 2;
        top = (height - HEIGHT) / 2;
    }

    private ItemStack gun() { return minecraft.player.getMainHandItem(); }

    @Override
    public void tick() { if (Guns.gun(gun()) == null || !minecraft.player.isAlive()) onClose(); }

    @Override public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) { g.fill(0, 0, width, height, SHADE); }

    /** From the units of the model to the screen. */
    private void turn(PoseStack pose, BakedModel model) {
        pose.translate(left + WIDTH / 2.0, top + MIDDLE, 150);
        pose.scale(SIZE * 16, -SIZE * 16, SIZE * 16);
        model.applyTransform(ItemDisplayContext.FIXED, pose, false);
    }

    private List<Place> places(ItemStack gun, BakedModel model) {
        GunView.Mounts mounts = GunView.MOUNTS.get(BuiltInRegistries.ITEM.getKey(gun.getItem()).getPath());
        List<Mod> above = new ArrayList<>(), below = new ArrayList<>();
        // Those at the front of the gun are on the left, as on the gun
        for (Mod mod : List.of(Mod.SIGHT, Mod.SCOPE)) if (Guns.fits(gun, mod)) above.add(mod);
        for (Mod mod : List.of(Mod.SUPPRESSOR, Mod.LASER, Mod.FLASHLIGHT)) if (Guns.fits(gun, mod)) below.add(mod);
        List<Place> places = new ArrayList<>();
        if (mounts == null) return places;
        PoseStack pose = new PoseStack();
        turn(pose, model);
        for (List<Mod> row : List.of(above, below)) for (int i = 0; i < row.size(); i++) {
            Mod mod = row.get(i);
            Vector3f at = pose.last().pose().transformPosition(new Vector3f(0, (float) (mounts.up(mod) / 16), (float) ((mounts.back(mod) + (mod == Mod.SUPPRESSOR ? -1 : 1.5)) / 16)));
            places.add(new Place(mod, left + WIDTH / 2 - row.size() * STEP / 2 + i * STEP + (STEP - SLOT) / 2, top + (row == above ? HEADER + 7 : STATS - 41), at.x, at.y));
        }
        return places;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        ItemStack gun = gun();
        Gun numbers = Guns.gun(gun);
        if (numbers == null) return;
        g.fill(left - 1, top - 1, left + WIDTH + 1, top + HEIGHT + 1, FRAME);
        g.fill(left, top, left + WIDTH, top + HEIGHT, 0xFF000000 | PANEL);
        g.fill(left + 4, top + HEADER, left + WIDTH - 4, top + STATS - 6, INSIDE);
        Lettering.NORMAL.write(g, gun.getHoverName().getString(), left + 6, top + 5, Tactical.PALE, false);
        BakedModel model = minecraft.getItemRenderer().getModel(gun, minecraft.level, minecraft.player, 0);
        List<Place> places = places(gun, model);
        Place aimed = at(places, mouseX, mouseY);
        for (int i = 0; i < places.size(); i++) line(g, places.get(i), 3 * (places.size() - i), color(gun, places.get(i), aimed));
        draw(g, gun, model);
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        for (Place place : places) square(g, gun, place, aimed);
        g.pose().popPose();
        if (places.isEmpty()) write(g, I18n.get("subvoid.gun.parts.nothing"), left + WIDTH / 2.0, top + STATS - 20, Tactical.DIM);
        numbers(g, gun, numbers, aimed);
        if (aimed != null) Tactical.tooltip(g, about(gun, aimed.mod), mouseX, mouseY);
    }

    private void draw(GuiGraphics g, ItemStack gun, BakedModel model) {
        g.pose().pushPose();
        // The renderer turns the model by itself
        g.pose().translate(left + WIDTH / 2.0, top + MIDDLE, 150);
        g.pose().scale(SIZE * 16, -SIZE * 16, SIZE * 16);
        Lighting.setupForFlatItems();
        minecraft.getItemRenderer().render(gun, ItemDisplayContext.FIXED, false, g.pose(), g.bufferSource(), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, model);
        g.flush();
        Lighting.setupFor3DItems();
        g.pose().popPose();
    }

    private int color(ItemStack gun, Place place, @Nullable Place aimed) {
        if (Guns.mods(gun).has(place.mod)) return Tactical.GREEN;
        return !available(place.mod) ? Tactical.FAINT : place == aimed ? Tactical.PALE : LINE;
    }

    private boolean available(Mod mod) { return minecraft.player.hasInfiniteMaterials() || !Fitting.carried(minecraft.player, mod).isEmpty(); }

    /** From the square straight to the height of the part, and then across to it. */
    private static void line(GuiGraphics g, Place place, int away, int color) {
        int x = place.x + SLOT / 2, to = (int) Math.round(place.lineX), y = (int) Math.round(place.lineY);
        boolean above = place.y < y;
        int edge = above ? place.y + SLOT + 9 : place.y, bend = above ? edge + away - 9 : edge - away;
        g.fill(x, Math.min(edge, bend), x + 1, Math.max(edge, bend) + 1, color);
        g.fill(Math.min(x, to), bend, Math.max(x, to) + 1, bend + 1, color);
        g.fill(to, Math.min(bend, y), to + 1, Math.max(bend, y) + 1, color);
    }

    private void square(GuiGraphics g, ItemStack gun, Place place, @Nullable Place aimed) {
        int color = color(gun, place, aimed);
        g.fill(place.x - 1, place.y - 1, place.x + SLOT + 1, place.y + SLOT + 1, color);
        g.fill(place.x, place.y, place.x + SLOT, place.y + SLOT, place == aimed ? 0xFF23292C : 0xFF181B1E);
        if (!available(place.mod) && !Guns.mods(gun).has(place.mod)) g.setColor(0.35f, 0.35f, 0.35f, 1);
        g.renderItem(Arms.PARTS.get(place.mod).toStack(), place.x + 3, place.y + 3);
        g.flush();
        g.setColor(1, 1, 1, 1);
        write(g, I18n.get("subvoid.gun.mod." + Mods.name(place.mod) + ".short"), place.x + SLOT / 2.0, place.y + SLOT + 2.5, color == LINE ? Tactical.DIM : color);
    }

    private static void write(GuiGraphics g, String text, double middle, double y, int color) { Lettering.SMALL.write(g, text, middle - Lettering.SMALL.width(text) / 2.0, y, color, false); }

    /** What the gun can do, and what it could with a click on what the mouse points at. */
    private void numbers(GuiGraphics g, ItemStack gun, Gun now, @Nullable Place aimed) {
        ItemStack other = gun.copy();
        if (aimed != null) Guns.fit(other, Fitting.changed(Guns.mods(gun), aimed.mod));
        Gun then = Guns.gun(other);
        String[] names = {"hip", "aimed", "kick", "zoom", "range", "heard"};
        double[] a = values(gun, now), b = values(other, then);
        int step = (WIDTH - 12) / names.length;
        for (int i = 0; i < names.length; i++) {
            int x = left + 8 + i * step;
            Lettering.SMALL.write(g, I18n.get("subvoid.gun.stat." + names[i]), x, top + STATS, Tactical.DIM, false);
            boolean same = Math.abs(a[i] - b[i]) < 0.005, more = i == 3 || i == 4;
            Lettering.NORMAL.write(g, number(i, b[i]), x, top + STATS + 9, same ? Tactical.PALE : b[i] > a[i] == more ? Tactical.GREEN : Tactical.WARNING, false);
        }
    }

    private static double[] values(ItemStack stack, Gun gun) {
        return new double[] {gun.aim().spread(), gun.aim().aimedSpread(), gun.aim().kick(), gun.aim().zoom(), gun.range(), Guns.mods(stack).has(Mod.SUPPRESSOR) ? 14 : 64};
    }

    private static String number(int which, double value) { return which >= 4 ? Math.round(value) + " m" : String.format(Locale.ROOT, which == 3 ? "%.1f\u00D7" : "%.2f\u00B0", value); }

    private List<Component> about(ItemStack gun, Mod mod) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable("subvoid.gun.mod." + Mods.name(mod)));
        lines.add(Component.translatable("subvoid.gun.mod." + Mods.name(mod) + ".about").withStyle(ChatFormatting.GRAY));
        int carried = minecraft.player.getInventory().countItem(Arms.PARTS.get(mod).get());
        lines.add(Guns.mods(gun).has(mod) ? Component.translatable("subvoid.gun.parts.fitted").withStyle(ChatFormatting.DARK_GREEN)
                : minecraft.player.hasInfiniteMaterials() ? Component.translatable("subvoid.gun.parts.click").withStyle(ChatFormatting.GRAY)
                : carried == 0 ? Component.translatable("subvoid.gun.parts.none").withStyle(ChatFormatting.GRAY) : Component.translatable("subvoid.gun.parts.carried", carried).withStyle(ChatFormatting.GRAY));
        return lines;
    }

    private static @Nullable Place at(List<Place> places, double x, double y) {
        for (Place place : places) if (x >= place.x - 1 && x <= place.x + SLOT && y >= place.y - 1 && y <= place.y + SLOT + 8) return place;
        return null;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        ItemStack gun = gun();
        if (button != 0 || Guns.gun(gun) == null) return super.mouseClicked(x, y, button);
        Place place = at(places(gun, minecraft.getItemRenderer().getModel(gun, minecraft.level, minecraft.player, 0)), x, y);
        if (place == null) return super.mouseClicked(x, y, button);
        boolean on = !Guns.mods(gun).has(place.mod);
        if (!on || available(place.mod)) PacketDistributor.sendToServer(new GunInput.Fit(place.mod, on));
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (!GunControls.PARTS.matches(key, scan) && !minecraft.options.keyInventory.matches(key, scan)) return super.keyPressed(key, scan, modifiers);
        onClose();
        return true;
    }
}
