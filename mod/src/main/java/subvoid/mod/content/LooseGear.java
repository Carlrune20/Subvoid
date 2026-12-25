package subvoid.mod.content;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import subvoid.api.Gear;

/** A gear that sits somewhere, and how worn it is. */
public final class LooseGear {
    /** Damage at which its teeth are gone. */
    static final int STRIPPED = 100;
    /** Damage for each tick under twice the torque that it can take. */
    private static final double WEAR = 0.5;
    private static final double MAX_EXCESS = 4;

    public final Gear gear;
    private int damage;
    private double wear;

    LooseGear(Gear gear, int damage) {
        this.gear = gear;
        this.damage = Math.clamp(damage, 0, STRIPPED);
    }

    /** The gear in this stack, or null if it is something else. */
    public static LooseGear of(ItemStack stack) { return stack.getItem() instanceof Toothed item ? new LooseGear(item.gear(), stack.getDamageValue()) : null; }

    ItemStack stack() {
        ItemStack stack = Content.gear(gear);
        stack.setDamageValue(damage);
        return stack;
    }

    /** From the middle to where it meshes, in blocks. A large and a small cogwheel fit a diagonal together. */
    public double radius() { return radius(gear); }

    public static double radius(Gear gear) {
        return switch (gear.size()) {
            case SMALL_COGWHEEL -> 0.5;
            case LARGE_COGWHEEL -> Math.sqrt(2) - 0.5;
            default -> gear.size().teeth * Gearbox.SPACING / Gear.BESIDE / 16;
        };
    }

    public Item item() { return Content.gear(gear).getItem(); }

    public boolean stripped() { return damage >= STRIPPED; }

    /** Teeth that still mesh. */
    int teeth() { return stripped() ? 0 : gear.size().teeth; }

    /** Wears it for one tick under this torque. Returns whether its damage changed. */
    boolean strain(double torque) {
        double excess = Math.min(gear.strain(torque) - 1, MAX_EXCESS);
        if (stripped() || excess < 1e-6) return false;
        wear += excess * WEAR;
        int more = (int) wear;
        wear -= more;
        damage = Math.min(STRIPPED, damage + more);
        return more > 0;
    }

    String reading() {
        String name = gear.id().replace('_', ' ') + (gear.size().cogwheel ? "" : " gear");
        return stripped() ? name + " without teeth" : damage == 0 ? name : name + " " + damage + "% worn";
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("gear", gear.id());
        tag.putInt("damage", damage);
        return tag;
    }

    /** The same, as a cogwheel. Shafts used to carry the gears that now only fit in gearboxes. */
    LooseGear big() { return gear.size().cogwheel ? this : new LooseGear(new Gear(gear.grade(), Gear.Size.SMALL_COGWHEEL), damage); }

    /** Null if there is none, or none that this version knows. */
    static LooseGear load(CompoundTag tag) {
        try {
            return tag.contains("gear") ? new LooseGear(Gear.of(tag.getString("gear")), tag.getInt("damage")) : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
