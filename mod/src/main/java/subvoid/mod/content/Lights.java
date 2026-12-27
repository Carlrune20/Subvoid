package subvoid.mod.content;

import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import subvoid.api.Frame;
import subvoid.api.Port;
import subvoid.api.PowerResult;
import subvoid.api.PowerSpec;
import subvoid.sim.light.Flicker;
import subvoid.sim.light.Glow;
import subvoid.sim.light.Lumens;

/** Electric lights. Each can shine in any color and at any brightness, and does what it is told over a data wire. See {@link Glow#told}. */
public final class Lights {
    /** Hears where a light has changed. Set by client code only. */
    public static Consumer<BlockPos> clientListener = at -> {};

    private Lights() {}

    /**
     * What sets one kind of light apart.
     *
     * @param demand milliwatts at full brightness
     * @param lumens how much light it gives off at full brightness. The light of all lamps in a room adds up
     * @param reach light level at full brightness. It stays below 15, which is for surfaces that glow by themselves
     * @param color what it shines like until someone tells it otherwise
     * @param strength the damage that breaks its glass
     * @param side the only side with glass in it when it faces north, or null if there is glass all around
     */
    record Kind(long demand, int lumens, int reach, String color, double strength, @Nullable Direction side) {
        Kind(long demand, int lumens, int reach, String color) { this(demand, lumens, reach, color, Glass.THIN, null); }

        /** The same behind bars. */
        Kind guarded() { return new Kind(demand, lumens, reach, color, Glass.GUARDED, side); }

        Glow fresh() { return new Glow(true, Glow.COLORS.get(color), Glow.FULL); }

        void describe(List<Component> lines) { lines.add(Component.translatable("subvoid.light", lumens, Machines.watts(demand)).withStyle(ChatFormatting.GRAY)); }
    }

    /** A light that stands on the floor, or is a whole block. */
    static final class Standing extends MachineBlock.Facing {
        private final Kind kind;

        Standing(Properties properties, Factory factory, Kind kind, AABB shape, Port... ports) {
            super(properties, factory, shape, ports);
            this.kind = kind;
            dimmed(kind.reach);
        }

        @Override public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> lines, TooltipFlag flag) { kind.describe(lines); }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(Glass.STATE);
        }
    }

    /** A light on a wall, a floor or a ceiling. */
    static final class Hanging extends MachineBlock.Mounted {
        private final Kind kind;

        Hanging(Properties properties, Factory factory, Kind kind, AABB shape, Port... ports) {
            super(properties, factory, shape, ports);
            this.kind = kind;
            dimmed(kind.reach);
        }

        @Override public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> lines, TooltipFlag flag) { kind.describe(lines); }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(Glass.STATE);
        }
    }

    /** Runs on the power from its wire. */
    public static class Light extends MachineBlockEntity {
        /** Site files can choose these. Whatever comes over the data wire later counts more. */
        private static final String COLOR = "color";
        public static final String BRIGHTNESS = "brightness";
        /** How many lumens it has compared to a usual one, in percent, for a place that is meant to be bright. It needs no more power. */
        public static final String BULB = "bulb";
        private static final int USUAL_BULB = 100, BEST_BULB = 400;
        /** Marks a lamp of a generated place that is only on where the place is meant to be bright. */
        public static final String SPARE = "spare";
        /** Says in what is saved that someone switched it off. */
        public static final String DISABLED = "disabled";
        /** The least ticks between two changes, so that many lights in a script do not slow the game down. The last order wins. */
        private static final int PAUSE = 4;

        final Kind kind;
        private final Glass glass;
        private Glow glow, wanted;
        private int wait, bulb = USUAL_BULB;
        private long received;

        Light(BlockPos pos, BlockState state, Kind kind) {
            super(pos, state);
            this.kind = kind;
            glow = wanted = kind.fresh();
            glass = new Glass(this, kind.strength, 0, face -> kind.side == null || face == (kind.side.getAxis().isVertical() ? kind.side : getBlockState().getValue(MachineBlock.Facing.FACING)));
        }

        @Override final Glass glass() { return glass; }

        /** Whether it would shine if it had power. */
        final boolean burns() { return glow.on() && !glass.broken(); }

        public final Glow glow() { return glow; }

        /** How much light it gives off while it shines. */
        final int lumens() { return kind.lumens * bulb / USUAL_BULB * glow.brightness() / Glow.FULL; }

        /** How many times as bright it is as other things of its level. Its level already says how far it is turned down. */
        public final float strength() { return Lumens.strength((double) kind.lumens * bulb / USUAL_BULB, kind.reach); }

        // Orders

        @Override public Set<String> settingNames() { return Set.of(NAME, COLOR, BRIGHTNESS, BULB, SPARE); }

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

        // Power

        final long demand() { return Math.max(1, kind.demand * glow.brightness() / Glow.FULL); }

        @Override public PowerSpec power(String port) { return burns() && port.equals("power") ? PowerSpec.load(demand(), 0) : PowerSpec.NONE; }

        @Override
        public void powered(String port, PowerResult result) {
            if (!port.equals("power")) return;
            received = result.received();
            lit(received * 2 >= demand());
        }

        /** @param powered whether it has enough power to shine */
        final void lit(boolean powered) {
            active(powered && burns() && !(glass.damaged() && Flicker.dark(worldPosition.asLong(), level.getGameTime())));
            shine();
        }

        /** Lights up the blocks around it. */
        private void shine() { shine(active() ? glow.level(kind.reach) : 0); }

        /** The color of its glass. */
        public final int tint() { return active() ? glow.tint() : Glow.DARK; }

        final String color() { return glow.name() + (glow.brightness() == Glow.FULL ? "" : " " + glow.brightness() + "%") + (active() ? ", " + lumens() + " lm" : ""); }

        @Override public final String reading() { return shattered() ? "broken" : damaged() ? report() + ", cracked" : report(); }

        /** What the meter says while its glass is whole. */
        String report() { return glow.on() ? Machines.watts(received) + " of " + Machines.watts(demand()) + ", " + color() : "switched off"; }

        // Saving, and what clients see

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            // Only what someone changed, so that a site file still counts
            if (wanted.on()) tag.remove(DISABLED);
            else tag.putBoolean(DISABLED, true);
            if (!wanted.equals(chosen())) write(tag, wanted);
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
            wanted = new Glow(!tag.getBoolean(DISABLED), 0, Glow.FULL);
            bulb = Math.clamp(setting(BULB, USUAL_BULB), 1, BEST_BULB);
            glow = wanted = tag.contains(COLOR) ? read(tag, wanted.on()) : chosen();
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
            tag.putShort(BULB, (short) bulb);
        }

        @Override
        protected void readClient(CompoundTag tag) {
            if (!tag.contains(COLOR)) return;
            glow = read(tag, tag.getBoolean("on"));
            if (tag.contains(BULB)) bulb = tag.getShort(BULB);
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
            stored = Math.clamp(stored + (powered ? 2 : burns() ? -1 : 0), 0, CAPACITY);
            if (stored != before) changed();
            lit(!powered && stored > 0);
        }

        @Override String report() { return (powered ? "standing by" : !glow().on() ? "switched off" : stored > 0 ? "on" : "empty") + ", " + stored * 100 / CAPACITY + "%, " + color(); }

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

        @Override public PowerSpec power(String port) { return port.equals("power") && (stored < CAPACITY || burns()) ? PowerSpec.load(CHARGING, 0) : PowerSpec.NONE; }

        @Override
        public void powered(String port, PowerResult result) {
            if (!port.equals("power")) return;
            powered = result.received() * 2 >= CHARGING;
            int before = stored;
            stored = Math.clamp(stored + (powered ? 4 * Glow.FULL : burns() ? -glow().brightness() : 0), 0, CAPACITY);
            if (stored != before) changed();
            lit(powered || stored > 0);
        }

        @Override String report() { return (glow().on() ? stored > 0 || powered ? "on" : "empty" : "switched off") + ", " + (int) (stored * 100L / CAPACITY) + "%, " + color(); }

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
