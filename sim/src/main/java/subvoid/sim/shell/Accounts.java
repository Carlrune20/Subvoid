package subvoid.sim.shell;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/** Who may use a computer. The owner has a password file, and everyone else a line in {@code /etc/users}: a name, admin or guest, and a scrambled password. */
final class Accounts {
    private final Computer computer;

    Accounts(Computer computer) { this.computer = computer; }

    /** Lines of the file. One that is damaged keeps its user out. */
    List<String[]> all() {
        List<String[]> all = new ArrayList<>();
        lines(text(Lodestar.USERS)).forEach(all::add);
        return all;
    }

    static Stream<String[]> lines(String users) { return users.lines().map(line -> line.strip().split("\\s+")).filter(line -> line.length >= 2 && line[0].matches(Disk.NAME)); }

    private String text(String path) {
        if (computer.simple() || computer.kind(path) != Volume.Kind.FILE) return "";
        try {
            return computer.read(path);
        } catch (ShellError e) {
            return "";
        }
    }

    /** Whether someone has to say who they are. */
    boolean several() { return !all().isEmpty(); }

    /** What is saved of a password, nothing if there is none, or null if there is no such user. */
    String secret(String name) {
        if (name.equals(User.OWNER.name())) return text(Lodestar.PASSWORD).strip();
        return all().stream().filter(line -> line[0].equals(name)).map(line -> line.length > 2 ? line[2] : "").findFirst().orElse(null);
    }

    /** The user, if the password is right, or null. */
    User check(String name, String password) {
        String secret = secret(name);
        return secret == null || !secret.isEmpty() && !secret.equals(Lodestar.scramble(password)) ? null : user(name);
    }

    /** The same with a password that was scrambled already, as it goes over the network. */
    User allow(String name, String scrambled) { return scrambled.equals(secret(name)) || "".equals(secret(name)) ? user(name) : null; }

    User user(String name) { return name.equals(User.OWNER.name()) ? User.OWNER : new User(name, all().stream().anyMatch(line -> line[0].equals(name) && line[1].equals("admin"))); }

    /** Saves a password. */
    void password(String name, String password) throws ShellError {
        String secret = password.isEmpty() ? "" : Lodestar.scramble(password);
        if (name.equals(User.OWNER.name())) {
            if (!secret.isEmpty()) computer.write(Lodestar.PASSWORD, secret + "\n");
            else if (computer.kind(Lodestar.PASSWORD) != null) computer.remove(Lodestar.PASSWORD);
            return;
        }
        List<String[]> all = all();
        if (all.stream().noneMatch(line -> line[0].equals(name))) throw new ShellError(name + ": no such user");
        all.replaceAll(line -> line[0].equals(name) ? new String[] {name, line[1], secret} : line);
        save(all);
    }

    void add(User user) throws ShellError {
        if (!user.name().matches(Disk.NAME)) throw new ShellError("use up to 24 letters, digits, - and _");
        if (secret(user.name()) != null) throw new ShellError(user.name() + ": already exists");
        List<String[]> all = all();
        all.add(new String[] {user.name(), user.admin() ? "admin" : "guest"});
        save(all);
        if (computer.kind(user.home()) == null) computer.makeFolder(user.home());
    }

    /** Forgets a user. Their files stay. */
    void remove(String name) throws ShellError {
        List<String[]> all = all();
        if (!all.removeIf(line -> line[0].equals(name))) throw new ShellError(name + ": no such user");
        save(all);
    }

    private void save(List<String[]> all) throws ShellError {
        StringBuilder text = new StringBuilder();
        all.forEach(line -> text.append(String.join(" ", line)).append('\n'));
        computer.write(Lodestar.USERS, text.toString());
    }
}
