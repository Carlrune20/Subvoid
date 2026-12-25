package subvoid.mod.content;

import java.util.List;
import java.util.Locale;
import net.minecraft.world.item.ItemStack;
import subvoid.api.PowerSpec;

/** The kinds of crystals that hold charge, and what a group of them can do together. Energy is in millijoules, and people see it in mAh. */
public enum Crystal {
    ENERGY(20_000, 500_000), LAPOTRON(200_000, 1_000_000);

    /** Everything runs on 12 volts, so this is one mAh. */
    static final long MAH = 12 * 3600;
    /** Steps on the gauge of whatever holds crystals. */
    private static final int STEPS = 5, TICKS = 20;

    final long capacity;
    /** The most that goes into one or comes out of it, in milliwatts. */
    final long rate;

    Crystal(long mah, long rate) {
        capacity = mah * MAH;
        this.rate = rate;
    }

    public String id() { return name().toLowerCase(Locale.ROOT) + "_crystal"; }

    /** Which places of a group have a crystal, which of those have charge, and how many steps of the gauge are lit. */
    public record Shown(int filled, int charged, int steps) {
        public static final Shown EMPTY = new Shown(0, 0, 0);
    }

    static boolean is(ItemStack stack) { return stack.getItem() instanceof CrystalItem; }

    static long stored(ItemStack stack) { return stack.getItem() instanceof CrystalItem item ? Math.clamp(stack.getOrDefault(Content.ENERGY, 0L), 0, item.kind.capacity) : 0; }

    static void store(ItemStack stack, long energy) {
        if (energy > 0) stack.set(Content.ENERGY, energy);
        else stack.remove(Content.ENERGY);
    }

    static long stored(List<ItemStack> crystals) { return crystals.stream().mapToLong(Crystal::stored).sum(); }

    static long capacity(List<ItemStack> crystals) { return crystals.stream().mapToLong(stack -> stack.getItem() instanceof CrystalItem item ? item.kind.capacity : 0).sum(); }

    /** What a group can give and take on a power port. */
    static PowerSpec power(List<ItemStack> crystals) {
        long out = 0, in = 0;
        for (ItemStack stack : crystals) {
            if (!(stack.getItem() instanceof CrystalItem item)) continue;
            out += Math.min(item.kind.rate, stored(stack) * TICKS);
            in += Math.min(item.kind.rate, (item.kind.capacity - stored(stack)) * TICKS);
        }
        return PowerSpec.battery(out, in);
    }

    /** Puts in what a power port took during one tick, or takes out what it gave if that is negative. The first crystals go first. */
    static void flow(List<ItemStack> crystals, long milliwatts) {
        // Rounds down both ways, so rounding never creates energy.
        long left = Math.floorDiv(milliwatts, TICKS);
        for (ItemStack stack : crystals) {
            if (left == 0) return;
            if (!(stack.getItem() instanceof CrystalItem item)) continue;
            long before = stored(stack), most = item.kind.rate / TICKS, after = Math.clamp(before + Math.clamp(left, -most, most), 0, item.kind.capacity);
            if (after != before) store(stack, after);
            left -= after - before;
        }
    }

    static Shown shown(List<ItemStack> crystals) {
        int filled = 0, charged = 0;
        for (int i = 0; i < crystals.size(); i++) {
            if (is(crystals.get(i))) filled |= 1 << i;
            if (stored(crystals.get(i)) > 0) charged |= 1 << i;
        }
        return new Shown(filled, charged, charged == 0 ? 0 : Math.max(1, (int) Math.round((double) STEPS * stored(crystals) / capacity(crystals))));
    }

    /** For people, such as 1,500. It shows 0 only for something that is empty. */
    static String mah(long energy) { return String.format(Locale.ROOT, "%,d", energy > 0 ? Math.max(1, energy / MAH) : 0); }

    static String mah(long stored, long capacity) { return mah(stored) + " of " + mah(capacity) + " mAh"; }
}
