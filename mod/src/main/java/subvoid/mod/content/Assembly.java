package subvoid.mod.content;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import subvoid.api.BlockKey;
import subvoid.api.Cell;
import subvoid.api.PortKey;
import subvoid.api.Side;
import subvoid.api.Span;
import subvoid.api.Wire;
import subvoid.blueprint.Area;
import subvoid.blueprint.Welded;
import subvoid.mod.Convert;
import subvoid.mod.wiring.Welds;
import subvoid.mod.wiring.WireStorage;
import subvoid.mod.wiring.Wiring;

/** Welded blocks that have been taken out of the world to move, with what they contain, their welds and the wires between them. */
record Assembly(List<Piece> pieces, List<Area> welds, List<Wire> wires) {
    static final Assembly NONE = new Assembly(List.of(), List.of(), List.of());
    /** Tells clients, but wakes no neighbours and drops nothing. */
    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

    /** One block. Its position is relative to the assembly's origin, and clients see how it looks. */
    record Piece(BlockPos at, BlockState state, @Nullable CompoundTag data, Look look) {}

    /** Looks at the blocks without touching them. */
    static Assembly look(Level level, Welded welded, BlockPos origin) {
        return new Assembly(welded.blocks().stream().map(at -> new Piece(Convert.pos(at).subtract(origin), level.getBlockState(Convert.pos(at)), null, Look.of(level.getBlockEntity(Convert.pos(at))))).toList(), List.of(), List.of());
    }

    /** Whether the same blocks still stand there. Lights may have gone on or off. */
    boolean stands(Level level, BlockPos origin) { return pieces.stream().allMatch(p -> level.getBlockState(origin.offset(p.at)).is(p.state.getBlock())); }

    /** Takes the blocks out of the world. */
    Assembly lift(ServerLevel level, BlockPos origin) {
        BlockKey back = new BlockKey(0, 0, 0).minus(Convert.key(origin));
        List<BlockPos> places = pieces.stream().map(p -> origin.offset(p.at)).toList();
        Welded welded = Welds.welded(level, places.getFirst());
        List<Wire> wires = Wiring.take(level, places);
        List<Piece> taken = new ArrayList<>();
        for (Piece piece : pieces) {
            BlockPos at = origin.offset(piece.at);
            BlockEntity entity = level.getBlockEntity(at);
            taken.add(new Piece(piece.at, level.getBlockState(at), entity == null ? null : entity.saveWithFullMetadata(level.registryAccess()), Look.of(entity)));
            // Without its contents a block has nothing to drop.
            if (entity != null) level.removeBlockEntity(at);
        }
        welded.welds().forEach(area -> Welds.remove(level, area));
        // What stood in water leaves it behind
        for (BlockPos at : places) level.setBlock(at, level.getFluidState(at).createLegacyBlock(), QUIET);
        Wiring.adapt(level, places);
        return new Assembly(List.copyOf(taken), welded.trimmed().stream().map(area -> moved(area, back)).toList(), wires.stream().map(wire -> moved(wire, back)).toList());
    }

    /** Puts the blocks into the world. */
    void place(ServerLevel level, BlockPos origin) {
        BlockKey shift = Convert.key(origin);
        for (Piece piece : pieces) {
            BlockPos at = origin.offset(piece.at);
            if (!level.getBlockState(at).canBeReplaced()) level.destroyBlock(at, true);
            BlockState state = piece.state.hasProperty(BlockStateProperties.WATERLOGGED) ? piece.state.setValue(BlockStateProperties.WATERLOGGED, level.getFluidState(at).isSourceOfType(Fluids.WATER)) : piece.state;
            level.setBlock(at, state, QUIET);
            BlockEntity entity = piece.data == null ? null : level.getBlockEntity(at);
            if (entity != null) {
                entity.loadWithComponents(piece.data, level.registryAccess());
                entity.setChanged();
                level.sendBlockUpdated(at, state, state, Block.UPDATE_CLIENTS);
            }
        }
        welds.forEach(area -> Welds.add(level, moved(area, shift)));
        wires.forEach(wire -> Wiring.add(level, moved(wire, shift)));
        Wiring.adapt(level, pieces.stream().map(p -> origin.offset(p.at)).toList());
    }

    /** The same blocks after a turn about the assembly's origin, or null if one of them cannot stand that way. See {@link Turn}. */
    @Nullable Assembly turned(Level level, Direction axis, int quarters) {
        Side front = Convert.side(axis);
        Map<BlockState, Optional<BlockState>> states = new HashMap<>();
        List<Piece> turned = new ArrayList<>();
        for (Piece piece : pieces) {
            BlockState state = states.computeIfAbsent(piece.state, s -> Optional.ofNullable(Turn.state(level, s, axis, quarters))).orElse(null);
            if (state == null) return null;
            turned.add(new Piece(Turn.block(piece.at, axis, quarters), state, piece.data == null ? null : Chains.turned(piece.data, axis, quarters), piece.look));
        }
        return new Assembly(List.copyOf(turned), welds.stream().map(area -> Area.between(area.min().about(front, quarters), area.max().about(front, quarters))).toList(),
                wires.stream().map(wire -> {
                    List<Span> spans = wire.spans().stream().map(span -> new Span(span.from().about(front, quarters), span.to().about(front, quarters), span.sag())).toList();
                    List<Cell> corners = wire.corners().stream().map(c -> c.about(front, quarters)).toList();
                    // One that tips over hangs another way than before.
                    if (axis.getAxis() != Direction.Axis.Y && !spans.isEmpty()) {
                        spans = spans.stream().map(span -> Span.loose(span.from(), span.to())).toList();
                        corners = Wire.hung(corners, spans);
                    }
                    return new Wire(UUID.randomUUID(), wire.type(), wire.bus(), turned(wire.a(), front, quarters), turned(wire.b(), front, quarters), wire.capacity(), corners, spans);
                }).toList());
    }

    private static PortKey turned(PortKey port, Side axis, int quarters) { return port.port().isEmpty() ? port : new PortKey(port.block().about(axis, quarters), port.port()); }

    private static Area moved(Area area, BlockKey by) { return new Area(area.min().plus(by), area.max().plus(by)); }

    private static Wire moved(Wire wire, BlockKey by) {
        return new Wire(UUID.randomUUID(), wire.type(), wire.bus(), moved(wire.a(), by), moved(wire.b(), by), wire.capacity(), wire.corners().stream().map(c -> c.plus(by)).toList(),
                wire.spans().stream().map(span -> new Span(span.from().plus(by), span.to().plus(by), span.sag())).toList());
    }

    /** A loose end belongs to no block, so it does not move. */
    private static PortKey moved(PortKey port, BlockKey by) { return port.port().isEmpty() ? port : new PortKey(port.block().plus(by), port.port()); }

    /** What people bump into, in as few boxes as possible. */
    List<AABB> boxes() {
        VoxelShape all = Shapes.empty();
        for (Piece p : pieces) all = Shapes.or(all, p.state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).move(p.at.getX(), p.at.getY(), p.at.getZ()));
        return all.toAabbs();
    }

    // Saving and sending

    CompoundTag save() {
        ListTag list = new ListTag();
        for (Piece piece : pieces) {
            CompoundTag tag = new CompoundTag();
            tag.putLong("at", piece.at.asLong());
            tag.put("state", NbtUtils.writeBlockState(piece.state));
            if (piece.data != null) tag.put("data", piece.data);
            if (!piece.look.equals(Look.PLAIN)) tag.putIntArray("cells", piece.look.numbers());
            list.add(tag);
        }
        CompoundTag tag = new CompoundTag();
        tag.put("blocks", list);
        tag.put("welds", Welds.CODEC.encodeStart(NbtOps.INSTANCE, welds).getOrThrow());
        tag.put("wires", WireStorage.CODEC.encodeStart(NbtOps.INSTANCE, wires).getOrThrow());
        return tag;
    }

    static Assembly load(Level level, CompoundTag tag) {
        HolderGetter<Block> blocks = level.holderLookup(Registries.BLOCK);
        List<Piece> pieces = new ArrayList<>();
        for (Tag each : tag.getList("blocks", Tag.TAG_COMPOUND)) {
            CompoundTag piece = (CompoundTag) each;
            pieces.add(new Piece(BlockPos.of(piece.getLong("at")), NbtUtils.readBlockState(blocks, piece.getCompound("state")), piece.contains("data") ? piece.getCompound("data") : null, Look.of(piece.getIntArray("cells"))));
        }
        return new Assembly(List.copyOf(pieces), Welds.CODEC.parse(NbtOps.INSTANCE, tag.get("welds")).result().orElse(List.of()),
                WireStorage.CODEC.parse(NbtOps.INSTANCE, tag.get("wires")).result().orElse(List.of()));
    }

    /** Sends what a client needs to draw it and bump into it. */
    void write(RegistryFriendlyByteBuf buffer) {
        buffer.writeVarInt(pieces.size());
        for (Piece piece : pieces) {
            buffer.writeBlockPos(piece.at);
            buffer.writeVarInt(Block.getId(piece.state));
            buffer.writeVarIntArray(piece.look.numbers());
        }
        ByteBufCodecs.fromCodecWithRegistries(WireStorage.CODEC).encode(buffer, wires);
    }

    static Assembly read(RegistryFriendlyByteBuf buffer) {
        List<Piece> pieces = new ArrayList<>();
        for (int left = buffer.readVarInt(); left > 0; left--) pieces.add(new Piece(buffer.readBlockPos(), Block.stateById(buffer.readVarInt()), null, Look.of(buffer.readVarIntArray())));
        return new Assembly(List.copyOf(pieces), List.of(), ByteBufCodecs.fromCodecWithRegistries(WireStorage.CODEC).decode(buffer));
    }
}
