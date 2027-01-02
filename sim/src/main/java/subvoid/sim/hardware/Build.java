package subvoid.sim.hardware;

import java.util.Comparator;
import java.util.List;
import java.util.function.ToIntFunction;
import java.util.stream.IntStream;
import subvoid.sim.hardware.Part.Role;

/**
 * What a computer can do with the parts it has.
 *
 * @param problem why it cannot run, or null
 * @param steps most steps a tick
 * @param memory letters that scripts can hold at once
 * @param constant milliwatts it always uses
 * @param working milliwatts it uses on top of that when it works as hard as it can
 * @param supply most milliwatts it can use
 * @param hold ticks it keeps running without power
 * @param cooling milliwatts of heat it can lose
 * @param graphics the best graphics card, or null
 * @param ttys how many sessions its graphics cards can run, or 0 without one
 * @param network whether it can use its data wires
 * @param radio range in blocks, or 0
 * @param control ticks between looking at the machines that touch it, or 0 if it cannot
 * @param shielded whether a pulse leaves it running
 */
public record Build(String problem, int steps, int memory, long constant, long working, long supply, int hold, long cooling, Fitted graphics, int ttys,
                    boolean network, int radio, int control, boolean shielded) {
    /** Sessions for each graphics card, and for a computer with a screen of its own. */
    public static final int CARD_TTYS = 2;
    private static final int TABLET_STEPS = 80, TABLET_MEMORY = 32_768, TABLET_WATTS = 4, SCREEN_WATTS = 22, LAPTOP_WATTS = 8, ROUTER_STEPS = 60, ROUTER_MEMORY = 16_384, ROUTER_WATTS = 12;
    private static final long MILLI = 1000, UNLIMITED = Long.MAX_VALUE / 4;

    /**
     * @param parts what stands at each of the housing's places. Null where there is nothing, or a disk
     * @param disks watts that its disks use
     */
    public static Build of(Housing housing, List<Fitted> parts, int disks) {
        Fitted board = housing.open() ? parts.get(housing.places.indexOf(Socket.BOARD)) : null;
        Part sockets = board == null || board.broken() ? null : board.part();
        List<Fitted> working = IntStream.range(0, parts.size())
                .filter(i -> parts.get(i) != null && !parts.get(i).broken() && housing.connected(i, sockets)).mapToObj(parts::get).toList();

        int steps = sum(working, Role.PROCESSOR, f -> f.number(0)), memory = sum(working, Role.MEMORY, f -> f.number(0));
        int constant = disks + working.stream().filter(f -> !f.part().idles()).mapToInt(f -> f.part().watts).sum();
        int busy = working.stream().filter(f -> f.part().idles()).mapToInt(f -> f.part().watts).sum();
        Chip chip = housing.chip;
        if (chip != null) {
            steps = chip.steps;
            memory = chip.memory;
            constant += chip.watts;
        }
        if (housing == Housing.TABLET) {
            steps = TABLET_STEPS;
            memory = TABLET_MEMORY;
            constant += TABLET_WATTS;
        }
        if (housing == Housing.ROUTER) {
            steps = ROUTER_STEPS;
            memory = ROUTER_MEMORY;
            constant += ROUTER_WATTS;
        }
        if (housing == Housing.TERMINAL) constant += SCREEN_WATTS;
        if (housing == Housing.LAPTOP) constant += LAPTOP_WATTS;
        Fitted supply = best(working, Role.SUPPLY), radio = best(working, Role.RADIO);
        String problem = housing.open() && sockets == null ? "no mainboard" : housing.open() && supply == null ? "no power supply" : steps == 0 ? "no processor" : memory == 0 ? "no memory" : null;
        int control = working.stream().filter(f -> f.part().role == Role.CONTROL).mapToInt(f -> f.part().number(0)).min().orElse(0);
        int range = radio == null ? 0 : radio.number(0);
        if (chip != null) {
            if (chip.control > 0) control = control == 0 ? chip.control : Math.min(control, chip.control);
            range = Math.max(range, chip.radio);
        }
        // A processor still uses some power while it waits.
        return new Build(problem, steps, memory, constant * MILLI + busy * MILLI * 2 / 5, busy * MILLI * 3 / 5,
                supply == null ? UNLIMITED : supply.number(0) * MILLI, supply == null ? 0 : supply.number(1),
                (housing.cooling + sum(working, Role.COOLER, f -> f.number(0))) * MILLI, best(working, Role.GRAPHICS), ttys(housing, working),
                !housing.open() || best(working, Role.NETWORK) != null, range, control,
                working.stream().filter(f -> f.part().role == Role.BOARD || f.part().role == Role.MEMORY).allMatch(f -> f.part().tier.shielded()) && housing != Housing.TABLET && (chip == null || chip == Chip.MILITARY));
    }

    private static int ttys(Housing housing, List<Fitted> working) {
        if (housing == Housing.TERMINAL || housing == Housing.LAPTOP || housing == Housing.TABLET) return CARD_TTYS;
        return housing.chip != null || housing == Housing.ROUTER ? 1 : CARD_TTYS * (int) working.stream().filter(f -> f.part().role == Role.GRAPHICS).count();
    }

    private static int sum(List<Fitted> parts, Role role, ToIntFunction<Fitted> number) { return parts.stream().filter(f -> f.part().role == role).mapToInt(number).sum(); }

    /** The one with the largest first number. */
    private static Fitted best(List<Fitted> parts, Role role) {
        return parts.stream().filter(f -> f.part().role == role).max(Comparator.comparingInt(f -> f.part().number(role == Role.GRAPHICS ? 1 : 0) * (f.worn() ? 1 : 2))).orElse(null);
    }

    /** Letters across and down on a display of this many screens, or null without a working graphics card. */
    public int[] resolution(int wide, int high) {
        if (graphics == null) return null;
        int across = graphics.part().number(0);
        // Letters are twice as high as they are wide. A display that is too big for the card gets bigger letters.
        double fit = Math.min(1, Math.min((double) graphics.number(1) / (wide * across), graphics.number(2) * 2.0 / (high * across)));
        return new int[] {(int) Math.round(wide * across * fit), (int) Math.round(high * across * fit / 2)};
    }
}
