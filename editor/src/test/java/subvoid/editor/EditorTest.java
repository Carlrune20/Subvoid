package subvoid.editor;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.imageio.ImageIO;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import subvoid.api.BlockKey;
import subvoid.api.Side;
import subvoid.blueprint.BlockRef;
import subvoid.blueprint.Catalog;
import subvoid.blueprint.Site;
import subvoid.blueprint.SiteCheck;
import subvoid.blueprint.SiteEditor;
import subvoid.blueprint.SiteFile;

class EditorTest {
    private static final Path ROOT = Path.of("..");
    private final Assets assets = new Assets(ROOT);
    @TempDir Path folder;

    private boolean run(Path file, String... lines) throws IOException { return Main.script(assets, assets.catalog(), file, List.of(lines)); }

    @Test
    void everyBlockHasAModelAndTextures() throws IOException {
        assertEquals(List.of(), List.copyOf(new BlockModels(assets, assets.catalog()).problems));
    }

    /** The packaged editor must find the same things without the repository. */
    @Test
    void packedAssetsAreComplete() throws IOException {
        Assets packed = new Assets(folder);
        assertEquals(List.of(), List.copyOf(new BlockModels(packed, packed.catalog()).problems));
    }

    @Test
    void scriptsSaveOnlyWhenEveryLineWorks() throws IOException {
        Path file = folder.resolve("a.site.json");
        assertFalse(run(file, "set 0 0 0 concrete"), "There is no file to change yet");
        assertTrue(run(file, "new 3 3 3", "# a note", "", "set 0 0 0 concrete"));
        assertFalse(run(file, "set 1 1 1 concrete", "set 1 1 1 no_such_block"));
        assertFalse(run(file, "set 1 1"));
        assertFalse(run(file, "dance"));
        assertTrue(run(file, "set 1 1 1 lamp[facing=east]", "undo"));
        Site site = SiteFile.read(file);
        assertEquals(BlockRef.parse("concrete"), site.get(new BlockKey(0, 0, 0)));
        assertNull(site.get(new BlockKey(1, 1, 1)));
    }

    @Test
    void testHallMatchesItsScript() throws IOException {
        Path file = folder.resolve("hall.site.json");
        assertTrue(Main.script(assets, assets.catalog(), file, Files.readAllLines(Path.of("src/test/resources/test-hall.txt"))));
        assertEquals(Files.readString(ROOT.resolve("sites/test-hall.site.json")), Files.readString(file), "The saved hall no longer matches its script");
        Site site = SiteFile.read(file);
        assertEquals("jammer", site.settings(new BlockKey(39, 3, 1)).get("target"));
        assertTrue(SiteCheck.check(site, assets.catalog()).stream().noneMatch(SiteCheck.Issue::error));
    }

    @Test
    void testRoomIsSoundAndLitWhereItShouldBe() throws IOException {
        Path file = folder.resolve("room.site.json");
        assertTrue(Main.script(assets, assets.catalog(), file, Files.readAllLines(Path.of("src/test/resources/test-room.txt"))));
        assertEquals(Files.readString(ROOT.resolve("sites/test-room.site.json")), Files.readString(file), "The saved room no longer matches its script");
        SiteEditor editor = new SiteEditor(SiteFile.read(file), assets.catalog());
        assertEquals("No problems found", new Commands(editor, assets).run("check"));
        Scene scene = new Scene(assets.catalog(), new BlockModels(assets, assets.catalog()));
        assertEquals(1, scene.update(editor.site(), 5).size());
        assertEquals(13, scene.light(new BlockKey(5, 3, 2)));
        assertEquals(0, scene.update(editor.site(), 5).size(), "Nothing changed, so nothing is built again");
        editor.set(new BlockKey(1, 1, 1), BlockRef.AIR);
        scene.update(editor.site(), 5);
        assertEquals(0, scene.light(new BlockKey(5, 3, 2)), "No generator, no light");
    }

    @Test
    void picturesShowTheSite() throws IOException {
        Path file = folder.resolve("p.site.json"), picture = folder.resolve("p.png");
        assertTrue(run(file, "new 4 4 4", "fill 0 0 0 3 3 3 concrete", "picture " + picture + " size 200 100"));
        BufferedImage image = ImageIO.read(picture.toFile());
        assertEquals(200, image.getWidth());
        assertNotEquals(image.getRGB(0, 0), image.getRGB(100, 50));
    }

    @Test
    void mousePicksTheNearestSurface() throws IOException {
        Catalog catalog = assets.catalog();
        SiteEditor editor = new SiteEditor(new Site(new BlockKey(8, 8, 8)), catalog);
        editor.set(new BlockKey(4, 0, 4), BlockRef.parse("concrete"));
        editor.set(new BlockKey(4, 2, 4), BlockRef.parse("shaft[axis=x]"));
        Vector3f down = new Vector3f(0, -1, 0);
        Picker.Hit shaft = Picker.pick(editor.site(), catalog, new Vector3f(4.5f, 20, 4.5f), down, 7, 0);
        assertEquals(new BlockKey(4, 2, 4), shaft.block());
        assertEquals(2.625f, shaft.point().y, 1e-4);
        // Past the thin shaft, onto the block below it.
        Picker.Hit block = Picker.pick(editor.site(), catalog, new Vector3f(4.5f, 20, 4.1f), down, 7, 0);
        assertEquals(new BlockKey(4, 0, 4), block.block());
        assertEquals(Side.UP, block.side());
        assertEquals(new BlockKey(4, 1, 4), block.free());
        // Hidden layers cannot be hit, and empty space lands on the work floor.
        assertEquals(new BlockKey(4, 0, 4), Picker.pick(editor.site(), catalog, new Vector3f(4.5f, 20, 4.5f), down, 1, 0).block());
        Picker.Hit ground = Picker.pick(editor.site(), catalog, new Vector3f(1.5f, 20, 1.5f), down, 7, 0);
        assertNull(ground.block());
        assertEquals(new BlockKey(1, 0, 1), ground.free());
        assertNull(Picker.pick(editor.site(), catalog, new Vector3f(1.5f, 20, 1.5f), new Vector3f(0, 1, 0), 7, 0));
        Picker.Hit west = Picker.pick(editor.site(), catalog, new Vector3f(-5, 0.5f, 4.5f), new Vector3f(1, 0, 0), 7, 0);
        assertEquals(Side.WEST, west.side());
    }
}
