package subvoid.mod.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.ArrayDeque;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import subvoid.mod.Subvoid;
import subvoid.mod.arms.Bullets;
import subvoid.sim.arms.Ammo;
import subvoid.sim.arms.Gun;

/**
 * The holes that bullets leave in walls, where they go in and where they come out. They are only a picture, and everyone has their own. They make
 * the finished picture darker or brighter, so they fit any light. A hole goes when its block does, and after a while.
 */
@EventBusSubscriber(modid = Subvoid.ID, value = Dist.CLIENT)
final class Holes {
    private static final ResourceLocation PICTURE = Subvoid.id("textures/entity/bullet_holes.png");
    private static final int MOST = 1024, VARIANTS = 4;
    /** In ticks: how long they stay, and how long they take to fade. */
    private static final int STAY = 20 * 60 * 15, FADE = 20 * 10;
    /** How wide the picture of one is, in blocks. Much of it is only scratches around the hole. */
    private static final double SIZE = 0.25, SMALL = 0.7, LARGE = 1.45, OUT = 1.25;
    private static final double SEEN = 64, ABOVE = 0.002;

    /** The rows of the picture. */
    private enum Kind { STONE, METAL, WOOD, SOIL, GLASS }

    /** @param x0 the part of the picture that is on the block, from 0 to 1, as are the other three */
    private record Hole(BlockPos pos, BlockState block, Direction face, Vec3 corner, Vec3 across, Vec3 down, double x0, double y0, double x1, double y1, Kind kind, int variant, long time) {}

    private static final ArrayDeque<Hole> HOLES = new ArrayDeque<>();
    private static ClientLevel world;

    private Holes() {}

    static void add(ClientLevel level, Bullets.Struck struck, Gun gun, Ammo ammo) {
        if (struck.pos() == null || struck.block() == null) return;
        double size = ammo.pellets() > 1 ? SMALL : gun.power() >= 4 || gun.damage() >= 70 ? LARGE : 1;
        add(level, struck.block(), struck.pos(), struck.face(), struck.at(), size);
        if (struck.out() != null) add(level, struck.block(), struck.pos(), struck.back(), struck.out(), size * OUT);
    }

    private static void add(ClientLevel level, BlockState block, BlockPos pos, Direction face, Vec3 at, double size) {
        Kind kind = kind(level, block, pos);
        AABB box = kind == null ? null : box(level, block, pos, face, at);
        if (box == null) return;
        RandomSource random = level.random;
        // Any of the four ways up, so that the pixels stay in line with those of the block
        Direction[] sides = {face.getAxis() == Direction.Axis.Y ? Direction.NORTH : Direction.UP, null};
        sides[1] = face.getAxis() == Direction.Axis.Y ? Direction.EAST : face.getClockWise();
        int turn = random.nextInt(4);
        Direction across = turn % 2 == 0 ? sides[0] : sides[1], down = turn % 2 == 0 ? sides[1] : sides[0];
        if (turn >= 2) across = across.getOpposite();
        // Both together have to face out of the wall
        Vec3 a = Vec3.atLowerCornerOf(across.getNormal()), d = Vec3.atLowerCornerOf(down.getNormal()), out = Vec3.atLowerCornerOf(face.getNormal());
        if (d.cross(a).dot(out) < 0) {
            down = down.getOpposite();
            d = d.reverse();
        }
        double wide = SIZE * size;
        Vec3 corner = at.add(out.scale(ABOVE)).subtract(a.scale(wide / 2)).subtract(d.scale(wide / 2));
        double x0 = 1 - part(level, block, pos, face, across.getOpposite(), box, corner.add(a.scale(wide)), wide), x1 = part(level, block, pos, face, across, box, corner, wide);
        double y0 = 1 - part(level, block, pos, face, down.getOpposite(), box, corner.add(d.scale(wide)), wide), y1 = part(level, block, pos, face, down, box, corner, wide);
        if (x0 >= x1 || y0 >= y1) return;
        if (HOLES.size() >= MOST) HOLES.removeFirst();
        HOLES.add(new Hole(pos, block, face, corner, a.scale(wide), d.scale(wide), x0, y0, x1, y1, kind, random.nextInt(VARIANTS), level.getGameTime()));
    }

    /** How much of the picture fits between its other edge and where the surface ends. */
    private static double part(ClientLevel level, BlockState block, BlockPos pos, Direction face, Direction to, AABB box, Vec3 from, double wide) {
        Direction.Axis axis = to.getAxis();
        double edge = to.getAxisDirection() == Direction.AxisDirection.POSITIVE ? box.max(axis) : box.min(axis), room = (edge - from.get(axis)) * to.getAxisDirection().getStep();
        if (room >= wide) return 1;
        // It may go on over the next block
        BlockPos next = pos.relative(to);
        if (Math.abs(edge - pos.get(axis) - Math.max(to.getAxisDirection().getStep(), 0)) < 1e-4 && block.isFaceSturdy(level, pos, face) && level.getBlockState(next).isFaceSturdy(level, next, face) && !level.getBlockState(next.relative(face)).isFaceSturdy(level, next.relative(face), face.getOpposite())) return 1;
        return Math.max(room / wide, 0);
    }

    /** The part of a block whose surface was hit. */
    private static @Nullable AABB box(ClientLevel level, BlockState block, BlockPos pos, Direction face, Vec3 at) {
        for (AABB part : block.getCollisionShape(level, pos).toAabbs()) {
            AABB box = part.move(pos);
            double side = face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? box.max(face.getAxis()) : box.min(face.getAxis());
            if (Math.abs(side - at.get(face.getAxis())) < 0.01 && box.inflate(0.01).contains(at)) return box;
        }
        return null;
    }

    /** What kind of hole a block gets, or null if it does not keep any. */
    private static @Nullable Kind kind(ClientLevel level, BlockState block, BlockPos pos) {
        SoundType sound = block.getSoundType(level, pos, null);
        if (block.is(BlockTags.LEAVES) || sound == SoundType.WOOL || sound == SoundType.POWDER_SNOW || sound == SoundType.SLIME_BLOCK) return null;
        if (sound == SoundType.GLASS) return Kind.GLASS;
        if (block.is(BlockTags.MINEABLE_WITH_SHOVEL)) return Kind.SOIL;
        int tier = Bullets.tier(block);
        if (tier >= 4 || sound == SoundType.METAL || sound == SoundType.NETHERITE_BLOCK || sound == SoundType.COPPER) return Kind.METAL;
        return tier == 3 ? Kind.STONE : Kind.WOOD;
    }

    @SubscribeEvent
    static void onTick(ClientTickEvent.Post event) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != world) HOLES.clear();
        world = level;
        if (level == null || HOLES.isEmpty()) return;
        long now = level.getGameTime();
        HOLES.removeIf(hole -> now - hole.time > STAY || level.hasChunk(SectionPos.blockToSectionCoord(hole.pos.getX()), SectionPos.blockToSectionCoord(hole.pos.getZ())) && gone(level, hole));
    }

    /** Lamps that go on and off and the like are still the same wall. */
    private static boolean gone(ClientLevel level, Hole hole) {
        BlockState now = level.getBlockState(hole.pos);
        return now != hole.block && (!now.is(hole.block.getBlock()) || !now.getCollisionShape(level, hole.pos).equals(hole.block.getCollisionShape(level, hole.pos)));
    }

    /** After all light, that of {@link Torches} too. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onLevelDrawn(RenderLevelStageEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || HOLES.isEmpty() || minecraft.level != world || SkyShaders.hole == null) return;
        Vec3 eye = event.getCamera().getPosition();
        long now = world.getGameTime();
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        for (Hole hole : HOLES) {
            Vec3 at = hole.corner.subtract(eye);
            double far = at.length();
            if (far > SEEN || at.dot(Vec3.atLowerCornerOf(hole.face.getNormal())) > 0) continue;
            float much = (float) (Math.min(1, (double) (STAY - now + hole.time) / FADE) * Math.min(1, 4 * (1 - far / SEEN)));
            corner(buffer, hole, at, hole.x0, hole.y0, much);
            corner(buffer, hole, at, hole.x0, hole.y1, much);
            corner(buffer, hole, at, hole.x1, hole.y1, much);
            corner(buffer, hole, at, hole.x1, hole.y0, much);
        }
        MeshData mesh = buffer.build();
        if (mesh == null) return;
        boolean through = WorldLight.active(world);
        if (through) RenderSystem.disableDepthTest();
        else RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.DST_COLOR, GlStateManager.DestFactor.SRC_COLOR);
        RenderSystem.enablePolygonOffset();
        RenderSystem.polygonOffset(-1, -10);
        RenderSystem.setShader(() -> SkyShaders.hole);
        RenderSystem.setShaderTexture(0, PICTURE);
        SkyShaders.hole.setSampler("Behind", through ? Shine.solidDepth() : minecraft.getTextureManager().getTexture(PICTURE).getId());
        SkyShaders.hole.safeGetUniform("Through").set(through ? 1f : 0f);
        var stack = RenderSystem.getModelViewStack();
        stack.pushMatrix().set(new Matrix4f(event.getModelViewMatrix()));
        RenderSystem.applyModelViewMatrix();
        BufferUploader.drawWithShader(mesh);
        stack.popMatrix();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.polygonOffset(0, 0);
        RenderSystem.disablePolygonOffset();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
    }

    private static void corner(BufferBuilder buffer, Hole hole, Vec3 at, double x, double y, float much) {
        Vec3 place = at.add(hole.across.scale(x)).add(hole.down.scale(y));
        buffer.addVertex((float) place.x, (float) place.y, (float) place.z).setUv((float) (hole.variant + x) / VARIANTS, (float) (hole.kind.ordinal() + y) / Kind.values().length).setColor(1, 1, 1, much);
    }
}
