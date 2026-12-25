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
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import subvoid.api.Chain;
import subvoid.api.Gear;
import subvoid.api.NineShafts;
import subvoid.api.Side;
import subvoid.mod.Subvoid;
import subvoid.mod.content.Bearing;
import subvoid.mod.content.ChainItem;
import subvoid.mod.content.CogwheelItem;
import subvoid.mod.content.Content;
import subvoid.mod.content.CornerGearbox;
import subvoid.mod.content.Crank;
import subvoid.mod.content.GearCase;
import subvoid.mod.content.Gearbox;
import subvoid.mod.content.GearedShaft;
import subvoid.mod.content.LooseGear;
import subvoid.mod.content.MachineBlock;
import subvoid.mod.content.MachineBlockEntity;
import subvoid.mod.content.Peripherals;
import subvoid.mod.content.Pulleys;
import subvoid.mod.content.ScreenView;
import subvoid.mod.content.Spinning;
import subvoid.mod.content.Terminal;
import subvoid.mod.content.Toothed;
import subvoid.sim.hardware.Panels;

/** Draws the parts of machines that move or change: shafts, fan rotors, ropes and terminal screens. */
final class MachineRenderer implements BlockEntityRenderer<MachineBlockEntity> {
    static final ModelResourceLocation FAN_ROTOR = ModelResourceLocation.standalone(Subvoid.id("block/fan_rotor")),
            BEARING_PLATE = ModelResourceLocation.standalone(Subvoid.id("block/bearing_plate")),
            THIN_SHAFT = ModelResourceLocation.standalone(Subvoid.id("block/thin_shaft")),
            VALVE_WHEEL = ModelResourceLocation.standalone(Subvoid.id("block/valve_wheel_wheel")),
            WINCH_CRANK = ModelResourceLocation.standalone(Subvoid.id("block/hand_winch_crank")),
            CHAIN_LINK = ModelResourceLocation.standalone(Subvoid.id("block/chain_link"));
    /** The top left corner and the width of a terminal's text, in pixels, before its screen is tilted. */
    private static final float SCREEN_X = 13.6f, SCREEN_Y = 14.8f, SCREEN_Z = 5.9f, SCREEN_WIDTH = 11.4f;
    /** What the screen of a terminal is tilted around, in pixels, and how far. */
    private static final float HINGE_Y = 6.6f, HINGE_Z = 6, TILT = 22.5f;
    /** The edge around the glass of a display, and how far back the glass is, in blocks. */
    private static final float FRAME = 1.25f / 16, GLASS = 12.5f / 16;
    private static final int TEXT_RANGE = 12, GEAR_RANGE = 32;
    /** Thickness of a gear in a nine-shaft and in a corner gearbox, and of the shafts in the latter, compared to their models. */
    private static final float GEAR_DEPTH = 0.62f, CORNER_DEPTH = 0.35f, CORNER_SHAFT = 1.5f;
    /** From one link of a chain to the next, in blocks, and the size and thickness of the wheels that it runs on, compared to a small gear. */
    private static final double LINK = 0.2;
    private static final float SPROCKET = 0.85f, SPROCKET_DEPTH = 0.3f;
    private static final int CHAIN_RANGE = 48;
    private static final LooseGear WHEEL = LooseGear.of(Content.gear(new Gear(Gear.Grade.BASIC, Gear.Size.SMALL)));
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
                if (shaft.chain() != null) {
                    pose.translate(0.5, 0.5, 0.5);
                    if (axis != Direction.Axis.Z) pose.mulPose((axis == Direction.Axis.X ? Axis.YP : Axis.XP).rotationDegrees(90));
                    gear(WHEEL, SPROCKET, SPROCKET_DEPTH, state, pose, buffers, light, overlay);
                }
                pose.popPose();
                if (shaft.first()) chain(shaft, axis, partialTick, pose, buffers, overlay);
                meshing(shaft, pose, buffers);
                tying(shaft, pose, buffers);
            }
            case Crank crank -> {
                pose.pushPose();
                mounted(pose, state);
                Direction front = crank.front();
                pose.translate(0.5, 0.5, 0.5);
                pose.mulPose(Axis.ZP.rotationDegrees(angle(machine, turned(front) ? crank.rpm() : -crank.rpm(), partialTick)));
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
            case Gearbox box when near(box, GEAR_RANGE) -> {
                pose.pushPose();
                mounted(pose, state);
                if (box instanceof GearCase gears) gears(gears, partialTick, pose, buffers, overlay);
                else if (box instanceof CornerGearbox corner) corner(corner, partialTick, pose, buffers, light, overlay);
                aim(box, partialTick, pose, buffers);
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
        double radius = radius(item.gear()), thin = 0.16;
        Direction.Axis axis = shaft.getBlockState().getValue(MachineBlock.Shaft.AXIS);
        outline(new AABB(place.subtract(shaft.getBlockPos()).getCenter(), place.subtract(shaft.getBlockPos()).getCenter())
                .inflate(axis == Direction.Axis.X ? thin : radius, axis == Direction.Axis.Y ? thin : radius, axis == Direction.Axis.Z ? thin : radius), pose, buffers);
    }

    /** Shows someone who has begun a chain where it would go, or that it cannot. */
    private static void tying(GearedShaft shaft, PoseStack pose, MultiBufferSource buffers) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || !shaft.getBlockPos().equals(ChainItem.start(minecraft.player)) || !(minecraft.hitResult instanceof BlockHitResult hit) || hit.getType() == HitResult.Type.MISS) return;
        BlockPos at = shaft.getBlockPos(), to = hit.getBlockPos();
        if (to.equals(at)) return;
        boolean fits = GearedShaft.fault(shaft.getLevel(), at, to).isEmpty();
        Vec3 end = (fits ? to.getCenter() : hit.getLocation()).subtract(Vec3.atLowerCornerOf(at)), way = end.subtract(0.5, 0.5, 0.5).normalize();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        float red = fits ? 0.35f : 1, green = fits ? 0.85f : 0.3f, blue = fits ? 0.95f : 0.2f;
        for (Vec3 point : List.of(new Vec3(0.5, 0.5, 0.5), end))
            lines.addVertex(pose.last(), point.toVector3f()).setColor(red, green, blue, 1).setNormal(pose.last(), (float) way.x, (float) way.y, (float) way.z);
    }

    /** Links all the way around two shafts, which move as fast as the shafts turn. */
    private static void chain(GearedShaft shaft, Direction.Axis axis, float partialTick, PoseStack pose, MultiBufferSource buffers, int overlay) {
        BlockPos at = shaft.getBlockPos();
        if (!near(shaft, CHAIN_RANGE)) return;
        BakedModel link = Minecraft.getInstance().getModelManager().getModel(CHAIN_LINK);
        Vec3 way = Vec3.atLowerCornerOf(shaft.chain()), along = way.normalize(), axle = Vec3.atLowerCornerOf(Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE).getNormal()), out = axle.cross(along);
        // Turned so that x runs along the chain, y away from the shaft and z along the shaft.
        Quaternionf frame = new Matrix3f(along.toVector3f(), out.toVector3f(), axle.toVector3f()).getNormalizedRotation(new Quaternionf());
        double half = Math.PI * Chain.RADIUS, straight = way.length(), whole = 2 * (straight + half);
        int links = (int) Math.round(whole / LINK);
        double step = whole / links, turns = (shaft.getLevel().getGameTime() % 24_000 + partialTick) * shaft.rpm() / 1200, moved = turns * 2 * half;
        moved -= Math.floor(moved / step) * step;
        BlockPos lit = null;
        int light = 0;
        for (int i = 0; i < links; i++) {
            // Turning by the right hand about the shaft moves the outer side back toward the start. So this counts the way around from there.
            double s = i * step + moved, x, y, angle;
            if (s < straight) {
                x = straight - s;
                y = Chain.RADIUS;
                angle = 0;
            } else if (s < straight + half) {
                angle = (s - straight) / Chain.RADIUS;
                x = -Math.sin(angle) * Chain.RADIUS;
                y = Math.cos(angle) * Chain.RADIUS;
            } else if (s < 2 * straight + half) {
                x = s - straight - half;
                y = -Chain.RADIUS;
                angle = Math.PI;
            } else {
                angle = Math.PI + (s - 2 * straight - half) / Chain.RADIUS;
                x = straight - Math.sin(angle) * Chain.RADIUS;
                y = Math.cos(angle) * Chain.RADIUS;
            }
            Vec3 place = along.scale(x).add(out.scale(y)).add(0.5, 0.5, 0.5);
            BlockPos here = at.offset(Mth.floor(place.x), Mth.floor(place.y), Mth.floor(place.z));
            if (!here.equals(lit)) light = LevelRenderer.getLightColor(shaft.getLevel(), lit = here);
            pose.pushPose();
            pose.translate(place.x, place.y, place.z);
            pose.mulPose(frame);
            pose.mulPose(Axis.ZP.rotation((float) angle));
            pose.translate(-0.5, -0.5, -0.5);
            model(link, shaft.getBlockState(), pose, buffers, light, overlay);
            pose.popPose();
        }
    }

    /** Of a cogwheel, in blocks. A large and a small one fit a diagonal together. */
    private static double radius(Gear gear) { return gear.size() == Gear.Size.LARGE_COGWHEEL ? Math.sqrt(2) - 0.5 : 0.5; }

    /** Shows someone with a gear, a shaft or an empty hand which place in a gearbox they point at. */
    private static void aim(Gearbox box, float partialTick, PoseStack pose, MultiBufferSource buffers) {
        BlockHitResult hit = aimed(box);
        if (hit == null) return;
        ItemStack hand = Minecraft.getInstance().player.getMainHandItem();
        boolean shaft = hand.is(Content.SHAFT.asItem());
        if (!shaft && !hand.isEmpty() && !Toothed.small(hand)) return;
        Gearbox.Pick pick = box.look(Minecraft.getInstance().player.getEyePosition(partialTick), hit.getLocation());
        if (pick == null || shaft && box.shaft(pick.place()) || hand.isEmpty() && box.taken(pick) < 0 && !box.shaft(pick.place())) return;
        outline(scaled(box.outline(pick, shaft || hand.isEmpty() && box.taken(pick) < 0 || !box.shaft(pick.place()))), pose, buffers);
    }

    private static AABB scaled(AABB box) { return new AABB(box.minX / 16, box.minY / 16, box.minZ / 16, box.maxX / 16, box.maxY / 16, box.maxZ / 16); }

    /** Parallel shafts, and the gears on them. */
    private static void gears(GearCase gears, float partialTick, PoseStack pose, MultiBufferSource buffers, int overlay) {
        BlockState state = gears.getBlockState();
        int light = LevelRenderer.getLightColor(gears.getLevel(), gears.getBlockPos().relative(gears.front()));
        for (int place = 0; place < NineShafts.PLACES; place++) {
            if (!gears.shaft(place)) continue;
            for (int layer = 0; layer < NineShafts.LAYERS; layer++) {
                int at = NineShafts.gear(place, layer);
                double rpm = gears.rpm(NineShafts.shaft(at));
                // Every other shaft is turned by half a tooth, so that the gears fit into each other.
                float angle = angle(gears, turned(gears.front()) ? rpm : -rpm, partialTick);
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
        for (int side = 0; side < box.gears(); side++) {
            if (!box.shaft(side)) continue;
            Side way = box.way(side);
            float angle = angle(box, way.dx + way.dy + way.dz > 0 ? box.rpm(side) : -box.rpm(side), partialTick);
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
            case GearedShaft shaft when shaft.gear() != null -> box.inflate(1.6);
            case GearedShaft shaft when shaft.chain() != null -> box.minmax(new AABB(machine.getBlockPos().offset(shaft.chain()))).inflate(0.1);
            default -> box.inflate(0.1);
        };
    }

    @Override public boolean shouldRenderOffScreen(MachineBlockEntity machine) { return machine instanceof Pulleys.Pulley || machine instanceof GearedShaft shaft && (shaft.chain() != null || shaft.getBlockPos().equals(ChainItem.start(Minecraft.getInstance().player))); }
}
