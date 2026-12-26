package subvoid.mod.far;

import com.mojang.logging.LogUtils;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import net.minecraft.world.level.ChunkPos;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

/** What every chunk looked like when it was last in the game, kept in files beside those of the world. Safe to use from any thread. */
final class Known {
    private static final Logger LOG = LogUtils.getLogger();
    private static final int VERSION = 1;
    /** Chunks along the side of what one file holds. */
    private static final int SIDE = 32;
    /** Files that stay in memory. */
    private static final int MOST = 96;

    private static final class Region {
        final Patch[] patches = new Patch[SIDE * SIDE];
        boolean changed;
        long used;
    }

    private final Path folder;
    private final Kinds kinds;
    private final Map<Long, Region> regions = new HashMap<>();
    private long clock;

    Known(Path folder, Kinds kinds) {
        this.folder = folder;
        this.kinds = kinds;
    }

    synchronized @Nullable Patch get(int chunkX, int chunkZ) { return region(chunkX, chunkZ).patches[at(chunkX, chunkZ)]; }

    /** Returns whether it looks different now. */
    synchronized boolean put(int chunkX, int chunkZ, Patch patch) {
        Region region = region(chunkX, chunkZ);
        if (patch.same(region.patches[at(chunkX, chunkZ)])) return false;
        region.patches[at(chunkX, chunkZ)] = patch;
        region.changed = true;
        return true;
    }

    private static int at(int chunkX, int chunkZ) { return Math.floorMod(chunkX, SIDE) * SIDE + Math.floorMod(chunkZ, SIDE); }

    private Region region(int chunkX, int chunkZ) {
        long key = ChunkPos.asLong(Math.floorDiv(chunkX, SIDE), Math.floorDiv(chunkZ, SIDE));
        Region region = regions.get(key);
        if (region == null) {
            if (regions.size() >= MOST) forget();
            region = read(key);
            regions.put(key, region);
        }
        region.used = ++clock;
        return region;
    }

    /** Makes room by letting go of what nobody asked for lately. */
    private void forget() {
        List<Map.Entry<Long, Region>> old = new ArrayList<>(regions.entrySet());
        old.sort(Comparator.comparingLong(entry -> entry.getValue().used));
        for (var entry : old.subList(0, old.size() / 4)) {
            if (entry.getValue().changed && !write(entry.getKey(), entry.getValue())) continue;
            regions.remove(entry.getKey());
        }
    }

    synchronized void save() { regions.forEach((key, region) -> { if (region.changed) write(key, region); }); }

    private Path file(long key) { return folder.resolve("r." + ChunkPos.getX(key) + "." + ChunkPos.getZ(key) + ".far"); }

    private Region read(long key) {
        Region region = new Region();
        Path file = file(key);
        if (!Files.exists(file)) return region;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(file))))) {
            if (in.readInt() != VERSION) return region;
            short[] names = new short[in.readUnsignedShort()];
            for (int i = 0; i < names.length; i++) names[i] = kinds.read(in.readUTF());
            for (int i = 0; i < region.patches.length; i++) if (in.readBoolean()) region.patches[i] = Patch.read(in, names);
            return region;
        } catch (IOException | RuntimeException e) {
            // Only a picture of the world. It comes back as people walk through it
            LOG.warn("Could not read far land from {}", file, e);
            return new Region();
        }
    }

    private boolean write(long key, Region region) {
        Path file = file(key), fresh = file.resolveSibling(file.getFileName() + ".new");
        Map<Short, Integer> numbers = new HashMap<>();
        List<Short> names = new ArrayList<>();
        Patch.Rename rename = kind -> numbers.computeIfAbsent(kind, k -> {
            names.add(k);
            return names.size() - 1;
        });
        for (Patch patch : region.patches) if (patch != null) patch.names(rename);
        try {
            Files.createDirectories(folder);
            try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(fresh))))) {
                out.writeInt(VERSION);
                out.writeShort(names.size());
                for (short name : names) out.writeUTF(kinds.name(name));
                for (Patch patch : region.patches) {
                    out.writeBoolean(patch != null);
                    if (patch != null) patch.write(out, rename);
                }
            }
            Files.move(fresh, file, StandardCopyOption.REPLACE_EXISTING);
            region.changed = false;
            return true;
        } catch (IOException e) {
            LOG.warn("Could not write far land to {}", file, e);
            return false;
        }
    }
}
