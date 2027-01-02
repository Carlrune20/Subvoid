package subvoid.mod.content;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import subvoid.mod.Subvoid;
import subvoid.sim.hardware.Chip;
import subvoid.sim.net.Ip;
import subvoid.sim.net.Net;
import subvoid.sim.net.Subnet;
import subvoid.sim.shell.Absent;
import subvoid.sim.shell.Computer;

/**
 * What a world knows about the computers in it, so that those far away can still get mail and hand out what they share. It is
 * as old as the last time someone was there. Places where nobody was yet are looked up in what the world will make there.
 */
public final class Directory extends SavedData {
    /** A letter that waits for its computer. */
    private record Letter(String user, String from, String when, String text) {}

    /** One computer. */
    private final class Host implements Absent.Host {
        final String name;
        final Ip ip;
        final boolean system;
        final Map<String, String> shared;
        final List<String> mailboxes;
        final List<Letter> letters = new ArrayList<>();

        Host(String name, Ip ip, boolean system, Map<String, String> shared, List<String> mailboxes) {
            this.name = name;
            this.ip = ip;
            this.system = system;
            this.shared = shared;
            this.mailboxes = mailboxes;
        }

        boolean same(Host other) { return other != null && name.equals(other.name) && ip.equals(other.ip) && system == other.system && shared.equals(other.shared) && mailboxes.equals(other.mailboxes); }

        @Override public String name() { return name; }
        @Override public Ip ip() { return ip; }
        @Override public boolean system() { return system; }
        @Override public Map<String, String> shared() { return shared; }
        @Override public List<String> mailboxes() { return mailboxes; }

        @Override
        public void keep(String user, String from, String text) {
            if (letters.size() >= MOST_LETTERS) return;
            letters.add(new Letter(user, from, Computer.clock(now), text));
            setDirty();
        }
    }

    /** What a router lets through. */
    private record Guard(List<Subnet> nets, String firewall) {}

    /** What a dish is on, and what is behind it. */
    private record Station(String network, List<Net.Route> nets) {}

    private static final int MOST_LETTERS = 64;
    /** How far a dish reaches, in blocks, and how far from it the computers of its place can be. */
    public static final int RANGE = 1024;
    private static final int WIDTH = 256;

    private final Map<BlockPos, Host> hosts = new HashMap<>();
    private final Map<BlockPos, Guard> guards = new HashMap<>();
    /** What is behind each dish. */
    private final Map<BlockPos, Station> dishes = new LinkedHashMap<>();
    /** Chunks where it looked for places that nobody visited yet. */
    private final Set<Long> surveyed = new HashSet<>();
    private int version;
    private long now;

    public static Directory of(ServerLevel level) {
        Directory directory = level.getDataStorage().computeIfAbsent(new Factory<>(Directory::new, Directory::load), Subvoid.ID + "_networks");
        directory.now = level.getDayTime();
        return directory;
    }

    /** Goes up each time that something changes. */
    int version() { return version; }

    private void changed() {
        version++;
        setDirty();
    }

    /** Takes note of a computer that works, and gives it its mail. */
    void record(BlockPos pos, Computer computer) {
        if (!computer.on()) return;
        Net net = computer.net;
        if (net.router()) {
            guard(pos, net.ports().stream().map(net::address).filter(address -> address != null).map(address -> address.subnet()).toList(), computer.guards());
            return;
        }
        Host before = hosts.get(pos);
        if (before != null && computer.system() != null) {
            if (before.letters.removeIf(letter -> computer.deliver(letter.user, letter.from, letter.when, letter.text) || !computer.mailboxes().contains(letter.user))) setDirty();
        }
        if (net.address() != null) host(pos, computer.host(), net.address().ip(), computer.system() != null, computer.shared(), computer.mailboxes());
    }

    public void host(BlockPos pos, String name, Ip ip, boolean system, Map<String, String> shared, List<String> mailboxes) {
        Host now = new Host(name, ip, system, shared, mailboxes), before = hosts.get(pos);
        if (now.same(before)) return;
        if (before != null) now.letters.addAll(before.letters);
        hosts.put(pos.immutable(), now);
        changed();
    }

    public void guard(BlockPos pos, List<Subnet> nets, String firewall) {
        Guard now = new Guard(nets, firewall);
        if (!now.equals(guards.put(pos.immutable(), now))) changed();
    }

    /**
     * @param network the name of its network, or nothing
     * @param nets what is behind it
     */
    public void dish(BlockPos pos, String network, List<Net.Route> nets) {
        Station now = new Station(network, nets);
        if (!now.equals(dishes.put(pos.immutable(), now))) changed();
    }

    /** Something was broken here. */
    void forget(BlockPos pos) { if (hosts.remove(pos) != null | guards.remove(pos) != null | dishes.remove(pos) != null) changed(); }

    /** Whether something of this kind is known to be here already. Then what the world made there is old news. */
    public boolean knows(BlockPos pos) { return hosts.containsKey(pos) || guards.containsKey(pos) || dishes.containsKey(pos); }

    /** Whether a block has a computer in it that others can find. */
    public static boolean computer(BlockState state) { return system(state) || Arrays.stream(Chip.values()).anyMatch(chip -> Content.microcontroller(chip).getItem() == state.getBlock().asItem()); }

    /** Whether that is more than a microcontroller. */
    public static boolean system(BlockState state) { return Stream.of(Content.TERMINAL, Content.DESK_COMPUTER, Content.LAPTOP, Content.DESKTOP_CASE, Content.RACK_CASE, Content.RUGGED_CASE).anyMatch(state::is); }

    /** Marks a chunk as looked at. Returns whether it was not yet. */
    public boolean survey(long chunk) {
        if (!surveyed.add(chunk)) return false;
        setDirty();
        return true;
    }

    /**
     * Other dishes on the network of one, the closest first. They pass on what they hear, so most can be far out of its own reach.
     *
     * @param working whether one takes part now
     */
    public List<BlockPos> reached(BlockPos pos, Predicate<BlockPos> working) {
        if (!dishes.containsKey(pos)) return List.of();
        String network = dishes.get(pos).network;
        List<BlockPos> left = new ArrayList<>(dishes.entrySet().stream().filter(dish -> dish.getValue().network.equals(network) && !dish.getKey().equals(pos)).map(Map.Entry::getKey).filter(working).toList()), reached = new ArrayList<>(List.of(pos));
        for (int i = 0; i < reached.size(); i++) {
            BlockPos from = reached.get(i);
            List<BlockPos> next = left.stream().filter(other -> other.closerThan(from, RANGE)).sorted(Comparator.comparingDouble(from::distSqr)).toList();
            reached.addAll(next);
            left.removeAll(next);
        }
        return reached.subList(1, reached.size());
    }

    public List<Net.Route> behind(BlockPos dish) { return dishes.containsKey(dish) ? dishes.get(dish).nets : List.of(); }

    /** Whether nobody is there to answer. A place needs its dish and its routers for that. */
    boolean absent(ServerLevel level, BlockPos dish) { return !level.isLoaded(dish) || guards(dish).anyMatch(guard -> !level.isLoaded(guard.getKey())); }

    private Stream<Map.Entry<BlockPos, Guard>> guards(BlockPos dish) {
        List<Subnet> nets = behind(dish).stream().map(Net.Route::net).toList();
        return guards.entrySet().stream().filter(guard -> guard.getKey().closerThan(dish, WIDTH) && guard.getValue().nets.stream().anyMatch(nets::contains));
    }

    /** Answers for the place around a dish. */
    Absent answers(BlockPos dish) {
        Map<Subnet, String> areas = new LinkedHashMap<>();
        List<Net.Route> behind = behind(dish);
        for (Net.Route route : behind) areas.put(route.net(), route.area());
        List<Host> there = new ArrayList<>();
        hosts.forEach((pos, host) -> { if (pos.closerThan(dish, WIDTH) && areas.keySet().stream().anyMatch(net -> net.contains(host.ip))) there.add(host); });
        return new Absent(behind.isEmpty() ? "" : behind.getFirst().place(), areas, guards(dish).map(guard -> guard.getValue().firewall).toList(), there);
    }

    // Saving

    private static Directory load(CompoundTag tag, HolderLookup.Provider registries) {
        Directory directory = new Directory();
        each(tag, "hosts", (pos, saved) -> {
            Host host = directory.new Host(saved.getString("name"), new Ip(saved.getInt("ip")), saved.getBoolean("system"), new TreeMap<>(Disks.readFiles(saved.getCompound("shared"))), strings(saved.getList("mailboxes", Tag.TAG_STRING)));
            for (Tag letter : saved.getList("letters", Tag.TAG_COMPOUND)) {
                CompoundTag text = (CompoundTag) letter;
                host.letters.add(new Letter(text.getString("user"), text.getString("from"), text.getString("when"), text.getString("text")));
            }
            directory.hosts.put(pos, host);
        });
        each(tag, "routers", (pos, saved) -> directory.guards.put(pos, new Guard(strings(saved.getList("nets", Tag.TAG_STRING)).stream().map(Subnet::parse).toList(), saved.getString("firewall"))));
        each(tag, "dishes", (pos, saved) -> directory.dishes.put(pos, new Station(saved.getString("network"), strings(saved.getList("nets", Tag.TAG_STRING)).stream().map(Net::told).toList())));
        for (long chunk : tag.getLongArray("surveyed")) directory.surveyed.add(chunk);
        return directory;
    }

    private static void each(CompoundTag tag, String name, BiConsumer<BlockPos, CompoundTag> action) {
        for (Tag each : tag.getList(name, Tag.TAG_COMPOUND)) NbtUtils.readBlockPos((CompoundTag) each, "at").ifPresent(pos -> action.accept(pos, (CompoundTag) each));
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.put("hosts", list(hosts, (host, saved) -> {
            saved.putString("name", host.name);
            saved.putInt("ip", host.ip.bits());
            saved.putBoolean("system", host.system);
            saved.put("shared", Disks.writeFiles(host.shared));
            saved.put("mailboxes", strings(host.mailboxes));
            ListTag letters = new ListTag();
            for (Letter letter : host.letters) {
                CompoundTag text = new CompoundTag();
                text.putString("user", letter.user);
                text.putString("from", letter.from);
                text.putString("when", letter.when);
                text.putString("text", letter.text);
                letters.add(text);
            }
            saved.put("letters", letters);
        }));
        tag.put("routers", list(guards, (guard, saved) -> {
            saved.put("nets", strings(guard.nets.stream().map(Subnet::toString).toList()));
            saved.putString("firewall", guard.firewall);
        }));
        tag.put("dishes", list(dishes, (dish, saved) -> {
            saved.putString("network", dish.network);
            saved.put("nets", strings(dish.nets.stream().map(route -> Net.tell(route, route.steps())).toList()));
        }));
        tag.putLongArray("surveyed", surveyed.stream().toList());
        return tag;
    }

    private static <T> ListTag list(Map<BlockPos, T> all, BiConsumer<T, CompoundTag> writer) {
        ListTag list = new ListTag();
        all.forEach((pos, each) -> {
            CompoundTag saved = new CompoundTag();
            saved.put("at", NbtUtils.writeBlockPos(pos));
            writer.accept(each, saved);
            list.add(saved);
        });
        return list;
    }

    private static ListTag strings(Collection<String> texts) {
        ListTag list = new ListTag();
        texts.forEach(text -> list.add(StringTag.valueOf(text)));
        return list;
    }

    private static List<String> strings(ListTag list) { return list.stream().map(Tag::getAsString).toList(); }
}
