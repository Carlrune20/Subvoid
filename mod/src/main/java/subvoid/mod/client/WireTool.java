package subvoid.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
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
import subvoid.api.Bus;
import subvoid.api.Cell;
import subvoid.api.CellBox;
import subvoid.api.Port;
import subvoid.api.PortKey;
import subvoid.api.Span;
import subvoid.api.Wire;
import subvoid.blueprint.WireRouter;
import subvoid.mod.Convert;
import subvoid.mod.Subvoid;
import subvoid.mod.arms.MeleeItem;
import subvoid.mod.content.MachineBlockEntity;
import subvoid.mod.content.WireInput;
import subvoid.mod.content.WireSpoolItem;
import subvoid.mod.wiring.WireStorage;
import subvoid.mod.wiring.Wiring;

/** Shows the way that a wire will take before it is placed, the wire that a hit would remove, and where a wrench would lead the wires of a machine. */
@EventBusSubscriber(modid = Subvoid.ID, value = Dist.CLIENT)
final class WireTool {
    private static final float[] GOOD = {0.35f, 1, 0.45f}, REMOVE = {1, 0.3f, 0.2f}, POWER = {1, 0.75f, 0.2f}, DATA = {0.3f, 0.8f, 1};
    /** How far outside a wire a look still counts as looking at it, in blocks. */
    private static final double MARGIN = 0.06, EDGE = 0.5 / Cell.PER_BLOCK + 0.004;

    private record Aim(WireSpoolItem.Draft draft, @Nullable PortKey port, @Nullable Cell cell) {}

    private static @Nullable Aim aim;
    private static WireRouter.Way path = Wiring.NOWHERE;
    private static @Nullable Wire selected;
    /** A block that the selected wire passes, where the player looks at it. */
    private static BlockPos selectedAt = BlockPos.ZERO;
    /** Where a click with the wrench would lead the wires of the machine that the player looks at. */
    private static List<Port> ends = List.of();
    private static BlockPos endsAt = BlockPos.ZERO;

    private WireTool() {}

    @SubscribeEvent
    static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        selected = null;
        ends = List.of();
        if (level == null) WireSpoolItem.mine = null;
        if (player != null && level != null) findEnds(player.getMainHandItem(), level, mc.hitResult);
        if (player == null || level == null || !(player.getMainHandItem().getItem() instanceof WireSpoolItem spool)) {
            aim = null;
            path = Wiring.NOWHERE;
            return;
        }
        WireSpoolItem.Draft draft = WireSpoolItem.mine;
        BlockHitResult hit = mc.hitResult instanceof BlockHitResult block && block.getType() == HitResult.Type.BLOCK ? block : null;
        if (draft == null || !spool.fits(draft, level)) {
            aim = null;
            path = Wiring.NOWHERE;
            select(player, level, hit);
            return;
        }
        PortKey port = hit == null ? null : spool.nearestPort(level, hit.getBlockPos(), hit.getLocation());
        Aim now = hit == null ? null : new Aim(draft, port, port == null ? WireSpoolItem.onSurface(hit.getLocation(), hit.getDirection()) : null);
        // Finding a way takes time, so it only happens when the player looks at something else.
        if (Objects.equals(now, aim)) return;
        aim = now;
        path = now == null ? Wiring.NOWHERE : port != null ? Wiring.plan(level, draft.start(), port, draft.stops(), draft.hang()).route() : Wiring.look(level, draft.start(), draft.with(now.cell));
    }

    private static void findEnds(ItemStack tool, ClientLevel level, @Nullable HitResult hit) {
        if (!MeleeItem.wrench(tool) || !(hit instanceof BlockHitResult block) || hit.getType() != HitResult.Type.BLOCK || !(level.getBlockEntity(block.getBlockPos()) instanceof MachineBlockEntity machine)) return;
        endsAt = block.getBlockPos();
        ends = machine.preview(hit.getLocation());
    }

    /** Finds the wire that the player looks at. */
    private static void select(LocalPlayer player, ClientLevel level, @Nullable BlockHitResult hit) {
        Vec3 eye = player.getEyePosition(), end = hit != null ? hit.getLocation().add(player.getLookAngle().scale(MARGIN)) : eye.add(player.getLookAngle().scale(player.blockInteractionRange()));
        double best = Double.MAX_VALUE;
        for (ChunkPos at : ChunkPos.rangeClosed(player.chunkPosition(), 1).toList()) {
            if (!level.hasChunk(at.x, at.z)) continue;
            for (Wire wire : level.getChunk(at.x, at.z).getExistingData(WireStorage.WIRES).orElse(List.of()))
                for (CellBox box : wire.boxes()) {
                    Vec3 seen = blocks(box).inflate(MARGIN).clip(eye, end).orElse(null);
                    if (seen == null || seen.distanceToSqr(eye) >= best) continue;
                    best = seen.distanceToSqr(eye);
                    selected = wire;
                    selectedAt = BlockPos.containing(Math.clamp(seen.x, blocks(box).minX, blocks(box).maxX - 0.01), Math.clamp(seen.y, blocks(box).minY, blocks(box).maxY - 0.01),
                            Math.clamp(seen.z, blocks(box).minZ, blocks(box).maxZ - 0.01));
                }
        }
    }

    @SubscribeEvent
    static void onClick(InputEvent.InteractionKeyMappingTriggered event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (!event.isAttack() || selected == null && aim == null || player == null || !player.mayBuild()) return;
        PacketDistributor.sendToServer(new WireInput(Optional.ofNullable(selected).map(Wire::id), selectedAt));
        if (selected == null) WireSpoolItem.mine = null;
        selected = null;
        event.setCanceled(true);
    }

    @SubscribeEvent
    static void onDraw(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || path.corners().isEmpty() && selected == null && ends.isEmpty()) return;
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        PoseStack poses = event.getPoseStack();
        Vec3 camera = event.getCamera().getPosition();
        float[] color = selected == null ? GOOD : REMOVE;
        poses.pushPose();
        poses.translate(-camera.x, -camera.y, -camera.z);
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        List<Cell> corners = selected == null ? path.corners() : selected.corners();
        List<Span> spans = selected == null ? path.spans() : selected.spans();
        if (!corners.isEmpty()) for (CellBox box : Wire.lying(corners, spans)) LevelRenderer.renderLineBox(poses, lines, blocks(box).inflate(0.004), color[0], color[1], color[2], 1);
        for (Port port : ends) {
            Cell cell = port.cell(Convert.key(endsAt));
            float[] shade = port.bus() == Bus.POWER ? POWER : DATA;
            LevelRenderer.renderLineBox(poses, lines, blocks(CellBox.between(cell, cell)).inflate(0.01), shade[0], shade[1], shade[2], 1);
        }
        for (Span span : spans) for (double side : new double[] {-EDGE, EDGE}) line(poses.last(), lines, SpanView.points(span), side, color);
        buffers.endBatch(RenderType.lines());
        poses.popPose();
    }

    /** A line along a span, a little above it or below it. */
    private static void line(PoseStack.Pose pose, VertexConsumer lines, List<Vec3> points, double up, float[] color) {
        for (int i = 1; i < points.size(); i++) {
            Vec3 from = points.get(i - 1), to = points.get(i), way = to.subtract(from).normalize();
            for (Vec3 at : List.of(from, to)) lines.addVertex(pose, (float) at.x, (float) (at.y + up), (float) at.z).setColor(color[0], color[1], color[2], 1).setNormal(pose, (float) way.x, (float) way.y, (float) way.z);
        }
    }

    private static AABB blocks(CellBox box) {
        double size = Cell.PER_BLOCK;
        return new AABB(box.x0() / size, box.y0() / size, box.z0() / size, box.x1() / size, box.y1() / size, box.z1() / size);
    }
}
