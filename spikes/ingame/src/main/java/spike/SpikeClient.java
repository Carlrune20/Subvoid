package spike;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.light.data.PointLightData;
import foundry.veil.api.client.render.light.data.SpotLightData;
import foundry.veil.api.client.render.light.renderer.LightRenderHandle;
import java.io.File;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.AddSectionGeometryEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

@EventBusSubscriber(modid = SpikeMod.ID, value = Dist.CLIENT)
public final class SpikeClient {
    private static final String SHOTS = System.getProperty("spike.shots", "");
    private static final String[] NAMES = {"dark", "flashlight", "all-lights", "wires-close"};
    private static Wires[] drawn = {Wires.NONE, Wires.NONE};
    private static LightRenderHandle<SpotLightData> flashlight;
    private static List<LightRenderHandle<PointLightData>> lamps = List.of();
    private static int ticks, frames, stage = -1;
    private static long stageStart;

    @SubscribeEvent
    static void onSection(AddSectionGeometryEvent event) {
        BlockPos origin = event.getSectionOrigin();
        if (!event.getLevel().hasChunk(origin.getX() >> 4, origin.getZ() >> 4)) return;
        List<Wires.Segment> segments = event.getLevel().getChunkAt(origin).getData(SpikeMod.WIRES).inSection(origin.getY() >> 4);
        if (segments.isEmpty()) return;
        var atlas = Minecraft.getInstance().getTextureAtlas(net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS);
        TextureAtlasSprite red = atlas.apply(ResourceLocation.withDefaultNamespace("block/red_concrete"));
        TextureAtlasSprite black = atlas.apply(ResourceLocation.withDefaultNamespace("block/black_concrete"));
        event.addRenderer(context -> {
            VertexConsumer buffer = context.getOrCreateChunkBuffer(RenderType.solid());
            for (Wires.Segment s : segments)
                box(buffer, context.getPoseStack().last(), s, s.red() ? red : black,
                        cell -> LevelRenderer.getLightColor(context.getRegion(), origin.offset(cell)));
        });
    }

    private static void box(VertexConsumer buffer, PoseStack.Pose pose, Wires.Segment s, TextureAtlasSprite sprite,
            java.util.function.ToIntFunction<BlockPos> light) {
        int[] lo = {s.x0(), s.y0(), s.z0()}, hi = {s.x1(), s.y1(), s.z1()};
        int run = hi[0] - lo[0] > 1 ? 0 : hi[1] - lo[1] > 1 ? 1 : 2;
        // One piece per block, so each picks up its own light level and the texture never stretches.
        for (int start = lo[run]; start < hi[run]; ) {
            int end = Math.min((start / 8 + 1) * 8, hi[run]);
            int[] a = lo.clone(), b = hi.clone();
            a[run] = start;
            b[run] = end;
            int packed = light.applyAsInt(new BlockPos(a[0] / 8, a[1] / 8, a[2] / 8));
            for (Direction side : Direction.values()) {
                int axis = side.getAxis().ordinal();
                boolean positive = side.getAxisDirection() == Direction.AxisDirection.POSITIVE;
                int u = (axis + 1) % 3, v = (axis + 2) % 3;
                float shade = side == Direction.UP ? 1 : side == Direction.DOWN ? 0.5f : side.getAxis() == Direction.Axis.Z ? 0.8f : 0.6f;
                for (int i = 0; i < 4; i++) {
                    int corner = positive ? i : 3 - i;
                    float[] p = new float[3];
                    boolean uHigh = corner == 1 || corner == 2, vHigh = corner >= 2;
                    p[axis] = (positive ? b : a)[axis] / 8f;
                    p[u] = (uHigh ? b : a)[u] / 8f;
                    p[v] = (vHigh ? b : a)[v] / 8f;
                    buffer.addVertex(pose, p[0], p[1], p[2]).setColor(shade, shade, shade, 1)
                            .setUv(sprite.getU(uHigh ? (b[u] - a[u]) / 8f : 0), sprite.getV(vHigh ? (b[v] - a[v]) / 8f : 0))
                            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(packed)
                            .setNormal(pose, side.getStepX(), side.getStepY(), side.getStepZ());
                }
            }
            start = end;
        }
    }

    @SubscribeEvent
    static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            if (mc.screen instanceof TitleScreen && ++ticks == 20) openWorld(mc);
            return;
        }
        for (int chunk = 0; chunk < 2; chunk++) {
            Wires now = mc.level.getChunk(chunk, 0).getData(SpikeMod.WIRES);
            if (now != drawn[chunk]) {
                drawn[chunk] = now;
                mc.levelRenderer.setSectionDirty(chunk, SpikeMod.ROOM.getY() >> 4, 0);
                SpikeMod.LOG.info("SPIKE client received {} segments in chunk {}", now.segments().size(), chunk);
            }
        }
        if (!(mc.hasSingleplayerServer() && mc.getSingleplayerServer().getWorldData().getLevelName().equals(SpikeMod.WORLD))) return;
        if (SHOTS.isEmpty()) {
            Benchmark.tick(mc);
            return;
        }
        if (mc.screen instanceof PauseScreen) mc.setScreen(null);
        if (stage < 0 && ++ticks > 160) next(mc);
    }

    private static void openWorld(Minecraft mc) {
        if (!SHOTS.isEmpty()) {
            mc.options.pauseOnLostFocus = false;
            mc.options.renderDistance().set(4);
            mc.options.hideGui = true;
        }
        if (mc.getLevelSource().levelExists(SpikeMod.WORLD)) {
            mc.createWorldOpenFlows().openWorld(SpikeMod.WORLD, () -> SpikeMod.LOG.error("SPIKE world did not open"));
            return;
        }
        var settings = new LevelSettings(SpikeMod.WORLD, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows().createFreshLevel(SpikeMod.WORLD, settings, new WorldOptions(1, false, false),
                access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                mc.screen);
    }

    static void flashlightOn() {
        flashlight = VeilRenderSystem.renderer().getLightRenderer().addLight(new SpotLightData()
                .setSize((float) Math.toRadians(27)).setAngle((float) Math.toRadians(14)).setDistance(26).setColor(1f, 0.95f, 0.82f)
                .setBrightness(2.2f).setOcclusionEnabled(true).setInscatteringStrength(6f));
    }

    private static void next(Minecraft mc) {
        stage++;
        frames = 0;
        stageStart = System.nanoTime();
        if (stage == 1) flashlightOn();
        if (stage == 2) {
            int[][] spots = {{1, 0xFF2A1A}, {9, 0x35C8FF}, {18, 0xFFB060}};
            lamps = java.util.Arrays.stream(spots).map(s -> VeilRenderSystem.renderer().getLightRenderer().addLight(new PointLightData()
                    .setPosition(SpikeMod.ROOM.getX() + s[0] + 0.5, SpikeMod.ROOM.getY() + 4.2, SpikeMod.ROOM.getZ() + 4.5)
                    .setRadius(8).setColor(s[1]).setBrightness(1.6f).setOcclusionEnabled(true).setInscatteringStrength(4f))).toList();
        }
        if (stage == 2) {
            SpotLightData ceiling = new SpotLightData().setSize(0.5f).setAngle(0.2f).setDistance(9).setColor(0xBFE6FF)
                    .setBrightness(3f).setOcclusionEnabled(true).setInscatteringStrength(12f);
            ceiling.getPositionMutable().set(SpikeMod.ROOM.getX() + 13.5, SpikeMod.ROOM.getY() + 4.9, SpikeMod.ROOM.getZ() + 6.5);
            ceiling.getOrientationMutable().rotationX((float) -Math.PI / 2);
            VeilRenderSystem.renderer().getLightRenderer().addLight(ceiling);
        }
        if (stage == 3) mc.player.moveTo(SpikeMod.ROOM.getX() + 11.5, SpikeMod.ROOM.getY(), SpikeMod.ROOM.getZ() + 2.5, 145, -30);
        if (stage == NAMES.length) {
            lamps.forEach(LightRenderHandle::free);
            mc.stop();
        }
    }

    @SubscribeEvent
    static void onFrame(RenderFrameEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (flashlight == null || mc.player == null) return;
        // Held at the right hip, so shadows separate from the objects that cast them.
        var camera = mc.gameRenderer.getMainCamera();
        SpotLightData light = flashlight.getLightData();
        light.setTo(camera);
        var left = camera.getLeftVector();
        light.getPositionMutable().add(left.x() * -0.45, -0.35, left.z() * -0.45);
    }

    @SubscribeEvent
    static void afterFrame(RenderFrameEvent.Post event) {
        Benchmark.frame();
        if (stage < 0 || stage >= NAMES.length) return;
        // The shadow grid fills in over many frames, so let it settle before the picture.
        if (++frames < 50) return;
        Minecraft mc = Minecraft.getInstance();
        String name = (ModList.get().isLoaded("sodium") ? "sodium-" : "vanilla-") + NAMES[stage] + ".png";
        Screenshot.grab(new File(SHOTS), name, mc.getMainRenderTarget(), message -> {});
        SpikeMod.LOG.info("SPIKE {}: {} ms per frame", name, (System.nanoTime() - stageStart) / 1_000_000 / frames);
        next(mc);
    }
}
