package subvoid.sim.shell;

/**
 * Someone who uses a computer.
 *
 * @param admin whether they can change everything, rather than only their own folder
 */
record User(String name, boolean admin) {
    /** Uses a computer without other people on it. */
    static final User OWNER = new User("admin", true);

    boolean owner() { return name.equals(OWNER.name); }

    /** The folder that belongs to them. */
    String home() { return owner() ? "home" : "home/" + name; }
}
