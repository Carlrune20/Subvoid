package subvoid.sim.steam;

import java.util.Arrays;

/**
 * What goes on inside a reactor. Its parts stand in a grid of {@value #ROWS} rows, and only touch those above, below and beside them.
 *
 * <p>A fuel rod hits itself and every rod or reflector next to it. The more hits, the more heat it gives from the same fuel. The heat goes into the
 * water channels next to it. Whatever they cannot take heats up the core. A hot core gives more to its channels, but it also makes its fuel work
 * harder, and that by more. So it runs away unless something keeps moving the control rods.
 */
public final class Core {
    public static final int ROWS = 6;

    public enum Part {
        FUEL, CHANNEL, SPREADER, REFLECTOR;
    }

    /** Heat of a rod with nothing beside it, and the most that a channel takes from rods and out of the core, in watts. */
    public static final double HEAT = 80, CHANNEL = 200, CORE = 50;
    /** What a spreader passes on. */
    private static final double SPREADER = 400;
    /** Degrees. Above the first one, fuel works harder, by a tenth for each hundred. */
    public static final double COLD = 20, HOT = 300, ALARM = 800, BREAKS = 1000, MELTS = 1200;
    /** The core gives heat to channels from here on, and {@link #CORE} to each at {@link #HOT}. From there to {@link #ALARM} it grows by this much for each degree. */
    private static final double WARM = 100, HOTTER = 0.003;
    /** Heat that warms up one place in the grid by one degree, in joules, and heat that it loses for each degree, in watts. */
    private static final double MASS = 20, LOSS = 0.02;
    /** Share of the water in the vessel below which the channels start to run dry. */
    public static final double DRY = 0.3;
    /** How much of the usual heat goes on after the rods are in, and how fast that fades, in ticks. */
    private static final double DECAY = 0.06;
    private static final int FADES = 1200;
    /** A rod lasts this many ticks at full power: two hours. */
    public static final int LIFE = 144_000;
    private static final int ROUNDS = 12;

    private double temperature = COLD, decay;

    /**
     * What happened in a tick.
     *
     * @param heat of all rods, in watts
     * @param boiling heat that went into the water, in watts
     */
    public record Result(double heat, double boiling) {}

    public double temperature() { return temperature; }

    public double decay() { return decay; }

    public void set(double temperature, double decay) {
        this.temperature = Double.isFinite(temperature) ? Math.clamp(temperature, COLD, 2 * MELTS) : COLD;
        this.decay = Double.isFinite(decay) ? Math.max(0, decay) : 0;
    }

    /** Heat of a rod with this many hits, in watts, while the core is not hot. */
    public static double heat(int hits) { return HEAT * hits * (hits + 1) / 2; }

    /** How often a rod is hit, by itself and by what is beside it. */
    public static int hits(Part[] grid, int at) {
        int hits = 1;
        for (int other : beside(grid.length, at)) if (grid[other] == Part.FUEL || grid[other] == Part.REFLECTOR) hits++;
        return hits;
    }

    /** All heat of these parts with the rods out, while the core is not hot, in watts. */
    public static double heat(Part[] grid) {
        double all = 0;
        for (int i = 0; i < grid.length; i++) if (grid[i] == Part.FUEL) all += heat(hits(grid, i));
        return all;
    }

    /**
     * One tick.
     *
     * @param grid row after row, with null where nothing is
     * @param out how far the control rods are out, from 0 to 1
     * @param water share of the vessel that is full
     */
    public Result tick(Part[] grid, double out, double water) {
        double wet = Math.clamp(water / DRY, 0, 1), eager = 1 + Math.max(0, temperature - HOT) / 1000;
        double[] heat = new double[grid.length], room = new double[grid.length];
        int rods = 0;
        double made = 0;
        for (int i = 0; i < grid.length; i++) {
            if (grid[i] == Part.FUEL) {
                rods++;
                made += heat[i] = heat(hits(grid, i)) * out * eager;
            }
            room[i] = grid[i] == Part.CHANNEL ? CHANNEL * wet : grid[i] == Part.SPREADER ? SPREADER : 0;
        }
        decay += (DECAY * made - decay) / FADES;
        if (rods > 0) for (int i = 0; i < grid.length; i++) if (grid[i] == Part.FUEL) heat[i] += decay / rods;
        made += decay;

        double left = 0, boiling = 0;
        for (int round = 0; round < ROUNDS; round++) for (int i = 0; i < grid.length; i++) if (heat[i] > 0) {
            // Direct ways first. What a spreader takes has to find a channel on its other sides.
            boiling += give(grid, i, heat, room, Part.CHANNEL);
            if (heat[i] > 1e-6) boiling += give(grid, i, heat, room, Part.SPREADER);
        }
        for (double each : heat) left += each;
        // The core itself warms the water too
        double pull = Math.clamp((temperature - WARM) / (HOT - WARM), 0, 1) + HOTTER * Math.clamp(temperature - HOT, 0, ALARM - HOT), drawn = 0;
        for (int i = 0; i < grid.length; i++) if (grid[i] == Part.CHANNEL) drawn += CORE * wet * pull;
        double lost = LOSS * grid.length * (temperature - COLD);
        temperature = Math.max(COLD, temperature + (left - drawn - lost) / Steam.TICKS / (MASS * grid.length));
        return new Result(made, boiling + drawn);
    }

    /** Shares part of what a rod still has among its neighbors of one kind. Returns what got into the water. */
    private static double give(Part[] grid, int from, double[] heat, double[] room, Part to) {
        int[] near = Arrays.stream(beside(grid.length, from)).filter(i -> grid[i] == to && room[i] > 1e-6).toArray();
        double each = heat[from] / Math.max(1, near.length), all = 0;
        for (int i : near) {
            double got = 0;
            if (to == Part.CHANNEL) got = Math.min(each, room[i]);
            else {
                double carries = Math.min(each, room[i]);
                int[] far = Arrays.stream(beside(grid.length, i)).filter(j -> grid[j] == Part.CHANNEL && room[j] > 1e-6).toArray();
                for (int j : far) {
                    double part = Math.min(carries / far.length, room[j]);
                    room[j] -= part;
                    got += part;
                }
            }
            room[i] -= got;
            heat[from] -= got;
            all += got;
        }
        return all;
    }

    /** The places above, below and beside this one. */
    static int[] beside(int size, int at) {
        int columns = size / ROWS, x = at % columns, y = at / columns, count = 0;
        int[] all = new int[4];
        if (y > 0) all[count++] = at - columns;
        if (y < ROWS - 1) all[count++] = at + columns;
        if (x > 0) all[count++] = at - 1;
        if (x < columns - 1) all[count++] = at + 1;
        return Arrays.copyOf(all, count);
    }
}
