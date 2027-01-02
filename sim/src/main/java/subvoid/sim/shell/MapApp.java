package subvoid.sim.shell;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import subvoid.sim.chart.Chart;
import subvoid.sim.chart.Chart.Layer;
import subvoid.sim.chart.Chart.Mark;
import subvoid.sim.chart.Chart.Spot;
import subvoid.sim.chart.Chart.View;
import subvoid.sim.chart.Ground;
import subvoid.sim.chart.Picture;

/**
 * A map of the land around the computer. On a screen of its own it is a picture with names over it, and for someone who looks at it from another computer it is drawn with letters.
 * People keep their own marks in {@code /home/places}, one on each line: {@code camp 120 -340}.
 */
final class MapApp extends App {
    static final String FILE = "home/places";
    private static final int FIRST_STEP = 2, DOT = 2, MOST_MARKS = 100;
    /** A letter is half as wide as it is high. */
    private static final int LETTER_WIDE = 5, LETTER_HIGH = 10;
    /** Steps of the computer that one picture costs. */
    private static final int COST = 40;
    /** From this many blocks to a square, sites only show the last word of their names, because there are so many. */
    private static final int WIDE = 8;
    private static final String KEYS = "arrows move  + - zoom  n next site  l layer  m mark  h here  q leaves";

    private final Chart chart;
    private final boolean letters;
    private int x, z, zoom = FIRST_STEP;
    private Layer layer = Layer.LAND;
    /** The site it went to last, or null. */
    private Mark last;
    private List<Mark> sites = List.of(), own = List.of();
    private Picture picture;
    private int columns, rows;
    private String note = "";

    /** @param args nothing, a name from {@link #FILE}, or x and z */
    MapApp(Shell shell, List<String> args) throws ShellError {
        super(shell);
        chart = shell.computer.chart();
        if (chart == null) throw new ShellError("this map has no data for the land here");
        letters = console.visitor() != null;
        own = marks();
        Spot start = here();
        if (args.size() == 2) start = new Spot(number(args.get(0)), number(args.get(1)));
        else if (args.size() == 1) start = own.stream().filter(mark -> mark.name().equals(args.getFirst())).findFirst().orElseThrow(() -> new ShellError(args.getFirst() + ": is not in /" + FILE)).spot();
        else if (!args.isEmpty()) throw new ShellError("takes a name from /" + FILE + ", or x and z");
        else if (start == null) note = "Position unknown. Connect to a machine or a network that knows it";
        go(start == null ? new Spot(0, 0) : start);
    }

    private static int number(String text) throws ShellError {
        if (!text.matches("-?[0-9]{1,7}")) throw new ShellError(text + ": not a number");
        return Integer.parseInt(text);
    }

    private void go(Spot to) {
        x = to.x();
        z = to.z();
    }

    /** Where the computer is, or was when it last knew. */
    private Spot here() {
        Spot now = chart.here();
        if (now != null) return now;
        try {
            List<Mark> found = shell.kind(Computer.POSITION) == Volume.Kind.FILE ? read(shell.read(Computer.POSITION)) : List.of();
            return found.isEmpty() ? null : found.getFirst().spot();
        } catch (ShellError e) {
            return null;
        }
    }

    private List<Mark> marks() throws ShellError { return shell.kind(FILE) == Volume.Kind.FILE ? read(shell.read(FILE)) : List.of(); }

    /** Lines with a name, x and z. Others are left out. */
    private static List<Mark> read(String text) {
        List<Mark> found = new ArrayList<>();
        for (String line : text.lines().toList()) {
            String[] words = line.strip().split("\\s+");
            if (found.size() < MOST_MARKS && words.length == 3 && words[1].matches("-?[0-9]{1,7}") && words[2].matches("-?[0-9]{1,7}")) found.add(new Mark(words[0], Integer.parseInt(words[1]), Integer.parseInt(words[2])));
        }
        return found;
    }

    private int blocks() { return Chart.STEPS.get(zoom); }

    @Override Picture picture() { return picture; }

    @Override
    List<String> draw(int columns, int rows) {
        this.columns = columns;
        this.rows = rows;
        shell.computer.spend(COST);
        // A wall of screens has larger squares instead of more of them
        int size = 1;
        while (columns * LETTER_WIDE / size * (rows * LETTER_HIGH / size) > Picture.LARGEST) size++;
        int wide = letters ? columns : columns * LETTER_WIDE / size, high = letters ? rows : rows * LETTER_HIGH / size;
        // Letters stand for the same land in both directions only if each is two squares high
        View view = letters ? new View(x, z, blocks() * LETTER_WIDE, wide, 2 * high, layer) : new View(x, z, blocks(), wide, high, layer);
        Chart.Sheet sheet = chart.look(view);
        if (!sheet.done()) soon();
        sites = sheet.marks();
        char[][] text = new char[rows][columns];
        for (char[] row : text) Arrays.fill(row, ' ');
        byte[] cells = sheet.cells().clone();
        if (letters) for (int i = 0; i < rows; i++) for (int j = 0; j < columns; j++) text[i][j] = letter(cells[2 * i * wide + j]);

        double acrossLetter = (double) view.wide() / columns, downLetter = (double) view.high() / rows;
        List<Mark> all = new ArrayList<>(own);
        all.addAll(sites);
        for (Mark mark : all) {
            int column = view.column(mark.x()), row = view.row(mark.z());
            if (column < 0 || row < 0 || column >= view.wide() || row >= view.high()) continue;
            square(cells, view, column, row, DOT, Ground.MARK);
            label(text, (int) (column / acrossLetter), (int) (row / downLetter), view.step() >= WIDE && sites.contains(mark) ? mark.name().substring(mark.name().lastIndexOf(' ') + 1) : mark.name());
        }
        Spot here = here();
        if (here != null) {
            int column = view.column(here.x()), row = view.row(here.z());
            square(cells, view, column, row, DOT, Ground.HERE);
            if (letters && column >= 0 && row >= 0 && column < view.wide() && row < view.high()) text[row / 2][column] = '@';
        }
        cross(cells, view);

        String scale = view.wide() * (long) view.step() + " m across";
        line(text[0], sheet.area().isEmpty() ? "Survey" : sheet.area(), scale);
        line(text[rows - 1], note.isEmpty() ? String.format(Locale.ROOT, "x %d  z %d  height %d", x, z, sheet.height()) : note, "? keys");
        if (!letters) {
            shade(cells, view, text, acrossLetter, downLetter);
            picture = new Picture(view.wide(), view.high(), cells);
        }
        return Arrays.stream(text).map(String::new).toList();
    }

    /** A letter for a square, for screens that only get letters. */
    private static char letter(byte cell) {
        return switch (Picture.ground(cell)) {
            case WATER -> '~';
            case BUILT -> '#';
            case FOREST -> '"';
            case SNOW, PEAKS -> '^';
            case BORDER -> '+';
            case NOTHING -> ' ';
            default -> (cell & 15) < Picture.EVEN - 2 ? ':' : '.';
        };
    }

    /** A small square with a dark edge. */
    private static void square(byte[] cells, View view, int column, int row, int size, Ground ground) {
        for (int i = -size; i <= size; i++) for (int j = -size; j <= size; j++)
            put(cells, view, column + i, row + j, Math.max(Math.abs(i), Math.abs(j)) == size ? Picture.cell(Ground.NOTHING, 0) : Picture.cell(ground, Picture.EVEN));
    }

    private static void put(byte[] cells, View view, int column, int row, byte cell) { if (column >= 0 && row >= 0 && column < view.wide() && row < view.high()) cells[row * view.wide() + column] = cell; }

    /** Shows what is in the middle without hiding it. */
    private static void cross(byte[] cells, View view) {
        for (int i = 3; i <= 6; i++) for (int side = -1; side <= 1; side += 2) {
            put(cells, view, view.wide() / 2 + side * i, view.high() / 2, Picture.cell(Ground.SNOW, 15));
            put(cells, view, view.wide() / 2, view.high() / 2 + side * i, Picture.cell(Ground.SNOW, 15));
        }
    }

    /** Writes a name beside its mark, unless another one is there. */
    private static void label(char[][] text, int column, int row, String name) {
        int at = column + 2 + name.length() <= text[0].length ? column + 2 : column - 1 - name.length();
        if (at < 0 || row < 1 || row >= text.length - 1) return;
        for (int i = Math.max(0, at - 1); i < Math.min(text[0].length, at + name.length() + 1); i++) if (Character.isLetterOrDigit(text[row][i])) return;
        for (int i = 0; i < name.length(); i++) text[row][at + i] = name.charAt(i);
    }

    private static void line(char[] row, String left, String right) {
        Arrays.fill(row, ' ');
        String all = fit(left, Math.max(0, row.length - right.length() - 1)) + " " + right;
        for (int i = 0; i < Math.min(row.length, all.length()); i++) row[i] = all.charAt(i);
    }

    /** Darkens what is behind letters, and the lines at the top and the bottom. */
    private static void shade(byte[] cells, View view, char[][] text, double acrossLetter, double downLetter) {
        for (int i = 0; i < view.high(); i++) {
            int row = Math.min((int) (i / downLetter), text.length - 1);
            boolean edge = row == 0 || row == text.length - 1;
            for (int j = 0; j < view.wide(); j++) if (edge || text[row][Math.min((int) (j / acrossLetter), text[0].length - 1)] != ' ') cells[i * view.wide() + j] = Picture.cell(Ground.NOTHING, 4);
        }
    }

    @Override
    void key(String key) throws ShellError {
        note = "";
        if (key.startsWith("click ")) {
            String[] words = key.split(" ");
            if (words.length == 3 && words[1].matches("[0-9]{1,3}") && words[2].matches("[0-9]{1,3}")) {
                x += (Integer.parseInt(words[1]) - columns / 2) * LETTER_WIDE * blocks();
                z += (Integer.parseInt(words[2]) - rows / 2) * LETTER_HIGH * blocks();
            }
            return;
        }
        int across = Math.max(1, columns / 8) * LETTER_WIDE * blocks(), down = Math.max(1, rows / 6) * LETTER_HIGH * blocks();
        switch (key) {
            case "q", "escape" -> done = true;
            case "left", "a" -> x -= across;
            case "right", "d" -> x += across;
            case "up", "w" -> z -= down;
            case "down", "s" -> z += down;
            case "+", "=", "pageup", "wheelup" -> zoom = Math.max(zoom - 1, 0);
            case "-", "_", "pagedown", "wheeldown" -> zoom = Math.min(zoom + 1, Chart.STEPS.size() - 1);
            case "l" -> {
                layer = layer == Layer.LAND ? Layer.HEIGHTS : Layer.LAND;
                note = layer == Layer.LAND ? "Layer: land" : "Layer: heights";
            }
            case "h", "home" -> {
                Spot here = here();
                if (here == null) note = "Position unknown";
                else go(here);
            }
            case "n", "tab" -> next();
            case "m" -> mark();
            case "delete", "backspace" -> unmark();
            case "?" -> note = KEYS;
            default -> {}
        }
        x = Math.clamp(x, -9_999_999, 9_999_999);
        z = Math.clamp(z, -9_999_999, 9_999_999);
    }

    /** Goes from one site on the map to the next, the closest first. */
    private void next() {
        List<Mark> all = new ArrayList<>(sites);
        all.addAll(own);
        Spot from = here() == null ? new Spot(x, z) : here();
        all.sort(Comparator.comparingDouble((Mark mark) -> mark.spot().far(from)).thenComparing(Mark::name));
        if (all.isEmpty()) {
            note = "No site on this part of the map";
            return;
        }
        last = all.get((all.indexOf(last) + 1) % all.size());
        go(last.spot());
        note = last.name() + String.format(Locale.ROOT, "  x %d  z %d  %.0f m away", x, z, last.spot().far(from));
    }

    private void mark() throws ShellError {
        try {
            int number = 1;
            while (taken("mark" + number)) number++;
            List<Mark> now = new ArrayList<>(own);
            now.add(new Mark("mark" + number, x, z));
            save(now);
            note = "mark" + number + " is in /" + FILE + ". Change its name there";
        } catch (ShellError e) {
            note = e.getMessage();
        }
    }

    private boolean taken(String name) { return own.stream().anyMatch(mark -> mark.name().equals(name)); }

    /** Takes away the own mark that is closest to the middle. */
    private void unmark() {
        Spot middle = new Spot(x, z);
        Mark close = own.stream().min(Comparator.comparingDouble(mark -> mark.spot().far(middle))).filter(mark -> mark.spot().far(middle) < LETTER_HIGH * blocks()).orElse(null);
        if (close == null) {
            note = "None of your marks is in the middle";
            return;
        }
        try {
            save(own.stream().filter(mark -> mark != close).toList());
            note = close.name() + " is gone";
        } catch (ShellError e) {
            note = e.getMessage();
        }
    }

    private void save(List<Mark> marks) throws ShellError {
        StringBuilder text = new StringBuilder();
        for (Mark mark : marks) text.append(mark.name()).append(' ').append(mark.x()).append(' ').append(mark.z()).append('\n');
        shell.write(FILE, text.toString());
        own = marks;
    }
}
