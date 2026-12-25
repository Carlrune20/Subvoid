package subvoid.sim.shell;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Shows a long text one screen at a time. */
final class Less extends App {
    private final String title, text;
    private List<String> lines = List.of();
    private int wide, page, top;
    /** What is being typed to look for, or null. */
    private String typing;
    private String wanted = "", note = "";

    Less(Shell shell, String title, String text) throws ShellError {
        super(shell);
        this.title = title;
        this.text = Ink.plain(text);
    }

    @Override
    List<String> draw(int columns, int rows) {
        if (columns != wide) {
            wide = columns;
            lines = new ArrayList<>();
            for (String line : text.lines().toList()) {
                String clean = line.replace('\t', ' ');
                for (int at = 0; at == 0 || at < clean.length(); at += columns) lines.add(clean.substring(at, Math.min(at + columns, clean.length())));
            }
        }
        page = Math.max(rows - 1, 1);
        top = Math.clamp(top, 0, Math.max(0, lines.size() - page));
        List<String> all = new ArrayList<>(lines.subList(top, Math.min(top + page, lines.size())));
        while (all.size() < page) all.add("");
        int seen = lines.isEmpty() ? 100 : Math.min(top + page, lines.size()) * 100 / lines.size();
        all.add(typing != null ? "/" + typing + "_" : note.isEmpty() ? title + "  " + seen + "%   / finds   q leaves" : note);
        return all;
    }

    @Override
    void key(String key) {
        note = "";
        if (typing != null) {
            switch (key) {
                case "enter" -> {
                    wanted = typing.toLowerCase(Locale.ROOT);
                    typing = null;
                    find();
                }
                case "escape" -> typing = null;
                case "backspace" -> typing = typing.isEmpty() ? null : typing.substring(0, typing.length() - 1);
                default -> { if (key.length() == 1) typing += key; }
            }
            return;
        }
        switch (key) {
            case "q", "escape" -> done = true;
            case "up" -> top--;
            case "down", "enter" -> top++;
            case "pageup", "b" -> top -= page;
            case "pagedown", " " -> top += page;
            case "home" -> top = 0;
            case "end" -> top = lines.size();
            case "/" -> typing = "";
            case "n" -> find();
            default -> {}
        }
        top = Math.max(top, 0);
    }

    private void find() {
        if (wanted.isEmpty()) return;
        for (int i = 1; i <= lines.size(); i++) {
            int at = (top + i) % lines.size();
            if (!lines.get(at).toLowerCase(Locale.ROOT).contains(wanted)) continue;
            top = at;
            return;
        }
        note = "not found";
    }
}
