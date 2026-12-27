package subvoid.sim.light;

/**
 * How bright light is. Minecraft knows only levels from 0 to 15, of which the highest counts, so a second lamp makes a room no brighter. Here every lamp gives off a
 * number of lumens, and the light of all of them adds up.
 *
 * <p>Brightness is on Minecraft's own scale, where 1 is what level 15 looks like. It can be higher.
 */
public final class Lumens {
    /** What a lamp of level 14 gives off if it looks the same as in Minecraft, and how much more each level is. */
    private static final double USUAL = 5000, STEP = 1.4;
    private static final int USUAL_LEVEL = 14;
    /** Levels that {@link #even} can come close to, as a part of 15. */
    private static final float MOST = 4 / 3f;
    private static final float[] LEVELS = new float[16];

    static { for (int i = 0; i < LEVELS.length; i++) LEVELS[i] = i / 15f / (4 - 3 * i / 15f); }

    private Lumens() {}

    /** How many lumens something of this level has if it looks the same as in Minecraft. */
    public static double usual(int level) { return USUAL * Math.pow(STEP, level - USUAL_LEVEL); }

    /** How many times as bright a lamp is as Minecraft would make it. */
    public static float strength(double lumens, int level) { return (float) (lumens / usual(level)); }

    /** How bright a level looks in Minecraft. */
    public static float ofLevel(int level) { return LEVELS[level]; }

    /** The level that is as bright as this, as a part of 15. Above 1 no level is bright enough, and it comes closer and closer to 4/3. */
    public static float even(float brightness) { return 4 * brightness / (1 + 3 * brightness); }

    /** The same from 0 to 255, for a picture. The shaders know how to read it. */
    static int pack(float brightness) { return Math.round(even(brightness) / MOST * 255); }
}
