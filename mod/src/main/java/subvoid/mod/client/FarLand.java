package subvoid.mod.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher.CompiledSection;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher.RenderSection;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.CustomizeGuiOverlayEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL30;
import org.slf4j.Logger;
import subvoid.mod.far.FarNet;
import subvoid.sim.far.FarKey;
import subvoid.sim.far.FarMesh;
import subvoid.sim.far.FarTile;
import subvoid.sim.far.FarView;
import subvoid.sim.sky.SkyPart;

/** Draws land beyond the chunks that the game has, from squares that the server sends. {@code docs/far-land.md} explains it. */
public final class FarLand {
    private static final Logger LOG = LogUtils.getLogger();
    /** What the game uses for the world, and what the far land needs. Its depth is so much finer because it does not start right at the eyes. */
    private static final float NEAR = GameRenderer.PROJECTION_Z_NEAR, FAR_NEAR = 4;
    /** Cells between the camera and the next rougher level, at a detail of 100 percent. */
    private static final double DETAIL = 128;
    /** Squares that the server is asked for at once. */
    private static final int ASKED = 24;
    /** Ticks after which a square is asked for again, and after which one that is out of sight goes. */
    private static final int AGAIN = 600, OUT = 300;
    /** The texture that the shaders of the light find the depth in. The game leaves it alone. */
    private static final int DEPTH_UNIT = 15;
    /** Chunks along the side of the picture of what the game draws itself. */
    private static final int CHUNKS = 128;
    private static final long LOOK_EVERY = 50;
    /** Places along the side of a chunk where it looks at the ground. */
    private static final int PLACES = 4;

    /** One square. It has no buffer if there is nothing in it. */
    private static final class Square {
        VertexBuffer buffer;
        boolean there;
        int low, high, sides, making;
        long needed, asked;

        void free() { if (buffer != null) buffer.close(); }
    }

    private record Mesh(MeshData data, ByteBufferBuilder memory, int low, int high, int sides) {}

    private static final Map<FarKey, Square> SQUARES = new HashMap<>();
    private static final ByteBuffer READY = BufferUtils.createByteBuffer(CHUNKS * CHUNKS);
    private static ClientLevel world;
    private static RenderTarget target;
    private static int ready;
    private static long lookedAt;
    /** The chunk in the first corner of that picture. */
    private static int readyX, readyZ;
    private static final Matrix4f FROM_SCREEN = new Matrix4f();
    /** Whether it is in the picture of the world now. */
    private static boolean drawn;

    private FarLand() {}

    /** Blocks to the end of the land, or 0 without any. */
    static int reach() { return WorldLight.FAR_LAND.get() ? WorldLight.FAR_DISTANCE.get() * 16 : 0; }

    /** Whether there is land to see behind the chunks that the game has. */
    static boolean active(ClientLevel level) { return level != null && level == world && reach() > 0 && SkyShaders.far != null && SQUARES.values().stream().anyMatch(square -> square.buffer != null); }

    // Squares

    static void listen() { FarNet.listener = FarLand::arrived; }

    private static void clear() {
        SQUARES.values().forEach(Square::free);
        SQUARES.clear();
        world = null;
    }

    /** Colors come from textures, so everything is made again. */
    static void forget() {
        FarColors.forget();
        List<FarKey> gone = List.copyOf(SQUARES.keySet());
        ClientLevel level = world;
        clear();
        if (level != null) for (int i = 0; i < gone.size(); i += FarNet.MOST) PacketDistributor.sendToServer(new FarNet.Ask(List.of(), gone.subList(i, Math.min(i + FarNet.MOST, gone.size()))));
    }

    @SubscribeEvent
    static void onLeave(ClientPlayerNetworkEvent.LoggingOut event) { clear(); }

    @SubscribeEvent
    static void onTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level != world) clear();
        if (level == null || minecraft.player == null || reach() == 0) {
            if (!SQUARES.isEmpty()) forget();
            return;
        }
        world = level;
        long now = level.getGameTime();
        List<FarKey> wanted = new ArrayList<>(), gone = new ArrayList<>();
        int[] waiting = {0};
        Vec3 eye = minecraft.player.getEyePosition();
        view(eye).wanted(key -> {
            Square square = SQUARES.computeIfAbsent(key, k -> new Square());
            square.needed = now;
            if (square.there) return;
            if (square.asked > 0 && now < square.asked + AGAIN) waiting[0]++;
            else wanted.add(key);
        });
        SQUARES.entrySet().removeIf(entry -> {
            if (now < entry.getValue().needed + OUT || gone.size() == FarNet.MOST) return false;
            entry.getValue().free();
            gone.add(entry.getKey());
            return true;
        });
        // The land behind everything comes first, then what is closest
        wanted.sort(Comparator.comparingInt((FarKey key) -> key.level() < FarKey.ROUGHEST ? 1 : 0).thenComparingDouble(key -> key.away(eye.x, eye.z)));
        List<FarKey> first = wanted.subList(0, Math.clamp(ASKED - waiting[0], 0, wanted.size()));
        for (FarKey key : first) SQUARES.get(key).asked = Math.max(now, 1);
        if (!first.isEmpty() || !gone.isEmpty()) PacketDistributor.sendToServer(new FarNet.Ask(List.copyOf(first), gone));
    }

    /** Whether every square that the player needs is there. */
    public static boolean whole() {
        if (reach() == 0) return true;
        boolean[] whole = {world != null};
        if (whole[0]) view(Minecraft.getInstance().player.getEyePosition()).wanted(key -> whole[0] &= SQUARES.containsKey(key) && SQUARES.get(key).there);
        return whole[0];
    }

    /** For the list that F3 shows. */
    public static String describe() {
        long sides = SQUARES.values().stream().mapToLong(square -> square.sides).sum();
        return "Far land: " + SQUARES.values().stream().filter(square -> square.there).count() + "/" + SQUARES.size() + " squares, " + sides / 1000 + "k sides, " + sides * 4 * DefaultVertexFormat.POSITION_COLOR_NORMAL.getVertexSize() / 1_000_000 + " MB";
    }

    @SubscribeEvent
    static void onDebugText(CustomizeGuiOverlayEvent.DebugText event) { if (world != null && Minecraft.getInstance().getDebugOverlay().showDebugScreen()) event.getLeft().add(describe()); }

    private static FarView view(Vec3 eye) { return new FarView(eye.x, eye.z, reach(), DETAIL * WorldLight.FAR_DETAIL.get() / 100); }

    private static void arrived(FarNet.Tile tile) {
        Square square = SQUARES.get(tile.key());
        ClientLevel level = Minecraft.getInstance().level;
        if (square == null || level == null) return;
        int turn = ++square.making;
        FarMesh.Colors colors = FarColors.of(level, tile.states(), tile.biomes());
        CompletableFuture.supplyAsync(() -> mesh(tile, colors), Util.backgroundExecutor()).whenCompleteAsync((mesh, problem) -> {
            if (problem != null) {
                LOG.warn("Could not draw far land at {}", tile.key(), problem);
                return;
            }
            // Another one may have come since, or nobody needs it any more
            boolean still = SQUARES.get(tile.key()) == square && square.making == turn;
            if (still) {
                square.free();
                square.buffer = null;
                square.there = true;
                square.low = mesh.low;
                square.high = mesh.high;
                square.sides = mesh.sides;
                if (mesh.data != null) {
                    square.buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
                    square.buffer.bind();
                    square.buffer.upload(mesh.data);
                    VertexBuffer.unbind();
                }
            } else if (mesh.data != null) mesh.data.close();
            mesh.memory.close();
        }, Minecraft.getInstance());
    }

    private static Mesh mesh(FarNet.Tile tile, FarMesh.Colors colors) {
        FarTile cells;
        try {
            cells = FarTile.read(new DataInputStream(new ByteArrayInputStream(tile.cells())));
        } catch (IOException e) {
            throw new IllegalArgumentException(e);
        }
        ByteBufferBuilder memory = new ByteBufferBuilder(1 << 18);
        BufferBuilder builder = new BufferBuilder(memory, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_NORMAL);
        int[] heights = {Integer.MAX_VALUE, Integer.MIN_VALUE, 0};
        FarMesh.build(cells, tile.key().cell(), colors, (side, a0, a1, b0, b1, c, color, light) -> {
            // The highest bit stays, and the ones below it say how bright lamps make it
            int all = color & 0x80FFFFFF | light << 24;
            boolean flat = side == FarMesh.Side.UP || side == FarMesh.Side.DOWN;
            heights[0] = Math.min(heights[0], flat ? c : b0);
            heights[1] = Math.max(heights[1], flat ? c : b1);
            heights[2]++;
            for (int i = 0; i < 4; i++) {
                int a = i == 0 || i == 3 ? a0 : a1, b = i < 2 ? b0 : b1;
                switch (side) {
                    case UP -> builder.addVertex(a, c, b).setColor(all).setNormal(0, 1, 0);
                    case DOWN -> builder.addVertex(a, c, b).setColor(all).setNormal(0, -1, 0);
                    case NORTH -> builder.addVertex(a, b, c).setColor(all).setNormal(0, 0, -1);
                    case SOUTH -> builder.addVertex(a, b, c).setColor(all).setNormal(0, 0, 1);
                    case WEST -> builder.addVertex(c, b, a).setColor(all).setNormal(-1, 0, 0);
                    case EAST -> builder.addVertex(c, b, a).setColor(all).setNormal(1, 0, 0);
                }
            }
        });
        return new Mesh(builder.build(), memory, heights[0], heights[1], heights[2]);
    }

    // Drawing

    @SubscribeEvent
    static void onSkyDrawn(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY) return;
        drawn = false;
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (!active(level) || !SkyView.clearView(event.getCamera())) return;
        Vec3 eye = event.getCamera().getPosition();
        look(minecraft, level, eye);
        RenderTarget main = minecraft.getMainRenderTarget();
        if (target == null || target.width != main.width || target.height != main.height) {
            target = Shine.fitted(target, main.width, main.height, true);
            target.setFilterMode(GL11.GL_NEAREST);
        }

        // The same view as that of the world, but it reaches further
        float far = reach() * 1.5f + 1000, usual = minecraft.gameRenderer.getDepthFar();
        float a = -(usual + NEAR) / (usual - NEAR), b = -2 * usual * NEAR / (usual - NEAR), farA = -(far + FAR_NEAR) / (far - FAR_NEAR), farB = -2 * far * FAR_NEAR / (far - FAR_NEAR);
        Matrix4f view = event.getModelViewMatrix(), projection = deeper(event.getProjectionMatrix(), a, farA, farB / b);
        FROM_SCREEN.set(projection).mul(view).invert();
        Frustum frustum = new Frustum(view, projection);
        frustum.prepare(eye.x, eye.y, eye.z);

        target.setClearColor(0, 0, 0, 0);
        target.clear(Minecraft.ON_OSX);
        target.bindWrite(true);
        RenderSystem.disableBlend();
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.depthMask(true);
        RenderSystem.disableCull();
        ShaderInstance shader = SkyShaders.far;
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        SkyShaders.set(shader, SkyView.OVERWORLD.values(level, partialTick));
        minecraft.gameRenderer.lightTexture().turnOnLightLayer();
        shader.setSampler("LightMap", RenderSystem.getShaderTexture(2));
        shader.setSampler("Ready", ready);
        shader.safeGetUniform("ReadyFrom").set((float) (eye.x - 16.0 * readyX), (float) (eye.z - 16.0 * readyZ));
        Mirror.setSky(shader);
        shader.safeGetUniform("Mirrors").set(WorldLight.active(level) && Mirror.on() ? 1f : 0f);
        shader.safeGetUniform("Lit").set(WorldLight.active(level) ? 1f : 0f);
        shader.safeGetUniform("FarReach").set((float) reach());
        shader.safeGetUniform("SunDirection").set(SkyView.sun(level, partialTick));
        shader.setDefaultUniforms(VertexFormat.Mode.QUADS, view, projection, minecraft.getWindow());
        shader.apply();
        view(eye).drawn(key -> SQUARES.containsKey(key) && SQUARES.get(key).there, key -> {
            Square square = SQUARES.get(key);
            if (square.buffer == null || !frustum.isVisible(new AABB(key.blockX(), square.low, key.blockZ(), key.blockX() + key.wide(), square.high, key.blockZ() + key.wide())) || ready(key)) return;
            shader.CHUNK_OFFSET.set((float) (key.blockX() - eye.x), (float) -eye.y, (float) (key.blockZ() - eye.z));
            shader.CHUNK_OFFSET.upload();
            square.buffer.bind();
            square.buffer.draw();
        });
        shader.CHUNK_OFFSET.set(0f, 0f, 0f);
        shader.clear();
        VertexBuffer.unbind();

        ShaderInstance copy = SkyShaders.farCopy;
        copy.setSampler("Color", target.getColorTextureId());
        copy.setSampler("Distance", target.getDepthTextureId());
        copy.safeGetUniform("Planes").set(farA, farB, a, b);
        copy.safeGetUniform("End").set(usual);
        RenderSystem.depthFunc(GL11.GL_ALWAYS);
        WorldLight.draw(copy, main);
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.enableCull();
        main.bindWrite(true);
        drawn = true;
    }

    /** Changes the depth that a projection gives, and nothing else. Its third row becomes that of another near and far plane, whatever else is in it. */
    private static Matrix4f deeper(Matrix4f projection, float a, float farA, float more) {
        Matrix4f deeper = new Matrix4f(projection);
        for (int column = 0; column < 4; column++) deeper.setRowColumn(2, column, more * (projection.getRowColumn(2, column) + a * projection.getRowColumn(3, column)) - farA * projection.getRowColumn(3, column));
        return deeper;
    }

    /** Gives a shader with {@code far.glsl} what it needs. */
    static void set(ShaderInstance shader) {
        shader.safeGetUniform("FarReach").set(drawn ? (float) reach() : 0f);
        if (!drawn) return;
        GL13.glActiveTexture(GL13.GL_TEXTURE0 + DEPTH_UNIT);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, target.getDepthTextureId());
        GL13.glActiveTexture(GlStateManager._getActiveTexture());
        shader.safeGetUniform("FromFarScreen").set(FROM_SCREEN);
    }

    /** Whether the game draws everything in a square itself. */
    private static boolean ready(FarKey key) {
        int wide = key.wide() / 16, left = key.blockX() / 16 - readyX, back = key.blockZ() / 16 - readyZ;
        if (left < 0 || back < 0 || left + wide > CHUNKS || back + wide > CHUNKS) return false;
        for (int z = back; z < back + wide; z++) for (int x = left; x < left + wide; x++) if (READY.get(z * CHUNKS + x) == 0) return false;
        return true;
    }

    /** Finds out which chunks the game draws itself. */
    private static void look(Minecraft minecraft, ClientLevel level, Vec3 eye) {
        long now = Util.getMillis();
        if (ready != 0 && now < lookedAt + LOOK_EVERY) return;
        lookedAt = now;
        int middleX = SectionPos.blockToSectionCoord(eye.x), middleZ = SectionPos.blockToSectionCoord(eye.z), radius = Math.min(minecraft.options.getEffectiveRenderDistance() + 2, CHUNKS / 2 - 1);
        readyX = middleX - CHUNKS / 2;
        readyZ = middleZ - CHUNKS / 2;
        for (int i = 0; i < READY.capacity(); i++) READY.put(i, (byte) 0);
        Set<BlockPos> missing = new HashSet<>();
        for (RenderSection section : minecraft.levelRenderer.visibleSections) if (section.getCompiled() == CompiledSection.UNCOMPILED) missing.add(section.getOrigin().immutable());
        for (int x = middleX - radius; x <= middleX + radius; x++) for (int z = middleZ - radius; z <= middleZ + radius; z++) if (drawsItself(minecraft, level, x, z, missing)) READY.put((z - readyZ) * CHUNKS + x - readyX, (byte) -1);
        boolean fresh = ready == 0;
        if (fresh) ready = GL11.glGenTextures();
        RenderSystem.bindTexture(ready);
        GlStateManager._pixelStore(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_ROWS, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_ALIGNMENT, 1);
        if (fresh) {
            for (int name : new int[] {GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_TEXTURE_MAG_FILTER}) GL11.glTexParameteri(GL11.GL_TEXTURE_2D, name, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, 0);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_R8, CHUNKS, CHUNKS, 0, GL11.GL_RED, GL11.GL_UNSIGNED_BYTE, READY);
        } else GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, CHUNKS, CHUNKS, GL11.GL_RED, GL11.GL_UNSIGNED_BYTE, READY);
        GlStateManager._pixelStore(GL11.GL_UNPACK_ALIGNMENT, 4);
        RenderSystem.bindTexture(0);
    }

    /**
     * The game makes a part of a chunk ready to draw only when someone looks at it, so its ground may be missing for a while after it came. Parts that are out of view or behind others never get ready,
     * and don't matter as long as some of the ground is.
     * @param missing the parts that belong on the screen and are not ready
     */
    private static boolean drawsItself(Minecraft minecraft, ClientLevel level, int chunkX, int chunkZ, Set<BlockPos> missing) {
        LevelChunk chunk = level.getChunkSource().getChunk(chunkX, chunkZ, ChunkStatus.FULL, false);
        if (chunk == null) return false;
        var area = minecraft.levelRenderer.viewArea;
        // Other mods that draw the world have their own way
        if (area == null) return true;
        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE, step = 16 / PLACES;
        for (int x = step / 2; x < 16; x += step) for (int z = step / 2; z < 16; z += step) {
            int y = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
            // Nothing at all is there
            if (y < level.getMinBuildHeight()) continue;
            low = Math.min(low, y);
            high = Math.max(high, y);
        }
        if (high == Integer.MIN_VALUE) return true;
        boolean some = false;
        for (int y = SectionPos.blockToSectionCoord(low); y <= SectionPos.blockToSectionCoord(high); y++) {
            BlockPos corner = new BlockPos(16 * chunkX, 16 * y, 16 * chunkZ);
            if (missing.contains(corner)) return false;
            RenderSection section = area.getRenderSectionAt(corner);
            some |= section == null || section.getCompiled() != CompiledSection.UNCOMPILED;
        }
        return some;
    }
}
