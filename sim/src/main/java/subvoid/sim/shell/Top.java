package subvoid.sim.shell;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Shows what runs and how busy it keeps the computer. */
final class Top extends App {
    private int selected, top;
    private List<Shell> shown = List.of();
    private String note = "";

    Top(Shell shell) throws ShellError { super(shell); }

    @Override
    List<String> draw(int columns, int rows) {
        Computer computer = shell.computer;
        shown = computer.shells().stream().sorted(Comparator.comparingInt((Shell s) -> s.id)).toList();
        selected = Math.clamp(selected, 0, shown.size() - 1);
        double load = shown.stream().mapToDouble(Shell::load).sum();
        List<String> all = new ArrayList<>();
        all.add("processor " + bar(load, 22) + String.format(Locale.ROOT, " %3.0f%%", Math.min(load, 1) * 100));
        all.add("memory    " + bar((double) computer.held() / computer.memory, 22) + " " + computer.held() + " of " + computer.memory);
        all.add("up " + Commands.duration(computer.uptime()) + "   " + shown.size() + " running");
        all.add("");
        all.add("  " + Commands.TITLES);
        int room = Math.max(rows - all.size() - 1, 1);
        top = scroll(top, selected, room);
        for (int i = top; i < shown.size() && i < top + room; i++) all.add((i == selected ? "> " : "  ") + Commands.line(shown.get(i)));
        while (all.size() < rows - 1) all.add("");
        all.add(note.isEmpty() ? "k stops one   q leaves" : note);
        return all;
    }

    @Override
    void key(String key) {
        note = "";
        switch (key) {
            case "q", "escape" -> done = true;
            case "k", "delete" -> {
                if (selected >= shown.size()) return;
                try {
                    shell.kill(shown.get(selected));
                } catch (ShellError e) {
                    note = e.getMessage();
                }
            }
            default -> selected = move(key, selected, shown.size(), 10);
        }
    }
}
