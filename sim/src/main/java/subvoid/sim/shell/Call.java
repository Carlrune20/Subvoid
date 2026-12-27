package subvoid.sim.shell;

import subvoid.sim.shell.Shell.Io;

/** Asks another computer for one thing, and for a password if it wants one. */
final class Call extends Shell.Task {
    /** Takes the name and the text of a file that came back. */
    interface Receiver {
        void take(String name, String text) throws ShellError;
    }

    private final Shell shell;
    private final Io io;
    private final String user, name, request;
    private final Receiver receiver;
    private Stream stream;
    /** Scrambled, or - for none. */
    private String password = "-";

    /** @param user who they are there, or null for what anyone may do */
    Call(Shell shell, String user, String name, String request, Io io, Receiver receiver) {
        this.shell = shell;
        this.user = user;
        this.name = name;
        this.request = request;
        this.io = io;
        this.receiver = receiver;
    }

    @Override
    boolean step() throws ShellError {
        if (stream == null) {
            stream = shell.computer.wire.connect(name, user == null ? Stream.POST : Stream.TOPIC);
            if (user != null) stream.send("login " + user + " " + password);
            stream.send(request);
        }
        for (String message = stream.receive(); message != null; message = stream.receive()) {
            String[] parts = message.split(" ", 2);
            String text = parts.length < 2 ? "" : parts[1];
            switch (parts[0]) {
                case "password" -> {
                    end();
                    shell.print("Password: ");
                    shell.readLine(Io.SCREEN, true, typed -> password = Lodestar.scramble(typed));
                    return false;
                }
                case "error" -> throw new ShellError(name + ": " + text);
                case "list" -> {
                    shell.out(io, text);
                    return true;
                }
                case "out" -> shell.out(io, text);
                case "file" -> {
                    int end = text.indexOf('\n');
                    receiver.take(text.substring(0, end), text.substring(end + 1));
                    return true;
                }
                case "done" -> {
                    shell.status = (int) Sums.number(text);
                    return true;
                }
                default -> {}
            }
        }
        if (stream.over()) throw new ShellError(stream.unanswered() ? name + " does not answer" : "lost the connection to " + name);
        shell.rest();
        return false;
    }

    @Override
    void end() {
        if (stream != null) shell.computer.wire.disconnect(stream);
        stream = null;
    }
}
