package subvoid.editor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import subvoid.api.BlockKey;
import subvoid.blueprint.Catalog;
import subvoid.blueprint.Site;
import subvoid.blueprint.SiteEditor;
import subvoid.blueprint.SiteFile;

/** Starts the window, or runs commands without one. */
public final class Main {
    private static final String USAGE = """
            subvoid-editor [site file]                 Open the editor window
            subvoid-editor <site file> -c <command>    Run a command and save. Repeat -c for more
            subvoid-editor <site file> -f <script>     Run a file of commands, one to a line, and save
            subvoid-editor --export <folder> <folder>  Export every site of the first folder to the second. More pairs can follow

            A new site file needs "new x y z" as its first command, with the size in blocks.""";

    private static final String ENDING = ".site.json";

    private Main() {}

    public static void main(String[] args) throws IOException {
        if (args.length >= 3 && args.length % 2 == 1 && args[0].equals("--export")) {
            for (int i = 1; i < args.length; i += 2) exportAll(Path.of(args[i]), Path.of(args[i + 1]));
            return;
        }
        Path file = null;
        List<String> lines = new ArrayList<>();
        boolean window = true;
        for (int i = 0; i < args.length; i++) {
            if ((args[i].equals("-c") || args[i].equals("-f")) && i + 1 < args.length) {
                window = false;
                if (args[i].equals("-c")) lines.add(args[++i]);
                else lines.addAll(Files.readAllLines(Path.of(args[++i])));
            } else if (args[i].startsWith("-") || file != null) {
                System.out.println(USAGE);
                System.exit(args[i].equals("--help") ? 0 : 2);
            } else file = Path.of(args[i]);
        }
        Assets assets = new Assets(Path.of(""));
        if (window) {
            new Window(assets, assets.catalog(), file).run();
            return;
        }
        if (file == null) {
            System.err.println("Name the site file first");
            System.exit(2);
        }
        System.exit(script(assets, assets.catalog(), file, lines) ? 0 : 1);
    }

    private static void exportAll(Path sites, Path target) throws IOException {
        Catalog catalog = new Assets(Path.of("")).catalog();
        List<Path> files;
        try (java.util.stream.Stream<Path> all = Files.list(sites)) {
            files = all.filter(file -> file.toString().endsWith(ENDING)).sorted().toList();
        }
        for (Path file : files) {
            String name = file.getFileName().toString();
            try {
                // Opening it gives older pieces the properties that blocks got since then
                Commands.export(new SiteEditor(SiteFile.read(file), catalog).site(), catalog, target.resolve(name.substring(0, name.length() - ENDING.length()) + ".nbt"));
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException(name + ": " + e.getMessage(), e);
            }
        }
    }

    /** Runs commands in order. Stops at the first mistake, and then saves nothing. Leaves the file alone if no command changed the site. */
    static boolean script(Assets assets, Catalog catalog, Path file, List<String> lines) throws IOException {
        SiteEditor editor = null;
        Commands commands = null;
        boolean fresh = false;
        int number = 0;
        for (String line : lines) {
            number++;
            if (line.isBlank() || line.strip().startsWith("#")) continue;
            try {
                if (editor == null) {
                    fresh = line.strip().startsWith("new ");
                    if (!fresh && !Files.exists(file)) throw new IllegalArgumentException(file + " does not exist. Start with: new x y z");
                    Site site = fresh ? new Site(size(line)) : SiteFile.read(file);
                    editor = new SiteEditor(site, catalog);
                    commands = new Commands(editor, assets);
                    if (fresh) continue;
                }
                System.out.println(commands.run(line));
            } catch (IllegalArgumentException | IOException e) {
                System.err.println("Line " + number + ", \"" + line.strip() + "\": " + e.getMessage());
                return false;
            }
        }
        if (editor != null && (fresh || editor.revision() > 0)) SiteFile.write(editor.site(), file);
        return true;
    }

    private static BlockKey size(String line) {
        Commands.Words words = new Commands.Words(line);
        words.word();
        try {
            return words.position();
        } catch (java.util.NoSuchElementException e) {
            throw new IllegalArgumentException("Usage: new x y z");
        }
    }
}
