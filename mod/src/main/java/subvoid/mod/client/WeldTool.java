/*
 * Adapted from SuperGlueSelectionHandler in Create, https://github.com/Creators-of-Create/Create
 * at commit c09e7a396d1a979ccd8637fd85551fa54132c33a, src/main/java/com/simibubi/create/content/contraptions/glue
 * Copyright (c) The Create Team / The Creators of Create. MIT licence, see licenses/Create.md.
 */
package subvoid.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import subvoid.api.BlockKey;
import subvoid.api.Side;
import subvoid.blueprint.Area;
import subvoid.blueprint.Welded;
import subvoid.mod.Convert;
import subvoid.mod.Subvoid;
import subvoid.mod.content.Content;
import subvoid.mod.content.WeldInput;
import subvoid.mod.content.WelderItem;
import subvoid.mod.wiring.Welds;

/** What the player sees and does with the welding tool in the main hand. */
@EventBusSubscriber(modid = Subvoid.ID, value = Dist.CLIENT)
final class WeldTool {
    private static final int PASSIVE = 0xA8672A, HIGHLIGHT = 0xFF9A2E, FAIL = 0xE0483A, DONE = 0xFFE0A8;
    /** How far around the player welds are shown, sideways and up. */
    private static final int SIGHT = 32, SIGHT_UP = 16;
    private static final int DONE_TICKS = 40;

    private static @Nullable BlockPos first, hovered;
    /** The blocks that a click would weld. */
    private static Set<BlockKey> group = Set.of();
    private static Set<Line> outline = Set.of();
    private static List<Area> nearby = List.of();
    /** The weld that the player looks at. */
    private static @Nullable Area selected;
    private static boolean valid;
    private static int done;

    /** One edge of a block. The axis is 0, 1 or 2 for x, y or z. */
    private record Line(BlockKey from, int axis) {}

    private record FaceLine(Line line, Side face) {}

    private WeldTool() {}

    @SubscribeEvent
    static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null || !player.getMainHandItem().is(Content.WELDER)) {
            if (first != null && player != null) say(player, "abort", 0xFFFFFF);
            clear();
            done = 0;
            nearby = List.of();
            return;
        }
        if (done > 0 && --done == 0) outline = Set.of();
        look(player, level);

        BlockPos target = mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK ? hit.getBlockPos() : null;
        if (first == null || target == null) {
            hovered = target;
            return;
        }
        if (!Welded.inReach(Convert.key(first), Convert.key(target))) {
            hovered = null;
            say(player, "too_far", FAIL);
            return;
        }
        if (!target.equals(hovered)) {
            hovered = target;
            group = Welded.joined(Convert.key(first), Convert.key(target), Welds.blocks(level));
            outline = outline(group);
        }
        // A single block has nothing to be welded to.
        if (target.equals(first) && group.size() < 2) return;
        boolean reached = group.contains(Convert.key(target)), cancel = player.isShiftKeyDown();
        valid = reached && !cancel;
        say(player, !reached ? "cannot_reach" : cancel ? "click_to_discard" : "click_to_confirm", valid ? HIGHLIGHT : FAIL);
    }

    /** Finds the welds around the player, and the one they look at. */
    private static void look(LocalPlayer player, ClientLevel level) {
        AABB sight = player.getBoundingBox().inflate(SIGHT, SIGHT_UP, SIGHT);
        nearby = ChunkPos.rangeClosed(player.chunkPosition(), SIGHT / 16).filter(at -> level.hasChunk(at.x, at.z)).flatMap(at -> Welds.in(level.getChunk(at.x, at.z)).stream())
                .distinct().filter(weld -> box(weld).intersects(sight)).toList();
        selected = null;
        if (first != null) return;
        Vec3 eye = player.getEyePosition(), end = eye.add(player.getLookAngle().scale(player.blockInteractionRange() + 1));
        double best = Double.MAX_VALUE;
        for (Area weld : nearby) {
            double distance = box(weld).clip(eye, end).map(eye::distanceToSqr).orElse(Double.MAX_VALUE);
            if (distance >= best) continue;
            best = distance;
            selected = weld;
        }
    }

    @SubscribeEvent
    static void onClick(InputEvent.InteractionKeyMappingTriggered event) {
        if ((event.isAttack() || event.isUseItem()) && click(event.isAttack())) event.setCanceled(true);
    }

    /** Whether the click was for the tool. */
    private static boolean click(boolean attack) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || !player.getMainHandItem().is(Content.WELDER) || !player.mayBuild()) return false;
        if (attack) {
            if (selected == null) return false;
            PacketDistributor.sendToServer(new WeldInput(true, Convert.pos(selected.min()), Convert.pos(selected.max())));
            selected = null;
            done = 0;
            return true;
        }
        // Held on a locked container, it cuts
        if (first == null && mc.hitResult instanceof BlockHitResult hit && WelderItem.cuts(mc.level, hit.getBlockPos())) return false;
        if (player.isShiftKeyDown()) {
            if (first == null) return false;
            clear();
            say(player, "abort", 0xFFFFFF);
            return true;
        }
        if (hovered == null) return false;
        if (first == null || hovered.equals(first)) {
            first = hovered;
            hovered = null;
            done = 0;
            outline = Set.of();
            say(player, "first_pos", 0xFFFFFF);
            spark(mc.level, player, first, 0.85f);
        } else if (valid) {
            PacketDistributor.sendToServer(new WeldInput(false, first, hovered));
            spark(mc.level, player, hovered, 0.95f);
            Set<Line> welded = outline;
            clear();
            outline = welded;
            done = DONE_TICKS;
            say(player, "success", 0xFFFFFF);
        }
        return true;
    }

    private static void clear() {
        first = null;
        hovered = null;
        selected = null;
        valid = false;
        group = Set.of();
        if (done == 0) outline = Set.of();
    }

    private static void say(LocalPlayer player, String key, int color) { player.displayClientMessage(Component.translatable("subvoid.weld." + key).withColor(color), true); }

    private static void spark(ClientLevel level, LocalPlayer player, BlockPos at, float pitch) {
        level.playSound(player, at, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.2f, 1 + pitch);
        for (int i = 0; i < 20; i++) level.addParticle(ParticleTypes.ELECTRIC_SPARK, at.getX() + player.getRandom().nextDouble() * 1.2 - 0.1,
                at.getY() + player.getRandom().nextDouble() * 1.2 - 0.1, at.getZ() + player.getRandom().nextDouble() * 1.2 - 0.1, 0, 0, 0);
    }

    // Drawing

    @SubscribeEvent
    static void onDraw(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || nearby.isEmpty() && first == null && outline.isEmpty()) return;
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        PoseStack poses = event.getPoseStack();
        Vec3 camera = event.getCamera().getPosition();
        poses.pushPose();
        poses.translate(-camera.x, -camera.y, -camera.z);
        AABB strong = first != null && hovered != null ? AABB.encapsulatingFullBlocks(first, hovered) : first == null && done == 0 && selected != null ? box(selected) : null;
        int color = first == null || valid || first.equals(hovered) ? HIGHLIGHT : FAIL;
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        if (first == null) for (Area weld : nearby) box(poses, lines, box(weld).inflate(0.005), PASSIVE);
        for (Line line : outline) line(poses, lines, line, done > 0 ? DONE : PASSIVE);
        if (strong != null) box(poses, lines, strong.inflate(0.02), color);
        buffers.endBatch(RenderType.lines());
        if (strong != null) {
            AABB b = strong.inflate(0.015);
            LevelRenderer.addChainedFilledBoxVertices(poses, buffers.getBuffer(RenderType.debugFilledBox()), b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ, red(color), green(color), blue(color), 0.2f);
            buffers.endBatch(RenderType.debugFilledBox());
        }
        poses.popPose();
    }

    private static AABB box(Area area) { return AABB.encapsulatingFullBlocks(Convert.pos(area.min()), Convert.pos(area.max())); }

    private static void box(PoseStack poses, VertexConsumer lines, AABB box, int color) { LevelRenderer.renderLineBox(poses, lines, box, red(color), green(color), blue(color), 1); }

    private static void line(PoseStack poses, VertexConsumer lines, Line line, int color) {
        BlockKey at = line.from;
        for (int end = 0; end < 2; end++)
            lines.addVertex(poses.last(), at.x() + (line.axis == 0 ? end : 0), at.y() + (line.axis == 1 ? end : 0), at.z() + (line.axis == 2 ? end : 0))
                    .setColor(red(color), green(color), blue(color), 1).setNormal(poses.last(), line.axis == 0 ? 1 : 0, line.axis == 1 ? 1 : 0, line.axis == 2 ? 1 : 0);
    }

    private static float red(int color) { return (color >> 16 & 255) / 255f; }
    private static float green(int color) { return (color >> 8 & 255) / 255f; }
    private static float blue(int color) { return (color & 255) / 255f; }

    /** The edges of a group of blocks. Two flat faces side by side share an edge that is not drawn. */
    private static Set<Line> outline(Set<BlockKey> blocks) {
        Set<FaceLine> edges = new HashSet<>();
        for (BlockKey at : blocks)
            for (Side side : Side.values()) {
                if (blocks.contains(at.next(side))) continue;
                int across = side.dx != 0 ? 0 : side.dy != 0 ? 1 : 2, u = (across + 1) % 3, v = (across + 2) % 3;
                BlockKey corner = side.dx + side.dy + side.dz > 0 ? at.next(side) : at;
                for (FaceLine edge : List.of(new FaceLine(new Line(corner, u), side), new FaceLine(new Line(step(corner, v), u), side),
                        new FaceLine(new Line(corner, v), side), new FaceLine(new Line(step(corner, u), v), side)))
                    if (!edges.remove(edge)) edges.add(edge);
            }
        Set<Line> lines = new HashSet<>();
        for (FaceLine edge : edges) lines.add(edge.line);
        return lines;
    }

    private static BlockKey step(BlockKey at, int axis) { return new BlockKey(at.x() + (axis == 0 ? 1 : 0), at.y() + (axis == 1 ? 1 : 0), at.z() + (axis == 2 ? 1 : 0)); }
}
