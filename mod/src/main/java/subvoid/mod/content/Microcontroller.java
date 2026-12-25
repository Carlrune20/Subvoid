package subvoid.mod.content;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;
import subvoid.api.Frame;
import subvoid.sim.hardware.Chip;
import subvoid.sim.hardware.Housing;
import subvoid.sim.shell.Computer;
import subvoid.sim.shell.Firmware;
import subvoid.sim.shell.Ink;
import subvoid.sim.shell.Programmer;

/** Runs its {@code /boot} script without a screen. A new one is blank, and what it was flashed with stays on it when someone takes it. */
final class Microcontroller extends ComputerMachine implements Programmer {
    private boolean locked;

    Microcontroller(BlockPos pos, BlockState state, Housing housing) { super(pos, state, housing); }

    @Override protected String kind() { return "micro"; }
    @Override protected String state() { return computer.busy() ? "1" : "0"; }

    @Override public Chip chip() { return housing.chip; }
    @Override public Firmware firmware() { return new Firmware(computer.files(), locked); }

    @Override
    public void flash(Firmware firmware) {
        load(firmware);
        changed();
        if (computer.on()) computer.start();
    }

    private void load(Firmware firmware) {
        computer.files(firmware.files());
        locked = firmware.locked();
    }

    /** A short script fits through the data wires. */
    @Override
    public void receive(String port, Frame frame) {
        super.receive(port, frame);
        // Switches talk to every machine at once, and a script is always for one machine.
        if (frame.topic().equals(Frame.SET) && frame.to().equals(address()) && !locked && frame.body().length() <= chip().firmware) flash(Firmware.of(frame.body(), false));
    }

    @Override
    public String reading() {
        if (computer.files().isEmpty()) return super.reading() + ", blank";
        var screen = computer.screen();
        return super.reading() + (screen.isEmpty() || locked ? "" : ": " + Ink.plain(screen.getLast()));
    }

    @Override
    public Set<String> settingNames() {
        Set<String> names = new HashSet<>(super.settingNames());
        names.add("locked");
        return names;
    }

    @Override
    void ready() {
        if (setting("locked").isEmpty()) return;
        locked = chip().locks() && setting("locked").equals("true");
        configure("locked", "");
    }

    // On and off the item

    @Override
    protected void applyImplicitComponents(DataComponentInput input) {
        super.applyImplicitComponents(input);
        Firmware firmware = input.get(Content.FIRMWARE);
        if (firmware != null) load(firmware);
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        if (!firmware().blank()) components.set(Content.FIRMWARE, firmware());
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (locked) tag.putBoolean("locked", true);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        locked = tag.getBoolean("locked");
        super.loadAdditional(tag, registries);
    }
}
