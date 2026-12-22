package subvoid.sim.shell;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import subvoid.sim.hardware.Chip;

/** Puts scripts on microcontrollers. At a keyboard it takes the whole screen, with a list of scripts to choose from. */
final class Flasher extends App {
    /** Letters it writes each tick. */
    private static final int SPEED = 128;
    private static final int MAX_SCRIPTS = 100, HEAD = 5;
    private static final String KEYS = "Enter flash  l)ock  c)opy  e)rase  Tab next  q)uit";

    private List<String> scripts = List.of();
    private int selected, top, page = 10;
    /** Which of the programmers it works with. */
    private String name = "";
    private String note = "";

    private Flasher(Shell shell) throws ShellError { super(shell); }

    static void run(Shell shell, List<String> args, Shell.Io io) throws ShellError {
        Map<String, Programmer> all = shell.computer.devices().programmers();
        boolean lock = args.contains("-l"), erase = args.contains("-e");
        List<String> names = args.stream().filter(arg -> !arg.equals("-l") && !arg.equals("-e")).toList();
        if (all.isEmpty()) throw new ShellError("no programmer. Put one next to the computer, or use a tablet");
        if (args.isEmpty() && shell.screen(io)) {
            shell.push(new Flasher(shell));
            return;
        }
        if (args.isEmpty()) {
            for (var entry : all.entrySet()) shell.out(io, String.format(Locale.ROOT, "%-8s %s\n", entry.getKey(), describe(entry.getValue())));
            return;
        }
        int files = erase ? 0 : 1;
        if (names.size() < files || names.size() > files + 1) throw new ShellError("use flash script.sh /dev/prog0, with -l to lock it, or flash -e /dev/prog0 to erase it");
        String prog = names.size() == files ? first(all) : names.getLast().replaceFirst("^/dev/", "");
        if (!all.containsKey(prog)) throw new ShellError(names.getLast() + ": no such programmer");
        Programmer programmer = all.get(prog);
        if (erase) {
            chip(programmer);
            programmer.flash(Firmware.BLANK);
            shell.out(io, "Erased " + prog + "\n");
            return;
        }
        String text = shell.read(shell.resolve(names.getFirst()));
        write(programmer, text, lock);
        shell.pause(text.length() / SPEED);
        shell.out(io, text.length() + " letters on the " + programmer.chip().title() + " in " + prog + (lock ? ", locked" : "") + "\n");
    }

    /** The first with a chip in it. */
    private static String first(Map<String, Programmer> all) {
        return all.entrySet().stream().filter(e -> e.getValue().chip() != null).map(Map.Entry::getKey).findFirst().orElse(all.keySet().iterator().next());
    }

    private static Chip chip(Programmer programmer) throws ShellError {
        if (programmer.chip() == null) throw new ShellError("there is no microcontroller in it");
        return programmer.chip();
    }

    private static String describe(Programmer programmer) {
        Chip chip = programmer.chip();
        if (chip == null) return "empty";
        Firmware firmware = programmer.firmware();
        return chip.title() + ", " + (firmware.blank() ? "blank" : firmware.letters() + " of " + chip.firmware + " letters" + (firmware.locked() ? ", locked" : ""));
    }

    static String read(Programmer programmer) throws ShellError {
        chip(programmer);
        if (programmer.firmware().locked()) throw new ShellError("the firmware is locked");
        return programmer.firmware().script();
    }

    /** Replaces everything on the chip. A script that cannot run stays off it. */
    static void write(Programmer programmer, String script, boolean lock) throws ShellError {
        Chip chip = chip(programmer);
        if (script.length() > chip.firmware) throw new ShellError(script.length() + " letters, but the " + chip.title() + " holds " + chip.firmware);
        if (lock && !chip.locks()) throw new ShellError("only a military chip can be locked");
        String mistake = Computer.mistake(script);
        if (mistake != null) throw new ShellError(mistake);
        programmer.flash(Firmware.of(script, lock));
    }

    // On the whole screen.

    /** Scripts in the user's own folder and on disks. */
    private void look() {
        List<String> found = new ArrayList<>();
        look(shell.home(), found);
        look(Computer.MEDIA, found);
        scripts = found;
        selected = Math.clamp(selected, 0, Math.max(found.size() - 1, 0));
        Map<String, Programmer> all = shell.computer.devices().programmers();
        if (!all.containsKey(name)) name = all.isEmpty() ? "" : first(all);
    }

    private void look(String folder, List<String> found) {
        if (shell.kind(folder) != Volume.Kind.FOLDER) return;
        for (String name : shell.list(folder)) {
            String path = folder.isEmpty() ? name : folder + "/" + name;
            // Without a home of its own it starts at the top, where the system is too.
            if (name.startsWith(".") || folder.isEmpty() && !name.equals("home") && shell.kind(path) == Volume.Kind.FOLDER || found.size() >= MAX_SCRIPTS) continue;
            if (shell.kind(path) == Volume.Kind.FOLDER) {
                if (!name.equals("bin") && !name.equals("boot")) look(path, found);
            } else found.add(path);
        }
    }

    private Programmer programmer() throws ShellError {
        Programmer programmer = shell.computer.devices().programmers().get(name);
        if (programmer == null) throw new ShellError("no microcontroller is connected");
        return programmer;
    }

    @Override
    List<String> draw(int columns, int rows) {
        look();
        page = Math.max(rows - HEAD, 1);
        Programmer programmer = shell.computer.devices().programmers().get(name);
        List<String> all = new ArrayList<>(List.of("FLASH A MICROCONTROLLER", programmer == null ? "Nothing is connected" : name + "  " + describe(programmer), "-".repeat(columns)));
        if (scripts.isEmpty()) all.add(" No scripts in /" + shell.home() + ". Write one with nano");
        top = scroll(top, selected, page);
        for (int i = top; i < top + page - (scripts.isEmpty() ? 1 : 0); i++) {
            if (i >= scripts.size()) {
                all.add("");
                continue;
            }
            String path = scripts.get(i), size = " " + size(path) + " ";
            all.add((i == selected ? "> " : "  ") + fit("/" + path, columns - 2 - size.length()) + size);
        }
        all.add(note);
        all.add(KEYS);
        return all;
    }

    private String size(String path) {
        try {
            return String.valueOf(shell.size(path));
        } catch (ShellError e) {
            return "?";
        }
    }

    @Override
    void key(String key) {
        note = "";
        try {
            switch (key) {
                case "q", "escape" -> done = true;
                case "enter", "l" -> {
                    if (scripts.isEmpty()) return;
                    String text = shell.read(scripts.get(selected));
                    write(programmer(), text, key.equals("l"));
                    shell.pause(text.length() / SPEED);
                    note = text.length() + " letters written" + (key.equals("l") ? " and locked" : "");
                }
                case "c" -> {
                    String text = read(programmer()), home = shell.home().isEmpty() ? "" : shell.home() + "/";
                    if (text.isEmpty()) throw new ShellError("it is blank");
                    int number = 1;
                    while (shell.kind(home + "chip" + number + ".sh") != null) number++;
                    shell.write(home + "chip" + number + ".sh", text);
                    note = "copied to /" + home + "chip" + number + ".sh";
                }
                case "e" -> {
                    chip(programmer());
                    programmer().flash(Firmware.BLANK);
                    note = "erased";
                }
                case "tab" -> {
                    List<String> all = List.copyOf(shell.computer.devices().programmers().keySet());
                    if (!all.isEmpty()) name = all.get((all.indexOf(name) + 1) % all.size());
                }
                default -> selected = move(key, selected, scripts.size(), page);
            }
        } catch (ShellError e) {
            note = e.getMessage();
        }
    }
}
