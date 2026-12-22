package subvoid.sim.shell;

/** A mistake in a command, with the message the terminal shows. */
public final class ShellError extends Exception {
    private static final long serialVersionUID = 1;

    public ShellError(String message) { super(message); }
}
