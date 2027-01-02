package subvoid.sim.shell;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Letters between people, and files that a computer shares with everyone. */
final class Post {
    /** The folder that everyone can read over the network, and the one for letters in the home of each user. */
    static final String SHARE = "share", BOX = "mail";
    private static final int MOST = 999;

    private Post() {}

    /** Puts a letter into the box of a user. */
    static void deliver(Computer computer, String user, String from, String when, String text) throws ShellError {
        if (computer.accounts.secret(user) == null) throw new ShellError(user + ": no such user");
        String box = computer.accounts.user(user).home() + "/" + BOX;
        if (computer.kind(box) == null) computer.makeFolder(box);
        int number = computer.list(box).stream().filter(name -> name.matches("[0-9]{1,3}")).mapToInt(Integer::parseInt).max().orElse(0) + 1;
        if (number > MOST) throw new ShellError("the mailbox is full");
        computer.write(box + "/" + String.format("%03d", number), "From: " + from + "\n" + when + "\n\n" + text);
        computer.log.add("mail for " + user + " from " + from);
    }

    /** Throws the oldest letters of a user away, and numbers the others from 1. */
    static void tidy(Computer computer, String user, int most) throws ShellError {
        if (computer.accounts.secret(user) == null) return;
        String box = computer.accounts.user(user).home() + "/" + BOX;
        if (computer.kind(box) != Volume.Kind.FOLDER) return;
        List<String> letters = computer.list(box).stream().filter(name -> name.matches("[0-9]{3}")).sorted().toList();
        int gone = letters.size() - most;
        if (gone <= 0) return;
        for (int i = 0; i < letters.size(); i++) {
            if (i >= gone) computer.write(box + "/" + String.format("%03d", i - gone + 1), computer.read(box + "/" + letters.get(i)));
            if (i >= most) computer.remove(box + "/" + letters.get(i));
        }
    }

    /** All that a computer shares, by the path in that folder. */
    static Map<String, String> shared(Computer computer) {
        Map<String, String> found = new TreeMap<>();
        Deque<String> open = new ArrayDeque<>();
        if (computer.kind(SHARE) == Volume.Kind.FOLDER) open.add(SHARE);
        while (!open.isEmpty()) {
            String folder = open.poll();
            for (String name : computer.list(folder)) {
                String path = folder + "/" + name;
                if (computer.kind(path) == Volume.Kind.FOLDER) open.add(path);
                else {
                    try {
                        found.put(path.substring(SHARE.length() + 1), computer.read(path));
                    } catch (ShellError e) {
                        // Nobody gets a damaged file
                    }
                }
            }
        }
        return found;
    }

    /** The answer to someone who asks for a file, or for a list. */
    static String share(Map<String, String> files, String wanted) throws ShellError {
        String path = wanted.strip().replaceFirst("^/?(share/)?", "");
        if (path.isEmpty()) {
            StringBuilder out = new StringBuilder("list ");
            files.forEach((name, text) -> out.append(String.format("%6d  %s\n", text.length(), name)));
            return out.append(files.isEmpty() ? "It shares nothing\n" : "").toString();
        }
        String text = files.get(path);
        if (text == null) throw new ShellError(path + ": no such file");
        if (text.length() > Visit.MAX_FILE) throw new ShellError(path + ": too long to send");
        return "file " + path.substring(path.lastIndexOf('/') + 1) + "\n" + text;
    }
}
