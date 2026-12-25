package subvoid.mod.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import subvoid.mod.Subvoid;

/** Thicker air in the biomes of the tag {@code subvoid:misty}. It comes and goes over some minutes, and grows slowly on the way into the biome. */
final class Mist {
    private static final TagKey<Biome> MISTY = TagKey.create(Registries.BIOME, Subvoid.id("misty"));
    private static final int AROUND = 32, EVERY = 10;
    private static final float SLOW = 0.03f, THINNEST = 0.12f, THICKEST = 0.55f;
    private static final double TURN = 9600;

    private static float goal, last, now;

    private Mist() {}

    /** How much is added to the fog of the sky, from 0 to 1. */
    static float amount(float partialTick) { return Mth.lerp(partialTick, last, now); }

    @SubscribeEvent
    static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            goal = last = now = 0;
            return;
        }
        if (mc.isPaused()) return;
        if (mc.level.getGameTime() % EVERY == 0) {
            BlockPos at = mc.gameRenderer.getMainCamera().getBlockPosition();
            int misty = 0;
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) if (mc.level.getBiome(at.offset(x * AROUND, 0, z * AROUND)).is(MISTY)) misty++;
            goal = misty / 9f * Mth.lerp((float) (0.5 + 0.5 * Math.sin(mc.level.getGameTime() * 2 * Math.PI / TURN)), THINNEST, THICKEST);
        }
        last = now;
        now += (goal - now) * SLOW;
    }
}
