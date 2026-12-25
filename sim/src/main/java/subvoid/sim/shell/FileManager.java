package subvoid.sim.shell;

import java.util.ArrayList;
import java.util.List;

/** Two folders next to each other, to look through disks and move files between them. */
final class FileManager extends App {
    private static final String KEYS = "Tab c)opy m)ove r)ename n)ew d)elete v)iew q)uit";

    private final class Pane {
        String folder;
        List<String> names = List.of();
        int selected, top;

        Pane(String folder) { this.folder = folder; }

        void look() {
            while (shell.kind(folder) != Volume.Kind.FOLDER) folder = parent(folder);
            names = new ArrayList<>();
            if (!folder.isEmpty()) names.add("..");
            for (String name : shell.list(folder)) if (!name.startsWith(".")) names.add(name);
            selected = Math.clamp(selected, 0, Math.max(names.size() - 1, 0));
        }

        /** What is selected, or null. */
        String name() { return selected < names.size() ? names.get(selected) : null; }

        String path() { return name().equals("..") ? parent(folder) : join(folder, name()); }

        List<String> draw(int wide, int high, boolean active) {
            List<String> all = new ArrayList<>(List.of(fit("/" + folder, wide), "-".repeat(wide)));
            top = scroll(top, selected, high);
            for (int i = top; i < top + high; i++) {
                String name = i < names.size() ? names.get(i) : "", size = "";
                if (!name.isEmpty()) {
                    String path = name.equals("..") ? parent(folder) : join(folder, name);
                    boolean inside = shell.kind(path) == Volume.Kind.FOLDER;
                    if (inside) name += "/";
                    else if (!path.startsWith(Computer.DEV + "/")) size = size(path);
                }
                all.add((i == selected && active && !names.isEmpty() ? ">" : " ") + fit(name, wide - 2 - size.length()) + size + " ");
            }
            return all;
        }
    }

    private final Pane[] panes;
    private int active, page = 10;
    /** What the bottom line asks, what was typed, and who gets the answer. */
    private String question, typed = "";
    private Answer answer;
    private String note = "";

    private interface Answer {
        void take(String text) throws ShellError;
    }

    FileManager(Shell shell, String left, String right) throws ShellError {
        super(shell);
        panes = new Pane[] {new Pane(left), new Pane(right)};
    }

    private static String parent(String path) { return path.contains("/") ? path.substring(0, path.lastIndexOf('/')) : ""; }

    private static String join(String folder, String name) { return folder.isEmpty() ? name : folder + "/" + name; }

    private String size(String path) {
        try {
            return " " + shell.size(path);
        } catch (ShellError e) {
            return " ?";
        }
    }

    @Override
    List<String> draw(int columns, int rows) {
        page = Math.max(rows - 4, 1);
        int wide = (columns - 1) / 2;
        for (Pane pane : panes) pane.look();
        List<String> left = panes[0].draw(wide, page, active == 0), right = panes[1].draw(columns - 1 - wide, page, active == 1), all = new ArrayList<>();
        for (int i = 0; i < left.size(); i++) all.add(left.get(i) + "|" + right.get(i));
        all.add(note);
        all.add(question != null ? question + typed + "_" : KEYS);
        return all;
    }

    private void ask(String question, String typed, Answer answer) {
        this.question = question;
        this.typed = typed;
        this.answer = answer;
    }

    @Override
    void key(String key) {
        note = "";
        try {
            if (question == null) press(key);
            else if (key.equals("escape") || key.equals("backspace") && typed.isEmpty()) question = null;
            else if (key.equals("backspace")) typed = typed.substring(0, Math.max(typed.length() - 1, 0));
            else if (key.equals("enter")) {
                question = null;
                answer.take(typed.strip());
            } else if (key.length() == 1) typed += key;
        } catch (ShellError e) {
            note = e.getMessage();
        }
    }

    private void press(String key) throws ShellError {
        Pane pane = panes[active], other = panes[1 - active];
        String name = pane.name();
        boolean real = name != null && !name.equals("..");
        switch (key) {
            case "q", "escape" -> done = true;
            case "tab", "left", "right" -> active = 1 - active;
            case "backspace" -> go(pane, "..");
            case "enter" -> {
                if (name == null) return;
                if (shell.kind(pane.path()) == Volume.Kind.FOLDER) go(pane, name);
                else if (pane.folder.equals(Computer.DEV)) shell.push(new Less(shell, name, shell.read(pane.path())));
                else shell.commands().edit(pane.path());
            }
            case "v" -> { if (real && shell.kind(pane.path()) == Volume.Kind.FILE) shell.push(new Less(shell, name, shell.read(pane.path()))); }
            case "c" -> { if (real) carry(pane.path(), other.folder, false); }
            case "m" -> { if (real) carry(pane.path(), other.folder, true); }
            case "d", "delete" -> { if (real) ask("Delete " + name + "? y/n ", "", text -> { if (text.startsWith("y")) shell.remove(pane.path()); }); }
            case "n" -> ask("New folder: ", "", text -> { if (!text.isEmpty()) shell.makeFolder(join(pane.folder, text)); });
            case "r" -> { if (real) ask("New name: ", name, text -> { if (!text.isEmpty() && !text.equals(name)) carry(pane.path(), join(pane.folder, text), true); }); }
            default -> pane.selected = move(key, pane.selected, pane.names.size(), page);
        }
    }

    private void go(Pane pane, String name) {
        String from = pane.folder;
        pane.folder = name.equals("..") ? parent(from) : join(from, name);
        pane.look();
        // On the way up, the folder it came from stays selected.
        pane.selected = name.equals("..") && !from.isEmpty() ? Math.max(pane.names.indexOf(from.substring(from.lastIndexOf('/') + 1)), 0) : 0;
    }

    private void carry(String from, String to, boolean move) throws ShellError {
        shell.commands().copy(List.of("/" + from, "/" + to), move, true);
        note = (move ? "moved to /" : "copied to /") + to;
    }
}
