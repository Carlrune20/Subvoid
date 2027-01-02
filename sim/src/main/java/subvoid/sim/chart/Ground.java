package subvoid.sim.chart;

/** What a map shows at one place. There is only room for sixteen in a {@link Picture}. */
public enum Ground {
    /** Not looked at yet, or the glass behind letters. */
    NOTHING(0x0B0F12),
    WATER(0x2C6A8E), SAND(0xB69A6A), ROCK(0x7D7A74), GRASS(0x6E8450), FOREST(0x34617A), SCRUB(0x4E8A80), SNOW(0xD5DEE2),
    /** Walls and floors that someone made. */
    BUILT(0xE8C25A),
    // The layer with heights, from low to high
    LOW(0x3F7F63), HILLS(0x9AA45C), HIGH(0xA9794A), PEAKS(0xC9C4BE),
    /** Between two sectors. */
    BORDER(0xE07B4A),
    /** Sites and the marks of people. */
    MARK(0xFFE9A8),
    /** Where the computer is. */
    HERE(0x6BF0FF);

    static final Ground[] ALL = values();

    final int rgb;

    Ground(int rgb) { this.rgb = rgb; }
}
