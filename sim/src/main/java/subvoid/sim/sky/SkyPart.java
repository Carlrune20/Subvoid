package subvoid.sim.sky;

import java.util.List;

/** The values a sky is made of, in groups of four: a color and a number, or four numbers. A shader gets each group under its {@link #uniform} name. */
public enum SkyPart {
    TOP("Top", "top", number("top_speed", 2.5f)),
    MIDDLE("Middle", "middle", number("middle_height", 0.2f)),
    HORIZON("Horizon", "horizon", number("haze", 0.08f)),
    GLOW("Glow", "glow", number("glow_reach", 0.6f)),
    SUN("Sun", "sun", number("sun_size", 1)),
    /** How bright the sun is, how often it breaks through the clouds, the ring of ice around it, and how misty the nebula is. */
    SUN_FORM("SunForm", null, number("sun_strength", 1), number("sun_breaks", 0), number("sun_ring", 0), number("nebula_mist", 0.5f)),
    CLOUD_LIGHT("CloudLight", "cloud_light", number("clouds", 0)),
    CLOUD_DARK("CloudDark", "cloud_dark", number("cloud_weight", 0.8f)),
    CLOUD_SHAPE("CloudShape", null, number("cloud_size", 1), number("cloud_stretch", 1.6f), number("cloud_softness", 0.35f), number("cloud_relief", 0.6f)),
    /** How much the clouds look like heaps, blown fibers, waves, and pouches that hang down. Without any of it they are plain. */
    CLOUD_FORM("CloudForm", null, number("cloud_heaps", 0), number("cloud_fibers", 0), number("cloud_waves", 0), number("cloud_pouches", 0)),
    HIGH_CLOUD("HighCloud", "high_cloud", number("high_clouds", 0)),
    STORM("Storm", "storm_light", number("storm", 0)),
    NEBULA_CORE("NebulaCore", "nebula_core", number("nebula", 0)),
    NEBULA_LEFT("NebulaLeft", "nebula_left", number("nebula_left_threads", 0)),
    NEBULA_RIGHT("NebulaRight", "nebula_right", number("nebula_right_threads", 0)),
    AURORA("Aurora", "aurora_light", number("aurora", 0)),
    LIGHTS("Lights", null, number("stars", 0), number("moon", 0), number("rays", 0), number("nebula_shape", 0)),
    /** Light that reaches everything under the open sky. */
    AMBIENT("Ambient", "ambient", number("ambient_strength", 1)),
    /** Light from the sun, or the moon at night, which casts shadows. */
    SUNLIGHT("Sunlight", "sunlight", number("sunlight_strength", 0)),
    AIR("Air", null, number("fog", 0.3f), number("shafts", 0.3f), number("bloom", 0.3f), number("saturation", 1));

    public static final int SIZE = 4;
    /** How many values a whole sky has. */
    public static final int VALUES = values().length * SIZE;

    /** A number by its name in the data file, and its value when the file leaves it out. */
    public record Number(String name, float usual) {}

    public final String uniform;
    /** The name of the color in the data file, or null for a group of four numbers. */
    public final String color;
    public final List<Number> numbers;

    SkyPart(String uniform, String color, Number... numbers) {
        this.uniform = uniform;
        this.color = color;
        this.numbers = List.of(numbers);
    }

    private static Number number(String name, float usual) { return new Number(name, usual); }

    /** Where this group starts among all values. */
    public int start() { return ordinal() * SIZE; }

    /** Where the numbers of this group start among all values. */
    public int firstNumber() { return start() + SIZE - numbers.size(); }
}
