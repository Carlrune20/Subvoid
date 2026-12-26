package subvoid.editor;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL33C.*;

import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiInputTextFlags;
import imgui.flag.ImGuiKey;
import imgui.flag.ImGuiWindowFlags;
import imgui.gl3.ImGuiImplGl3;
import imgui.glfw.ImGuiImplGlfw;
import imgui.type.ImInt;
import imgui.type.ImString;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.glfw.GLFWErrorCallback;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.util.tinyfd.TinyFileDialogs;
import subvoid.api.BlockKey;
import subvoid.api.Bus;
import subvoid.api.Cell;
import subvoid.api.CellBox;
import subvoid.api.Port;
import subvoid.api.PortKey;
import subvoid.api.Side;
import subvoid.api.Wire;
import subvoid.blueprint.Area;
import subvoid.blueprint.BlockRef;
import subvoid.blueprint.Catalog;
import subvoid.blueprint.Marker;
import subvoid.blueprint.Site;
import subvoid.blueprint.SiteCheck;
import subvoid.blueprint.SiteEditor;
import subvoid.blueprint.SiteFile;
import subvoid.blueprint.SiteSpace;
import subvoid.blueprint.SiteWire;

/** The editor window. It only decides what the person means. Every change goes through {@link SiteEditor}. */
final class Window {
    private enum Tool {
        SELECT("Select", "Click a block to see its settings. Click a second corner with Shift held to select an area."),
        PLACE("Place", "Click to place the block chosen on the left. R turns it."),
        ERASE("Erase", "Click a block to replace it with air."),
        WIRE("Wire", "Click a port, then any surfaces to bend around, then another port. Esc cancels."),
        MARK("Marker", "Click where the marker goes."),
        PASTE("Paste", "Click where the copy goes. R turns it and M mirrors it.");

        final String label, help;

        Tool(String label, String help) {
            this.label = label;
            this.help = help;
        }
    }

    private static final float[] YELLOW = {1, 0.8f, 0.25f, 1}, WHITE = {1, 1, 1, 0.8f}, RED = {1, 0.25f, 0.2f, 1}, GREEN = {0.4f, 1, 0.5f, 1}, WELD = {0.45f, 0.9f, 0.75f, 0.6f};
    /** Seconds without a change before the site is checked. On large sites a check takes longer than a frame. */
    private static final double CHECK_DELAY = 0.3;
    private static final float FIELD_OF_VIEW = 70;
    private static final int LEFT = 250, RIGHT = 300, BOTTOM = 170;
    private static final int PANEL = ImGuiWindowFlags.NoMove | ImGuiWindowFlags.NoResize | ImGuiWindowFlags.NoCollapse | ImGuiWindowFlags.NoSavedSettings;
    private static final BlockKey DEFAULT_SIZE = new BlockKey(16, 8, 16);
    private static final String ENDING = ".site.json";

    private final Assets assets;
    private final Catalog catalog;
    private Path file;
    private long window;
    private BlockModels models;
    private Renderer renderer;
    private SiteEditor editor;
    private Commands commands;
    private Scene scene;
    private final Camera camera = new Camera();

    private Tool tool = Tool.SELECT;
    private BlockRef held;
    private BlockKey first, second;
    private Area copied;
    private int pasteTurn;
    private boolean pasteMirror;
    private PortKey wireStart, wireAim;
    /** The color to use, or null for the usual one. */
    private String powerWire;
    private final List<Cell> wireStops = new ArrayList<>();
    private List<Cell> wirePath;
    private int floor, drawnRevision = -1, drawnTop = -1, savedRevision;
    /** Layers from here up are hidden, so that a room can be seen from above. */
    private int cut;
    private float ambient = 0.5f;
    private double lastX, lastY;
    private Picker.Hit hover;

    private int seenRevision = -1;
    private double checkAt = Double.MAX_VALUE;
    private List<SiteCheck.Issue> issues = List.of();
    private String status = "Ready";
    private boolean statusBad;
    private String log = "Type help for a list of commands.";
    private final ImString typed = new ImString(400), search = new ImString(60), markerName = new ImString("marker", 40);
    private static final int MAX_FIELD = 10_000;
    /** Text fields for the settings of the machine that is selected, until they are applied. */
    private final Map<String, ImString> fields = new HashMap<>();
    private BlockKey fieldsOf;
    private int fieldsRevision;
    private final ImString newFile = new ImString("/boot", 60);
    private final ImInt markerKind = new ImInt();
    private final int[] newSize = {DEFAULT_SIZE.x(), DEFAULT_SIZE.y(), DEFAULT_SIZE.z()};
    /** Waits until the person has decided what to do with unsaved changes. */
    private Runnable afterSaving;
    private boolean askNew, askSize, quit;

    private interface Action {
        void run() throws IOException;
    }

    Window(Assets assets, Catalog catalog, Path file) throws IOException {
        this.assets = assets;
        this.catalog = catalog;
        this.file = file;
        held = catalog.blocks().iterator().next().usual().ref();
        use(file != null && Files.exists(file) ? SiteFile.read(file) : new Site(DEFAULT_SIZE));
    }

    private void use(Site site) {
        editor = new SiteEditor(site, catalog);
        commands = new Commands(editor, assets);
        scene = new Scene(catalog, models);
        savedRevision = editor.revision();
        drawnRevision = seenRevision = -1;
        floor = 0;
        cut = site.size().y();
        first = second = null;
        copied = null;
        cancelWire();
        say("Ready");
        camera.frame(site.size(), 135, 35, FIELD_OF_VIEW);
    }

    void run() throws IOException {
        GLFWErrorCallback.createPrint(System.err).set();
        if (!glfwInit()) throw new IllegalStateException("Could not open a window");
        Previews.hints();
        glfwWindowHint(GLFW_SAMPLES, 4);
        glfwWindowHint(GLFW_SCALE_TO_MONITOR, GLFW_TRUE);
        window = glfwCreateWindow(1440, 860, "Subvoid Editor", MemoryUtil.NULL, MemoryUtil.NULL);
        if (window == MemoryUtil.NULL) throw new IllegalStateException("This computer does not offer OpenGL 3.3");
        glfwMakeContextCurrent(window);
        glfwSwapInterval(1);
        GL.createCapabilities();
        Previews.shareWindow();
        ImGui.createContext();
        ImGui.getIO().setIniFilename(null);
        ImGui.getIO().setFontGlobalScale(scale());
        ImGui.styleColorsDark();
        ImGui.getStyle().setWindowRounding(0);
        ImGuiImplGlfw glfw = new ImGuiImplGlfw();
        ImGuiImplGl3 gl = new ImGuiImplGl3();
        glfw.init(window, true);
        gl.init("#version 330");
        renderer = new Renderer();
        loadAssets();
        double before = glfwGetTime();
        try {
            while (!quit) {
                glfwPollEvents();
                if (glfwWindowShouldClose(window)) {
                    glfwSetWindowShouldClose(window, false);
                    leave(() -> quit = true);
                }
                double now = glfwGetTime();
                gl.newFrame();
                glfw.newFrame();
                ImGui.newFrame();
                frame((float) Math.min(now - before, 0.1));
                before = now;
                ImGui.render();
                gl.renderDrawData(ImGui.getDrawData());
                glfwSwapBuffers(window);
            }
        } catch (RuntimeException e) {
            if (changed()) {
                Path rescue = Path.of("rescued" + ENDING).toAbsolutePath();
                SiteFile.write(editor.site(), rescue);
                System.err.println("The editor stopped because of a fault. Your work is in " + rescue);
            }
            throw e;
        }
        glfwDestroyWindow(window);
        glfwTerminate();
    }

    /** Reads models and textures again, so new art shows without a restart. */
    private void loadAssets() {
        models = new BlockModels(assets, catalog);
        renderer.loadTextures(models.images());
        scene = new Scene(catalog, models);
        drawnRevision = -1;
        if (!models.problems.isEmpty()) log = "Assets that need attention:\n" + String.join("\n", models.problems);
    }

    // One frame

    private void frame(float seconds) {
        ImGuiIO io = ImGui.getIO();
        int[] width = new int[1], height = new int[1];
        glfwGetFramebufferSize(window, width, height);
        if (width[0] == 0 || height[0] == 0) return;
        moveCamera(io, seconds);
        Vector3f ray = camera.ray(io.getMousePosX() / io.getDisplaySizeX() * 2 - 1, 1 - io.getMousePosY() / io.getDisplaySizeY() * 2, (float) width[0] / height[0]);
        hover = io.getWantCaptureMouse() ? null : Picker.pick(editor.site(), catalog, camera.eye, ray, top(), floor);
        if (!io.getWantTextInput()) keys(io);
        aimWire();
        if (hover != null && ImGui.isMouseClicked(0)) attempt(() -> click(io.getKeyShift()));

        if (drawnRevision != editor.revision() || drawnTop != top()) {
            renderer.load(scene, scene.update(editor.site(), top()));
            drawnRevision = editor.revision();
            drawnTop = top();
        }
        if (seenRevision != editor.revision()) {
            seenRevision = editor.revision();
            checkAt = glfwGetTime() + CHECK_DELAY;
        }
        if (glfwGetTime() >= checkAt) {
            issues = SiteCheck.check(editor.site(), catalog);
            checkAt = Double.MAX_VALUE;
        }
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
        renderer.draw(camera, width[0], height[0], ambient);
        drawOverlays(width[0], height[0]);
        menu();
        blockPanel(io);
        detailPanel(io);
        bottomPanel(io);
        dialogs();
        glfwSetWindowTitle(window, (changed() ? "* " : "") + (file == null ? "New site" : file.getFileName()) + " - Subvoid Editor");
    }

    private void moveCamera(ImGuiIO io, float seconds) {
        double x = io.getMousePosX(), y = io.getMousePosY();
        if (ImGui.isMouseDown(1) && !ImGui.isMouseClicked(1) && !io.getWantCaptureMouse()) {
            camera.yaw += (float) (x - lastX) * 0.25f;
            camera.pitch = Math.clamp(camera.pitch + (float) (y - lastY) * 0.25f, -89.9f, 89.9f);
        }
        if (ImGui.isMouseDown(2) && !ImGui.isMouseClicked(2) && !io.getWantCaptureMouse()) {
            Vector3f right = camera.right(), up = new Vector3f(right).cross(camera.forward());
            camera.eye.add(right.mul((float) (lastX - x) * 0.02f)).add(up.mul((float) (y - lastY) * 0.02f));
        }
        lastX = x;
        lastY = y;
        if (!io.getWantCaptureMouse()) camera.eye.add(camera.forward().mul(io.getMouseWheel() * 1.5f));
        if (io.getWantTextInput() || io.getKeyCtrl()) return;
        float step = seconds * (io.getKeyShift() ? 24 : 8);
        // Walking keeps its height, wherever the camera looks.
        Vector3f right = camera.right(), ahead = new Vector3f(0, 1, 0).cross(right);
        camera.eye.add(ahead.mul(step * (held(ImGuiKey.W) - held(ImGuiKey.S)))).add(right.mul(step * (held(ImGuiKey.D) - held(ImGuiKey.A))))
                .add(0, step * (held(ImGuiKey.E) - held(ImGuiKey.Q)), 0);
    }

    private static int held(int key) { return ImGui.isKeyDown(key) ? 1 : 0; }

    private void keys(ImGuiIO io) {
        if (io.getKeyCtrl()) {
            if (pressed(ImGuiKey.Z)) attempt(() -> commands(io.getKeyShift() ? "redo" : "undo"));
            if (pressed(ImGuiKey.Y)) attempt(() -> commands("redo"));
            if (pressed(ImGuiKey.S)) attempt(() -> save(io.getKeyShift()));
            if (pressed(ImGuiKey.O)) open();
            if (pressed(ImGuiKey.N)) leave(() -> askNew = true);
            if (pressed(ImGuiKey.C)) copyArea();
            if (pressed(ImGuiKey.V) && copied != null) choose(Tool.PASTE);
            return;
        }
        for (int i = 0; i < 5; i++) if (pressed(ImGuiKey._1 + i)) choose(Tool.values()[i]);
        if (pressed(ImGuiKey.R)) {
            if (tool == Tool.PASTE) pasteTurn = (pasteTurn + 1) % 4;
            else if (tool == Tool.PLACE) held = turned(held);
            else if (tool == Tool.SELECT && area() != null && first.equals(second)) attempt(() -> editor.turn(first, 1));
        }
        if (pressed(ImGuiKey.M)) pasteMirror = !pasteMirror;
        if (pressed(ImGuiKey.LeftBracket)) cut = Math.max(Math.min(cut, editor.site().size().y()) - 1, 1);
        if (pressed(ImGuiKey.RightBracket)) cut = Math.min(cut + 1, editor.site().size().y());
        if (pressed(ImGuiKey.F)) camera.frame(editor.site().size(), camera.yaw, Math.max(camera.pitch, 20), FIELD_OF_VIEW);
        if (pressed(ImGuiKey.F5)) loadAssets();
        if (pressed(ImGuiKey.PageUp)) floor = Math.min(floor + 1, editor.site().size().y() - 1);
        if (pressed(ImGuiKey.PageDown)) floor = Math.max(floor - 1, 0);
        if (pressed(ImGuiKey.Delete) && area() != null) attempt(() -> editor.fill(area(), BlockRef.AIR));
        if (pressed(ImGuiKey.Escape)) {
            if (wireStart != null) cancelWire();
            else if (tool != Tool.SELECT) choose(Tool.SELECT);
            else first = second = null;
        }
    }

    private static boolean pressed(int key) { return ImGui.isKeyPressed(key, false); }

    /** Steps through the directions this block can face. */
    private BlockRef turned(BlockRef block) {
        List<String> axes = Optional.ofNullable(catalog.type(block.id())).map(t -> t.choices().get("axis")).orElse(null);
        if (axes != null) return block.with("axis", axes.get((axes.indexOf(block.get("axis")) + 1) % axes.size()));
        BlockRef turned = block.turned(1, false);
        return catalog.state(turned) == null ? block : turned;
    }

    private void click(boolean shift) {
        BlockKey target = hover.block() == null ? hover.free() : hover.block();
        switch (tool) {
            case SELECT -> {
                if (!shift || first == null) first = target;
                second = target;
            }
            case PLACE -> {
                editor.set(hover.free(), held);
                say("Placed " + name(held));
            }
            case ERASE -> {
                if (hover.block() != null) editor.set(hover.block(), BlockRef.AIR);
            }
            case WIRE -> clickWire();
            case MARK -> {
                String name = markerName.get().strip();
                editor.mark(new Marker(Marker.Kind.values()[markerKind.get()], name, hover.free()));
                say("Placed marker " + name);
                markerName.set(nextName(name));
            }
            case PASTE -> {
                editor.copy(copied, hover.free(), pasteTurn, pasteMirror);
                say("Pasted");
            }
        }
    }

    /** Counts up, so that placing several markers does not move the first one around. */
    private String nextName(String name) {
        String stem = name.replaceAll("_?[0-9]+$", "");
        int number = 2;
        while (editor.site().markers().containsKey(stem + "_" + number)) number++;
        return stem + "_" + number;
    }

    // Wires

    private void clickWire() {
        if (wireAim == null) {
            if (wireStart == null) throw new IllegalArgumentException("Start on a block with ports");
            Vector3f out = new Vector3f(hover.side().dx, hover.side().dy, hover.side().dz).div(2 * Cell.PER_BLOCK).add(hover.point());
            wireStops.add(new Cell(cell(out.x), cell(out.y), cell(out.z)));
            say("Bend added");
        } else if (wireStart == null) {
            wireStart = wireAim;
            say("Now click another port, or a surface to bend around");
        } else {
            editor.connect(wireStart, wireAim, port(wireStart).bus() == Bus.POWER ? powerWire : null, wireStops);
            cancelWire();
            say("Connected");
        }
    }

    private static int cell(float at) { return (int) Math.floor(at * Cell.PER_BLOCK); }

    private Port port(PortKey key) { return new SiteSpace(editor.site(), catalog, List.of()).port(key); }

    /** Finds the port nearest the mouse, and the path a wire to it would take. */
    private void aimWire() {
        PortKey aim = null;
        if (tool == Tool.WIRE && hover != null && hover.block() != null) {
            Port start = wireStart == null ? null : port(wireStart);
            float best = Float.MAX_VALUE;
            for (Port port : ports(hover.block())) {
                if (port.bus() == subvoid.api.Bus.ROTATION || start != null && !start.fits(port)) continue;
                Vector3f middle = middle(port.cell(hover.block()));
                float distance = middle.distance(hover.point());
                PortKey key = new PortKey(hover.block(), port.name());
                if (distance >= best || key.equals(wireStart)) continue;
                best = distance;
                aim = key;
            }
        }
        if (Objects.equals(aim, wireAim)) return;
        wireAim = aim;
        wirePath = wireStart == null || aim == null ? null
                : new SiteSpace(editor.site(), catalog, editor.site().wires()).route(wireStart, aim, wireStops).orElse(null);
    }

    private void cancelWire() {
        wireStart = wireAim = null;
        wirePath = null;
        wireStops.clear();
    }

    private List<Port> ports(BlockKey at) {
        BlockRef block = editor.site().get(at);
        Catalog.State state = block == null ? null : catalog.state(block);
        return state == null ? List.of() : state.ports();
    }

    // Drawing over the scene

    private void drawOverlays(int width, int height) {
        BlockKey size = editor.site().size();
        Mesh lines = new Mesh(), front = new Mesh(), glass = new Mesh();
        float[] grid = {1, 1, 1, 0.07f};
        for (int x = 0; x <= size.x(); x++) line(lines, x, floor + 0.01f, 0, x, floor + 0.01f, size.z(), grid);
        for (int z = 0; z <= size.z(); z++) line(lines, 0, floor + 0.01f, z, size.x(), floor + 0.01f, z, grid);
        box(lines, 0, 0, 0, size.x(), size.y(), size.z(), new float[] {1, 1, 1, 0.25f});

        for (Marker marker : editor.site().markers().values()) {
            if (marker.at().y() > top()) continue;
            float[] color = markerColor(marker.kind());
            blockBox(front, marker.at(), marker.at(), 0.3f, color);
            label(marker.name(), marker.at(), color);
        }
        for (Area weld : editor.site().welds()) if (weld.min().y() <= top()) blockBox(front, weld.min(), weld.max(), -0.03f, WELD);
        for (SiteWire wire : editor.site().wires()) if (issues.stream().anyMatch(i -> i.error() && i.at().equals(wire.a().block()))) wireBoxes(front, wire.path(), RED);
        if (area() != null) blockBox(front, area().min(), area().max(), -0.01f, YELLOW);
        if (tool == Tool.WIRE) {
            if (hover != null && hover.block() != null) for (Port port : ports(hover.block())) portBox(front, new PortKey(hover.block(), port.name()), WHITE);
            if (wireAim != null) portBox(front, wireAim, YELLOW);
            if (wireStart != null) portBox(front, wireStart, GREEN);
            for (Cell stop : wireStops) wireBoxes(front, List.of(stop), GREEN);
            if (wirePath != null) wireBoxes(front, wirePath, GREEN);
        } else if (hover != null) switch (tool) {
            case PLACE, MARK -> {
                boolean fits = editor.site().contains(hover.free());
                blockBox(front, hover.free(), hover.free(), 0, fits ? GREEN : RED);
                if (tool == Tool.PLACE && fits) ghost(glass, hover.free(), held);
            }
            case ERASE -> { if (hover.block() != null) blockBox(front, hover.block(), hover.block(), -0.01f, RED); }
            case PASTE -> {
                BlockKey s = copied.size(), far = pasteTurn % 2 == 0 ? s : new BlockKey(s.z(), s.y(), s.x());
                blockBox(front, hover.free(), hover.free().plus(new BlockKey(far.x() - 1, far.y() - 1, far.z() - 1)), 0, GREEN);
            }
            default -> { if (hover.block() != null) blockBox(front, hover.block(), hover.block(), -0.01f, WHITE); }
        }
        renderer.drawOverlay(lines, GL_LINES, false, camera, width, height);
        renderer.drawOverlay(glass, GL_TRIANGLES, false, camera, width, height);
        renderer.drawOverlay(front, GL_LINES, true, camera, width, height);
    }

    /** Shows the shape of the held block, with a line from its middle toward the way it faces. */
    private void ghost(Mesh mesh, BlockKey at, BlockRef block) {
        Catalog.State state = catalog.state(block);
        if (state == null) return;
        for (BlockModels.Quad quad : BlockModels.shape(state.shape())) {
            float strength = quad.facing().name().equalsIgnoreCase(String.valueOf(block.get("facing"))) ? 0.75f : 0.3f;
            for (int i : new int[] {0, 1, 2, 0, 2, 3}) {
                Vector3f p = quad.corners()[i];
                mesh.add(at.x() + p.x, at.y() + p.y, at.z() + p.z, 0.4f, 1, 0.5f, strength);
            }
        }
    }

    private static float[] markerColor(Marker.Kind kind) {
        return switch (kind) {
            case LOOT -> new float[] {1, 0.75f, 0.2f, 1};
            case SPAWN -> new float[] {1, 0.35f, 0.3f, 1};
            case NODE -> new float[] {0.35f, 0.8f, 1, 1};
            case LINK -> new float[] {0.6f, 1, 0.45f, 1};
        };
    }

    private void label(String text, BlockKey at, float[] color) {
        ImGuiIO io = ImGui.getIO();
        Vector4f p = camera.matrix(io.getDisplaySizeX() / io.getDisplaySizeY()).transform(new Vector4f(at.x() + 0.5f, at.y() + 0.9f, at.z() + 0.5f, 1));
        if (p.w <= 0) return;
        ImGui.getBackgroundDrawList().addText((p.x / p.w + 1) / 2 * io.getDisplaySizeX(), (1 - p.y / p.w) / 2 * io.getDisplaySizeY(),
                ImGui.colorConvertFloat4ToU32(color[0], color[1], color[2], 1), text);
    }

    private void portBox(Mesh mesh, PortKey key, float[] color) {
        for (Port port : ports(key.block())) if (port.name().equals(key.port())) wireBoxes(mesh, List.of(port.cell(key.block())), color);
    }

    private static void wireBoxes(Mesh mesh, List<Cell> path, float[] color) {
        float s = Cell.PER_BLOCK;
        for (CellBox b : Wire.boxes(path)) box(mesh, b.x0() / s, b.y0() / s, b.z0() / s, b.x1() / s, b.y1() / s, b.z1() / s, color);
    }

    private static void blockBox(Mesh mesh, BlockKey a, BlockKey b, float inset, float[] color) {
        box(mesh, a.x() + inset, a.y() + inset, a.z() + inset, b.x() + 1 - inset, b.y() + 1 - inset, b.z() + 1 - inset, color);
    }

    private static void box(Mesh mesh, float x0, float y0, float z0, float x1, float y1, float z1, float[] color) {
        float[] x = {x0, x1}, y = {y0, y1}, z = {z0, z1};
        for (int i = 0; i < 2; i++) for (int j = 0; j < 2; j++) {
            line(mesh, x0, y[i], z[j], x1, y[i], z[j], color);
            line(mesh, x[i], y0, z[j], x[i], y1, z[j], color);
            line(mesh, x[i], y[j], z0, x[i], y[j], z1, color);
        }
    }

    private static void line(Mesh mesh, float x0, float y0, float z0, float x1, float y1, float z1, float[] c) {
        mesh.add(x0, y0, z0, c[0], c[1], c[2], c[3], x1, y1, z1, c[0], c[1], c[2], c[3]);
    }

    private static Vector3f middle(Cell cell) { return new Vector3f(cell.x() + 0.5f, cell.y() + 0.5f, cell.z() + 0.5f).div(Cell.PER_BLOCK); }

    // Panels

    private void menu() {
        if (!ImGui.beginMainMenuBar()) return;
        if (ImGui.beginMenu("File")) {
            if (ImGui.menuItem("New...", "Ctrl+N")) leave(() -> askNew = true);
            if (ImGui.menuItem("Open...", "Ctrl+O")) open();
            if (ImGui.menuItem("Save", "Ctrl+S")) attempt(() -> save(false));
            if (ImGui.menuItem("Save as...", "Ctrl+Shift+S")) attempt(() -> save(true));
            ImGui.separator();
            if (ImGui.menuItem("Export for the game...")) attempt(this::export);
            if (ImGui.menuItem("Reload textures and models", "F5")) loadAssets();
            ImGui.separator();
            if (ImGui.menuItem("Quit")) leave(() -> quit = true);
            ImGui.endMenu();
        }
        if (ImGui.beginMenu("Edit")) {
            if (ImGui.menuItem("Undo", "Ctrl+Z")) attempt(() -> commands("undo"));
            if (ImGui.menuItem("Redo", "Ctrl+Y")) attempt(() -> commands("redo"));
            ImGui.separator();
            if (ImGui.menuItem("Copy area", "Ctrl+C", false, area() != null)) copyArea();
            if (ImGui.menuItem("Paste", "Ctrl+V", false, copied != null)) choose(Tool.PASTE);
            ImGui.separator();
            if (ImGui.menuItem("Site size...")) askSize = true;
            ImGui.endMenu();
        }
        if (ImGui.beginMenu("View")) {
            if (ImGui.menuItem("Show the whole site", "F")) camera.frame(editor.site().size(), 135, 35, FIELD_OF_VIEW);
            if (ImGui.menuItem("Hide one more layer", "[")) cut = Math.max(cut - 1, 1);
            if (ImGui.menuItem("Show every layer")) cut = editor.site().size().y();
            float[] light = {ambient};
            if (ImGui.sliderFloat("Light", light, 0, 1)) ambient = light[0];
            ImGui.endMenu();
        }
        for (Tool t : Tool.values()) {
            if (t == Tool.PASTE && tool != t) continue;
            if (ImGui.menuItem(t == Tool.PASTE ? t.label : (t.ordinal() + 1) + " " + t.label, "", tool == t)) choose(t);
        }
        ImGui.endMainMenuBar();
    }

    private float scale() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var x = stack.mallocFloat(1);
            glfwGetWindowContentScale(window, x, null);
            // Macs already scale windows themselves.
            return glfwGetPlatform() == GLFW_PLATFORM_COCOA ? 1 : x.get(0);
        }
    }

    private void panel(String title, float x, float y, float width, float height) {
        ImGui.setNextWindowPos(x, y, ImGuiCond.Always);
        ImGui.setNextWindowSize(width, height, ImGuiCond.Always);
        ImGui.begin(title, PANEL);
    }

    private void blockPanel(ImGuiIO io) {
        float s = scale(), menu = ImGui.getFrameHeight();
        panel("Blocks", 0, menu, LEFT * s, io.getDisplaySizeY() - menu - BOTTOM * s);
        ImGui.setNextItemWidth(-1);
        ImGui.inputTextWithHint("##search", "Search", search);
        ImGui.beginChild("list", 0, -170 * s);
        row(BlockRef.AIR);
        for (Catalog.BlockType type : catalog.blocks()) if (type.id().contains(search.get().strip().toLowerCase(java.util.Locale.ROOT).replace(' ', '_'))) row(type.usual().ref());
        ImGui.endChild();
        ImGui.separator();
        ImGui.text("Placing: " + name(held));
        held = settings(held);
        ImGui.end();
    }

    private void row(BlockRef block) {
        if (!ImGui.selectable(name(block), held.id().equals(block.id()))) return;
        held = block;
        if (tool != Tool.SELECT) choose(Tool.PLACE);
        else if (area() == null) choose(Tool.PLACE);
    }

    /** Lets the person change a block's properties, and returns the result. */
    private BlockRef settings(BlockRef block) {
        Catalog.BlockType type = catalog.type(block.id());
        if (type == null) return block;
        for (Map.Entry<String, List<String>> property : type.choices().entrySet()) {
            ImInt index = new ImInt(property.getValue().indexOf(block.get(property.getKey())));
            ImGui.setNextItemWidth(120 * scale());
            if (ImGui.combo(property.getKey(), index, property.getValue().toArray(String[]::new))) block = block.with(property.getKey(), property.getValue().get(index.get()));
        }
        return block;
    }

    private void detailPanel(ImGuiIO io) {
        float s = scale(), menu = ImGui.getFrameHeight();
        panel("Details", io.getDisplaySizeX() - RIGHT * s, menu, RIGHT * s, io.getDisplaySizeY() - menu - BOTTOM * s);
        ImGui.textWrapped(tool.help);
        if (tool == Tool.WIRE) {
            List<String> wires = catalog.wires().stream().filter(w -> w.bus() == Bus.POWER).map(Catalog.WireType::id).toList();
            ImInt index = new ImInt(Math.max(0, wires.indexOf(powerWire)));
            ImGui.setNextItemWidth(160 * s);
            if (ImGui.combo("Power wire", index, wires.stream().map(id -> name(new BlockRef(id, Map.of()))).toArray(String[]::new))) powerWire = wires.get(index.get());
        }
        ImGui.separator();
        int[] level = {floor};
        ImGui.setNextItemWidth(130 * s);
        if (ImGui.sliderInt("Work floor", level, 0, editor.site().size().y() - 1)) floor = level[0];
        int[] shown = {top() + 1};
        ImGui.setNextItemWidth(130 * s);
        if (ImGui.sliderInt("Layers shown", shown, 1, editor.site().size().y())) cut = shown[0];
        ImGui.textDisabled("PgUp, PgDn and [ ] change these");
        ImGui.separator();
        if (tool == Tool.MARK) {
            ImGui.setNextItemWidth(130 * s);
            ImGui.combo("Kind", markerKind, new String[] {"loot", "spawn", "node", "link"});
            ImGui.setNextItemWidth(130 * s);
            ImGui.inputText("Name", markerName);
            for (Marker marker : editor.site().markers().values()) {
                ImGui.pushID(marker.name());
                if (ImGui.smallButton("Remove")) attempt(() -> editor.unmark(marker.name()));
                ImGui.sameLine();
                ImGui.text(marker.name() + " (" + marker.kind().name().toLowerCase(java.util.Locale.ROOT) + ")");
                ImGui.popID();
            }
        } else if (area() != null) areaDetails(area());
        else if (hover != null) ImGui.text(text(hover.block() == null || tool == Tool.PLACE || tool == Tool.PASTE ? hover.free() : hover.block()));
        ImGui.end();
    }

    /** Names, channels and files of one machine. A change takes effect when the person leaves the field. */
    private void machineSettings(BlockKey at, Catalog.BlockType type) {
        if (type == null || type.settings().isEmpty()) return;
        if (!at.equals(fieldsOf) || fieldsRevision != editor.revision()) {
            fields.clear();
            fieldsOf = at;
            fieldsRevision = editor.revision();
        }
        ImGui.separator();
        Set<String> names = new TreeSet<>(type.settings());
        names.addAll(editor.site().settings(at).keySet());
        names.remove("/");
        for (String name : names) {
            ImString field = fields.computeIfAbsent(name, n -> new ImString(editor.site().settings(at).getOrDefault(n, ""), MAX_FIELD));
            if (name.startsWith("/")) {
                ImGui.text(name);
                ImGui.inputTextMultiline("##" + name, field, -1, 110 * scale());
            } else {
                ImGui.setNextItemWidth(130 * scale());
                ImGui.inputText(name, field);
            }
            if (ImGui.isItemDeactivatedAfterEdit()) {
                attempt(() -> editor.configure(at, name, field.get()));
                return;
            }
        }
        if (!type.takes("/file")) return;
        ImGui.setNextItemWidth(130 * scale());
        ImGui.inputText("##file", newFile);
        ImGui.sameLine();
        if (ImGui.button("Add file")) attempt(() -> editor.configure(at, newFile.get(), "# " + newFile.get().substring(1) + "\n"));
    }

    private void areaDetails(Area area) {
        BlockKey size = area.size();
        BlockRef block = editor.site().get(area.min());
        if (first.equals(second)) {
            ImGui.text((block == null ? "Nothing" : name(block)) + " at " + text(first));
            if (block != null) {
                BlockRef changed = settings(block);
                if (!changed.equals(block)) attempt(() -> editor.set(first, changed));
            }
            for (Port port : ports(first)) {
                PortKey key = new PortKey(first, port.name());
                ImGui.bulletText(port.name() + " (" + port.bus().name().toLowerCase(java.util.Locale.ROOT) + ", " + port.side().name().toLowerCase(java.util.Locale.ROOT) + ")");
                if (editor.site().wires().stream().noneMatch(w -> w.a().equals(key) || w.b().equals(key))) continue;
                ImGui.sameLine();
                if (ImGui.smallButton("Cut##" + port.name())) attempt(() -> editor.cut(first, port.name()));
            }
            if (block != null && !block.air()) machineSettings(first, catalog.type(block.id()));
            ImGui.separator();
        } else {
            ImGui.text("Area " + size.x() + " x " + size.y() + " x " + size.z() + " from " + text(area.min()));
        }
        int[] height = {size.y()};
        ImGui.setNextItemWidth(130 * scale());
        if (ImGui.sliderInt("Height", height, 1, editor.site().size().y() - area.min().y())) {
            BlockKey max = area.max();
            first = area.min();
            second = new BlockKey(max.x(), area.min().y() + height[0] - 1, max.z());
        }
        if (ImGui.button("Fill with " + name(held))) attempt(() -> editor.fill(area, held));
        if (ImGui.button("Build room of " + name(held))) attempt(() -> editor.room(area, held));
        if (block != null && !block.air() && ImGui.button("Replace " + name(block) + " with " + name(held))) attempt(() -> editor.replace(area, block.id(), held));
        if (ImGui.button("Fill with air")) attempt(() -> editor.fill(area, BlockRef.AIR));
        if (ImGui.button("Leave terrain as it is")) attempt(() -> editor.fill(area, null));
        if (ImGui.button("Weld together")) attempt(() -> editor.weld(area));
        if (editor.site().welds().stream().anyMatch(g -> g.contains(first)) && ImGui.button("Remove welds")) attempt(() -> editor.unweld(first));
        if (ImGui.button("Copy")) copyArea();
    }

    private void bottomPanel(ImGuiIO io) {
        float s = scale();
        panel("Problems and commands", 0, io.getDisplaySizeY() - BOTTOM * s, io.getDisplaySizeX(), BOTTOM * s);
        float line = ImGui.getFrameHeightWithSpacing();
        ImGui.beginChild("problems", io.getDisplaySizeX() / 2 - 12, -line);
        if (issues.isEmpty()) ImGui.textDisabled("No problems found");
        for (int i = 0; i < issues.size(); i++) {
            SiteCheck.Issue issue = issues.get(i);
            if (issue.error()) ImGui.pushStyleColor(ImGuiCol.Text, 1, 0.45f, 0.4f, 1);
            else ImGui.pushStyleColor(ImGuiCol.Text, 1, 0.85f, 0.5f, 1);
            if (ImGui.selectable(issue.message() + "##" + i)) show(issue.at());
            ImGui.popStyleColor();
        }
        ImGui.endChild();
        ImGui.sameLine();
        ImGui.beginChild("log", 0, -line);
        ImGui.textUnformatted(log);
        ImGui.endChild();
        if (statusBad) ImGui.textColored(1, 0.45f, 0.4f, 1, status);
        else ImGui.text(status);
        ImGui.sameLine(io.getDisplaySizeX() / 2);
        ImGui.setNextItemWidth(-1);
        if (ImGui.inputTextWithHint("##command", "Command", typed, ImGuiInputTextFlags.EnterReturnsTrue)) {
            String text = typed.get().strip();
            typed.set("");
            if (!text.isEmpty()) attempt(() -> commands(text));
            ImGui.setKeyboardFocusHere(-1);
        }
        ImGui.end();
    }

    /** Selects a block and brings it into view. */
    private void show(BlockKey at) {
        choose(Tool.SELECT);
        first = second = at;
        camera.eye.set(at.x() + 0.5f, at.y() + 0.5f, at.z() + 0.5f).sub(camera.forward().mul(4));
    }

    private void dialogs() {
        if (askNew) ImGui.openPopup("New site");
        if (askSize) {
            BlockKey size = editor.site().size();
            newSize[0] = size.x();
            newSize[1] = size.y();
            newSize[2] = size.z();
            ImGui.openPopup("Site size");
        }
        askNew = askSize = false;
        for (String title : new String[] {"New site", "Site size"}) {
            if (!ImGui.beginPopupModal(title, ImGuiWindowFlags.AlwaysAutoResize)) continue;
            ImGui.inputInt3("Width, height, depth", newSize);
            if (title.equals("Site size")) ImGui.textDisabled("Anything outside the new size is removed. You can undo this.");
            if (ImGui.button("OK")) {
                BlockKey size = new BlockKey(newSize[0], newSize[1], newSize[2]);
                attempt(() -> {
                    if (title.equals("Site size")) {
                        editor.resize(size);
                        cut = size.y();
                        floor = Math.min(floor, size.y() - 1);
                        first = second = null;
                    } else {
                        use(new Site(size));
                        file = null;
                    }
                });
                ImGui.closeCurrentPopup();
            }
            ImGui.sameLine();
            if (ImGui.button("Cancel")) ImGui.closeCurrentPopup();
            ImGui.endPopup();
        }
        if (afterSaving != null && !ImGui.isPopupOpen("Unsaved changes")) ImGui.openPopup("Unsaved changes");
        if (ImGui.beginPopupModal("Unsaved changes", ImGuiWindowFlags.AlwaysAutoResize)) {
            ImGui.text("Save your changes first?");
            Runnable next = null;
            boolean close = false;
            if (ImGui.button("Save")) {
                attempt(() -> save(false));
                if (!changed()) next = afterSaving;
                close = true;
            }
            ImGui.sameLine();
            if (ImGui.button("Discard")) {
                next = afterSaving;
                close = true;
            }
            ImGui.sameLine();
            if (ImGui.button("Cancel")) close = true;
            if (close) {
                afterSaving = null;
                ImGui.closeCurrentPopup();
            }
            ImGui.endPopup();
            if (next != null) next.run();
        }
    }

    // Files

    private boolean changed() { return editor.revision() != savedRevision; }

    /** Does something that would lose unsaved changes, after asking about them. */
    private void leave(Runnable next) {
        if (changed()) afterSaving = next;
        else next.run();
    }

    private void open() {
        leave(() -> attempt(() -> {
            String chosen = TinyFileDialogs.tinyfd_openFileDialog("Open a site", "", null, null, false);
            if (chosen == null) return;
            use(SiteFile.read(Path.of(chosen)));
            file = Path.of(chosen);
            say("Opened " + file.getFileName());
        }));
    }

    private void save(boolean elsewhere) throws IOException {
        if (file == null || elsewhere) {
            String chosen = TinyFileDialogs.tinyfd_saveFileDialog("Save the site", file == null ? "site" + ENDING : file.toString(), null, null);
            if (chosen == null) return;
            file = Path.of(chosen.endsWith(".json") ? chosen : chosen + ENDING);
        }
        SiteFile.write(editor.site(), file);
        savedRevision = editor.revision();
        say("Saved " + file.getFileName());
    }

    private void export() throws IOException {
        String name = file == null ? "site" : file.getFileName().toString().replace(ENDING, "");
        String chosen = TinyFileDialogs.tinyfd_saveFileDialog("Export for the game", name + ".nbt", null, null);
        if (chosen == null) return;
        Commands.export(editor.site(), catalog, Path.of(chosen));
        say("Exported " + chosen);
    }

    // Helpers

    /** Runs something that may fail, and shows why in the status line. */
    private void attempt(Action action) {
        try {
            action.run();
        } catch (IllegalArgumentException | IOException e) {
            status = String.valueOf(e.getMessage());
            statusBad = true;
        }
    }

    private void commands(String line) throws IOException {
        // Pictures use their own OpenGL objects, so go back to the window's afterwards.
        String result = commands.run(line);
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
        if (result.contains("\n")) log = result;
        else say(result);
    }

    private void say(String text) {
        status = text;
        statusBad = false;
    }

    private void choose(Tool next) {
        tool = next;
        cancelWire();
        pasteTurn = 0;
        pasteMirror = false;
    }

    private void copyArea() {
        if (area() == null) return;
        copied = area();
        choose(Tool.PASTE);
        say("Click where the copy goes");
    }

    private Area area() { return first == null ? null : Area.between(first, second); }

    private int top() { return Math.min(cut, editor.site().size().y()) - 1; }

    private static String name(BlockRef block) { return block.id().substring(block.id().indexOf(':') + 1).replace('_', ' '); }

    private static String text(BlockKey at) { return at.x() + " " + at.y() + " " + at.z(); }
}
