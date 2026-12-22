package subvoid.sim.shell;

import java.util.Collection;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

/** Text files and folders with a size limit. */
class Files implements Volume {
    static final int NAME_COST = 16;
    private static final int MAX_PATH = 200;
    final int capacity;
    /** Text by path. Folders map to null. */
    private final TreeMap<String, String> entries = new TreeMap<>();
    /** Goes up with every change. */
    int changes;

    /** @param capacity most letters it holds, counting some for each name */
    Files(int capacity) { this.capacity = capacity; }

    Map<String, String> entries() { return entries; }

    int used() { return entries.entrySet().stream().mapToInt(e -> NAME_COST + (e.getValue() == null ? 0 : e.getValue().length())).sum(); }

    @Override
    public Kind kind(String path) {
        if (path.isEmpty()) return Kind.FOLDER;
        return !entries.containsKey(path) ? null : entries.get(path) == null ? Kind.FOLDER : Kind.FILE;
    }

    @Override
    public Collection<String> list(String folder) {
        String start = folder.isEmpty() ? "" : folder + "/";
        TreeSet<String> names = new TreeSet<>();
        for (String path : entries.tailMap(start, false).keySet()) {
            if (!path.startsWith(start)) break;
            if (path.indexOf('/', start.length()) < 0) names.add(path.substring(start.length()));
        }
        return names;
    }

    @Override
    public String read(String path) throws ShellError {
        Kind kind = kind(path);
        if (kind == null) throw new ShellError(path + ": no such file");
        if (kind == Kind.FOLDER) throw new ShellError(path + ": is a folder");
        return entries.get(path);
    }

    @Override
    public void write(String path, String text) throws ShellError {
        if (kind(path) == Kind.FOLDER) throw new ShellError(path + ": is a folder");
        put(path, text, text.length() - (kind(path) == null ? -NAME_COST : entries.get(path).length()));
    }

    @Override
    public void makeFolder(String path) throws ShellError {
        if (kind(path) != null) throw new ShellError(path + ": already exists");
        put(path, null, NAME_COST);
    }

    private void put(String path, String text, int growth) throws ShellError {
        int slash = path.lastIndexOf('/');
        if (slash >= 0 && kind(path.substring(0, slash)) != Kind.FOLDER) throw new ShellError(path.substring(0, slash) + ": no such folder");
        if (path.length() > MAX_PATH) throw new ShellError("name too long");
        if (growth > 0 && used() + growth > capacity) throw new ShellError("no space left");
        entries.put(path, text);
        changes++;
    }

    @Override
    public void remove(String path) throws ShellError {
        if (path.isEmpty() || kind(path) == null) throw new ShellError(path + ": no such file");
        entries.keySet().removeIf(p -> p.equals(path) || p.startsWith(path + "/"));
        changes++;
    }
}
