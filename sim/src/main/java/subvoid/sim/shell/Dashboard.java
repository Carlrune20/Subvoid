package subvoid.sim.shell;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Shows how every machine is doing. Lines of {@code /etc/dashboard} choose machines, and give each a title, a lowest and highest value, and a unit. */
final class Dashboard extends App {
    static final String FILE = "etc/dashboard";
    private static final int NARROWEST = 50;

    private record Gauge(String device, String title, double low, double high, String unit) {}

    /** Null to show every machine. */
    private final List<Gauge> chosen;
    /** The highest value so far of machines that nobody gave a range. */
    private final Map<String, Double> highest = new HashMap<>();
    private List<Gauge> shown = List.of();
    private int selected, top, across = 1;
    private String note = "";

    Dashboard(Shell shell, String text) throws ShellError {
        super(shell);
        List<Gauge> gauges = new ArrayList<>();
        for (String line : text.lines().toList()) {
            if (line.isBlank() || line.startsWith("#")) continue;
            String[] parts = line.split("\\|", -1);
            for (int i = 0; i < parts.length; i++) parts[i] = parts[i].strip();
            String device = parts[0].replaceFirst("^/?dev/", "");
            gauges.add(new Gauge(device, parts.length > 1 && !parts[1].isEmpty() ? parts[1] : device, number(parts, 2, 0), number(parts, 3, Double.NaN), parts.length > 4 ? parts[4] : ""));
        }
        chosen = gauges.isEmpty() ? null : gauges;
    }

    private static double number(String[] parts, int at, double otherwise) {
        try {
            return at < parts.length ? Double.parseDouble(parts[at]) : otherwise;
        } catch (NumberFormatException e) {
            return otherwise;
        }
    }

    /** What a machine last said, or null if it is silent. */
    private String value(String device) {
        try {
            return shell.kind(Computer.DEV + "/" + device) == null ? null : shell.computer.devices().read(device).strip();
        } catch (ShellError e) {
            return null;
        }
    }

    @Override
    List<String> draw(int columns, int rows) {
        shown = chosen != null ? chosen : shell.computer.devices().machines().stream().map(name -> new Gauge(name, name, 0, Double.NaN, "")).toList();
        selected = Math.clamp(selected, 0, Math.max(shown.size() - 1, 0));
        across = Math.max(1, columns / NARROWEST);
        String name = shell.computer.address();
        List<String> all = new ArrayList<>(List.of(fit(name, columns - shell.computer.clock().length()) + shell.computer.clock(), ""));
        if (shown.isEmpty()) all.add("No machine is on the network");
        // A wall with room to spare is easier to read with a gap after each row.
        boolean airy = 2 * Math.ceilDiv(shown.size(), across) <= rows - 4;
        int room = Math.max(rows - 4, 1), wide = columns / across;
        top = scroll(top, selected / across, room);
        for (int row = top; row < top + room && row * across < shown.size(); row++) {
            StringBuilder line = new StringBuilder();
            for (int i = row * across; i < Math.min((row + 1) * across, shown.size()); i++) line.append(fit((i == selected ? "> " : "  ") + gauge(shown.get(i), wide - 3), wide));
            all.add(line.toString());
            if (airy) all.add("");
        }
        while (all.size() < rows - 1) all.add("");
        all.add(note.isEmpty() ? "Enter switches one on or off   q leaves" : note);
        return all;
    }

    private String gauge(Gauge gauge, int wide) {
        String value = value(gauge.device), title = fit(gauge.title, Math.min(18, wide / 2)) + " ";
        if (value == null) return title + "silent";
        String first = value.split(" ")[0];
        double number;
        try {
            number = Double.parseDouble(first);
        } catch (NumberFormatException e) {
            return title + value;
        }
        boolean plain = Double.isNaN(gauge.high);
        if (plain) highest.merge(gauge.device, Math.abs(number), Math::max);
        double high = plain ? highest.get(gauge.device) : gauge.high;
        if (plain && high <= 1) return title + (number == 0 ? "[  ] off" : "[##] on");
        String end = " " + first + (gauge.unit.isEmpty() ? "" : " " + gauge.unit);
        double range = high - gauge.low;
        return title + bar(range == 0 ? 0 : (number - gauge.low) / range, Math.max(wide - title.length() - Math.max(end.length(), 10), 4)) + end;
    }

    @Override
    void key(String key) throws ShellError {
        note = "";
        switch (key) {
            case "q", "escape" -> done = true;
            case "enter", " " -> {
                if (selected >= shown.size()) return;
                String device = shown.get(selected).device, value = value(device);
                if (!"0".equals(value) && !"1".equals(value)) return;
                try {
                    shell.write(Computer.DEV + "/" + device, value.equals("0") ? "1" : "0");
                } catch (ShellError e) {
                    note = e.getMessage();
                }
            }
            case "left" -> selected = Math.max(selected - 1, 0);
            case "right" -> selected = Math.min(selected + 1, Math.max(shown.size() - 1, 0));
            case "up", "down" -> {
                int to = selected + (key.equals("up") ? -across : across);
                if (to >= 0 && to < shown.size()) selected = to;
            }
            default -> selected = move(key, selected, shown.size(), 10);
        }
    }
}
