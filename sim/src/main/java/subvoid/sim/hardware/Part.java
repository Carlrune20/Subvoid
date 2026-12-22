package subvoid.sim.hardware;

import java.util.Locale;

/** Every computer part except what stores files. Better ones use more power and make more heat. */
public enum Part {
    BASIC_BOARD(Role.BOARD, Tier.BASIC, 5, new int[] {1, 2, 2, 1, 0}),
    INDUSTRIAL_BOARD(Role.BOARD, Tier.INDUSTRIAL, 6, new int[] {1, 2, 3, 2, 1}),
    MILITARY_BOARD(Role.BOARD, Tier.MILITARY, 10, new int[] {1, 4, 4, 3, 1}),
    ADVANCED_BOARD(Role.BOARD, Tier.ADVANCED, 15, new int[] {2, 4, 4, 4, 2}),

    BASIC_PROCESSOR(Role.PROCESSOR, Tier.BASIC, 15, 100),
    INDUSTRIAL_PROCESSOR(Role.PROCESSOR, Tier.INDUSTRIAL, 25, 140),
    MILITARY_PROCESSOR(Role.PROCESSOR, Tier.MILITARY, 45, 200),
    ADVANCED_PROCESSOR(Role.PROCESSOR, Tier.ADVANCED, 70, 300),

    BASIC_MEMORY(Role.MEMORY, Tier.BASIC, 3, 32_768),
    INDUSTRIAL_MEMORY(Role.MEMORY, Tier.INDUSTRIAL, 4, 49_152),
    MILITARY_MEMORY(Role.MEMORY, Tier.MILITARY, 6, 65_536),
    ADVANCED_MEMORY(Role.MEMORY, Tier.ADVANCED, 8, 98_304),

    BASIC_GRAPHICS(Role.GRAPHICS, Tier.BASIC, 10, new int[] {48, 96, 30}),
    INDUSTRIAL_GRAPHICS(Role.GRAPHICS, Tier.INDUSTRIAL, 15, new int[] {56, 104, 34}),
    MILITARY_GRAPHICS(Role.GRAPHICS, Tier.MILITARY, 25, new int[] {64, 112, 36}),
    ADVANCED_GRAPHICS(Role.GRAPHICS, Tier.ADVANCED, 40, new int[] {72, 120, 40}),

    BASIC_NETWORK(Role.NETWORK, Tier.BASIC, 2, 0),

    BASIC_RADIO(Role.RADIO, Tier.BASIC, 5, 24),
    MILITARY_RADIO(Role.RADIO, Tier.MILITARY, 25, 96),

    BASIC_CONTROL(Role.CONTROL, Tier.BASIC, 3, 20),
    INDUSTRIAL_CONTROL(Role.CONTROL, Tier.INDUSTRIAL, 4, 2),

    BASIC_SUPPLY(Role.SUPPLY, Tier.BASIC, 0, new int[] {120, 0}),
    INDUSTRIAL_SUPPLY(Role.SUPPLY, Tier.INDUSTRIAL, 0, new int[] {180, 20}),
    MILITARY_SUPPLY(Role.SUPPLY, Tier.MILITARY, 0, new int[] {280, 40}),
    ADVANCED_SUPPLY(Role.SUPPLY, Tier.ADVANCED, 0, new int[] {400, 60}),

    BASIC_COOLER(Role.COOLER, Tier.BASIC, 2, 40),
    INDUSTRIAL_COOLER(Role.COOLER, Tier.INDUSTRIAL, 3, 60),
    MILITARY_COOLER(Role.COOLER, Tier.MILITARY, 4, 75),
    ADVANCED_COOLER(Role.COOLER, Tier.ADVANCED, 5, 95),

    FLOPPY_DRIVE(Role.DRIVE, Tier.INDUSTRIAL, 1, 0),
    CD_DRIVE(Role.DRIVE, Tier.INDUSTRIAL, 2, 0),
    /** Takes CDs too. */
    BLURAY_DRIVE(Role.DRIVE, Tier.INDUSTRIAL, 3, 0),
    TAPE_DRIVE(Role.DRIVE, Tier.INDUSTRIAL, 2, 0);

    /** What a part does, and what its numbers mean. */
    public enum Role {
        /** How many processors, memory modules, cards, SATA disks and NVMe drives fit on it. */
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
        COOLER(Socket.COOLER),
        /** Reads and writes disks that people carry around. */
        DRIVE(Socket.BAY);

        public final Socket socket;

        Role(Socket socket) { this.socket = socket; }
    }

    public final Role role;
    public final Tier tier;
    /** Most it uses. All of it turns into heat. */
    public final int watts;
    private final int[] numbers;

    Part(Role role, Tier tier, int watts, int... numbers) {
        this.role = role;
        this.tier = tier;
        this.watts = watts;
        this.numbers = numbers;
    }

    /** One of its numbers, which {@link Role} explains. */
    public int number(int at) { return numbers[at]; }

    public String id() { return name().toLowerCase(Locale.ROOT); }

    /** Whether it uses little power while the computer has nothing to do. */
    boolean idles() { return role == Role.PROCESSOR || role == Role.GRAPHICS; }
}
