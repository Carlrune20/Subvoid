package subvoid.sim.hardware;

import java.util.Locale;

/** Every computer part except disks. No part is better than another in every way. */
public enum Part {
    OFFICE_BOARD(Role.BOARD, Origin.OFFICE, 5, new int[] {1, 2, 3, 2}),
    INDUSTRIAL_BOARD(Role.BOARD, Origin.INDUSTRIAL, 5, new int[] {1, 2, 4, 1}),
    MILITARY_BOARD(Role.BOARD, Origin.MILITARY, 10, new int[] {1, 2, 3, 2}),
    LABORATORY_BOARD(Role.BOARD, Origin.LABORATORY, 15, new int[] {2, 4, 4, 4}),

    OFFICE_PROCESSOR(Role.PROCESSOR, Origin.OFFICE, 15, 100),
    INDUSTRIAL_PROCESSOR(Role.PROCESSOR, Origin.INDUSTRIAL, 8, 60),
    MILITARY_PROCESSOR(Role.PROCESSOR, Origin.MILITARY, 45, 180),
    LABORATORY_PROCESSOR(Role.PROCESSOR, Origin.LABORATORY, 70, 300),

    OFFICE_MEMORY(Role.MEMORY, Origin.OFFICE, 3, 32_768),
    INDUSTRIAL_MEMORY(Role.MEMORY, Origin.INDUSTRIAL, 2, 16_384),
    MILITARY_MEMORY(Role.MEMORY, Origin.MILITARY, 6, 32_768),
    LABORATORY_MEMORY(Role.MEMORY, Origin.LABORATORY, 8, 98_304),

    OFFICE_GRAPHICS(Role.GRAPHICS, Origin.OFFICE, 10, new int[] {48, 96, 30}),
    INDUSTRIAL_GRAPHICS(Role.GRAPHICS, Origin.INDUSTRIAL, 4, new int[] {48, 56, 20}),
    LABORATORY_GRAPHICS(Role.GRAPHICS, Origin.LABORATORY, 40, new int[] {72, 120, 40}),

    OFFICE_NETWORK(Role.NETWORK, Origin.OFFICE, 2, 0),
    OFFICE_RADIO(Role.RADIO, Origin.OFFICE, 5, 24),
    MILITARY_RADIO(Role.RADIO, Origin.MILITARY, 25, 96),
    OFFICE_CONTROL(Role.CONTROL, Origin.OFFICE, 3, 20),
    INDUSTRIAL_CONTROL(Role.CONTROL, Origin.INDUSTRIAL, 4, 2),

    OFFICE_SUPPLY(Role.SUPPLY, Origin.OFFICE, 0, new int[] {120, 0}),
    INDUSTRIAL_SUPPLY(Role.SUPPLY, Origin.INDUSTRIAL, 0, new int[] {100, 60}),
    MILITARY_SUPPLY(Role.SUPPLY, Origin.MILITARY, 0, new int[] {250, 20}),
    LABORATORY_SUPPLY(Role.SUPPLY, Origin.LABORATORY, 0, new int[] {400, 0}),

    OFFICE_COOLER(Role.COOLER, Origin.OFFICE, 2, 40),
    INDUSTRIAL_COOLER(Role.COOLER, Origin.INDUSTRIAL, 6, 70),
    LABORATORY_COOLER(Role.COOLER, Origin.LABORATORY, 5, 95);

    /** What a part does, and what its numbers mean. */
    public enum Role {
        /** How many processors, memory modules, cards and disks fit on it. */
        BOARD(Socket.BOARD),
        /** Steps a tick. */
        PROCESSOR(Socket.PROCESSOR),
        /** Letters that scripts can hold at once. */
        MEMORY(Socket.MEMORY),
        /** Letters across one screen block, and the most letters across and down that it can draw. */
        GRAPHICS(Socket.CARD),
        /** Uses the data wires. */
        NETWORK(Socket.CARD),
        /** Range in blocks. */
        RADIO(Socket.CARD),
        /** Works the machines that touch the computer. Ticks between looking at them. */
        CONTROL(Socket.CARD),
        /** Most watts it gives, and ticks it lasts without power. */
        SUPPLY(Socket.SUPPLY),
        /** Watts of heat it carries away. */
        COOLER(Socket.COOLER);

        public final Socket socket;

        Role(Socket socket) { this.socket = socket; }
    }

    public final Role role;
    public final Origin origin;
    /** Most it uses. All of it turns into heat. */
    public final int watts;
    private final int[] numbers;

    Part(Role role, Origin origin, int watts, int... numbers) {
        this.role = role;
        this.origin = origin;
        this.watts = watts;
        this.numbers = numbers;
    }

    /** One of its numbers, which {@link Role} explains. */
    public int number(int at) { return numbers[at]; }

    public String id() { return name().toLowerCase(Locale.ROOT); }

    /** Whether it uses little power while the computer has nothing to do. */
    boolean idles() { return role == Role.PROCESSOR || role == Role.GRAPHICS; }
}
