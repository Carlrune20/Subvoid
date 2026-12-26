package subvoid.mod.content;

import java.util.Locale;
import java.util.function.Supplier;
import org.jetbrains.annotations.Nullable;
import subvoid.api.Frame;

/** What a machine with numbers that change all the time tells its data network. It measures a few times a second, so that it does not fill the wires. */
final class Report {
    private static final int TICKS = 10;

    private final MachineBlockEntity machine;
    private String last;
    private long when;

    Report(MachineBlockEntity machine) { this.machine = machine; }

    String of(Supplier<String> now) {
        long time = machine.getLevel().getGameTime();
        if (last == null || time - when >= TICKS) {
            last = now.get();
            when = time;
        }
        return last;
    }

    /** The percentage that an order asks for, or null if it is something else. A switch sends 0 and 1 to everyone, which mean nothing and all. */
    static @Nullable Integer percent(Frame frame) {
        if (!frame.topic().equals(Frame.SET)) return null;
        if (frame.to().equals(Frame.EVERYONE)) return Machines.isOn(frame) ? 100 : 0;
        try {
            return Math.clamp(Math.round(Double.parseDouble(frame.body().strip().toLowerCase(Locale.ROOT).replace("%", ""))), 0, 100);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
