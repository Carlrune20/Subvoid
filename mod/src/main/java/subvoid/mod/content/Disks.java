package subvoid.mod.content;

import java.util.HashMap;
import java.util.Map;
import java.util.function.ObjDoubleConsumer;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import subvoid.mod.Subvoid;
import subvoid.sim.shell.Disk;
import subvoid.sim.shell.Lodestar;
import subvoid.sim.shell.Software;

/**
 * Keeps the contents of disks on the server, one file per disk, the way Minecraft keeps maps. A disk item holds only a number,
 * so its contents are never sent to players who carry it.
 */
public final class Disks {
    private static final String COUNTER = Subvoid.ID + "_disks";
    static final String INSTALL_LABEL = "lodestar";

    private Disks() {}

    private static final class Counter extends SavedData {
        private int next = 1;

        static Counter load(CompoundTag tag, HolderLookup.Provider registries) {
            Counter counter = new Counter();
            counter.next = tag.getInt("next");
            return counter;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            tag.putInt("next", next);
            return tag;
        }
    }

    private static final class Stored extends SavedData {
        final Disk disk;

        Stored(Disk disk) {
            this.disk = disk;
            disk.onChange(this::setDirty);
        }

        static Stored load(CompoundTag tag, HolderLookup.Provider registries) {
            Disk disk = new Disk(Disk.Kind.valueOf(tag.getString("kind")), readFiles(tag.getCompound("files")));
            disk.label(tag.getString("label"));
            disk.scratch(tag.getInt("scratches"));
            return new Stored(disk);
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            tag.putString("kind", disk.kind.name());
            tag.put("files", writeFiles(disk.contents()));
            if (!disk.label().isEmpty()) tag.putString("label", disk.label());
            if (disk.scratches() > 0) tag.putInt("scratches", disk.scratches());
            return tag;
        }
    }

    /** The disk that an item stands for. A new item gets an empty disk, or one with the system or the software that the item names. */
    public static Disk of(ServerLevel level, ItemStack stack) {
        Disk.Kind kind = kind(stack);
        var storage = level.getServer().overworld().getDataStorage();
        Integer id = stack.get(Content.DISK_ID);
        if (id == null) {
            Counter counter = storage.computeIfAbsent(new SavedData.Factory<>(Counter::new, Counter::load), COUNTER);
            id = counter.next++;
            counter.setDirty();
            stack.set(Content.DISK_ID, id);
        }
        Disk disk = storage.computeIfAbsent(new SavedData.Factory<>(() -> {
            Stored stored = new Stored(new Disk(kind, Map.of()));
            stored.setDirty();
            return stored;
        }, Stored::load), Subvoid.ID + "_disk_" + id).disk;
        if (stack.has(Content.INSTALL_DISK)) {
            Lodestar.install(disk, "");
            disk.label(INSTALL_LABEL);
            stack.remove(Content.INSTALL_DISK);
        }
        Software software = Content.software(stack);
        if (software != null) {
            disk.fill(software.contents());
            disk.label(software.id());
            stack.remove(Content.SOFTWARE);
        }
        disk.locked(stack.has(Content.DISK_LOCKED));
        mark(stack, disk);
        return disk;
    }

    /** The kind of disk that an item is or has inside, or null. */
    private static Disk.@Nullable Kind kind(ItemStack stack) { return stack.getItem() instanceof DiskItem item ? item.kind : stack.getItem() instanceof TabletItem ? TabletItem.DRIVE : null; }

    /** Writes the label of a disk on its item. */
    static void mark(ItemStack stack, Disk disk) {
        if (disk.label().equals(stack.getOrDefault(Content.DISK_LABEL, ""))) return;
        if (disk.label().isEmpty()) stack.remove(Content.DISK_LABEL);
        else stack.set(Content.DISK_LABEL, disk.label());
    }

    /** Visits the disks that players within reach carry. Strength falls with distance, from 1 to 0. */
    public static void near(ServerLevel level, Vec3 center, double reach, ObjDoubleConsumer<Disk> action) {
        for (ServerPlayer player : level.players()) {
            double strength = 1 - Math.sqrt(player.distanceToSqr(center)) / reach;
            if (strength <= 0) continue;
            for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
                ItemStack stack = player.getInventory().getItem(i);
                if (kind(stack) != null && stack.has(Content.DISK_ID)) action.accept(of(level, stack), strength);
            }
        }
    }

    /** Folders are saved as a number, because they have no text. */
    static CompoundTag writeFiles(Map<String, String> files) {
        CompoundTag tag = new CompoundTag();
        files.forEach((path, text) -> {
            if (text == null) tag.putByte(path, (byte) 0);
            else tag.put(path, Texts.write(text));
        });
        return tag;
    }

    static Map<String, String> readFiles(CompoundTag tag) {
        Map<String, String> files = new HashMap<>();
        for (String path : tag.getAllKeys()) files.put(path, tag.contains(path, Tag.TAG_LIST) ? Texts.read(tag.getList(path, Tag.TAG_STRING)) : null);
        return files;
    }

    /** Splits long text, because one piece of saved text cannot be longer than 65,535 bytes. */
    private static final class Texts {
        private static final int PIECE = 16_000;

        static ListTag write(String text) {
            ListTag list = new ListTag();
            for (int at = 0; at < text.length(); at += PIECE) list.add(StringTag.valueOf(text.substring(at, Math.min(at + PIECE, text.length()))));
            return list;
        }

        static String read(ListTag list) {
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < list.size(); i++) out.append(list.getString(i));
            return out.toString();
        }
    }
}
