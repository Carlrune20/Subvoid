package subvoid.sim.shell;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/**
 * How a line could go on.
 *
 * @param text the line, with as much of its last word as is certain
 * @param choices names that fit, if there are several
 */
record Completion(String text, List<String> choices) {
    static Completion of(Shell shell, String text) {
        int start = text.length();
        while (start > 0 && " |;&<>(=\"'".indexOf(text.charAt(start - 1)) < 0) start--;
        String word = text.substring(start), before = text.substring(0, start).stripTrailing();
        int slash = word.lastIndexOf('/') + 1;
        boolean command = slash == 0 && (before.isEmpty() || "|;&(".indexOf(before.charAt(before.length() - 1)) >= 0);
        TreeSet<String> names = new TreeSet<>();
        if (command) names.addAll(shell.commands().names());
        else {
            String folder = shell.resolve(slash == 0 ? "." : word.substring(0, slash));
            if (shell.kind(folder) == Volume.Kind.FOLDER) for (String name : shell.list(folder))
                if (!name.startsWith(".") || word.startsWith(".", slash)) names.add(name + (shell.kind(folder.isEmpty() ? name : folder + "/" + name) == Volume.Kind.FOLDER ? "/" : ""));
        }
        String typed = word.substring(slash);
        List<String> fitting = new ArrayList<>(names.stream().filter(name -> name.startsWith(typed)).toList());
        if (fitting.isEmpty()) return new Completion(text, List.of());
        String common = fitting.getFirst();
        for (String name : fitting) while (!name.startsWith(common)) common = common.substring(0, common.length() - 1);
        boolean one = fitting.size() == 1;
        String line = text.substring(0, start + slash) + common + (one && !common.endsWith("/") ? " " : "");
        return new Completion(line, one ? List.of() : fitting);
    }
}
