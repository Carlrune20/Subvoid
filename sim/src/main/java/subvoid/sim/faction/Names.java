package subvoid.sim.faction;

import static subvoid.sim.faction.Seeds.pick;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import subvoid.sim.land.Noise;

/**
 * What the faction calls the land. It is divided into sectors about {@link #SECTOR} blocks wide, such as Delta79 or BN0153, whose borders wind a little. Each kind of land in a
 * sector is an area with the name of both, such as Delta79-Des for the desert there.
 */
public final class Names {
    /** Blocks from the middle of one sector to the next. */
    public static final int SECTOR = 1500;
    private static final double BEND = 190, BENDS = 700;
    private static final int SECTORS = 101, GROUPS = 102, SITES = 103;

    private static final List<String> LETTERS = List.of("Alpha", "Beta", "Gamma", "Delta", "Epsilon", "Zeta", "Eta", "Theta", "Iota", "Kappa", "Lambda", "Sigma", "Tau", "Upsilon", "Phi", "Chi", "Psi", "Omega", "Omicron", "Rho");
    private static final List<String> GODS = List.of("Ares", "Nyx", "Erebus", "Moros", "Styx", "Kratos", "Enyo", "Phobos", "Deimos", "Hypnos", "Orcus", "Tartarus", "Charon", "Atropos", "Lethe", "Acheron", "Nemesis", "Talos", "Hyperion", "Cronus", "Sekhmet", "Anubis", "Apophis", "Nergal",
            "Tiamat", "Marduk", "Hel", "Surtr", "Fenrir", "Ymir", "Veles", "Morana", "Perun", "Mictlan", "Typhon", "Echidna", "Scylla", "Hecate", "Thanatos", "Keres");
    private static final List<String> PLACES = List.of("Cinder", "Obelisk", "Halide", "Kiln", "Anvil", "Basalt", "Hollow", "Lattice", "Meridian", "Sable", "Tungsten", "Vesper", "Gantry", "Monolith", "Culvert", "Ferrite", "Graphite", "Ordinate", "Palisade", "Quarry", "Rampart", "Sextant", "Threshold", "Umbral", "Vertex",
            "Watershed", "Abyssal", "Bulwark", "Caldera", "Datum", "Escarpment", "Fulcrum", "Girder", "Hadal", "Ingot", "Keystone", "Lodestone", "Moraine", "Nadir", "Oxide", "Pylon", "Quill", "Regolith", "Scoria", "Talus", "Ulterior", "Vault", "Winter", "Axiom", "Breccia", "Conduit", "Dross", "Ember", "Flint", "Gneiss", "Hearth",
            "Isobar", "Junction", "Karst", "Ledger", "Mantle", "Null", "Outcrop", "Plinth", "Rime", "Slag", "Tarn", "Verge", "Wharf", "Zenith");
    /** The end of the name of an area, by the kind of land. */
    private static final Map<String, String> LAND = Map.ofEntries(Map.entry("dune_desert", "Des"), Map.entry("rocky_desert", "Rok"), Map.entry("high_peaks", "Mnts"), Map.entry("highlands", "Hlnd"), Map.entry("blue_forest", "Frst"), Map.entry("blue_steppe", "Stp"), Map.entry("teal_scrub", "Scr"), Map.entry("lakeshore", "Shr"));

    private final long seed;
    private final Noise noise;

    /** @param seed that of the world */
    public Names(long seed) {
        this.seed = seed;
        noise = new Noise(Seeds.mix(seed + SECTORS));
    }

    /** One sector. @param x its number from the west, and z from the north */
    public record Sector(int x, int z, String name) {}

    /** The sector of a place, by its blocks. */
    public Sector sector(double blockX, double blockZ) {
        double x = (blockX + BEND * noise.value(1, BENDS, blockX, blockZ)) / SECTOR, z = (blockZ + BEND * noise.value(2, BENDS, blockX, blockZ)) / SECTOR;
        int left = (int) Math.floor(x), back = (int) Math.floor(z), bestX = left, bestZ = back;
        double best = Double.MAX_VALUE;
        for (int i = left - 1; i <= left + 1; i++) for (int j = back - 1; j <= back + 1; j++) {
            Random random = Seeds.random(seed, SECTORS, i, j);
            double dx = i + 0.2 + 0.6 * random.nextDouble() - x, dz = j + 0.2 + 0.6 * random.nextDouble() - z, far = dx * dx + dz * dz;
            if (far >= best) continue;
            best = far;
            bestX = i;
            bestZ = j;
        }
        return new Sector(bestX, bestZ, name(bestX, bestZ));
    }

    private String name(int x, int z) {
        Random random = Seeds.random(seed, SECTORS, x, z, 1);
        if (random.nextInt(5) < 3) return pick(LETTERS, random) + (10 + random.nextInt(90));
        return String.format(Locale.ROOT, "%c%c%04d", 'A' + random.nextInt(26), 'A' + random.nextInt(26), 1 + random.nextInt(2999));
    }

    /** @param land the name of the biome, without the mod in front of it */
    public String area(double blockX, double blockZ, String land) { return sector(blockX, blockZ).name + "-" + land(land); }

    /** How the faction shortens a kind of land. What it has no word for loses its vowels. */
    public static String land(String biome) {
        if (LAND.containsKey(biome)) return LAND.get(biome);
        String last = biome.substring(biome.lastIndexOf('_') + 1), rest = last.isEmpty() ? "x" : last.charAt(0) + last.substring(1).replaceAll("[aeiou]", "");
        return rest.substring(0, 1).toUpperCase(Locale.ROOT) + rest.substring(1, Math.min(4, rest.length()));
    }

    /** @param sector where most of its strongest sites are */
    public static String group(long seed, String sector) { return pick(GODS, Seeds.random(seed, GROUPS)) + "-" + sector; }

    /** A name for each of so many sites of one group. */
    static List<String> sites(long seed, int count) {
        Random random = Seeds.random(seed, SITES);
        Set<String> names = new HashSet<>();
        return java.util.stream.Stream.generate(() -> pick(PLACES, random)).filter(names::add).limit(count).map(name -> name + "-" + (10 + random.nextInt(90))).toList();
    }
}
