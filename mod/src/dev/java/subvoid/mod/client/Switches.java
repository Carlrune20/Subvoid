package subvoid.mod.client;

/** Lets the pictures of the showcase change what players can switch. */
public final class Switches {
    private Switches() {}

    public static void light(boolean reflections, boolean materials) {
        WorldLight.REFLECTIONS.set(reflections);
        WorldLight.MATERIALS.set(materials);
    }
}
