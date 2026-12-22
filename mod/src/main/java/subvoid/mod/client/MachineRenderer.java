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
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.client.model.data.ModelData;
import subvoid.api.GearTrain;
import subvoid.mod.Subvoid;
import subvoid.mod.content.Bearing;
import subvoid.mod.content.Content;
import subvoid.mod.content.GearCase;
import subvoid.mod.content.GearItem;
import subvoid.mod.content.GearedShaft;
import subvoid.mod.content.LooseGear;
import subvoid.mod.content.MachineBlock;
import subvoid.mod.content.MachineBlockEntity;
import subvoid.mod.content.Peripherals;
import subvoid.mod.content.Pulleys;
import subvoid.mod.content.ScreenView;
import subvoid.mod.content.Spinning;
import subvoid.mod.content.Terminal;
import subvoid.sim.hardware.Panels;

/** Draws the parts of machines that move or change: shafts, fan rotors, ropes and terminal screens. */
final class MachineRenderer implements BlockEntityRenderer<MachineBlockEntity> {
    static final ModelResourceLocation FAN_ROTOR = ModelResourceLocation.standalone(Subvoid.id("block/fan_rotor")),
            BEARING_PLATE = ModelResourceLocation.standalone(Subvoid.id("block/bearing_plate"));
    /** The top left corner and the width of a terminal's text, in pixels, before its screen is tilted. */
    private static final float SCREEN_X = 13.6f, SCREEN_Y = 14.8f, SCREEN_Z = 5.9f, SCREEN_WIDTH = 11.4f;
    /** What the screen of a terminal is tilted around, in pixels, and how far. */
    private static final float HINGE_Y = 6.6f, HINGE_Z = 6, TILT = 22.5f;
    /** The edge around the glass of a display, and how far back the glass is, in blocks. */
    private static final float FRAME = 1.25f / 16, GLASS = 12.5f / 16;
    private static final int TEXT_RANGE = 12, GEAR_RANGE = 32;
    /** Half the width of the outline around a pin, in blocks, and the thickness of a gear in a case, compared to one on a shaft. */
    private static final double PIN = 0.05;
    private static final float GEAR_DEPTH = 0.62f, STRIPPED = 0.88f;

    private final Font font;

    MachineRenderer(BlockEntityRendererProvider.Context context) { font = context.getFont(); }

    @Override
    public void render(MachineBlockEntity machine, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        BlockState state = machine.getBlockState();
        switch (machine) {
            case Pulleys.Pulley pulley -> rope(pulley, partialTick, pose, buffers);
            case Terminal terminal -> screen(terminal, pose, buffers);
            case Peripherals.Panel panel -> display(panel, pose, buffers);
            case GearedShaft shaft -> {
                Direction.Axis axis = state.getValue(MachineBlock.Shaft.AXIS);
                BlockPos at = machine.getBlockPos();
                pose.pushPose();
                spin(pose, axis, angle(machine, shaft.rpm(), partialTick));
                model(Minecraft.getInstance().getBlockRenderer().getBlockModel(state), state, pose, buffers, light, overlay);
                if (shaft.gear() != null) {
                    // Every other gear is turned by half a tooth, so that they fit into each other.
                    if ((at.getX() + at.getY() + at.getZ() & 1) != 0) spin(pose, axis, 180f / shaft.gear().gear.size().teeth);
                    pose.translate(0.5, 0.5, 0.5);
                    if (axis != Direction.Axis.Z) pose.mulPose((axis == Direction.Axis.X ? Axis.YP : Axis.XP).rotationDegrees(90));
                    gear(shaft.gear(), 1, 1, state, pose, buffers, light, overlay);
                }
                pose.popPose();
            }
            case Bearing bearing -> {
                BlockPos ahead = machine.getBlockPos().relative(bearing.front());
                pose.pushPose();
                face(pose, state.getValue(MachineBlock.Facing.FACING));
                pose.translate(0.5, 0.5, 0.5);
                pose.mulPose(Axis.XP.rotationDegrees(switch (state.getValue(MachineBlock.Mounted.FACE)) {
                    case WALL -> 0;
                    case FLOOR -> 90;
                    case CEILING -> -90;
                }));
                pose.mulPose(Axis.ZP.rotationDegrees((float) bearing.shown(partialTick)));
                pose.translate(-0.5, -0.5, -0.5);
                model(Minecraft.getInstance().getModelManager().getModel(BEARING_PLATE), state, pose, buffers, LevelRenderer.getLightColor(machine.getLevel(), ahead), overlay);
                pose.popPose();
            }
            case GearCase gears -> gears(gears, partialTick, pose, buffers, overlay);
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

    private void gears(GearCase gears, float partialTick, PoseStack pose, MultiBufferSource buffers, int overlay) {
        if (!near(gears, GEAR_RANGE)) return;
        BlockState state = gears.getBlockState();
        int light = LevelRenderer.getLightColor(gears.getLevel(), gears.getBlockPos().relative(state.getValue(MachineBlock.Facing.FACING)));
        pose.pushPose();
        face(pose, state.getValue(MachineBlock.Facing.FACING));
        for (int pin = 0; pin < GearTrain.PINS; pin++) for (int layer = 0; layer < GearTrain.LAYERS; layer++) {
            LooseGear gear = gears.gear(pin, layer);
            if (gear == null) continue;
            pose.pushPose();
            pose.translate(GearCase.x(pin) / 16, GearCase.y(pin) / 16, GearCase.z(layer) / 16);
            float angle = angle(gears, gears.reversed() ? -gears.rpm(pin) : gears.rpm(pin), partialTick);
            pose.mulPose(Axis.ZP.rotationDegrees(pin % 2 == 0 ? angle : angle + 180f / gear.gear.size().teeth));
            gear(gear, (float) GearCase.SPACING / 16, GEAR_DEPTH, state, pose, buffers, light, overlay);
            pose.popPose();
        }
        // Shows someone with a gear, or with an empty hand, which pin they point at.
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null && !minecraft.options.hideGui && minecraft.hitResult instanceof BlockHitResult hit && hit.getBlockPos().equals(gears.getBlockPos())
                && (minecraft.player.getMainHandItem().isEmpty() || minecraft.player.getMainHandItem().getItem() instanceof GearItem)) {
            GearCase.Pick pick = gears.pick(minecraft.player.getEyePosition(partialTick), hit.getLocation());
            if (pick != null) {
                double x = GearCase.x(pick.pin()) / 16, y = GearCase.y(pick.pin()) / 16;
                LevelRenderer.renderLineBox(pose, buffers.getBuffer(RenderType.lines()), new AABB(x - PIN, y - PIN, 1 / 16.0, x + PIN, y + PIN, 14 / 16.0), 0.35f, 0.85f, 0.95f, 1);
            }
        }
        pose.popPose();
    }

    /** Draws a gear around the origin, with its shaft along z. One without teeth is a little smaller. */
    private static void gear(LooseGear gear, float size, float depth, BlockState state, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        float across = gear.stripped() ? size * STRIPPED : size;
        pose.scale(across, across, depth);
        pose.translate(-0.5, -0.5, -0.5);
        model(Minecraft.getInstance().getItemRenderer().getItemModelShaper().getItemModel(gear.item()), state, pose, buffers, light, overlay);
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
        if (!near(terminal, TEXT_RANGE) || !terminal.view().on()) return;
        pose.pushPose();
        face(pose, terminal.getBlockState().getValue(MachineBlock.Facing.FACING));
        pose.translate(0, HINGE_Y / 16, HINGE_Z / 16);
        pose.mulPose(Axis.XP.rotationDegrees(TILT));
        pose.translate(SCREEN_X / 16, (SCREEN_Y - HINGE_Y) / 16, (SCREEN_Z - HINGE_Z) / 16);
        text(terminal.view(), SCREEN_WIDTH / 16 / (terminal.view().columns() * TerminalScreen.CELL), pose, buffers);
        pose.popPose();
    }

    /** Text across a whole display, in the middle of its glass. */
    private void display(Peripherals.Panel panel, PoseStack pose, MultiBufferSource buffers) {
        Panels.Display size = panel.display();
        if (size.x() != 0 || size.y() != 0 || !panel.view().on() || !near(panel, TEXT_RANGE + 2 * Math.max(size.wide(), size.high()))) return;
        ScreenView view = panel.view();
        float wide = size.wide() - 2 * FRAME, high = size.high() - 2 * FRAME, across = view.columns() * TerminalScreen.CELL, down = view.rows() * TerminalScreen.LINE;
        float scale = Math.min(wide / across, high / down);
        pose.pushPose();
        face(pose, panel.getBlockState().getValue(MachineBlock.Facing.FACING));
        pose.translate(1 - FRAME - (wide - across * scale) / 2, 1 - FRAME - (high - down * scale) / 2, GLASS - 0.002);
        text(view, scale, pose, buffers);
        pose.popPose();
    }

    private static boolean near(MachineBlockEntity machine, int range) { return machine.getBlockPos().closerToCenterThan(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition(), range); }

    private void text(ScreenView view, float scale, PoseStack pose, MultiBufferSource buffers) {
        pose.scale(-scale, -scale, scale);
        List<String> lines = TerminalScreen.lines(view, "");
        for (int i = 0; i < lines.size(); i++) {
            float y = i * TerminalScreen.LINE;
            TerminalScreen.write(font, lines.get(i), (letter, x) -> font.drawInBatch(letter, x, y, 0xFF000000 | view.color(), false, pose.last().pose(), buffers,
                    Font.DisplayMode.POLYGON_OFFSET, 0, LightTexture.FULL_BRIGHT));
        }
    }

    @Override
    public AABB getRenderBoundingBox(MachineBlockEntity machine) {
        AABB box = new AABB(machine.getBlockPos());
        return switch (machine) {
            case Pulleys.Pulley pulley -> box.expandTowards(0, -64, 0);
            case Peripherals.Panel panel -> box.inflate(Math.max(panel.display().wide(), panel.display().high()));
            case GearedShaft shaft when shaft.gear() != null -> box.inflate(0.25);
            default -> box.inflate(0.1);
        };
    }

    @Override public boolean shouldRenderOffScreen(MachineBlockEntity machine) { return machine instanceof Pulleys.Pulley; }
}
