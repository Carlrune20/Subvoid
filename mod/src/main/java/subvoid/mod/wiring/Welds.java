/*
 * Adapted from BlockMovementChecksImpl in Create, https://github.com/Creators-of-Create/Create
 * at commit c09e7a396d1a979ccd8637fd85551fa54132c33a, src/main/java/com/simibubi/create/impl/contraption
 * Copyright (c) The Create Team / The Creators of Create. MIT licence, see licenses/Create.md.
 */
package subvoid.mod.wiring;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.BasePressurePlateBlock;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.BaseTorchBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.DiodeBlock;
import net.minecraft.world.level.block.GrindstoneBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.RedStoneWireBlock;
import net.minecraft.world.level.block.RedstoneWallTorchBlock;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.attachment.AttachmentType;
import org.jetbrains.annotations.Nullable;
import subvoid.api.BlockKey;
import subvoid.api.Side;
import subvoid.blueprint.Area;
import subvoid.blueprint.Welded;
import subvoid.mod.Convert;

/** Welded boxes in a world. Every chunk that a box touches holds it, and sends it to clients. */
public final class Welds {
    private static final Codec<Area> AREA = Codec.INT.listOf(6, 6).xmap(l -> Area.between(new BlockKey(l.get(0), l.get(1), l.get(2)), new BlockKey(l.get(3), l.get(4), l.get(5))),
            a -> List.of(a.min().x(), a.min().y(), a.min().z(), a.max().x(), a.max().y(), a.max().z()));
    public static final Codec<List<Area>> CODEC = AREA.listOf();
    private static final Supplier<AttachmentType<List<Area>>> WELDS = WireStorage.ATTACHMENTS.register("welds",
            () -> AttachmentType.<List<Area>>builder(() -> List.of()).serialize(CODEC, welds -> !welds.isEmpty()).sync(ByteBufCodecs.fromCodecWithRegistries(CODEC)).build());

    private Welds() {}

    /** Makes sure that the storage is registered. */
    static void register() {}

    public static List<Area> in(LevelChunk chunk) { return chunk.getExistingData(WELDS).orElse(List.of()); }

    /** The boxes that cover a block. */
    public static List<Area> at(Level level, BlockKey at) { return in(level.getChunk(at.x() >> 4, at.z() >> 4)).stream().filter(g -> g.contains(at)).toList(); }

    /** What moves together with a block. */
    public static Welded welded(Level level, BlockPos first) { return Welded.to(Convert.key(first), blocks(level)); }

    public static Welded.Blocks blocks(Level level) {
        return new Welded.Blocks() {
            @Override
            public boolean movable(BlockKey at) {
                BlockPos pos = Convert.pos(at);
                BlockState state = level.getBlockState(pos);
                return support(state) != null || !state.canBeReplaced() && !state.getCollisionShape(level, pos).isEmpty();
            }

            @Override
            public @Nullable Side hangsOn(BlockKey at) {
                Direction side = support(level.getBlockState(Convert.pos(at)));
                return side == null ? null : Convert.side(side);
            }

            @Override public List<Area> welds(BlockKey at) { return at(level, at); }
        };
    }

    /** The side that a block hangs or lies on, or null if it stands by itself. */
    private static @Nullable Direction support(BlockState state) {
        Block block = state.getBlock();
        if (state.hasProperty(BlockStateProperties.ATTACH_FACE) && state.hasProperty(BlockStateProperties.HORIZONTAL_FACING) && !(block instanceof GrindstoneBlock))
            return switch (state.getValue(BlockStateProperties.ATTACH_FACE)) {
                case FLOOR -> Direction.DOWN;
                case CEILING -> Direction.UP;
                case WALL -> state.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite();
            };
        if (state.hasProperty(BlockStateProperties.HANGING)) return state.getValue(BlockStateProperties.HANGING) ? Direction.UP : Direction.DOWN;
        if (block instanceof LadderBlock || block instanceof WallTorchBlock || block instanceof RedstoneWallTorchBlock || block instanceof WallSignBlock)
            return state.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite();
        boolean lies = block instanceof BaseTorchBlock || block instanceof StandingSignBlock || block instanceof BasePressurePlateBlock || block instanceof BaseRailBlock
                || block instanceof DiodeBlock || block instanceof RedStoneWireBlock || block instanceof CarpetBlock;
        return lies ? Direction.DOWN : null;
    }

    public static void add(Level level, Area area) {
        for (LevelChunk chunk : chunks(level, area)) {
            if (in(chunk).contains(area)) continue;
            List<Area> welds = new ArrayList<>(in(chunk));
            welds.add(area);
            chunk.setData(WELDS, List.copyOf(welds));
        }
    }

    /** The box of a site that turns about its lowest corner and goes here. */
    public static Area moved(Area area, int quarters, BlockKey origin) { return Area.between(area.min().turned(quarters).plus(origin), area.max().turned(quarters).plus(origin)); }

    /** Puts boxes into one chunk while the world is being made. Each chunk that they reach has to get them too. */
    public static void generate(WorldGenLevel level, ChunkPos at, List<Area> areas) {
        List<Area> here = areas.stream().filter(area -> area.max().x() >> 4 >= at.x && area.min().x() >> 4 <= at.x && area.max().z() >> 4 >= at.z && area.min().z() >> 4 <= at.z).toList();
        if (here.isEmpty()) return;
        ChunkAccess chunk = level.getChunk(at.x, at.z);
        List<Area> all = new ArrayList<>(chunk.getData(WELDS));
        all.addAll(here);
        chunk.setData(WELDS, List.copyOf(all));
    }

    public static void remove(Level level, Area area) {
        for (LevelChunk chunk : chunks(level, area)) if (in(chunk).contains(area)) chunk.setData(WELDS, in(chunk).stream().filter(g -> !g.equals(area)).toList());
    }

    private static List<LevelChunk> chunks(Level level, Area area) {
        return ChunkPos.rangeClosed(new ChunkPos(area.min().x() >> 4, area.min().z() >> 4), new ChunkPos(area.max().x() >> 4, area.max().z() >> 4)).map(c -> level.getChunk(c.x, c.z)).toList();
    }
}
