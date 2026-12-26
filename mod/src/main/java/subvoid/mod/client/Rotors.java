package subvoid.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.List;
import java.util.Map;
import java.util.function.ToDoubleFunction;
import java.util.function.ToIntFunction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import subvoid.api.Bus;
import subvoid.api.Port;
import subvoid.mod.Convert;
import subvoid.mod.Subvoid;
import subvoid.mod.content.Content;
import subvoid.mod.content.MachineBlock;

/** The parts of machines that turn with their shafts, which their own models leave out. */
final class Rotors {
    private static final ModelResourceLocation END = model("shaft_end"), AXLE = model("motor_axle"), HALF = model("clutch_half"), DRUM = model("brake_drum"), PULLEY = model("pulley_drum"), WHEEL = model("door_wheel"), PINION = model("door_pinion"), BLADES = model("steam_turbine_rotor");
    static final List<ModelResourceLocation> MODELS = List.of(END, AXLE, HALF, DRUM, PULLEY, WHEEL, PINION, BLADES);

    /**
     * @param port the shaft that it turns with
     * @param front the side that the front of its model is on, on a block that faces north
     * @param sideways whether its axle lies from left to right
     * @param x its middle in pixels, on a block that faces north. So is {@code y}
     * @param ratio how many times as fast as the shaft
     */
    private record Part(ModelResourceLocation model, String port, Direction front, boolean sideways, double x, double y, double ratio) {
        Part(ModelResourceLocation model, String port, Direction front) { this(model, port, front, false, 8, 8, 1); }
    }

    private static final Map<Block, List<Part>> PARTS = Map.of(
            Content.STEAM_TURBINE.get(), List.of(new Part(BLADES, "front", Direction.NORTH)),
            Content.MOTOR.get(), List.of(new Part(AXLE, "shaft", Direction.NORTH)),
            Content.CLUTCH.get(), List.of(new Part(HALF, "front", Direction.NORTH), new Part(HALF, "back", Direction.SOUTH)),
            Content.BRAKE.get(), List.of(new Part(DRUM, "front", Direction.NORTH)),
            Content.ROPE_PULLEY.get(), List.of(new Part(PULLEY, "left", Direction.NORTH, true, 8, 8, 1)),
            Content.ELEVATOR_PULLEY.get(), List.of(new Part(PULLEY, "left", Direction.NORTH, true, 8, 8, 1)),
            Content.ROD_DRIVE.get(), List.of(new Part(PULLEY, "left", Direction.NORTH, true, 8, 8, 1)),
            // The small wheel runs on the rim of the big one.
            Content.DOOR_DRIVE.get(), List.of(new Part(WHEEL, "shaft", Direction.NORTH, false, 9.6, 6.3, 1), new Part(PINION, "shaft", Direction.NORTH, false, 3.2, 6.2, -8.2 / 4.4)));
    /** Machines where the end of a shaft shows in their sides. */
    private static final List<Block> ENDS = List.of(Content.GEARSHIFT.get(), Content.COVERED_SHAFT.get(), Content.BEARING.get(), Content.ROPE_PULLEY.get(), Content.ELEVATOR_PULLEY.get(), Content.ROD_DRIVE.get(), Content.DOOR_DRIVE.get(), Content.FAN.get(), Content.DYNAMO.get(), Content.WIND_TURBINE.get(), Content.UPRIGHT_WIND_TURBINE.get());

    private Rotors() {}

    private static ModelResourceLocation model(String name) { return ModelResourceLocation.standalone(Subvoid.id("block/" + name)); }

    /**
     * Draws them all.
     *
     * @param angles of the shaft of a port, about the positive axis of the world
     * @param light on a side of the block
     */
    static void draw(BlockState state, ToDoubleFunction<String> angles, ToIntFunction<Direction> light, PoseStack pose, MultiBufferSource buffers, int overlay) {
        for (Part part : PARTS.getOrDefault(state.getBlock(), List.of())) {
            Direction facing = state.getValue(MachineBlock.Facing.FACING), front = part.front == Direction.NORTH ? facing : facing.getOpposite();
            pose.pushPose();
            MachineRenderer.face(pose, front);
            pose.translate(part.x / 16, part.y / 16, 0.5);
            // An axle from front to back points away from the front, and one from left to right points to the east if the front is north.
            float angle = (float) (angles.applyAsDouble(part.port) * part.ratio * (part.sideways ? front.getClockWise() : front.getOpposite()).getAxisDirection().getStep() % 360);
            pose.mulPose((part.sideways ? Axis.XP : Axis.ZP).rotationDegrees(angle));
            pose.translate(-0.5, -0.5, -0.5);
            MachineRenderer.model(Minecraft.getInstance().getModelManager().getModel(part.model), state, pose, buffers, light.applyAsInt(front), overlay);
            pose.popPose();
        }
        if (ENDS.contains(state.getBlock())) for (Port port : ((MachineBlock) state.getBlock()).ports(state)) {
            if (port.bus() != Bus.ROTATION) continue;
            Direction side = Convert.direction(port.side());
            pose.pushPose();
            pose.translate(0.5, 0.5, 0.5);
            pose.mulPose(side.getAxis() == Direction.Axis.Y ? Axis.XP.rotationDegrees(90 * side.getStepY()) : Axis.YP.rotationDegrees(180 - side.toYRot()));
            pose.mulPose(Axis.ZP.rotationDegrees((float) (-angles.applyAsDouble(port.name()) * side.getAxisDirection().getStep() % 360)));
            pose.translate(-0.5, -0.5, -0.5);
            MachineRenderer.model(Minecraft.getInstance().getModelManager().getModel(END), state, pose, buffers, light.applyAsInt(side), overlay);
            pose.popPose();
        }
    }
}
