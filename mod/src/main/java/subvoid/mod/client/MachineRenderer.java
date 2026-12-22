package subvoid.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.client.model.data.ModelData;
import subvoid.mod.Subvoid;
import subvoid.mod.content.Content;
import subvoid.mod.content.Doors;
import subvoid.mod.content.MachineBlock;
import subvoid.mod.content.MachineBlockEntity;
import subvoid.mod.content.Pulleys;
import subvoid.mod.content.Spinning;
import subvoid.mod.content.Terminal;

/** Draws the parts of machines that move or change: shafts, fan rotors, doors, ropes and terminal screens. */
final class MachineRenderer implements BlockEntityRenderer<MachineBlockEntity> {
    static final ModelResourceLocation FAN_ROTOR = ModelResourceLocation.standalone(Subvoid.id("block/fan_rotor"));
    /** The glass on a terminal's front, in pixels from its left and top edges. */
    private static final float SCREEN_LEFT = 1, SCREEN_TOP = 2, SCREEN_WIDTH = 14;
    private static final int TEXT_RANGE = 12;

    private final Font font;

    MachineRenderer(BlockEntityRendererProvider.Context context) { font = context.getFont(); }

    @Override
    public void render(MachineBlockEntity machine, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        BlockState state = machine.getBlockState();
        switch (machine) {
            case Doors.Drive door -> door(door, partialTick, pose, buffers, overlay);
            case Pulleys.Pulley pulley -> rope(pulley, partialTick, pose, buffers);
            case Terminal terminal -> screen(terminal, pose, buffers);
            case Spinning part when state.is(Content.SHAFT) -> {
                pose.pushPose();
                spin(pose, state.getValue(MachineBlock.Shaft.AXIS), angle(machine, part.rpm(), partialTick));
                model(Minecraft.getInstance().getBlockRenderer().getBlockModel(state), state, pose, buffers, light, overlay);
                pose.popPose();
            }
            case Spinning part when state.is(Content.FAN) -> {
                Direction facing = state.getValue(MachineBlock.Facing.FACING);
                BlockPos ahead = machine.getBlockPos().relative(facing);
                pose.pushPose();
                spin(pose, facing.getAxis(), angle(machine, part.rpm(), partialTick));
                face(pose, facing);
                model(Minecraft.getInstance().getModelManager().getModel(FAN_ROTOR), state, pose, buffers, LevelRenderer.getLightColor(machine.getLevel(), ahead), overlay);
                pose.popPose();
            }
            default -> {}
        }
    }

    /** Uses the world's clock, so that connected shafts stay lined up. */
    private static float angle(MachineBlockEntity machine, double rpm, float partialTick) {
        double turns = (machine.getLevel().getGameTime() % 24_000 + partialTick) * rpm / 1200;
        return (float) ((turns - Math.floor(turns)) * 360);
    }

    private static void spin(PoseStack pose, Direction.Axis axis, float degrees) {
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose((switch (axis) {
            case X -> Axis.XP;
            case Y -> Axis.YP;
            case Z -> Axis.ZP;
        }).rotationDegrees(degrees));
        pose.translate(-0.5, -0.5, -0.5);
    }

    /** Turns something made to face north. */
    private static void face(PoseStack pose, Direction facing) {
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(180 - facing.toYRot()));
        pose.translate(-0.5, -0.5, -0.5);
    }

    private static void model(BakedModel model, BlockState state, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Minecraft.getInstance().getBlockRenderer().getModelRenderer().renderModel(pose.last(), buffers.getBuffer(RenderType.cutout()), state, model,
                1, 1, 1, light, overlay, ModelData.EMPTY, RenderType.cutout());
    }

    static void block(BlockState state, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        model(Minecraft.getInstance().getBlockRenderer().getBlockModel(state), state, pose, buffers, light, overlay);
    }

    private static void door(Doors.Drive door, float partialTick, PoseStack pose, MultiBufferSource buffers, int overlay) {
        List<BlockPos> panels = door.panels();
        double up = door.progress(partialTick) * door.height();
        for (BlockPos panel : panels) {
            BlockPos at = door.getBlockPos().offset(panel);
            BlockState state = door.getLevel().getBlockState(at);
            // Panels vanish once they are inside the wall above.
            if (!state.is(Content.DOOR_PANEL) || panel.getY() + up >= 0) continue;
            pose.pushPose();
            pose.translate(panel.getX(), panel.getY() + up, panel.getZ());
            block(state.setValue(Doors.Panel.OPEN, false), pose, buffers, LevelRenderer.getLightColor(door.getLevel(), at), overlay);
            pose.popPose();
        }
    }

    private static void rope(Pulleys.Pulley pulley, float partialTick, PoseStack pose, MultiBufferSource buffers) {
        Double end = pulley.ropeEnd(partialTick);
        if (end == null) return;
        BlockPos at = pulley.getBlockPos();
        VertexConsumer buffer = buffers.getBuffer(RenderType.leash());
        float low = (float) (end - at.getY()), half = 1 / 32f;
        for (int turn = 0; turn < 2; turn++) {
            float x = turn == 0 ? half : 0, z = turn == 0 ? 0 : half;
            // The leash type draws one long strip, so the first and last points are doubled to keep the pieces apart.
            point(buffer, pose, -x, 0, -z, pulley);
            point(buffer, pose, -x, 0, -z, pulley);
            point(buffer, pose, x, 0, z, pulley);
            point(buffer, pose, -x, low, -z, pulley);
            point(buffer, pose, x, low, z, pulley);
            point(buffer, pose, x, low, z, pulley);
        }
    }

    private static void point(VertexConsumer buffer, PoseStack pose, float x, float y, float z, Pulleys.Pulley pulley) {
        BlockPos at = pulley.getBlockPos().offset(0, (int) Math.floor(y - 0.01), 0);
        buffer.addVertex(pose.last(), 0.5f + x, y, 0.5f + z).setColor(0.12f, 0.12f, 0.13f, 1).setLight(LevelRenderer.getLightColor(pulley.getLevel(), at));
    }

    private void screen(Terminal terminal, PoseStack pose, MultiBufferSource buffers) {
        if (!terminal.getBlockPos().closerToCenterThan(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition(), TEXT_RANGE)) return;
        List<String> lines = TerminalScreen.lines(terminal.view(), "");
        if (lines.isEmpty()) return;
        pose.pushPose();
        face(pose, terminal.getBlockState().getValue(MachineBlock.Facing.FACING));
        // Seen from the north, west is on the right.
        pose.translate(1 - SCREEN_LEFT / 16, 1 - SCREEN_TOP / 16, -0.002);
        float scale = SCREEN_WIDTH / 16 / TerminalScreen.WIDTH;
        pose.scale(-scale, -scale, scale);
        for (int i = 0; i < lines.size(); i++) {
            float y = i * TerminalScreen.LINE;
            TerminalScreen.write(font, lines.get(i), (letter, x) -> font.drawInBatch(letter, x, y, 0xFF000000 | terminal.phosphor().color, false, pose.last().pose(), buffers,
                    Font.DisplayMode.POLYGON_OFFSET, 0, LightTexture.FULL_BRIGHT));
        }
        pose.popPose();
    }

    @Override
    public AABB getRenderBoundingBox(MachineBlockEntity machine) {
        AABB box = new AABB(machine.getBlockPos());
        return switch (machine) {
            case Doors.Drive door -> box.inflate(4, 0, 4).expandTowards(0, -8, 0);
            case Pulleys.Pulley pulley -> box.expandTowards(0, -64, 0);
            default -> box.inflate(0.1);
        };
    }

    @Override public boolean shouldRenderOffScreen(MachineBlockEntity machine) { return machine instanceof Doors.Drive || machine instanceof Pulleys.Pulley; }
}
