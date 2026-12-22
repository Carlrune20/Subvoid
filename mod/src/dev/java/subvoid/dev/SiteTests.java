package subvoid.dev;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import subvoid.api.BlockKey;
import subvoid.api.Cell;
import subvoid.api.Wire;
import subvoid.blueprint.Area;
import subvoid.blueprint.BlockRef;
import subvoid.blueprint.Site;
import subvoid.blueprint.SiteFile;
import subvoid.mod.Convert;
import subvoid.mod.Subvoid;
import subvoid.mod.content.MachineBlock;
import subvoid.mod.content.MachineBlockEntity;
import subvoid.mod.wiring.SitePlacer;
import subvoid.mod.wiring.WireStorage;

/** A room made in the block editor, exported by it, and built in a real world. */
@GameTestHolder(Subvoid.ID)
@PrefixGameTestTemplate(false)
public final class SiteTests {
    private static final String ROOM = "test-room";
    private static final BlockKey LAMP = new BlockKey(5, 3, 1), SWITCHED_LAMP = new BlockKey(8, 3, 1), SWITCH = new BlockKey(7, 2, 1), FAN = new BlockKey(1, 1, 6);

    private SiteTests() {}

    @GameTest(template = "empty")
    public static void roomFacingNorth(GameTestHelper t) throws IOException { build(t, Rotation.NONE, new BlockPos(1, 0, 1)); }

    @GameTest(template = "empty")
    public static void roomTurnedOnce(GameTestHelper t) throws IOException { build(t, Rotation.CLOCKWISE_90, new BlockPos(12, 0, 1)); }

    @GameTest(template = "empty")
    public static void roomTurnedTwice(GameTestHelper t) throws IOException { build(t, Rotation.CLOCKWISE_180, new BlockPos(12, 0, 12)); }

    @GameTest(template = "empty")
    public static void roomTurnedThreeTimes(GameTestHelper t) throws IOException { build(t, Rotation.COUNTERCLOCKWISE_90, new BlockPos(1, 0, 12)); }

    @GameTest(template = "empty")
    public static void placeCommandReadsTheSitesFolder(GameTestHelper t) throws IOException {
        Path folder = FMLPaths.GAMEDIR.get().resolve("sites");
        Files.createDirectories(folder);
        NbtIo.writeCompressed(room(), folder.resolve(ROOM + ".nbt"));
        BlockPos at = t.absolutePos(new BlockPos(1, 0, 1));
        var server = t.getLevel().getServer();
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),
                "subvoid place " + ROOM + " " + at.getX() + " " + at.getY() + " " + at.getZ() + " none");
        t.startSequence().thenIdle(25).thenExecute(() -> t.assertTrue(active(t.getLevel(), world(LAMP, 0, at)), "The lamp is off")).thenSucceed();
    }

    static CompoundTag room() throws IOException { return site(ROOM); }

    static CompoundTag site(String name) throws IOException {
        try (InputStream in = SiteTests.class.getResourceAsStream("/subvoid_sites/" + name + ".nbt")) {
            return NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
        }
    }

    private static void build(GameTestHelper t, Rotation rotation, BlockPos corner) throws IOException {
        Site site;
        try (InputStream in = SiteTests.class.getResourceAsStream("/subvoid_sites/" + ROOM + ".site.json")) {
            site = SiteFile.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
        ServerLevel level = t.getLevel();
        BlockPos origin = t.absolutePos(corner);
        int quarters = rotation.ordinal();
        SitePlacer.place(level, room(), origin, rotation);

        Area.of(site.size()).each(at -> {
            BlockRef expected = site.get(at).turned(quarters, false);
            BlockState state = level.getBlockState(world(at, quarters, origin));
            t.assertTrue(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString().equals(expected.id()), "Expected " + expected + ", found " + state);
            for (Map.Entry<String, String> p : expected.properties().entrySet())
                t.assertTrue(state.getProperties().stream().anyMatch(q -> q.getName().equals(p.getKey()) && state.getValue(q).toString().equals(p.getValue())),
                        "Expected " + expected + ", found " + state);
        });
        Set<Object> expected = new HashSet<>();
        site.wires().forEach(w -> expected.add(w.path().stream().map((Cell c) -> c.turned(quarters).plus(Convert.key(origin))).toList()));

        t.startSequence()
                // Makes the game check every wire against its own rules.
                .thenExecute(() -> Area.of(site.size()).each(at -> {
                    BlockPos pos = world(at, quarters, origin);
                    level.updateNeighborsAt(pos, level.getBlockState(pos).getBlock());
                }))
                .thenIdle(25).thenExecute(() -> {
                    Set<Object> found = new HashSet<>();
                    for (int x = -11; x <= 11; x++) for (int z = -11; z <= 11; z++)
                        for (Wire wire : level.getChunkAt(origin.offset(x, 0, z)).getData(WireStorage.WIRES)) found.add(wire.corners());
                    t.assertTrue(found.containsAll(expected), "Only " + found.stream().filter(expected::contains).count() + " of " + expected.size() + " wires are left");
                    for (BlockKey lit : new BlockKey[] {LAMP, SWITCHED_LAMP, FAN}) t.assertTrue(active(level, world(lit, quarters, origin)), "Not running: " + lit);
                    ((MachineBlockEntity) level.getBlockEntity(world(SWITCH, quarters, origin))).use();
                }).thenIdle(3).thenExecute(() -> {
                    t.assertTrue(!active(level, world(SWITCHED_LAMP, quarters, origin)), "The switch does nothing");
                    t.assertTrue(active(level, world(LAMP, quarters, origin)), "The switch reaches the wrong lamp");
                }).thenSucceed();
    }

    static BlockPos world(BlockKey at, int quarters, BlockPos origin) { return Convert.pos(at.turned(quarters).plus(Convert.key(origin))); }

    private static boolean active(ServerLevel level, BlockPos at) { return level.getBlockState(at).getValue(MachineBlock.Facing.ACTIVE); }
}
