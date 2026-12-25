package subvoid.mod.content;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import subvoid.api.Frame;
import subvoid.api.Port;
import subvoid.api.PowerResult;
import subvoid.api.PowerSpec;
import subvoid.api.Side;
import subvoid.mod.Convert;
import subvoid.mod.arms.MeleeItem;
import subvoid.mod.wiring.Wiring;
import subvoid.sim.light.Glow;

/** Electric lights. Each can shine in any color and at any brightness, and does what it is told over a data wire. See {@link Glow#told}. */
public final class Lights {
    /** Hears where a light has changed. Set by client code only. */
    public static Consumer<BlockPos> clientListener = at -> {};

    private Lights() {}

    /**
     * What sets one kind of light apart.
     *
     * @param demand milliwatts at full brightness
     * @param reach light level at full brightness. It stays below 15, which is for surfaces that glow by themselves
     * @param color what it shines like until someone tells it otherwise
     * @param outlets where its wires can end
     */
    record Kind(long demand, int reach, String color, Outlets outlets) {
        Glow fresh() { return new Glow(true, Glow.COLORS.get(color), Glow.FULL); }
    }

    /** Runs on the power from its wire. */
    public static class Light extends MachineBlockEntity {
        /** Site files can choose these. Whatever comes over the data wire later counts more. */
        private static final String COLOR = "color", BRIGHTNESS = "brightness";
        private static final String WIRES = "wires";
        /** The least ticks between two changes, so that many lights in a script do not slow the game down. The last order wins. */
        private static final int PAUSE = 4;

        final Kind kind;
        private Glow glow, wanted;
        private int wait;
        private long received;
        /** The side of its wires as if it faced north, or null for the places that its block gives them. */
        private @Nullable Side side;

        Light(BlockPos pos, BlockState state, Kind kind) {
            super(pos, state);
            this.kind = kind;
            glow = wanted = kind.fresh();
        }

        public final Glow glow() { return glow; }

        // Orders

        @Override public Set<String> settingNames() { return Set.of(NAME, COLOR, BRIGHTNESS); }

        @Override public void receive(String port, Frame frame) { if (frame.topic().equals(Frame.SET)) tell(frame.body()); }

        final void tell(String order) { wanted = wanted.told(order); }

        @Override
        protected void run(Outbox outbox) {
            if (wait > 0) wait--;
            else if (!wanted.equals(glow)) {
                wait = PAUSE - 1;
                glow = wanted;
                changed();
                shine();
                sync();
            }
        }

        // Where its wires end

        /** The side that its placer sees best, if a wire can get there. */
        @Override
        protected void placed(LivingEntity placer) {
            List<Side> seen = Arrays.stream(Direction.orderedByNearest(placer)).map(look -> kind.outlets.side(this, look.getOpposite())).filter(Objects::nonNull).toList();
            wire(seen.stream().filter(side -> kind.outlets.at(this, side).stream().allMatch(port -> Wiring.free(level, port.cell(Convert.key(worldPosition))))).findFirst().orElse(seen.getFirst()));
            changed();
            if (!level.isClientSide) sync();
        }

        private void wire(@Nullable Side to) {
            side = to;
            ports(to == null ? ((MachineBlock) getBlockState().getBlock()).ports(getBlockState()) : kind.outlets.at(this, to));
        }

        /** Where a wrench at this point would lead the wires: to that side, or to the one across if they are there. */
        private Side chosen(Vec3 point) {
            Side near = kind.outlets.nearest(this, point.subtract(worldPosition.getCenter()));
            return near == side ? near.opposite() : near;
        }

        /** The ports that a click with a wrench would give it. */
        public final List<Port> preview(Vec3 point) { return kind.outlets.at(this, chosen(point)); }

        @Override public boolean accepts(ItemStack stack) { return MeleeItem.wrench(stack); }

        /** A wrench moves the ports, and their wires follow. */
        @Override
        public void insert(Player player, ItemStack stack, Vec3 point) {
            Side before = side, after = chosen(point);
            boolean moved = Wiring.follow((ServerLevel) level, worldPosition, () -> wire(after), () -> wire(before));
            player.displayClientMessage(Component.translatable(moved ? "subvoid.light.moved" : "subvoid.light.stuck"), true);
            if (!moved) return;
            changed();
            sync();
        }

        // Power

        final long demand() { return Math.max(1, kind.demand * glow.brightness() / Glow.FULL); }

        @Override public PowerSpec power(String port) { return glow.on() && port.equals("power") ? PowerSpec.load(demand(), 0) : PowerSpec.NONE; }

        @Override
        public void powered(String port, PowerResult result) {
            if (!port.equals("power")) return;
            received = result.received();
            lit(glow.on() && received * 2 >= demand());
        }

        final void lit(boolean on) {
            active(on);
            shine();
        }

        /** Lights up the blocks around it. */
        private void shine() { shine(active() ? glow.level(kind.reach) : 0); }

        /** The color of its glass. */
        public final int tint() { return active() ? glow.tint() : Glow.DARK; }

        final String color() { return glow.name() + (glow.brightness() == Glow.FULL ? "" : " " + glow.brightness() + "%"); }

        @Override public String reading() { return glow.on() ? Machines.watts(received) + " of " + Machines.watts(demand()) + ", " + color() : "switched off"; }

        // Saving, and what clients see

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            // Only what someone changed, so that a site file still counts
            if (wanted.on()) tag.remove("disabled");
            else tag.putBoolean("disabled", true);
            if (!wanted.equals(chosen())) write(tag, wanted);
            writeSide(tag);
        }

        /** What it starts with, by its kind and the settings of the site. */
        private Glow chosen() {
            int color = Glow.color(setting(COLOR));
            Glow fresh = kind.fresh();
            return new Glow(wanted.on(), color < 0 ? fresh.color() : color, Math.clamp(setting(BRIGHTNESS, fresh.brightness()), 1, Glow.FULL));
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            wanted = new Glow(!tag.getBoolean("disabled"), 0, Glow.FULL);
            glow = wanted = tag.contains(COLOR) ? read(tag, wanted.on()) : chosen();
            readSide(tag);
        }

        private void writeSide(CompoundTag tag) { if (side != null) tag.putString(WIRES, side.name().toLowerCase(Locale.ROOT)); }

        private void readSide(CompoundTag tag) {
            String name = tag.getString(WIRES);
            wire(kind.outlets.sides.stream().filter(side -> side.name().equalsIgnoreCase(name)).findFirst().orElse(null));
        }

        private static void write(CompoundTag tag, Glow glow) {
            tag.putInt(COLOR, glow.color());
            tag.putByte(BRIGHTNESS, (byte) glow.brightness());
        }

        private static Glow read(CompoundTag tag, boolean on) { return new Glow(on, tag.getInt(COLOR) & 0xFFFFFF, Math.clamp(tag.getByte(BRIGHTNESS), 1, Glow.FULL)); }

        @Override
        protected void writeClient(CompoundTag tag) {
            write(tag, glow);
            tag.putBoolean("on", glow.on());
            writeSide(tag);
        }

        @Override
        protected void readClient(CompoundTag tag) {
            if (!tag.contains(COLOR)) return;
            glow = read(tag, tag.getBoolean("on"));
            readSide(tag);
            if (level == null) return;
            shine();
            clientListener.accept(worldPosition);
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_ALL);
        }

        /** A client hears of the switch by itself, apart from the color. */
        @Override
        @SuppressWarnings("deprecation")
        public void setBlockState(BlockState state) {
            super.setBlockState(state);
            if (level == null || !level.isClientSide) return;
            shine();
            clientListener.accept(worldPosition);
        }
    }

    /** Charges while the power is on, and shines from its own small battery when the power fails. */
    static final class Emergency extends Light {
        private static final long CHARGING = 10_000;
        /** Three minutes. */
        private static final int CAPACITY = 3600;
        private int stored = CAPACITY;
        private boolean powered;

        Emergency(BlockPos pos, BlockState state, Kind kind) { super(pos, state, kind); }

        @Override public PowerSpec power(String port) { return port.equals("power") ? PowerSpec.load(CHARGING, 0) : PowerSpec.NONE; }

        @Override
        public void powered(String port, PowerResult result) {
            if (!port.equals("power")) return;
            powered = result.received() * 2 >= CHARGING;
            int before = stored;
            stored = Math.clamp(stored + (powered ? 2 : glow().on() ? -1 : 0), 0, CAPACITY);
            if (stored != before) changed();
            lit(!powered && glow().on() && stored > 0);
        }

        @Override public String reading() { return (powered ? "standing by" : !glow().on() ? "switched off" : stored > 0 ? "on" : "empty") + ", " + stored * 100 / CAPACITY + "%, " + color(); }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            tag.putInt("stored", stored);
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            if (tag.contains("stored")) stored = Math.clamp(tag.getInt("stored"), 0, CAPACITY);
        }
    }

    /** Has a battery of its own and a switch, so people can put it down anywhere. A wire charges it. */
    static final class Lantern extends Light {
        /** Two hours at full brightness. Every tick takes as much as it is bright. */
        private static final int CAPACITY = 2 * 3600 * 20 * Glow.FULL;
        private static final long CHARGING = 60_000;
        private int stored = CAPACITY;
        private boolean powered;

        Lantern(BlockPos pos, BlockState state, Kind kind) { super(pos, state, kind); }

        @Override public boolean usable() { return true; }
        @Override public void use(Player player) { tell(glow().on() ? "0" : "1"); }

        @Override public PowerSpec power(String port) { return port.equals("power") && (stored < CAPACITY || glow().on()) ? PowerSpec.load(CHARGING, 0) : PowerSpec.NONE; }

        @Override
        public void powered(String port, PowerResult result) {
            if (!port.equals("power")) return;
            powered = result.received() * 2 >= CHARGING;
            int before = stored;
            stored = Math.clamp(stored + (powered ? 4 * Glow.FULL : glow().on() ? -glow().brightness() : 0), 0, CAPACITY);
            if (stored != before) changed();
            lit(glow().on() && (powered || stored > 0));
        }

        @Override public String reading() { return (glow().on() ? stored > 0 || powered ? "on" : "empty" : "switched off") + ", " + (int) (stored * 100L / CAPACITY) + "%, " + color(); }

        // The item remembers what is left

        @Override
        protected void collectImplicitComponents(DataComponentMap.Builder components) {
            super.collectImplicitComponents(components);
            if (stored < CAPACITY) components.set(Content.CHARGE, stored);
        }

        @Override
        protected void applyImplicitComponents(BlockEntity.DataComponentInput input) {
            super.applyImplicitComponents(input);
            stored = Math.clamp(input.getOrDefault(Content.CHARGE, CAPACITY), 0, CAPACITY);
        }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            tag.putInt("stored", stored);
        }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            if (tag.contains("stored")) stored = Math.clamp(tag.getInt("stored"), 0, CAPACITY);
        }
    }
}
