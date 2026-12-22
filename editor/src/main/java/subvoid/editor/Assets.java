package subvoid.editor;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import subvoid.blueprint.Catalog;

/** Finds the block catalog, models and textures: in the repository if there is one, and otherwise packed inside the editor. */
final class Assets {
    private static final String CATALOG = "catalog/blocks.json";
    private final Path repository;

    /** @param start a folder in the repository, or anywhere else */
    Assets(Path start) {
        Path folder = start.toAbsolutePath();
        while (folder != null && !Files.exists(folder.resolve(CATALOG))) folder = folder.getParent();
        repository = folder;
    }

    Catalog catalog() throws IOException {
        try (InputStream in = repository == null ? packed(CATALOG) : Files.newInputStream(repository.resolve(CATALOG));
                Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            return new Catalog(reader);
        }
    }

    /**
     * Opens a model, texture or similar, or returns null if there is none.
     *
     * @param id name with an optional namespace, such as {@code subvoid:block/lamp}
     */
    InputStream open(String folder, String id, String ending) throws IOException {
        int colon = id.indexOf(':');
        String path = "assets/" + (colon < 0 ? "minecraft" : id.substring(0, colon)) + "/" + folder + "/" + id.substring(colon + 1) + ending;
        if (repository != null) {
            Path file = repository.resolve("mod/src/main/resources").resolve(path);
            if (Files.exists(file)) return Files.newInputStream(file);
        }
        return packed(path);
    }

    private static InputStream packed(String path) { return Assets.class.getClassLoader().getResourceAsStream(path); }
}
