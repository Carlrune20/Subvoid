package subvoid.mod.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher.CompiledSection;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher.RenderSection;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import subvoid.mod.Subvoid;
import subvoid.mod.arms.Guns;
import subvoid.sim.arms.Mod;

/**
 * The light of flashlights on guns, and of shots, which light up everything around them for a moment. What is in it is drawn once more on top of the finished picture, as bright as this light makes it, so it works
 * in places without any light. Creatures and machines get more of the game's own light instead.
 */
@EventBusSubscriber(modid = Subvoid.ID, value = Dist.CLIENT)
public final class Torches {
    /** How far the light goes, and from how far away it can be seen, in blocks. */
    private static final float REACH = 32;
    private static final double SEEN = 72;
    private static final int MOST = 4, PIXELS = 1024, SECTION = 16;
    /** Half the width of the beam, and of the picture with what is in its way, in degrees. The shader knows the first as a cosine. */
    private static final double BEAM = 25;
    private static final float PICTURE = 54, CLOSE = 0.08f;
    /** How bright it is right in front of it, in the game's levels of light, after how many blocks that is half as much, and how bright a wall right in front makes whoever holds it. */
    private static final double BRIGHT = 19, HALF = 14, BACK = 10;

    /** How long a shot is bright, in seconds, and how strong it is. */
    private static final double FLASH = 0.07;
    private static final float TORCH = 2, SHOT = 2.4f;
    private static final int MOST_SHOTS = 3, SIDE = 512, WHITE = 0xFFF7E6;

    private record Torch(Vec3 from, Vec3 way, Entity holder) {}

    /** The light of a shot. Each is drawn at least once, however slow the computer is. */
    private static final class Flash {
        private final Vec3 from;
        private final double start, strength;
        private final int color;
        private final boolean own;
        private boolean drawn;
        /** What is in its way does not change while it lasts. */
        private int shade = -1;

        private Flash(Vec3 from, double start, double strength, int color, boolean own) {
            this.from = from;
            this.start = start;
            this.strength = strength;
            this.color = color;
            this.own = own;
        }

        private double left() { return Math.clamp(1 - (Util.getNanos() / 1e9 - start) / FLASH, drawn ? 0 : 0.6, 1); }
    }

    private static final List<Flash> FLASHES = new ArrayList<>();
    private static final RenderTarget[] AROUND = new RenderTarget[MOST_SHOTS];

    private static List<Torch> torches = List.of();
    /** How much light reaches the blocks that someone asked about in this tick. */
    private static final Long2IntOpenHashMap KNOWN = new Long2IntOpenHashMap();
    private static long knownAt;
    private static final RenderTarget[] SHADES = new RenderTarget[MOST];

    private Torches() {}

    /** Someone fired a gun. @param strength 1 for a rifle @param own whether the player did, whose eyes are right behind it */
    static void flash(Vec3 from, double strength, int color, boolean own) {
        if (!WorldLight.SHOTS.get()) return;
        // The last shot of the same gun is over
        FLASHES.removeIf(flash -> flash.own && own || flash.from.distanceToSqr(from) < 1);
        if (FLASHES.size() >= MOST_SHOTS) FLASHES.removeFirst();
        FLASHES.add(new Flash(from, Util.getNanos() / 1e9, strength, color, own));
        KNOWN.clear();
    }

    /** Finds those that are on, before anything asks about them. */
    @SubscribeEvent
    static void onStart(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY) return;
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (FLASHES.removeIf(flash -> flash.drawn && flash.left() <= 0)) KNOWN.clear();
        if (level == null || minecraft.player == null) return;
        Vec3 eye = event.getCamera().getPosition();
        float part = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        List<Torch> found = new ArrayList<>();
        for (Entity entity : level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity holder) || holder.distanceToSqr(eye) > SEEN * SEEN || !Guns.lit(holder, Mod.FLASHLIGHT)) continue;
            Vec3 way = holder.getViewVector(part), eyes = holder.getEyePosition(part);
            Held.Gun held = Held.of(holder);
            Vec3 from = holder == minecraft.player && minecraft.options.getCameraType().isFirstPerson() ? Shots.held(minecraft, GunView.lamp()) : held == null ? Shots.barrel(eyes, holder.getViewYRot(part), holder.getViewXRot(part)) : held.lamp();
            // A gun that is held into a wall would light what is behind it
            if (blocked(level, eyes, from, holder)) from = eyes;
            found.add(new Torch(from, way, holder));
        }
        found.sort(Comparator.comparingDouble(torch -> torch.holder == minecraft.player ? 0 : torch.from.distanceToSqr(eye)));
        torches = List.copyOf(found.subList(0, Math.min(found.size(), MOST)));
    }

    /** Without {@link WorldLight}, which otherwise calls {@link #draw} at the right time. */
    @SubscribeEvent(priority = EventPriority.LOW)
    static void onLevelDrawn(RenderLevelStageEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || minecraft.level == null || WorldLight.active(minecraft.level)) return;
        draw(event, minecraft.getMainRenderTarget(), false);
        minecraft.getMainRenderTarget().bindWrite(true);
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        RenderSystem.enableCull();
    }

    /**
     * Adds the light to a picture of the world. Changes how things are drawn: whoever calls it has to put that back.
     *
     * @param through whether water and glass are in the picture already, and {@link Shine#solidDepth} knows what is behind them
     */
    static void draw(RenderLevelStageEvent event, RenderTarget picture, boolean through) {
        Minecraft minecraft = Minecraft.getInstance();
        if (torches.isEmpty() && FLASHES.isEmpty() || minecraft.level == null || SkyShaders.torch == null || minecraft.levelRenderer.viewArea == null) return;
        Vec3 eye = event.getCamera().getPosition();
        for (int i = 0; i < torches.size(); i++) draw(minecraft, torches.get(i), i, eye, event, picture, through);
        for (int i = 0; i < FLASHES.size(); i++) draw(minecraft, FLASHES.get(i), eye, event, picture, through);
        RenderSystem.disableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
    }

    /** Parts of the world that a light can reach. */
    private static List<RenderSection> reached(Minecraft minecraft, Vec3 from, Predicate<AABB> seen) {
        List<RenderSection> sections = new ArrayList<>();
        int around = Mth.ceil(REACH / SECTION);
        for (int x = -around; x <= around; x++) for (int y = -around; y <= around; y++) for (int z = -around; z <= around; z++) {
            RenderSection section = minecraft.levelRenderer.viewArea.getRenderSectionAt(BlockPos.containing(from).offset(x * SECTION, y * SECTION, z * SECTION));
            if (section == null || section.getCompiled() == CompiledSection.UNCOMPILED || section.getCompiled().hasNoRenderableLayers()) continue;
            AABB box = box(section);
            if (box.distanceToSqr(from) < REACH * REACH && seen.test(box)) sections.add(section);
        }
        return sections;
    }

    private static void draw(Minecraft minecraft, Flash flash, Vec3 eye, RenderLevelStageEvent event, RenderTarget picture, boolean through) {
        float strong = (float) (SHOT * flash.strength * flash.left());
        flash.drawn = true;
        if (flash.from.distanceToSqr(eye) > SEEN * SEEN) return;
        List<RenderSection> sections = reached(minecraft, flash.from, box -> true);
        if (!flash.own && flash.shade < 0) {
            flash.shade = IntStream.range(0, MOST_SHOTS).filter(i -> FLASHES.stream().noneMatch(other -> other.shade == i)).findFirst().orElse(0);
            if (AROUND[flash.shade] == null) AROUND[flash.shade] = new TextureTarget(3 * SIDE, 2 * SIDE, true, Minecraft.ON_OSX);
            RenderTarget shade = AROUND[flash.shade];
            shadow(shade);
            Matrix4f keeps = new Matrix4f().setPerspective((float) (Math.PI / 2), 1, CLOSE, REACH + 2);
            for (int axis = 0; axis < 3; axis++) for (int back = 0; back < 2; back++) {
                Vector3f way = new Vector3f();
                way.setComponent(axis, 1 - 2 * back);
                Matrix4f sees = new Matrix4f().setLookAlong(way, axis == 1 ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0));
                Frustum view = new Frustum(sees, keeps);
                view.prepare(flash.from.x, flash.from.y, flash.from.z);
                RenderSystem.viewport(axis * SIDE, back * SIDE, SIDE, SIDE);
                SkyShaders.shadow.setDefaultUniforms(VertexFormat.Mode.QUADS, sees, keeps, minecraft.getWindow());
                sections(SkyShaders.shadow, sections.stream().filter(section -> view.isVisible(box(section))).toList(), flash.from);
            }
        }
        light(minecraft, sections, flash.from, eye, flash.own ? null : AROUND[flash.shade], flash.own ? 2 : 1, flash.color, strong, event, picture, through);
    }

    private static void shadow(RenderTarget shade) {
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
        RenderSystem.disableCull();
        RenderSystem.setShaderTexture(0, InventoryMenu.BLOCK_ATLAS);
        shade.clear(Minecraft.ON_OSX);
        shade.bindWrite(true);
    }

    private static void draw(Minecraft minecraft, Torch torch, int index, Vec3 eye, RenderLevelStageEvent event, RenderTarget picture, boolean through) {
        Vector3f way = torch.way.toVector3f();
        Matrix4f sees = new Matrix4f().setLookAlong(way, Math.abs(way.y) > 0.99f ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0)), keeps = new Matrix4f().setPerspective((float) Math.toRadians(PICTURE), 1, CLOSE, REACH + 2);
        Frustum beam = new Frustum(sees, keeps);
        beam.prepare(torch.from.x, torch.from.y, torch.from.z);
        List<RenderSection> sections = reached(minecraft, torch.from, beam::isVisible);
        if (sections.isEmpty()) return;
        if (SHADES[index] == null) SHADES[index] = new TextureTarget(PIXELS, PIXELS, true, Minecraft.ON_OSX);
        RenderTarget shade = SHADES[index];
        shadow(shade);
        SkyShaders.shadow.setDefaultUniforms(VertexFormat.Mode.QUADS, sees, keeps, minecraft.getWindow());
        sections(SkyShaders.shadow, sections, torch.from);
        SkyShaders.torch.safeGetUniform("ToShade").set(new Matrix4f(keeps).mul(sees).translate(torch.from.subtract(eye).toVector3f().negate()));
        SkyShaders.torch.safeGetUniform("Ahead").set(way);
        light(minecraft, sections, torch.from, eye, shade, 0, WHITE, TORCH, event, picture, through);
    }

    /** @param kind as in the shader */
    private static void light(Minecraft minecraft, List<RenderSection> sections, Vec3 at, Vec3 eye, @Nullable RenderTarget shade, int kind, int color, float strong, RenderLevelStageEvent event, RenderTarget picture, boolean through) {
        picture.bindWrite(true);
        boolean materials = through && WorldLight.MATERIALS.get() && Surfaces.ready(minecraft);
        if (through) RenderSystem.disableDepthTest();
        else {
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
        }
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_COLOR);
        // Both sides of a leaf are the same to the game, and only the one that faces the eye is drawn
        RenderSystem.enableCull();
        RenderSystem.setShaderTexture(0, InventoryMenu.BLOCK_ATLAS);
        ShaderInstance shader = SkyShaders.torch;
        Vector3f from = at.subtract(eye).toVector3f();
        if (materials) {
            shader.setSampler("Normals", Surfaces.normals());
            shader.setSampler("Shines", Surfaces.shines());
        }
        // Where one of these is missing the shader does not look at it
        int none = minecraft.getTextureManager().getTexture(InventoryMenu.BLOCK_ATLAS).getId();
        shader.setSampler("Behind", through ? Shine.solidDepth() : none);
        shader.setSampler("Shade", shade == null ? none : shade.getDepthTextureId());
        shader.safeGetUniform("Color").set((color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f);
        shader.safeGetUniform("Strength").set(strong);
        shader.safeGetUniform("Kind").set((float) kind);
        shader.safeGetUniform("From").set(from);
        shader.safeGetUniform("Reach").set(REACH);
        shader.safeGetUniform("Materials").set(materials ? 1f : 0f);
        shader.safeGetUniform("Through").set(through ? 1f : 0f);
        shader.setDefaultUniforms(VertexFormat.Mode.QUADS, event.getModelViewMatrix(), event.getProjectionMatrix(), minecraft.getWindow());
        sections(shader, sections.stream().filter(section -> event.getFrustum().isVisible(box(section))).toList(), eye);
    }

    private static AABB box(RenderSection section) {
        BlockPos at = section.getOrigin();
        return new AABB(at.getX(), at.getY(), at.getZ(), at.getX() + SECTION, at.getY() + SECTION, at.getZ() + SECTION);
    }

    private static void sections(ShaderInstance shader, List<RenderSection> sections, Vec3 from) {
        shader.apply();
        Uniform offset = shader.CHUNK_OFFSET;
        for (RenderType layer : List.of(RenderType.solid(), RenderType.cutoutMipped(), RenderType.cutout())) for (RenderSection section : sections) {
            if (section.getCompiled().isEmpty(layer)) continue;
            BlockPos at = section.getOrigin();
            offset.set((float) (at.getX() - from.x), (float) (at.getY() - from.y), (float) (at.getZ() - from.z));
            offset.upload();
            VertexBuffer buffer = section.getBuffer(layer);
            buffer.bind();
            buffer.draw();
        }
        offset.set(0f, 0f, 0f);
        shader.clear();
        VertexBuffer.unbind();
    }

    // What is not a part of the land

    /** The light on someone, with that of all flashlights. */
    public static int brighten(Entity entity, int light) { return dark() ? light : with(light, level(entity.getBoundingBox().getCenter(), entity)); }

    /** The same for a block with a machine in it. */
    public static int brighten(BlockPos pos, int light) {
        ClientLevel level = Minecraft.getInstance().level;
        if (dark() || level == null || !RenderSystem.isOnRenderThread()) return light;
        if (level.getGameTime() != knownAt) {
            knownAt = level.getGameTime();
            KNOWN.clear();
        }
        return with(light, KNOWN.computeIfAbsent(pos.asLong(), key -> level(pos.getCenter(), null)));
    }

    private static boolean dark() { return torches.isEmpty() && FLASHES.isEmpty(); }

    private static int with(int light, int torch) { return torch <= LightTexture.block(light) ? light : LightTexture.pack(torch, LightTexture.sky(light)); }

    private static int level(Vec3 at, Entity self) {
        double most = 0;
        for (Torch torch : torches) {
            Vec3 way = at.subtract(torch.from);
            double far = way.length(), size = self == null ? 0.5 : self.getBbHeight() / 2;
            if (torch.holder == self) {
                // What the beam hits throws some of it back at whoever holds the light
                double ahead = self.level().clip(new ClipContext(torch.from, torch.from.add(torch.way.scale(REACH)), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, self)).getLocation().distanceTo(torch.from);
                most = Math.max(most, BACK / (1 + ahead / HALF));
                continue;
            }
            if (far > REACH) continue;
            // Large things are in the beam before their middle is
            double off = Math.toDegrees(Math.acos(Math.clamp(way.dot(torch.way) / Math.max(far, 1e-6), -1, 1)) - Math.atan(size / Math.max(far, 0.5)));
            double here = BRIGHT * Math.clamp((BEAM - off) / 8, 0, 1) / (1 + far / HALF) * Math.min(1, 3 * (1 - far / REACH));
            if (here > most && !blocked(torch.holder.level(), torch.from, at.subtract(way.scale(self == null ? 0.9 / Math.max(far, 0.9) : 0)), torch.holder)) most = here;
        }
        for (Flash flash : FLASHES) {
            Vec3 way = at.subtract(flash.from);
            double far = way.length(), here = BRIGHT * flash.strength / (1 + far / HALF) * Math.min(1, 3 * (1 - far / REACH));
            ClientLevel level = Minecraft.getInstance().level;
            if (here > most && level != null && !blocked(level, flash.from, at.subtract(way.scale(self == null ? 0.9 / Math.max(far, 0.9) : 0)), level.players().getFirst())) most = here;
        }
        return (int) Math.min(15, Math.round(most));
    }

    private static boolean blocked(Level level, Vec3 from, Vec3 to, Entity holder) { return level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, holder)).getType() != HitResult.Type.MISS; }
}
