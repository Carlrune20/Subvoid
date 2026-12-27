package subvoid.mod.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher.RenderSection;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.AddSectionGeometryEvent;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.event.level.ChunkEvent;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.system.MemoryUtil;
import subvoid.mod.content.CellBank;
import subvoid.mod.content.Lights;
import subvoid.mod.content.PowerCell;
import subvoid.mod.content.ScreenView;
import subvoid.sim.light.LightField;
import subvoid.sim.light.Lumens;

/**
 * Follows the lamps around the camera and gives the shaders the color and the strength of their light in every block, as two pictures with
 * three dimensions. {@code lamps.glsl} corrects with them what Minecraft makes of the light.
 */
final class LampLight {
    /** Lights that have no color of their own, such as torches. */
    private static final int USUAL = 0xFFD9A0, ENERGY = 0xFF2C38, LAPOTRON = 0x3C7CFF;
    /** The pictures use places that the game leaves alone. The shaders say the same numbers. */
    private static final int LAMPS_UNIT = 12, ROOM_UNIT = 13;
    /** The part of a frame that may go into this, at least this many nanoseconds. */
    private static final long LEAST = 1_500_000;
    private static final double SHARE = 0.08;
    /** Ticks between looks at screens, whose color can change without anything else. */
    private static final int SCREENS = 10;

    private static final LightField FIELD = new LightField();
    /** Sections to look at, the most urgent first. */
    private static final LongLinkedOpenHashSet WAITING = new LongLinkedOpenHashSet();
    /** Sections that have something that glows, and those with a screen. */
    private static final LongSet GLOWING = new LongOpenHashSet(), WITH_SCREEN = new LongOpenHashSet();
    private static final Map<BlockState, Boolean> GLOWS = new IdentityHashMap<>();
    private static final Map<BakedModel, Boolean> MODELS = new IdentityHashMap<>();
    private static final byte[] COLOR = new byte[4 * LightField.BLOCKS], AIR = new byte[4 * LightField.BLOCKS];
    private static final ByteBuffer UPLOAD = BufferUtils.createByteBuffer(4 * LightField.BLOCKS);

    private static ClientLevel world;
    private static int lamps, room;
    private static long last, screensAt;
    private static BlockPos eye = BlockPos.ZERO;
    private static float[] atEye = {1, 1, 1, 0, 0};
    private static long eyeAt;

    private LampLight() {}

    static void forgetModels() {
        GLOWS.clear();
        MODELS.clear();
    }

    @SubscribeEvent
    static void onSection(AddSectionGeometryEvent event) {
        // It is drawn again whenever a block or the light in it changed. The lamp may be in the next one, out of sight
        if (event.getLevel() != world) return;
        SectionPos at = SectionPos.of(event.getSectionOrigin());
        WAITING.addAndMoveToFirst(at.asLong());
        for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
            long near = SectionPos.asLong(at.x() + dx, at.y() + dy, at.z() + dz);
            if (near == at.asLong() || WAITING.contains(near)) continue;
            LevelChunkSection section = section(at.x() + dx, at.y() + dy, at.z() + dz);
            if (section != null && !section.hasOnlyAir() && section.maybeHas(LampLight::shines)) WAITING.add(near);
        }
    }

    /** A lamp got another color. */
    static void changed(BlockPos pos) { if (world != null) WAITING.addAndMoveToFirst(SectionPos.asLong(pos)); }

    @SubscribeEvent
    static void onChunk(ChunkEvent.Load event) {
        if (event.getLevel() != world || !(event.getChunk() instanceof LevelChunk chunk)) return;
        for (int y = chunk.getMinSection(); y < chunk.getMaxSection(); y++) WAITING.add(SectionPos.asLong(chunk.getPos().x, y, chunk.getPos().z));
    }

    @SuppressWarnings("deprecation") // Only asks whether it can shine at all
    private static boolean shines(BlockState state) { return state.hasDynamicLightEmission() || state.getLightEmission() > 0; }

    private static LevelChunkSection section(int x, int y, int z) {
        if (y < world.getMinSection() || y >= world.getMaxSection()) return null;
        LevelChunk chunk = world.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false);
        return chunk == null ? null : chunk.getSection(world.getSectionIndexFromSectionY(y));
    }

    /** Catches up with what changed around the camera. */
    static void update(ClientLevel level, Vec3 camera) {
        if (level != world) {
            world = level;
            FIELD.clear();
            WAITING.clear();
            GLOWING.clear();
            WITH_SCREEN.clear();
        }
        if (lamps == 0) {
            lamps = picture(LAMPS_UNIT, GL11.GL_RGBA8, GL11.GL_RGBA);
            room = picture(ROOM_UNIT, GL11.GL_RGBA8, GL11.GL_RGBA);
        }
        eye = BlockPos.containing(camera);
        // The lower edge is half a height below the middle, so this keeps the camera in the middle of it
        for (int[] at : FIELD.center(SectionPos.blockToSectionCoord(camera.x + 8), SectionPos.blockToSectionCoord(camera.y + 8), SectionPos.blockToSectionCoord(camera.z + 8))) WAITING.add(SectionPos.asLong(at[0], at[1], at[2]));
        if (level.getGameTime() > screensAt + SCREENS || level.getGameTime() < screensAt) {
            screensAt = level.getGameTime();
            WAITING.addAll(WITH_SCREEN);
        }
        long now = Util.getNanos(), until = now + Math.max(LEAST, (long) (Math.min(now - last, 1_000_000_000L) * SHARE));
        last = now;
        while (!WAITING.isEmpty() && Util.getNanos() < until) look(WAITING.removeFirstLong());
        if (!FIELD.changed()) return;
        until = Math.max(until, Util.getNanos() + LEAST);
        GlStateManager._pixelStore(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_ROWS, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_ALIGNMENT, 1);
        while (FIELD.changed() && Util.getNanos() < until) {
            int[] at = FIELD.next(COLOR, AIR);
            if (at == null) continue;
            send(LAMPS_UNIT, lamps, at, GL11.GL_RGBA, COLOR);
            send(ROOM_UNIT, room, at, GL11.GL_RGBA, AIR);
        }
        restoreUnit();
        GlStateManager._pixelStore(GL11.GL_UNPACK_ALIGNMENT, 4);
    }

    /** Reads one section of the world. */
    private static void look(long key) {
        int x = SectionPos.x(key), y = SectionPos.y(key), z = SectionPos.z(key);
        GLOWING.remove(key);
        WITH_SCREEN.remove(key);
        if (!FIELD.covers(x, y, z) || world.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false) == null) return;
        LevelChunkSection section = section(x, y, z);
        byte[] sky = sky(x, y, z);
        if (section == null || section.hasOnlyAir()) {
            FIELD.put(x, y, z, LightField.EMPTY, sky, List.of());
            return;
        }
        if (section.maybeHas(LampLight::glows)) GLOWING.add(key);
        boolean shining = section.maybeHas(LampLight::shines);
        short[] cells = new short[LightField.BLOCKS];
        List<LightField.Lamp> found = new ArrayList<>();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockState before = null;
        short same = 0;
        for (int by = 0; by < 16; by++) for (int bz = 0; bz < 16; bz++) for (int bx = 0; bx < 16; bx++) {
            BlockState state = section.getBlockState(bx, by, bz);
            if (state.isAir()) continue;
            pos.set((x << 4) + bx, (y << 4) + by, (z << 4) + bz);
            if (state != before) {
                before = state;
                same = cell(state, pos);
            }
            cells[LightField.index(bx, by, bz)] = same;
            if (!shining || !shines(state)) continue;
            int light = state.getLightEmission(world, pos);
            if (light > 0) found.add(new LightField.Lamp(bx, by, bz, light, color(pos, key), world.getBlockEntity(pos) instanceof Lights.Light lamp ? lamp.strength() : 1));
        }
        FIELD.put(x, y, z, cells, sky, List.copyOf(found));
    }

    /** What light does at a block, as {@link LightField#put} wants it. */
    private static short cell(BlockState state, BlockPos pos) {
        int cell = Math.min(state.getLightBlock(world, pos), LightField.WALL);
        if (state.canOcclude() && state.useShapeForLightOcclusion())
            for (Direction side : Direction.values()) if (Block.isFaceFull(state.getOcclusionShape(world, pos), side)) cell |= 1 << 4 + side.get3DDataValue();
        return (short) cell;
    }

    private static int color(BlockPos pos, long section) {
        return switch (world.getBlockEntity(pos)) {
            case Lights.Light light -> light.glow().color();
            case ScreenView.Source screen -> {
                WITH_SCREEN.add(section);
                yield screen.view().color() == 0 ? USUAL : screen.view().color() & 0xFFFFFF;
            }
            case CellBank bank -> bank.kind == PowerCell.LAPOTRON ? LAPOTRON : ENERGY;
            case null, default -> USUAL;
        };
    }

    private static byte[] sky(int x, int y, int z) {
        byte[] sky = new byte[LightField.BLOCKS];
        var light = world.getLightEngine().getLayerListener(LightLayer.SKY);
        var data = light.getDataLayerData(SectionPos.of(x, y, z));
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int by = 0; by < 16; by++) for (int bz = 0; bz < 16; bz++) for (int bx = 0; bx < 16; bx++)
            // Without data of its own it has the light of the section above, all the way down
            sky[LightField.index(bx, by, bz)] = data != null ? (byte) data.get(bx, by, bz) : by > 0 ? sky[LightField.index(bx, by - 1, bz)] : (byte) light.getLightValue(pos.set((x << 4) + bx, y << 4, (z << 4) + bz));
        return sky;
    }

    /** Whether some part of a block glows by itself. All parts that a block may show count, such as every cell of a battery. */
    static boolean glows(BlockState state) {
        return GLOWS.computeIfAbsent(state, s -> glows(Minecraft.getInstance().getBlockRenderer().getBlockModel(s), s));
    }

    /** The same for a model of a machine. */
    static boolean glows(BakedModel model) { return MODELS.computeIfAbsent(model, m -> glows(m, null)); }

    private static boolean glows(BakedModel model, @Nullable BlockState state) {
        ModelData data = ModelData.of(CellBank.SHOWN, PowerCell.Shown.EVERYTHING);
        RandomSource random = RandomSource.create(0);
        for (int side = 0; side <= 6; side++) if (glows(model.getQuads(state, side == 6 ? null : Direction.from3DDataValue(side), random, data, null))) return true;
        return false;
    }

    static boolean glows(List<BakedQuad> quads) { return quads.stream().anyMatch(quad -> quad.getVertices()[Shine.LIGHT] == Shine.OWN_LIGHT); }

    /** Parts of the world with something that glows, which the camera can see. */
    static List<RenderSection> glowing(Minecraft minecraft, Frustum view) {
        List<RenderSection> seen = new ArrayList<>();
        for (long key : GLOWING) {
            BlockPos corner = SectionPos.of(key).origin();
            if (!view.isVisible(new AABB(corner.getX(), corner.getY(), corner.getZ(), corner.getX() + 16, corner.getY() + 16, corner.getZ() + 16))) continue;
            RenderSection section = minecraft.levelRenderer.viewArea.getRenderSectionAt(corner);
            if (section != null && section.getOrigin().equals(corner)) seen.add(section);
        }
        return seen;
    }

    // The pictures

    private static int picture(int unit, int kept, int format) {
        int id = GL11.glGenTextures();
        bind(unit, id);
        for (int name : new int[] {GL11.GL_TEXTURE_WRAP_S, GL11.GL_TEXTURE_WRAP_T, GL12.GL_TEXTURE_WRAP_R}) GL11.glTexParameteri(GL12.GL_TEXTURE_3D, name, GL11.GL_REPEAT);
        for (int name : new int[] {GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_TEXTURE_MAG_FILTER}) GL11.glTexParameteri(GL12.GL_TEXTURE_3D, name, GL11.GL_LINEAR);
        ByteBuffer nothing = MemoryUtil.memCalloc(4 * LightField.WIDTH * LightField.HEIGHT * LightField.WIDTH);
        GL12.glTexImage3D(GL12.GL_TEXTURE_3D, 0, kept, LightField.WIDTH, LightField.WIDTH, LightField.HEIGHT, 0, format, GL11.GL_UNSIGNED_BYTE, nothing);
        MemoryUtil.memFree(nothing);
        restoreUnit();
        return id;
    }

    /** Its layers lie on top of each other from bottom to top. */
    private static void send(int unit, int id, int[] at, int format, byte[] what) {
        bind(unit, id);
        UPLOAD.clear().put(what).flip();
        GL12.glTexSubImage3D(GL12.GL_TEXTURE_3D, 0, 16 * at[0], 16 * at[2], 16 * at[1], 16, 16, 16, format, GL11.GL_UNSIGNED_BYTE, UPLOAD);
    }

    private static void bind(int unit, int id) {
        GL13.glActiveTexture(GL13.GL_TEXTURE0 + unit);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, id);
    }

    /** The game remembers which one is active, and does not know about these. */
    private static void restoreUnit() { GL13.glActiveTexture(GlStateManager._getActiveTexture()); }

    /** Gives a shader with {@code lamps.glsl} what it needs. */
    static void set(ShaderInstance shader, Vec3 camera) {
        bind(LAMPS_UNIT, lamps);
        bind(ROOM_UNIT, room);
        restoreUnit();
        Minecraft.getInstance().gameRenderer.lightTexture().turnOnLightLayer();
        shader.setSampler("LightMap", RenderSystem.getShaderTexture(2));
        shader.safeGetUniform("Eye").set((float) Mth.positiveModulo(camera.x, LightField.WIDTH), (float) Mth.positiveModulo(camera.y, LightField.HEIGHT), (float) Mth.positiveModulo(camera.z, LightField.WIDTH));
    }

    /** What the light at the camera does to the color of things in the player's hands. */
    static float[] tint(ClientLevel level) {
        if (level.getGameTime() != eyeAt) {
            eyeAt = level.getGameTime();
            atEye = FIELD.at(eye.getX(), eye.getY(), eye.getZ());
        }
        float even = Lumens.even(atEye[4]), usual = atEye[3] * atEye[3], lamp = even * even, sky = level.getBrightness(LightLayer.SKY, eye) / 15f * level.getSkyDarken(1) + 0.02f;
        float[] tint = new float[3];
        for (int i = 0; i < 3; i++) tint[i] = (sky + lamp * atEye[i]) / (sky + usual);
        return tint;
    }
}
