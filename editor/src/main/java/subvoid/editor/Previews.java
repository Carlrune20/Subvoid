package subvoid.editor;

import static org.lwjgl.egl.EGL15.*;
import static org.lwjgl.opengl.GL33C.*;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import javax.imageio.ImageIO;
import org.lwjgl.BufferUtils;
import org.lwjgl.egl.EGL;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.JNI;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import subvoid.blueprint.Catalog;
import subvoid.blueprint.Site;

/** Saves pictures of a site without opening a window. On Linux this also works without a display or a graphics card. */
final class Previews {
    private static final int SURFACELESS = 0x31DD, SAMPLES = 4;
    private static boolean started;
    private final BlockModels models;
    private final Catalog catalog;
    private final Renderer renderer;

    Previews(Catalog catalog, BlockModels models) {
        if (!started) openContext();
        started = true;
        this.catalog = catalog;
        this.models = models;
        renderer = new Renderer();
        renderer.loadTextures(models.images());
    }

    /** Makes previews draw with the window's OpenGL, instead of starting their own. */
    static void shareWindow() { started = true; }

    /** @param top the highest layer to draw */
    void save(Site site, Camera camera, int top, float ambient, int width, int height, Path file) throws IOException {
        Scene scene = new Scene(catalog, models);
        renderer.load(scene, scene.update(site, top));
        int smooth = framebuffer(width, height, SAMPLES);
        renderer.draw(camera, width, height, ambient);
        write(smooth, width, height, file);
        delete(smooth);
        int error = glGetError();
        if (error != GL_NO_ERROR) throw new IOException("OpenGL error " + error);
    }

    /** Saves what was drawn to a framebuffer. */
    static void write(int source, int width, int height, Path file) throws IOException {
        int plain = framebuffer(width, height, 0);
        glBindFramebuffer(GL_READ_FRAMEBUFFER, source);
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, plain);
        glBlitFramebuffer(0, 0, width, height, 0, 0, width, height, GL_COLOR_BUFFER_BIT, GL_NEAREST);
        glBindFramebuffer(GL_FRAMEBUFFER, plain);
        ByteBuffer pixels = BufferUtils.createByteBuffer(width * height * 4);
        glReadPixels(0, 0, width, height, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
        delete(plain);
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++) {
                int i = (x + (height - 1 - y) * width) * 4;
                image.setRGB(x, y, (pixels.get(i) & 255) << 16 | (pixels.get(i + 1) & 255) << 8 | pixels.get(i + 2) & 255);
            }
        Path target = file.toAbsolutePath();
        Files.createDirectories(target.getParent());
        ImageIO.write(image, "png", target.toFile());
    }

    private static void delete(int framebuffer) {
        glBindFramebuffer(GL_FRAMEBUFFER, framebuffer);
        for (int part : new int[] {GL_COLOR_ATTACHMENT0, GL_DEPTH_ATTACHMENT})
            glDeleteRenderbuffers(glGetFramebufferAttachmentParameteri(GL_FRAMEBUFFER, part, GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME));
        glDeleteFramebuffers(framebuffer);
    }

    private static int framebuffer(int width, int height, int samples) {
        int framebuffer = glGenFramebuffers();
        glBindFramebuffer(GL_FRAMEBUFFER, framebuffer);
        int[][] parts = {{GL_RGBA8, GL_COLOR_ATTACHMENT0}, {GL_DEPTH_COMPONENT24, GL_DEPTH_ATTACHMENT}};
        for (int[] part : parts) {
            int buffer = glGenRenderbuffers();
            glBindRenderbuffer(GL_RENDERBUFFER, buffer);
            glRenderbufferStorageMultisample(GL_RENDERBUFFER, samples, part[0], width, height);
            glFramebufferRenderbuffer(GL_FRAMEBUFFER, part[1], GL_RENDERBUFFER, buffer);
        }
        if (glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) throw new IllegalArgumentException("The picture size is not supported");
        return framebuffer;
    }

    private static void openContext() {
        if (System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("linux") && openSurfaceless()) return;
        if (!GLFW.glfwInit()) throw new IllegalStateException("Could not start OpenGL");
        hints();
        GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
        long window = GLFW.glfwCreateWindow(64, 64, "", MemoryUtil.NULL, MemoryUtil.NULL);
        if (window == MemoryUtil.NULL) throw new IllegalStateException("This computer does not offer OpenGL 3.3");
        GLFW.glfwMakeContextCurrent(window);
        GL.createCapabilities();
    }

    /** Asks for the same OpenGL version everywhere. */
    static void hints() {
        GLFW.glfwDefaultWindowHints();
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR, 3);
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR, 3);
        GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_PROFILE, GLFW.GLFW_OPENGL_CORE_PROFILE);
        GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_FORWARD_COMPAT, GLFW.GLFW_TRUE);
    }

    private static boolean openSurfaceless() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            // LWJGL's own wrapper rejects a null display, which is what this platform requires.
            long open = EGL.getCapabilities().eglGetPlatformDisplay;
            if (open == MemoryUtil.NULL) return false;
            long display = JNI.callPPP(SURFACELESS, EGL_DEFAULT_DISPLAY, MemoryUtil.NULL, open);
            var major = stack.mallocInt(1);
            var minor = stack.mallocInt(1);
            if (display == MemoryUtil.NULL || !eglInitialize(display, major, minor)) return false;
            EGL.createDisplayCapabilities(display, major.get(0), minor.get(0));
            eglBindAPI(EGL_OPENGL_API);
            var configs = stack.mallocPointer(1);
            var count = stack.mallocInt(1);
            eglChooseConfig(display, stack.ints(EGL_RENDERABLE_TYPE, EGL_OPENGL_BIT, EGL_SURFACE_TYPE, 0, EGL_NONE), configs, count);
            if (count.get(0) == 0) return false;
            long context = eglCreateContext(display, configs.get(0), EGL_NO_CONTEXT, stack.ints(EGL_CONTEXT_MAJOR_VERSION, 3, EGL_CONTEXT_MINOR_VERSION, 3,
                    EGL_CONTEXT_OPENGL_PROFILE_MASK, EGL_CONTEXT_OPENGL_CORE_PROFILE_BIT, EGL_NONE));
            if (!eglMakeCurrent(display, EGL_NO_SURFACE, EGL_NO_SURFACE, context)) return false;
            GL.createCapabilities();
            return true;
        } catch (UnsatisfiedLinkError e) {
            return false;
        }
    }
}
