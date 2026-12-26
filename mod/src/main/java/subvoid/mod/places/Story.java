package subvoid.mod.places;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.nbt.CompoundTag;
import subvoid.mod.content.ComputerMachine;
import subvoid.mod.content.MachineBlockEntity;

/**
 * What the pieces of one building have in common. A setting or a file in a site can say {@code {code:armory}}, {@code {name:a}} or {@code {site}}, or {@code {mark}} for
 * a letter and a number that stand behind the name of any other place, and every piece of the same building gets the same number and the same name there.
 * {@code {level}} is how many levels under the ground a piece is, {@code {below}} the level its stairs lead to, and {@code {region}} and {@code {place}} are for the networks.
 */
public final class Story {
    private static final Pattern BLANK = Pattern.compile("\\{(site|mark|place|level|below|region|code:[a-z]+|name:[a-z])}");
    private static final List<String> PEOPLE = List.of("Okafor", "Lindqvist", "Marchetti", "Tanaka", "Brandt", "Reyes", "Novak", "Iyer", "Halloran", "Sato", "Dvorak", "Adeyemi", "Kessler", "Moreau", "Petrov", "Castellan");
    private static final List<String> PLACES = List.of("Depot", "Store", "Warehouse", "Supply Point", "Yard");
    private static final int CODES = 9000, FIRST_CODE = 1000;

    private final long seed;
    private final String kind;
    private final int level, region;
    private final Puzzle puzzle;

    /** @param strength how hard it is to find the codes, from {@link Puzzle#EASIEST} to {@link Puzzle#HARDEST} */
    public Story(long seed, int strength) { this(seed, strength, "site", 0, 0); }

    /**
     * @param kind what the name of the place starts with, for {@code {place}}
     * @param level how many levels under the ground the machine is, for {@code {level}}
     * @param region the second number of all addresses in the building, for {@code {region}}
     */
    Story(long seed, int strength, String kind, int level, int region) {
        this.seed = seed;
        this.kind = kind;
        this.level = level;
        this.region = region;
        puzzle = new Puzzle(this, seed, strength);
    }

    /** Fills in the settings of a machine. A computer with an archive gets all files of that. */
    public CompoundTag settings(CompoundTag settings) {
        CompoundTag filled = new CompoundTag();
        for (String key : settings.getAllKeys()) filled.putString(key, fill(settings.getString(key)));
        String archive = filled.getString(ComputerMachine.ARCHIVE);
        if (archive.isEmpty()) return filled;
        filled.remove(ComputerMachine.ARCHIVE);
        if (archive.startsWith(Desk.WORK)) {
            // What the site itself put on it stays
            new Desk(this, seed).files(archive.substring(Desk.WORK.length()), filled.getString(MachineBlockEntity.NAME), level).forEach((path, text) -> { if (!filled.contains(path)) filled.putString(path, text); });
            return filled;
        }
        puzzle.files(archive).forEach(filled::putString);
        if (!puzzle.password(archive).isEmpty()) filled.putString(ComputerMachine.PASSWORD, puzzle.password(archive));
        return filled;
    }

    Puzzle puzzle() { return puzzle; }

    /** Fills in the blanks of a text. */
    public String fill(String text) {
        if (text.indexOf('{') < 0) return text;
        return BLANK.matcher(text).replaceAll(blank -> Matcher.quoteReplacement(word(blank.group(1))));
    }

    private String word(String blank) {
        if (blank.equals("site")) {
            Random random = random("site");
            return PLACES.get(random.nextInt(PLACES.size())) + " " + mark(random);
        }
        if (blank.equals("level")) return String.valueOf(level);
        if (blank.equals("below")) return String.valueOf(level + 1);
        if (blank.equals("region")) return String.valueOf(region);
        if (blank.equals("place")) return kind + "-" + mark(random("mark")).toLowerCase(Locale.ROOT).replace("-", "");
        if (blank.equals("mark")) return mark(random("mark"));
        if (blank.startsWith("code:")) return String.valueOf(FIRST_CODE + random(blank).nextInt(CODES));
        List<String> people = new ArrayList<>(PEOPLE);
        Collections.shuffle(people, random("people"));
        return people.get((blank.charAt(blank.length() - 1) - 'a') % people.size());
    }

    private static String mark(Random random) { return (char) ('A' + random.nextInt(26)) + "-" + (10 + random.nextInt(90)); }

    private Random random(String what) { return new Random(seed * 31 + what.hashCode()); }
}
