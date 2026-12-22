package subvoid.sim.shell;

import java.util.Collection;

/** Something mounted at the top of a computer's file tree. Paths inside it have no leading slash. */
interface Volume {
    /** What a path is, or null if there is nothing there. The empty path is the volume itself. */
    enum Kind { FILE, FOLDER }

    Kind kind(String path);

    /** Names directly inside a folder, in order. */
    Collection<String> list(String folder);

    String read(String path) throws ShellError;

    void write(String path, String text) throws ShellError;

    void makeFolder(String path) throws ShellError;

    void remove(String path) throws ShellError;

    /** Ticks that moving this many letters takes. */
    default int delay(int letters) { return 0; }
}
