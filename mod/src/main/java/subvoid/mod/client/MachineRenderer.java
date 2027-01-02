package subvoid.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import subvoid.api.NineShafts;
import subvoid.api.Side;
import subvoid.mod.Subvoid;
import subvoid.mod.arms.MeleeItem;
import subvoid.mod.content.Bearing;
import subvoid.mod.content.CellBank;
import subvoid.mod.content.ChainItem;
import subvoid.mod.content.Chained;
import subvoid.mod.content.Chains;
import subvoid.mod.content.CogwheelItem;
import subvoid.mod.content.Content;
import subvoid.mod.content.CornerGearbox;
import subvoid.mod.content.Crank;
import subvoid.mod.content.GearCase;
import subvoid.mod.content.Gearbox;
import subvoid.mod.content.GearedShaft;
import subvoid.mod.content.Lights;
import subvoid.mod.content.Laptop;
import subvoid.mod.content.Locker;
import subvoid.mod.content.Look;
import subvoid.mod.content.LooseGear;
import subvoid.mod.content.MachineBlock;
import subvoid.mod.content.MachineBlockEntity;
import subvoid.mod.content.Peripherals;
import subvoid.mod.content.PowerCell;
import subvoid.mod.content.Pulleys;
import subvoid.mod.content.ScreenView;
import subvoid.mod.content.Solar;
import subvoid.mod.content.Terminal;
import subvoid.mod.content.Toothed;
import subvoid.mod.content.WindPower;
import subvoid.sim.hardware.Panels;
import subvoid.sim.sky.Sun;

/** Draws the parts of machines that move or change: shafts, fan rotors, ropes and terminal screens. */
final class MachineRenderer implements BlockEntityRenderer<MachineBlockEntity> {
    static final ModelResourceLocation FAN_ROTOR = ModelResourceLocation.standalone(Subvoid.id("block/fan_rotor")),
            BEARING_PLATE = ModelResourceLocation.standalone(Subvoid.id("block/bearing_plate")),
            THIN_SHAFT = ModelResourceLocation.standalone(Subvoid.id("block/thin_shaft")),
            VALVE_WHEEL = ModelResourceLocation.standalone(Subvoid.id("block/valve_wheel_wheel")),
            WINCH_CRANK = ModelResourceLocation.standalone(Subvoid.id("block/hand_winch_crank")),
            CHAIN_LINK = ModelResourceLocation.standalone(Subvoid.id("block/chain_link")),
            SHAFT_PANEL = ModelResourceLocation.standalone(Subvoid.id("block/gearbox_shaft_panel")),
            PLAIN_PANEL = ModelResourceLocation.standalone(Subvoid.id("block/gearbox_panel")),
            SOLAR_NECK = ModelResourceLocation.standalone(Subvoid.id("block/solar_neck")),
            SOLAR_FRAME = ModelResourceLocation.standalone(Subvoid.id("block/solar_frame")),
            SOLAR_PANEL = ModelResourceLocation.standalone(Subvoid.id("block/solar_panel")),
            BEACON_MIRROR = ModelResourceLocation.standalone(Subvoid.id("block/rotating_hazard_beacon_mirror"));
    private static final ModelResourceLocation WIND_HUB = ModelResourceLocation.standalone(Subvoid.id("block/wind_hub")), WIND_BLADE = ModelResourceLocation.standalone(Subvoid.id("block/wind_blade")),
            UPRIGHT_MAST = ModelResourceLocation.standalone(Subvoid.id("block/upright_mast")), UPRIGHT_BLADE = ModelResourceLocation.standalone(Subvoid.id("block/upright_blade")), CUPS = ModelResourceLocation.standalone(Subvoid.id("block/wind_gauge_cups"));
    static final List<ModelResourceLocation> WIND = List.of(WIND_HUB, WIND_BLADE, UPRIGHT_MAST, UPRIGHT_BLADE, CUPS);
    /** How far away people still see the blades of a turbine. */
    private static final int WIND_RANGE = 192;
    /** The top left corner and the width of a terminal's text, in pixels, before its screen is tilted. */
    private static final float SCREEN_X = 13.6f, SCREEN_Y = 14.8f, SCREEN_Z = 5.9f, SCREEN_WIDTH = 11.4f;
    /** What the screen of a terminal is tilted around, in pixels, and how far. */
    private static final float HINGE_Y = 6.6f, HINGE_Z = 6, TILT = 22.5f;
    /** The same for a laptop. */
    private static final float LID_X = 13.2f, LID_Y = 10.7f, LID_Z = 12.24f, LID_WIDTH = 10.4f, LID_HINGE_Y = 3, LID_HINGE_Z = 13;
    /** And for the computer on a desk, whose screen stands upright. */
    private static final float DESK_X = 12.8f, DESK_Y = 12.4f, DESK_Z = 6.86f, DESK_WIDTH = 9.6f;
    /** The edge around the glass of a display, and how far back the glass is, in blocks. */
    private static final float FRAME = 1.25f / 16, GLASS = 12.5f / 16;
    private static final int TEXT_RANGE = 12, GEAR_RANGE = 32, THING_RANGE = 40;
    /** Thickness of a gear in a nine-shaft and in a corner gearbox, and of the shafts in the latter, compared to their models. */
    private static final float GEAR_DEPTH = 0.62f, CORNER_DEPTH = 0.35f, CORNER_SHAFT = 1.5f;
    /** How many things a rack holds, and how big they and those in a cage are drawn. */
    private static final int RACK_PLACES = 5;
    private static final float RACK_SIZE = 0.5f, RACK_HEIGHT = 12.4f / 16, CAGE_SIZE = 0.3f;
    private static final Map<BakedModel, AABB> SIZES = new WeakHashMap<>();
    /** From one link of a chain to the next, in blocks, and the size of links that fit a gearbox, compared to those. */
    private static final double LINK = 0.2;
    private static final float SMALL_LINK = 0.45f;
    private static final int CHAIN_RANGE = 48;
    /** How far the mirror in a beacon turns in a tick, in degrees. */
    private static final int BEACON_SPEED = 9;
    /** How big a wheel without teeth is, compared to a whole one. */
    private static final float STRIPPED = 0.88f;

    private final Font font;

    MachineRenderer(BlockEntityRendererProvider.Context context) { font = context.getFont(); }

    @Override
    public void render(MachineBlockEntity machine, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        BlockState state = machine.getBlockState();
        switch (machine) {
            case Pulleys.Pulley pulley -> rope(pulley, partialTick, pose, buffers);
            case Terminal terminal -> screen(terminal, pose, buffers);
            case Laptop laptop -> screen(laptop, pose, buffers);
            case Peripherals.Panel panel -> display(panel, pose, buffers);
            case GearedShaft shaft -> {
                Direction.Axis axis = state.getValue(MachineBlock.Shaft.AXIS);
                BlockPos at = machine.getBlockPos();
                pose.pushPose();
                spin(pose, axis, degrees(shaft.angle("a", partialTick)));
                model(Minecraft.getInstance().getBlockRenderer().getBlockModel(state), state, pose, buffers, light, overlay);
                if (shaft.gear() != null) {
                    // Every other gear is turned by half a tooth, so that they fit into each other.
                    if ((at.getX() + at.getY() + at.getZ() & 1) != 0) spin(pose, axis, 180f / shaft.gear().gear.size().teeth);
                    pose.translate(0.5, 0.5, 0.5);
                    if (axis != Direction.Axis.Z) pose.mulPose((axis == Direction.Axis.X ? Axis.YP : Axis.XP).rotationDegrees(90));
                    gear(shaft.gear(), 1, 1, state, pose, buffers, light, overlay);
                }
                pose.popPose();
                meshing(shaft, pose, buffers);
            }
            case Crank crank -> {
                pose.pushPose();
                mounted(pose, state);
                Direction front = crank.front();
                pose.translate(0.5, 0.5, 0.5);
                pose.mulPose(Axis.ZP.rotationDegrees(degrees(turned(front) ? crank.angle("shaft", partialTick) : -crank.angle("shaft", partialTick))));
                pose.translate(-0.5, -0.5, -0.5);
                model(Minecraft.getInstance().getModelManager().getModel(state.is(Content.VALVE_WHEEL) ? VALVE_WHEEL : WINCH_CRANK), state, pose, buffers, light, overlay);
                pose.popPose();
            }
            case Bearing bearing -> {
                BlockPos ahead = machine.getBlockPos().relative(bearing.front());
                pose.pushPose();
                mounted(pose, state);
                pose.translate(0.5, 0.5, 0.5);
                pose.mulPose(Axis.ZP.rotationDegrees((float) bearing.shown(partialTick)));
                pose.translate(-0.5, -0.5, -0.5);
                model(Minecraft.getInstance().getModelManager().getModel(BEARING_PLATE), state, pose, buffers, LevelRenderer.getLightColor(machine.getLevel(), ahead), overlay);
                pose.popPose();
            }
            case Gearbox box -> {
                pose.pushPose();
                mounted(pose, state);
                // The other panels are part of the block's own model.
                for (Direction side : List.of(Direction.NORTH, Direction.SOUTH)) if (box.panel(side) && (side == Direction.NORTH || box instanceof CornerGearbox)) panel(box, side, pose, buffers, overlay);
                if (!near(box, GEAR_RANGE)) {
                    pose.popPose();
                    break;
                }
                if (box instanceof GearCase gears) gears(gears, partialTick, pose, buffers, overlay);
                else if (box instanceof CornerGearbox corner) corner(corner, partialTick, pose, buffers, light, overlay);
                aim(box, partialTick, pose, buffers);
                pose.popPose();
            }
            case Locker locker when !locker.shown().isEmpty() && near(locker, THING_RANGE) -> {
                pose.pushPose();
                face(pose, state.getValue(MachineBlock.Facing.FACING));
                things(locker, pose, buffers, light, overlay);
                pose.popPose();
            }
            case Lights.Light beacon when state.is(Content.HAZARD_BEACON) -> {
                pose.pushPose();
                mounted(pose, state);
                pose.translate(0.5, 0.5, 0.5);
                if (state.getValue(MachineBlock.ACTIVE)) pose.mulPose(Axis.ZP.rotationDegrees((machine.getLevel().getGameTime() % 360 + partialTick) * BEACON_SPEED));
                pose.translate(-0.5, -0.5, -0.5);
                model(Minecraft.getInstance().getModelManager().getModel(BEACON_MIRROR), state, new Look(PowerCell.Shown.EMPTY, beacon.tint()), pose, buffers, light, overlay);
                pose.popPose();
            }
            case MachineBlockEntity fan when state.is(Content.FAN) -> {
                Direction facing = state.getValue(MachineBlock.Facing.FACING);
                BlockPos ahead = machine.getBlockPos().relative(facing);
                pose.pushPose();
                spin(pose, facing.getAxis(), degrees(fan.angle("shaft", partialTick)));
                face(pose, facing);
                model(Minecraft.getInstance().getModelManager().getModel(FAN_ROTOR), state, pose, buffers, LevelRenderer.getLightColor(machine.getLevel(), ahead), overlay);
                pose.popPose();
            }
            case Solar.Array array -> solar(array, partialTick, pose, buffers, overlay);
            case WindPower.Turbine turbine -> turbine(turbine, partialTick, pose, buffers, overlay);
            case MachineBlockEntity gauge when state.is(Content.WIND_GAUGE) -> {
                pose.pushPose();
                spin(pose, Direction.Axis.Y, degrees(gauge.angle("cups", partialTick)));
                model(Minecraft.getInstance().getModelManager().getModel(CUPS), state, pose, buffers, light, overlay);
                pose.popPose();
            }
            case MachineBlockEntity tower when state.is(Content.TOWER_SHAFT) -> {
                Direction.Axis axis = state.getValue(MachineBlock.Shaft.AXIS);
                BlockState shaft = Content.SHAFT.get().defaultBlockState().setValue(MachineBlock.Shaft.AXIS, axis);
                pose.pushPose();
                spin(pose, axis, degrees(tower.angle("a", partialTick)));
                model(Minecraft.getInstance().getBlockRenderer().getBlockModel(shaft), shaft, pose, buffers, light, overlay);
                pose.popPose();
            }
            default -> {}
        }
        Rotors.draw(state, port -> machine.angle(port, partialTick), side -> brighter(light, LevelRenderer.getLightColor(machine.getLevel(), machine.getBlockPos().relative(side))), pose, buffers, overlay);
        if (machine instanceof Chained chained) {
            if (near(machine, CHAIN_RANGE)) for (int wheel : chained.chains().first()) chain(machine, chained, wheel, partialTick, pose, buffers, overlay);
            tying(machine, chained, pose, buffers);
        }
    }

    /** The table and its panels, which are made lying flat and facing north. */
    private static void solar(Solar.Array array, float partialTick, PoseStack pose, MultiBufferSource buffers, int overlay) {
        BlockState state = array.getBlockState();
        var models = Minecraft.getInstance().getModelManager();
        int light = LevelRenderer.getLightColor(array.getLevel(), array.getBlockPos().above());
        pose.pushPose();
        pose.translate(0.5, Solar.MIDDLE / 16, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees((float) -array.bearing(array.getLevel().getGameTime() + partialTick)));
        pose.translate(-0.5, -0.5, -0.5);
        model(models.getModel(SOLAR_NECK), state, pose, buffers, light, overlay);
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose(Axis.XP.rotation((float) -Sun.LEAN));
        pose.translate(-0.5, -0.5, -0.5);
        model(models.getModel(SOLAR_FRAME), state, pose, buffers, light, overlay);
        for (int i = 0; i < array.panels(); i++) {
            pose.pushPose();
            pose.translate((i % Solar.WIDE - (Solar.WIDE - 1) / 2.0) * Solar.PANEL / 16, 0, ((Solar.HIGH - 1) / 2.0 - i / Solar.WIDE) * Solar.PANEL / 16);
            model(models.getModel(SOLAR_PANEL), state, pose, buffers, light, overlay);
            pose.popPose();
        }
        pose.popPose();
    }

    /** The hub and the blades that are on it. The first one points up while its shaft is at 0. */
    private static void turbine(WindPower.Turbine turbine, float partialTick, PoseStack pose, MultiBufferSource buffers, int overlay) {
        BlockState state = turbine.getBlockState();
        Direction front = state.getValue(MachineBlock.Facing.FACING);
        boolean upright = turbine.kind == WindPower.Kind.UPRIGHT;
        var models = Minecraft.getInstance().getModelManager();
        int light = LevelRenderer.getLightColor(turbine.getLevel(), upright ? turbine.getBlockPos().above(2) : turbine.getBlockPos().relative(front));
        pose.pushPose();
        face(pose, front);
        if (upright) pose.translate(0, 2, 0);
        spin(pose, upright ? Direction.Axis.Y : Direction.Axis.Z, degrees(turbine.angle("down", partialTick)));
        model(models.getModel(upright ? UPRIGHT_MAST : WIND_HUB), state, pose, buffers, light, overlay);
        for (int i = 0; i < turbine.blades(); i++) {
            pose.pushPose();
            spin(pose, upright ? Direction.Axis.Y : Direction.Axis.Z, 360f / WindPower.BLADES * i);
            // A model cannot be longer than three blocks, so the long blade is made with its foot at the lowest place
            if (!upright) pose.translate(0, 1.5, 0);
            model(models.getModel(upright ? UPRIGHT_BLADE : WIND_BLADE), state, pose, buffers, light, overlay);
            pose.popPose();
        }
        pose.popPose();
    }

    /** What people see on a rack or behind the wire of a cage. */
    private static void things(Locker locker, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        boolean rack = locker.kind.shows() == RACK_PLACES;
        for (int i = 0; i < locker.shown().size(); i++) {
            ItemStack stack = locker.shown().get(i);
            if (stack.isEmpty()) continue;
            pose.pushPose();
            if (rack) {
                // Upright against the back, one beside the other, from the left of whoever stands in front. Guns are made lying down, with the barrel to the north
                AABB size = size(Minecraft.getInstance().getItemRenderer().getModel(stack, locker.getLevel(), null, i));
                boolean lies = size.getZsize() > size.getYsize();
                float scale = (float) Math.min(RACK_SIZE, RACK_HEIGHT / Math.max(size.getZsize(), size.getYsize()));
                pose.translate((13 - 2.5f * i) / 16, 3.3 / 16 + scale * (lies ? size.maxZ : -size.minY), 13.4 / 16 - scale * (lies ? size.maxY : size.maxZ));
                if (lies) pose.mulPose(Axis.XP.rotationDegrees(90));
                pose.scale(scale, scale, scale);
                pose.translate(-size.getCenter().x, 0, 0);
            } else {
                pose.translate((12.2f - 4.2f * (i % 3)) / 16, (i < 3 ? 10.2f : 3.5f) / 16, (7.5f + i % 2 * 1.6f) / 16);
                pose.mulPose(Axis.YP.rotationDegrees(180 + (i * 37 % 40 - 20)));
                pose.scale(CAGE_SIZE, CAGE_SIZE, CAGE_SIZE);
            }
            Minecraft.getInstance().getItemRenderer().renderStatic(stack, rack ? ItemDisplayContext.NONE : ItemDisplayContext.FIXED, light, overlay, pose, buffers, locker.getLevel(), i);
            pose.popPose();
        }
    }

    /** The space that a model takes up around the middle of its block. */
    private static AABB size(BakedModel model) {
        return SIZES.computeIfAbsent(model, m -> {
            Vector3f min = new Vector3f(Float.MAX_VALUE), max = new Vector3f(-Float.MAX_VALUE);
            for (BakedQuad quad : m.getQuads(null, null, RandomSource.create(0), ModelData.EMPTY, null)) for (int i = 0; i < 4; i++) {
                int at = i * quad.getVertices().length / 4;
                Vector3f corner = new Vector3f(Float.intBitsToFloat(quad.getVertices()[at]), Float.intBitsToFloat(quad.getVertices()[at + 1]), Float.intBitsToFloat(quad.getVertices()[at + 2]));
                min.min(corner);
                max.max(corner);
            }
            return min.x > max.x ? new AABB(-0.5, -0.5, -0.5, 0.5, 0.5, 0.5) : new AABB(min.x, min.y, min.z, max.x, max.y, max.z).move(-0.5, -0.5, -0.5);
        });
    }

    /** Where someone points at this machine, or null. */
    private static BlockHitResult aimed(MachineBlockEntity machine) {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.player != null && !minecraft.options.hideGui && minecraft.hitResult instanceof BlockHitResult hit && hit.getBlockPos().equals(machine.getBlockPos()) ? hit : null;
    }

    private static void outline(AABB box, PoseStack pose, MultiBufferSource buffers) { LevelRenderer.renderLineBox(pose, buffers.getBuffer(RenderType.lines()), box, 0.35f, 0.85f, 0.95f, 1); }

    /** Shows someone with a cogwheel where it would mesh with the one they point at. */
    private static void meshing(GearedShaft shaft, PoseStack pose, MultiBufferSource buffers) {
        BlockHitResult hit = shaft.gear() == null ? null : aimed(shaft);
        if (hit == null || Minecraft.getInstance().player.isSecondaryUseActive() || !(Minecraft.getInstance().player.getMainHandItem().getItem() instanceof CogwheelItem item)) return;
        BlockPos place = CogwheelItem.meshing(shaft.getLevel(), shaft.getBlockPos(), hit.getDirection(), hit.getLocation(), Minecraft.getInstance().player.getMainHandItem());
        if (place == null) return;
        double radius = LooseGear.radius(item.gear()), thin = 0.16;
        Direction.Axis axis = shaft.getBlockState().getValue(MachineBlock.Shaft.AXIS);
        outline(new AABB(place.subtract(shaft.getBlockPos()).getCenter(), place.subtract(shaft.getBlockPos()).getCenter())
                .inflate(axis == Direction.Axis.X ? thin : radius, axis == Direction.Axis.Y ? thin : radius, axis == Direction.Axis.Z ? thin : radius), pose, buffers);
    }

    /** Shows someone who has begun a chain where it would go, or that it cannot. */
    private static void tying(MachineBlockEntity machine, Chained chained, PoseStack pose, MultiBufferSource buffers) {
        Minecraft minecraft = Minecraft.getInstance();
        int from = ChainItem.start(minecraft.player, machine.getBlockPos());
        if (chained.wheel(from) == null || !(minecraft.hitResult instanceof BlockHitResult hit) || hit.getType() == HitResult.Type.MISS) return;
        Vec3 corner = Vec3.atLowerCornerOf(machine.getBlockPos()), start = chained.hub(from), end = hit.getLocation().subtract(corner);
        Chained other = machine.getLevel().getBlockEntity(hit.getBlockPos()) instanceof Chained found ? found : null;
        int to = other == null ? -1 : other.pointed(minecraft.player, hit.getLocation());
        if (other == chained && to == from) return;
        boolean fits = Chains.fault(machine.getLevel(), chained, from, other, to).isEmpty();
        if (fits) end = Vec3.atLowerCornerOf(hit.getBlockPos()).subtract(corner).add(other.hub(to));
        Vec3 way = end.subtract(start).normalize();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        float red = fits ? 0.35f : 1, green = fits ? 0.85f : 0.3f, blue = fits ? 0.95f : 0.2f;
        for (Vec3 point : List.of(start, end))
            lines.addVertex(pose.last(), point.toVector3f()).setColor(red, green, blue, 1).setNormal(pose.last(), (float) way.x, (float) way.y, (float) way.z);
    }

    /** Links all the way around two wheels, which move as fast as the teeth do. */
    private static void chain(MachineBlockEntity machine, Chained chained, int wheel, float partialTick, PoseStack pose, MultiBufferSource buffers, int overlay) {
        BlockPos at = machine.getBlockPos();
        Chains.End far = chained.chains().end(wheel);
        if (!(machine.getLevel().getBlockEntity(at.offset(far.way())) instanceof Chained other)) return;
        LooseGear here = chained.wheel(wheel), there = other.wheel(far.wheel());
        if (here == null || there == null) return;
        BakedModel link = Minecraft.getInstance().getModelManager().getModel(CHAIN_LINK);
        Direction.Axis axis = chained.axle(wheel);
        Vec3 start = chained.hub(wheel), way = Vec3.atLowerCornerOf(far.way()).add(other.hub(far.wheel())).subtract(start);
        // Wheels in gearboxes lie a little in front of the others or behind them.
        double aside = way.get(axis), length = way.with(axis, 0).length(), a = here.radius(), b = there.radius();
        Vec3 along = way.with(axis, 0).normalize(), axle = Vec3.ZERO.with(axis, 1), out = axle.cross(along);
        // Turned so that x runs along the chain, y away from the axle and z along it.
        Quaternionf frame = new Matrix3f(along.toVector3f(), out.toVector3f(), axle.toVector3f()).getNormalizedRotation(new Quaternionf());
        // The chain leaves both wheels at this angle from x, and goes straight in between.
        double leaves = Math.acos((a - b) / length), straight = Math.sqrt(length * length - (a - b) * (a - b)), near = 2 * (Math.PI - leaves) * a, whole = 2 * straight + near + 2 * leaves * b;
        float size = here.gear.size().cogwheel && there.gear.size().cogwheel ? 1 : SMALL_LINK;
        int links = (int) Math.round(whole / (LINK * size));
        double step = whole / links, moved = Math.toRadians(chained.angle(wheel, partialTick)) * a;
        moved -= Math.floor(moved / step) * step;
        BlockPos lit = null;
        int light = 0;
        for (int i = 0; i < links; i++) {
            // Turning by the right hand about the axle moves the outer side back toward the start. So this counts the way around from there.
            double s = i * step + moved, x, y, angle;
            if (s < straight) {
                angle = leaves;
                x = length + b * Math.cos(angle) - s * Math.sin(angle);
                y = b * Math.sin(angle) + s * Math.cos(angle);
            } else if (s < straight + near) {
                angle = leaves + (s - straight) / a;
                x = a * Math.cos(angle);
                y = a * Math.sin(angle);
            } else if (s < 2 * straight + near) {
                angle = -leaves;
                x = a * Math.cos(angle) + (s - straight - near) * Math.sin(leaves);
                y = a * Math.sin(angle) + (s - straight - near) * Math.cos(leaves);
            } else {
                angle = -leaves + (s - 2 * straight - near) / b;
                x = length + b * Math.cos(angle);
                y = b * Math.sin(angle);
            }
            Vec3 place = start.add(along.scale(x)).add(out.scale(y)).add(axle.scale(aside * Math.clamp(x / length, 0, 1)));
            BlockPos block = at.offset(Mth.floor(place.x), Mth.floor(place.y), Mth.floor(place.z));
            if (!block.equals(lit)) light = LevelRenderer.getLightColor(machine.getLevel(), machine.getLevel().getBlockEntity(lit = block) instanceof Gearbox box ? block.relative(box.front()) : block);
            pose.pushPose();
            pose.translate(place.x, place.y, place.z);
            pose.mulPose(frame);
            pose.mulPose(Axis.ZP.rotation((float) (angle - Math.PI / 2)));
            pose.scale(size, size, size);
            pose.translate(-0.5, -0.5, -0.5);
            model(link, machine.getBlockState(), pose, buffers, light, overlay);
            pose.popPose();
        }
    }

    /** A panel on the front or the back, which a new gearbox does not have. */
    private static void panel(Gearbox box, Direction side, PoseStack pose, MultiBufferSource buffers, int overlay) {
        Direction out = side == Direction.NORTH ? box.front() : box.front().getOpposite();
        pose.pushPose();
        face(pose, side);
        model(Minecraft.getInstance().getModelManager().getModel(box instanceof GearCase ? SHAFT_PANEL : PLAIN_PANEL), box.getBlockState(), pose, buffers, LevelRenderer.getLightColor(box.getLevel(), box.getBlockPos().relative(out)), overlay);
        pose.popPose();
    }

    /** Shows someone with a gear, a shaft or an empty hand which place in a gearbox they point at. */
    private static void aim(Gearbox box, float partialTick, PoseStack pose, MultiBufferSource buffers) {
        BlockHitResult hit = aimed(box);
        if (hit == null) return;
        ItemStack hand = Minecraft.getInstance().player.getMainHandItem();
        if (MeleeItem.wrench(hand)) {
            Direction side = box.face(hit.getLocation());
            Vec3 middle = Vec3.atCenterOf(side.getNormal()).subtract(Vec3.atLowerCornerOf(side.getNormal()).scale(0.5));
            outline(AABB.ofSize(middle, side.getAxis() == Direction.Axis.X ? 0.02 : 0.98, side.getAxis() == Direction.Axis.Y ? 0.02 : 0.98, side.getAxis() == Direction.Axis.Z ? 0.02 : 0.98), pose, buffers);
            return;
        }
        boolean chain = hand.getItem() instanceof ChainItem;
        boolean shaft = hand.is(Content.SHAFT.asItem());
        if (!shaft && !chain && !hand.isEmpty() && !Toothed.small(hand)) return;
        Gearbox.Pick pick = box.look(Minecraft.getInstance().player.getEyePosition(partialTick), hit.getLocation());
        if (pick == null || chain && box.taken(pick) < 0 || shaft && box.shaft(pick.place()) || hand.isEmpty() && box.taken(pick) < 0 && !box.shaft(pick.place())) return;
        outline(scaled(box.outline(pick, shaft || hand.isEmpty() && box.taken(pick) < 0 || !box.shaft(pick.place()))), pose, buffers);
    }

    private static AABB scaled(AABB box) { return new AABB(box.minX / 16, box.minY / 16, box.minZ / 16, box.maxX / 16, box.maxY / 16, box.maxZ / 16); }

    /** Parallel shafts, and the gears on them. */
    private static void gears(GearCase gears, float partialTick, PoseStack pose, MultiBufferSource buffers, int overlay) {
        BlockState state = gears.getBlockState();
        int light = LevelRenderer.getLightColor(gears.getLevel(), gears.getBlockPos().relative(gears.front()));
        double[] angles = gears.angles(partialTick);
        for (int place = 0; place < NineShafts.PLACES; place++) {
            if (!gears.shaft(place)) continue;
            for (int layer = 0; layer < NineShafts.LAYERS; layer++) {
                int at = NineShafts.gear(place, layer);
                double turned = angles[NineShafts.shaft(at)];
                // Every other shaft is turned by half a tooth, so that the gears fit into each other.
                float angle = degrees(turned(gears.front()) ? turned : -turned);
                boolean middle = place == NineShafts.MIDDLE;
                pose.pushPose();
                pose.translate(GearCase.x(place) / 16, GearCase.y(place) / 16, 0);
                if (middle || layer == 0) shaft(middle && layer == 0 ? GearCase.MEET + 0.2 : middle ? 0 : GearCase.FRONT, middle && layer == 1 ? GearCase.MEET - 0.2 : GearCase.BACK, 1, angle, state, pose, buffers, light, overlay);
                LooseGear gear = gears.gear(at);
                if (gear != null) {
                    pose.translate(0, 0, GearCase.z(at) / 16);
                    pose.mulPose(Axis.ZP.rotationDegrees(place % 2 == 0 ? angle : angle + 180f / gear.gear.size().teeth));
                    gear(gear, (float) Gearbox.SPACING / 16, GEAR_DEPTH, state, pose, buffers, light, overlay);
                }
                pose.popPose();
            }
        }
    }

    /** Whether the back of a gearbox lies at the high end of the axis that its shafts turn around. */
    private static boolean turned(Direction front) { return front.getAxisDirection() == Direction.AxisDirection.NEGATIVE; }

    /** Four shafts that come in from the sides, with a gear at the end of each. */
    private static void corner(CornerGearbox box, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        BlockState state = box.getBlockState();
        double[] angles = box.angles(partialTick);
        for (int side = 0; side < box.gears(); side++) {
            if (!box.shaft(side)) continue;
            Side way = box.way(side);
            float angle = degrees(way.dx + way.dy + way.dz > 0 ? angles[side] : -angles[side]);
            double depth = box.depth(side);
            LooseGear gear = box.gear(side);
            pose.pushPose();
            pose.translate(0.5, 0.5, 0.5);
            // From the top around to the right, as seen from the front, and then with z along the shaft to the outside.
            pose.mulPose(Axis.ZP.rotationDegrees(90 * side));
            pose.mulPose(Axis.XP.rotationDegrees(-90));
            shaft(depth, CornerGearbox.EDGE, CORNER_SHAFT, angle, state, pose, buffers, light, overlay);
            if (gear != null) {
                pose.translate(0, 0, depth / 16);
                pose.mulPose(Axis.ZP.rotationDegrees(side % 2 == 0 ? angle : angle + 180f / gear.gear.size().teeth));
                gear(gear, (float) Gearbox.SPACING / 16, CORNER_DEPTH, state, pose, buffers, light, overlay);
            }
            pose.popPose();
        }
    }

    /** Draws a thin shaft along z, from one distance to another in pixels. */
    private static void shaft(double from, double to, float size, float angle, BlockState state, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        pose.pushPose();
        pose.translate(0, 0, from / 16);
        pose.mulPose(Axis.ZP.rotationDegrees(angle));
        pose.scale(size, size, (float) (to - from) / 16);
        pose.translate(-0.5, -0.5, 0);
        model(Minecraft.getInstance().getModelManager().getModel(THIN_SHAFT), state, pose, buffers, light, overlay);
        pose.popPose();
    }

    /** Draws a gear around the origin, with its shaft along z. One without teeth is a little smaller. */
    private static void gear(LooseGear gear, float size, float depth, BlockState state, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        float across = gear.stripped() ? size * STRIPPED : size;
        pose.scale(across, across, depth);
        pose.translate(-0.5, -0.5, -0.5);
        model(Minecraft.getInstance().getItemRenderer().getItemModelShaper().getItemModel(gear.item()), state, pose, buffers, light, overlay);
    }

    private static float degrees(double angle) { return (float) (angle % 360); }

    private static int brighter(int a, int b) { return LightTexture.pack(Math.max(LightTexture.block(a), LightTexture.block(b)), Math.max(LightTexture.sky(a), LightTexture.sky(b))); }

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
    static void face(PoseStack pose, Direction facing) {
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(180 - facing.toYRot()));
        pose.translate(-0.5, -0.5, -0.5);
    }

    /** Turns something made to face north on a wall. */
    private static void mounted(PoseStack pose, BlockState state) {
        face(pose, state.getValue(MachineBlock.Facing.FACING));
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose(Axis.XP.rotationDegrees(switch (state.getValue(MachineBlock.Mounted.FACE)) {
            case WALL -> 0;
            case FLOOR -> 90;
            case CEILING -> -90;
        }));
        pose.translate(-0.5, -0.5, -0.5);
    }

    static void model(BakedModel model, BlockState state, PoseStack pose, MultiBufferSource buffers, int light, int overlay) { model(model, state, Look.PLAIN, pose, buffers, light, overlay); }

    private static void model(BakedModel model, BlockState state, Look look, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        ModelData data = ModelData.of(CellBank.SHOWN, look.cells());
        float red = (look.tint() >> 16 & 255) / 255f, green = (look.tint() >> 8 & 255) / 255f, blue = (look.tint() & 255) / 255f;
        var drawing = Minecraft.getInstance().getBlockRenderer().getModelRenderer();
        drawing.renderModel(pose.last(), buffers.getBuffer(RenderType.cutout()), state, model, red, green, blue, light, overlay, data, RenderType.cutout());
        if (Shine.active() && LampLight.glows(model)) drawing.renderModel(pose.last(), Shine.BUFFERS.getBuffer(Shine.PARTS), state, model, red, green, blue, light, overlay, data, RenderType.cutout());
    }

    static void block(BlockState state, Look look, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        model(Minecraft.getInstance().getBlockRenderer().getBlockModel(state), state, look, pose, buffers, light, overlay);
        Rotors.draw(state, port -> 0, side -> light, pose, buffers, overlay);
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
        boolean desk = terminal.getBlockState().is(Content.DESK_COMPUTER);
        if (desk) pose.translate(DESK_X / 16, DESK_Y / 16, DESK_Z / 16);
        else {
            pose.translate(0, HINGE_Y / 16, HINGE_Z / 16);
            pose.mulPose(Axis.XP.rotationDegrees(TILT));
            pose.translate(SCREEN_X / 16, (SCREEN_Y - HINGE_Y) / 16, (SCREEN_Z - HINGE_Z) / 16);
        }
        text(terminal.view(), (desk ? DESK_WIDTH : SCREEN_WIDTH) / 16 / (terminal.view().columns() * TerminalScreen.CELL), pose, buffers);
        pose.popPose();
    }

    private void screen(Laptop laptop, PoseStack pose, MultiBufferSource buffers) {
        if (!near(laptop, TEXT_RANGE) || !laptop.open() || !laptop.view().on()) return;
        pose.pushPose();
        face(pose, laptop.getBlockState().getValue(MachineBlock.Facing.FACING));
        pose.translate(0, LID_HINGE_Y / 16, LID_HINGE_Z / 16);
        pose.mulPose(Axis.XP.rotationDegrees(TILT));
        pose.translate(LID_X / 16, (LID_Y - LID_HINGE_Y) / 16, (LID_Z - LID_HINGE_Z) / 16);
        text(laptop.view(), LID_WIDTH / 16 / (laptop.view().columns() * TerminalScreen.CELL), pose, buffers);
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
        if (view.picture() != null && view.edit() == null) {
            Pictures.draw(pose, buffers, view.picture(), view.columns() * TerminalScreen.CELL, view.rows() * TerminalScreen.LINE);
            pose.translate(0, 0, -0.001f / scale);
        }
        List<String> lines = TerminalScreen.lines(view, "");
        for (int i = 0; i < lines.size(); i++) {
            float y = i * TerminalScreen.LINE;
            TerminalScreen.write(font, lines.get(i), 0xFF000000 | view.color(), (letter, x, color) -> {
                font.drawInBatch(letter, x, y, color, false, pose.last().pose(), buffers, Font.DisplayMode.POLYGON_OFFSET, 0, LightTexture.FULL_BRIGHT);
                if (Shine.active()) font.drawInBatch(letter, x, y, color, false, pose.last().pose(), Shine.into(Shine.BUFFERS), Font.DisplayMode.POLYGON_OFFSET, 0, LightTexture.FULL_BRIGHT);
            });
        }
    }

    @Override
    public AABB getRenderBoundingBox(MachineBlockEntity machine) {
        AABB box = new AABB(machine.getBlockPos());
        return switch (machine) {
            case Pulleys.Pulley pulley -> box.expandTowards(0, -64, 0);
            case Solar.Array array -> box.inflate(1, 0, 1).expandTowards(0, 2, 0);
            case WindPower.Turbine turbine -> turbine.kind == WindPower.Kind.UPRIGHT ? box.inflate(1, 0, 1).expandTowards(0, 3, 0) : box.inflate(3);
            case Peripherals.Panel panel -> box.inflate(Math.max(panel.display().wide(), panel.display().high()));
            // As far as a cogwheel or a chain around one reaches.
            case Chained chained -> {
                for (int wheel : chained.chains().first()) box = box.minmax(new AABB(machine.getBlockPos().offset(chained.chains().end(wheel).way())));
                yield box.inflate(1.6);
            }
            default -> box.inflate(0.1);
        };
    }

    @Override
    public boolean shouldRender(MachineBlockEntity machine, Vec3 camera) { return machine instanceof WindPower.Turbine ? machine.getBlockPos().closerToCenterThan(camera, WIND_RANGE) : BlockEntityRenderer.super.shouldRender(machine, camera); }

    @Override public boolean shouldRenderOffScreen(MachineBlockEntity machine) { return machine instanceof Pulleys.Pulley || machine instanceof Chained chained && (!chained.chains().first().isEmpty() || ChainItem.start(Minecraft.getInstance().player, machine.getBlockPos()) >= 0); }
}
