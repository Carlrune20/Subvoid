package subvoid.sim.shell;

import java.util.Collection;

/** Something mounted in a computer's file tree. Paths inside it have no leading slash. */
interface Volume {
    /** What a path is, or null if there is nothing there. The empty path is the volume itself. */
    enum Kind { FILE, FOLDER }

    Kind kind(String path);

    /** Names directly inside a folder, in order. */
    Collection<String> list(String folder);

    String read(String path) throws ShellError;

    /** What can still be read of a file on a scratched disk. */
    default String recover(String path) throws ShellError { return read(path); }

    /** Letters in a file. */
    default int size(String path) throws ShellError { return read(path).length(); }

    void write(String path, String text) throws ShellError;

    void makeFolder(String path) throws ShellError;

    void remove(String path) throws ShellError;

    /** Ticks that moving this many letters takes. */
    default int delay(int letters) { return 0; }

    /** Ticks that recovering this many letters takes. */
    default int patience(int letters) { return delay(letters); }
}
