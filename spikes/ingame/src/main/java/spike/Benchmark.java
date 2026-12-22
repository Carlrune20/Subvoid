package spike;

import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.light.data.PointLightData;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.lwjgl.opengl.GL11C;

/** Measures frame rate with more and more shadowed, volumetric lights, then leaves the player free to look around. */
final class Benchmark {
    private static final int[] LAMPS = {0, 0, 4, 12, 24};
    private static final int[] COLORS = {0xFF2A1A, 0x35C8FF, 0xFFB060, 0x9CFF8A};
    private static final int SETTLE = 60, MEASURE = 120;
    private static int step = -1, ticks, frames, placed, oldLimit;
    private static boolean oldVsync;
    private static long start;

    private Benchmark() {}

    static void frame() { frames++; }

    static void tick(Minecraft mc) {
        if (step >= LAMPS.length || mc.screen != null) return;
        if (step < 0) {
            if (++ticks < 100) return;
            oldVsync = mc.options.enableVsync().get();
            oldLimit = mc.options.framerateLimit().get();
            mc.options.enableVsync().set(false);
            mc.options.framerateLimit().set(260);
            say(mc, "Subvoid light test: please stand still for about 45 seconds.");
            say(mc, "Graphics card: " + GL11C.glGetString(GL11C.GL_RENDERER) + ", " + mc.getWindow().getWidth() + "x" + mc.getWindow().getHeight());
            step = 0;
            ticks = 0;
            return;
        }
        ticks++;
        if (ticks == SETTLE) {
            frames = 0;
            start = System.nanoTime();
        }
        if (ticks < SETTLE + MEASURE) return;
        double fps = frames * 1e9 / (System.nanoTime() - start);
        String lights = step == 0 ? "no lights" : step == 1 ? "flashlight" : "flashlight + " + LAMPS[step] + " lamps";
        say(mc, String.format(Locale.ROOT, "%s: %.0f fps", lights, fps));
        ticks = 0;
        if (++step == LAMPS.length) {
            mc.options.enableVsync().set(oldVsync);
            mc.options.framerateLimit().set(oldLimit);
            say(mc, "Done. Please send a screenshot of these numbers. You can walk around now.");
            return;
        }
        if (step == 1) SpikeClient.flashlightOn();
        for (; placed < LAMPS[step]; placed++)
            VeilRenderSystem.renderer().getLightRenderer().addLight(new PointLightData()
                    .setPosition(SpikeMod.ROOM.getX() + 1.5 + placed * 7 % 18, SpikeMod.ROOM.getY() + 4.2, SpikeMod.ROOM.getZ() + 1.5 + placed % 3 * 3)
                    .setRadius(6).setColor(COLORS[placed % COLORS.length]).setBrightness(0.8f)
                    .setOcclusionEnabled(true).setInscatteringStrength(2f));
    }

    private static void say(Minecraft mc, String text) {
        SpikeMod.LOG.info("BENCH {}", text);
        mc.gui.getChat().addMessage(Component.literal(text));
    }
}
