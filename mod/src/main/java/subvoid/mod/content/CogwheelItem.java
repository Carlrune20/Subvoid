package subvoid.mod.content;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import subvoid.api.BlockKey;
import subvoid.api.Gear;
import subvoid.mod.Convert;

/**
 * A big cogwheel. It goes on a shaft, or anywhere on a short axle of its own. Someone who clicks on another cogwheel puts it where the
 * two mesh.
 */
public final class CogwheelItem extends BlockItem implements Toothed {
    /** How far from the middle a click is still on the axle, in blocks. */
    private static final double AXLE = 0.19;
    private final Gear gear;

    CogwheelItem(Block shaft, Properties properties, Gear gear) {
        super(shaft, properties.durability(LooseGear.STRIPPED));
        this.gear = gear;
    }

    @Override public Gear gear() { return gear; }
    @Override public String getDescriptionId() { return getOrCreateDescriptionId(); }

    /** The block belongs to the item for a bare shaft. */
    @Override public void registerBlocks(Map<Block, Item> items, Item item) {}

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) { describe(stack, lines); }

    /** Whether nothing with teeth is in the way of a wheel here. */
    static boolean room(Level level, BlockPos at, Direction.Axis axis, Gear gear) {
        return around(axis).allMatch(way -> !(level.getBlockEntity(at.offset(Convert.pos(way))) instanceof GearedShaft other) || other.gear() == null || other.axis() != axis
                || other.gear().gear.size().teeth + gear.size().teeth <= Gear.between(way));
    }

    /** All eight ways to a wheel in the same plane. */
    private static Stream<BlockKey> around(Direction.Axis axis) {
        return Gear.REACH.stream().filter(way -> axis.choose(way.x(), way.y(), way.z()) == 0).flatMap(way -> Stream.of(way, new BlockKey(0, 0, 0).minus(way)));
    }

    /** Where a wheel in someone's hand would mesh with the one they point at, on the side that they point at. Null if there is no such place. */
    public static @Nullable BlockPos meshing(Level level, BlockPos at, Direction face, Vec3 point, ItemStack stack) {
        if (!(stack.getItem() instanceof CogwheelItem item) || !(level.getBlockEntity(at) instanceof GearedShaft shaft) || shaft.gear() == null) return null;
        Direction.Axis axis = shaft.axis();
        Vec3 out = point.subtract(at.getCenter());
        out = out.with(axis, 0);
        if (face.getAxis() == axis && out.length() < AXLE) return null;
        Vec3 aim = out;
        return around(axis).filter(way -> Gear.between(way) == shaft.gear().gear.size().teeth + item.gear.size().teeth)
                .sorted(Comparator.comparingDouble(way -> -aim.dot(new Vec3(way.x(), way.y(), way.z())))).map(way -> at.offset(Convert.pos(way)))
                .filter(place -> free(level, place, axis) && room(level, place, axis, item.gear)).findFirst().orElse(null);
    }

    private static boolean free(Level level, BlockPos at, Direction.Axis axis) {
        return level.getBlockState(at).canBeReplaced() || level.getBlockEntity(at) instanceof GearedShaft shaft && shaft.gear() == null && shaft.axis() == axis;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        ItemStack stack = context.getItemInHand();
        BlockPos place = player != null && player.isSecondaryUseActive() ? null : meshing(level, context.getClickedPos(), context.getClickedFace(), context.getClickLocation(), stack);
        if (place == null) return super.useOn(context);
        if (level.getBlockEntity(place) instanceof GearedShaft shaft) {
            if (!level.isClientSide && player != null) shaft.insert(player, stack);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        Direction along = Direction.fromAxisAndDirection(((GearedShaft) level.getBlockEntity(context.getClickedPos())).axis(), Direction.AxisDirection.POSITIVE);
        return place(new BlockPlaceContext(level, player, context.getHand(), stack, new BlockHitResult(place.getCenter(), along, place, true)));
    }

    @Override
    protected BlockState getPlacementState(BlockPlaceContext context) {
        BlockState state = super.getPlacementState(context);
        if (state == null || room(context.getLevel(), context.getClickedPos(), state.getValue(MachineBlock.Shaft.AXIS), gear)) return state;
        if (context.getPlayer() != null && context.getLevel().isClientSide) context.getPlayer().displayClientMessage(Component.translatable("subvoid.gear.too_close"), true);
        return null;
    }

    @Override
    protected boolean updateCustomBlockEntityTag(BlockPos pos, Level level, @Nullable Player player, ItemStack stack, BlockState state) {
        if (level.getBlockEntity(pos) instanceof GearedShaft shaft) shaft.start(LooseGear.of(stack));
        return super.updateCustomBlockEntityTag(pos, level, player, stack, state);
    }
}
