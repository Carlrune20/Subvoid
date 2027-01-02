package subvoid.sim.faction;

import static subvoid.sim.faction.Seeds.pick;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * The names that soldiers go by. They gave up those they were born with: some took the name of a substance or of a process, some a word in another alphabet, and some one that
 * was a name once, each with a few letters replaced.
 */
public final class Handles {
    private static final List<String> WORDS = words("""
            Hydrazine Phosgene Cordite Thermite Bromide Arsine Ricin Xylazine Ketamine Thallium Osmium Iridium Selenide Cyanogen Styphnate Fluorine Tritium Americium Neptunium Curium Halothane
            Formalin Naphtha Toluene Aniline Strychnine Scopolamine Curare Azide Permanganate Creosote Vitriol Antimony Borane Silane Diborane Sarcoma Necrosis Ischemia Embolus Tetany Aphasia Ataxia Anoxia
            Segfault Nullbyte Deadlock Killswitch Watchdog Daemon Backdoor Overflow Zeroday Rootkit Checksum Parity Keylogger Payload Botnet Spinlock Heapdump Stacktrace Coredump Blackhole Honeypot Sinkhole
            Hexdump Paritybit Destructor Nullroute Darkfiber Backscatter Crosstalk Deadband Feedback Hysteresis Underflow Latency Subroutine Interrupt Halfduplex
            Shrapnel Flechette Defilade Enfilade Caltrop Tracer Ricochet Fallout Groundzero Airburst Ballast Tourniquet Ashfall Blackout Whiteout Coldsoak Deadfall Faultline Dropforge Slagheap
            Entropy Parallax Singularity Perihelion Umbra Penumbra Quasar Redshift Graviton Neutrino Positron Muon Tachyon Halflife Meltdown Scram Quench Cryostat Cathode Thyratron Klystron Magnetron
            Executor Nihilist Revenant Cenotaph Ossuary Sepulchre Catacomb Requiem Vesper Oubliette Gallows Guillotine Carrion Lamprey Hagfish Mantis Scolopendra Recluse Lacewing Ichneumon Cordyceps Ergot Amanita""");
    private static final List<String> CYRILLIC = words("""
            Ртуть Осколок Полоний Сурьма Вектор Затвор Озон Мышьяк Таллий Висмут Прицел Контур Разлом Полынь Стужа Метель Пепел Призрак Тишина Саван Морок Омут Шрам Излом Обрыв Сбой Дозор Кордон Рубеж
            Зенит Надир Изотоп Нейтрон Протон Распад Реактор Графит Кобальт Титан Ноль Вакуум Мерзлота Наледь Буран Засов Затмение Бездна Клинок Гильза Картечь Детонатор Фугас Контакт Предел Резонанс Импульс
            Статика Помеха Шифр Пароль Ключ Сигнал Антенна Частота Ворон Кречет Гадюка Шершень Скорпион Тарантул Цикута Белена Дурман""");
    private static final List<String> STARTS = List.of("V", "Kh", "Z", "X", "Th", "Sk", "Dr", "N", "M", "Y", "J", "R", "S", "T", "Ts", "Vr", "Zh", "K", "Kr", "Q", "H", "G", "Sz", "Ny", "L", "B", "Ph"), MIDDLES = List.of("v", "r", "z", "sk", "rn", "l", "th", "x", "rv", "n", "kt", "m", "zr", "st", "lv", "dr", "s", "k", "nd", "rz"),
            VOWELS = List.of("a", "e", "i", "o", "u", "y", "a", "e", "o", "ae", "ei"), ENDS = List.of("n", "r", "x", "s", "k", "th", "v", "z", "l", "rn", "sk", "ne", "ra", "ix", "os", "yn", "ek", "is", "oth", "ar");
    private static final Map<Character, String> LATIN = Map.ofEntries(Map.entry('a', "4"), Map.entry('e', "3"), Map.entry('i', "1"), Map.entry('o', "0"), Map.entry('s', "5"), Map.entry('t', "7"), Map.entry('b', "8"), Map.entry('g', "9"), Map.entry('u', "v"), Map.entry('l', "1"), Map.entry('z', "2"));
    private static final Map<Character, String> OTHER = Map.of('о', "0", 'з', "3", 'ч', "4", 'б', "6", 'в', "8");
    /** How many of a hundred have a name in another alphabet, and how many a word. The others have one that is no word. */
    private static final int FOREIGN = 16, WORD = 40;

    private final Random random;
    private final Set<String> taken = new HashSet<>();

    /** Names for one group. Nobody there has the name of someone else. */
    Handles(Random random) { this.random = random; }

    /** A name for someone who belongs to no group. */
    public static String any(long seed) { return new Handles(Seeds.random(seed)).next(); }

    String next() {
        for (int tries = 0; ; tries++) {
            int kind = random.nextInt(100);
            String word = kind < FOREIGN ? pick(CYRILLIC, random) : kind < FOREIGN + WORD ? pick(WORDS, random) : invented();
            // A large group may run out of words
            if (taken.add(word)) return kind < FOREIGN ? foreign(word) : kind < FOREIGN + WORD ? random.nextInt(3) == 0 ? word : obscured(word, LATIN) : numbered(obscured(word, LATIN));
            if (tries > 200) return word + random.nextInt(1000);
        }
    }

    private String foreign(String word) { return random.nextInt(3) > 0 ? word : obscured(word, OTHER); }

    private String invented() {
        StringBuilder name = new StringBuilder(pick(STARTS, random));
        for (int parts = random.nextInt(4) == 0 ? 2 : 1; parts > 0; parts--) name.append(pick(VOWELS, random)).append(pick(MIDDLES, random));
        String end = pick(ENDS, random);
        if ("aeiouy".indexOf(end.charAt(0)) < 0) name.append(pick(VOWELS, random));
        return name.append(end).toString();
    }

    private String numbered(String name) {
        // One or the other, or it cannot be read anymore
        return name.chars().filter(Character::isDigit).count() > 1 ? name : switch (random.nextInt(7)) {
            case 0, 1 -> name + (10 + random.nextInt(90));
            case 2 -> name + "_" + random.nextInt(10);
            case 3 -> name + Integer.toHexString(16 + random.nextInt(240)).toUpperCase(java.util.Locale.ROOT);
            default -> name;
        };
    }

    /** Replaces one to three letters, but never so many that nobody could say it. */
    private String obscured(String word, Map<Character, String> by) {
        StringBuilder out = new StringBuilder(word);
        int most = Math.max(1, Math.min(3, word.length() / 4)), want = 1 + random.nextInt(most);
        for (int tries = 0; want > 0 && tries < 20; tries++) {
            int at = 1 + random.nextInt(out.length() - 1);
            String other = by.get(out.charAt(at));
            if (other == null) continue;
            out.replace(at, at + 1, other);
            want--;
        }
        return out.toString();
    }

    private static List<String> words(String text) { return List.of(text.strip().split("\\s+")); }
}
