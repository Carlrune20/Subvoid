package subvoid.mod.content;

import java.util.List;
import java.util.Locale;
import net.minecraft.world.item.ItemStack;
import subvoid.api.PowerSpec;

/** The kinds of batteries that people carry, and what a group of them can do together. Energy is in millijoules, and people see it in mAh. */
public enum PowerCell {
    LITHIUM("lithium_cell", 2_000, 250_000), ENERGY("energy_crystal", 20_000, 500_000), LAPOTRON("lapotron_crystal", 200_000, 1_000_000);

    /** Everything runs on 12 volts, so this is one mAh. */
    static final long MAH = 12 * 3600;
    /** What a gun that runs on cells takes for a shot. */
    private static final long SHOT = 250 * MAH;
    /** Steps on the gauge of whatever holds cells. */
    private static final int STEPS = 5, TICKS = 20;

    /** Its name in files. */
    public final String id;
    final long capacity;
    /** The most that goes into one or comes out of it, in milliwatts. */
    final long rate;

    PowerCell(String id, long mah, long rate) {
        this.id = id;
        capacity = mah * MAH;
        this.rate = rate;
    }

    /** Which places of a group have a cell, which of those have charge, and how many steps of the gauge are lit. */
    public record Shown(int filled, int charged, int steps) {
        public static final Shown EMPTY = new Shown(0, 0, 0), EVERYTHING = new Shown(-1, -1, STEPS);

        /** For saving and sending. */
        int[] numbers() { return new int[] {filled, charged, steps}; }

        static Shown of(int[] numbers) { return numbers.length == 3 ? new Shown(numbers[0], numbers[1], numbers[2]) : EMPTY; }
    }

    static boolean is(ItemStack stack) { return stack.getItem() instanceof PowerCellItem; }

    static long stored(ItemStack stack) { return stack.getItem() instanceof PowerCellItem item ? Math.clamp(stack.getOrDefault(Content.ENERGY, 0L), 0, item.kind.capacity) : 0; }

    /** Shots that are left in a cell. */
    public static int shots(ItemStack stack) { return (int) (stored(stack) / SHOT); }

    /** Takes shots out of a cell, and returns how many there were. */
    public static int takeShots(ItemStack stack, int wanted) {
        int shots = Math.min(wanted, shots(stack));
        if (shots > 0) store(stack, stored(stack) - shots * SHOT);
        return shots;
    }

    static void store(ItemStack stack, long energy) {
        if (energy > 0) stack.set(Content.ENERGY, energy);
        else stack.remove(Content.ENERGY);
    }

    static long stored(List<ItemStack> cells) { return cells.stream().mapToLong(PowerCell::stored).sum(); }

    static long capacity(List<ItemStack> cells) { return cells.stream().mapToLong(stack -> stack.getItem() instanceof PowerCellItem item ? item.kind.capacity : 0).sum(); }

    /** What a group can give and take on a power port. */
    static PowerSpec power(List<ItemStack> cells) {
        long out = 0, in = 0;
        for (ItemStack stack : cells) {
            if (!(stack.getItem() instanceof PowerCellItem item)) continue;
            out += Math.min(item.kind.rate, stored(stack) * TICKS);
            in += Math.min(item.kind.rate, (item.kind.capacity - stored(stack)) * TICKS);
        }
        return PowerSpec.battery(out, in);
    }

    /** Puts in what a power port took during one tick, or takes out what it gave if that is negative. The first cells go first. */
    static void flow(List<ItemStack> cells, long milliwatts) {
        // Rounds down both ways, so rounding never creates energy.
        long left = Math.floorDiv(milliwatts, TICKS);
        for (ItemStack stack : cells) {
            if (left == 0) return;
            if (!(stack.getItem() instanceof PowerCellItem item)) continue;
            long before = stored(stack), most = item.kind.rate / TICKS, after = Math.clamp(before + Math.clamp(left, -most, most), 0, item.kind.capacity);
            if (after != before) store(stack, after);
            left -= after - before;
        }
    }

    static Shown shown(List<ItemStack> cells) {
        int filled = 0, charged = 0;
        for (int i = 0; i < cells.size(); i++) {
            if (is(cells.get(i))) filled |= 1 << i;
            if (stored(cells.get(i)) > 0) charged |= 1 << i;
        }
        return new Shown(filled, charged, charged == 0 ? 0 : Math.max(1, (int) Math.round((double) STEPS * stored(cells) / capacity(cells))));
    }

    /** For people, such as 1,500. It shows 0 only for something that is empty. */
    static String mah(long energy) { return String.format(Locale.ROOT, "%,d", energy > 0 ? Math.max(1, energy / MAH) : 0); }

    static String mah(long stored, long capacity) { return mah(stored) + " of " + mah(capacity) + " mAh"; }
}
