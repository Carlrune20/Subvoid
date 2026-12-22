package spike;

import static org.lwjgl.egl.EGL15.*;
import static org.lwjgl.opengl.GL33C.*;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.ByteBuffer;
import java.util.Random;
import javax.imageio.ImageIO;
import org.lwjgl.BufferUtils;
import org.lwjgl.egl.EGL;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.MemoryStack;

/** Phase 0 test: can a room be drawn to a PNG with no display and no graphics card? */
public final class PreviewSpike {
    static final int W = 1280, H = 720, FLOATS = 9;
    static final int CONCRETE = 0, FLOOR = 1, METAL = 2, LAMP = 3, WIRE_RED = 4, WIRE_BLACK = 5, LAYERS = 6;
    static final int PLATFORM_SURFACELESS_MESA = 0x31DD;

    static float[] mesh = new float[1 << 16];
    static int used;

    public static void main(String[] args) throws Exception {
        long t0 = System.nanoTime();
        openContext();
        System.out.println("renderer: " + glGetString(GL_RENDERER));
        System.out.println("version:  " + glGetString(GL_VERSION));

        glBindFramebuffer(GL_FRAMEBUFFER, framebuffer(4));
        int msaa = glGetInteger(GL_FRAMEBUFFER_BINDING);
        glBindTexture(GL_TEXTURE_2D_ARRAY, textures());
        buildRoom();
        glBindVertexArray(glGenVertexArrays());
        glBindBuffer(GL_ARRAY_BUFFER, glGenBuffers());
        glBufferData(GL_ARRAY_BUFFER, java.util.Arrays.copyOf(mesh, used), GL_STATIC_DRAW);
        int[] sizes = {3, 3, 3};
        for (int i = 0; i < 3; i++) {
            glEnableVertexAttribArray(i);
            glVertexAttribPointer(i, sizes[i], GL_FLOAT, false, FLOATS * 4, i * 12L);
        }
        int program = program();
        glUseProgram(program);
        glEnable(GL_DEPTH_TEST);
        glViewport(0, 0, W, H);
        System.out.printf("setup:    %d ms%n", (System.nanoTime() - t0) / 1_000_000);

        float[][] eyes = {{11.5f, 7.5f, 14f}, {6.3f, 2.6f, 6.3f}};
        float[][] targets = {{4f, 1.6f, 3f}, {0.5f, 3.4f, 0.5f}};
        for (int i = 0; i < eyes.length; i++) {
            long t = System.nanoTime();
            glBindFramebuffer(GL_FRAMEBUFFER, msaa);
            glClearColor(0.05f, 0.06f, 0.07f, 1);
            glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
            glUniformMatrix4fv(glGetUniformLocation(program, "viewProj"), true, viewProj(eyes[i], targets[i]));
            glDrawArrays(GL_TRIANGLES, 0, used / FLOATS);
            save(msaa, new File(args[0], "preview-" + (i + 1) + ".png"));
            System.out.printf("frame %d:  %d ms%n", i + 1, (System.nanoTime() - t) / 1_000_000);
        }
        int error = glGetError();
        if (error != GL_NO_ERROR) throw new IllegalStateException("GL error " + error);
    }

    static void openContext() {
        // LWJGL's wrapper rejects a null native display, which is what this platform requires.
        long display = org.lwjgl.system.JNI.callPPP(PLATFORM_SURFACELESS_MESA, EGL_DEFAULT_DISPLAY, 0L,
                EGL.getCapabilities().eglGetPlatformDisplay);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var major = stack.mallocInt(1);
            var minor = stack.mallocInt(1);
            if (!eglInitialize(display, major, minor)) throw new IllegalStateException("eglInitialize failed");
            EGL.createDisplayCapabilities(display, major.get(0), minor.get(0));
            eglBindAPI(EGL_OPENGL_API);
            var configs = stack.mallocPointer(1);
            var count = stack.mallocInt(1);
            eglChooseConfig(display, stack.ints(EGL_RENDERABLE_TYPE, EGL_OPENGL_BIT, EGL_SURFACE_TYPE, 0, EGL_NONE), configs, count);
            if (count.get(0) == 0) throw new IllegalStateException("no EGL config");
            long context = eglCreateContext(display, configs.get(0), EGL_NO_CONTEXT, stack.ints(
                    EGL_CONTEXT_MAJOR_VERSION, 3, EGL_CONTEXT_MINOR_VERSION, 3,
                    EGL_CONTEXT_OPENGL_PROFILE_MASK, EGL_CONTEXT_OPENGL_CORE_PROFILE_BIT, EGL_NONE));
            if (!eglMakeCurrent(display, EGL_NO_SURFACE, EGL_NO_SURFACE, context))
                throw new IllegalStateException("eglMakeCurrent failed: " + eglGetError());
        }
        GL.createCapabilities();
    }

    static int framebuffer(int samples) {
        int fbo = glGenFramebuffers();
        glBindFramebuffer(GL_FRAMEBUFFER, fbo);
        int[][] parts = {{GL_RGBA8, GL_COLOR_ATTACHMENT0}, {GL_DEPTH_COMPONENT24, GL_DEPTH_ATTACHMENT}};
        for (int[] part : parts) {
            int buffer = glGenRenderbuffers();
            glBindRenderbuffer(GL_RENDERBUFFER, buffer);
            glRenderbufferStorageMultisample(GL_RENDERBUFFER, samples, part[0], W, H);
            glFramebufferRenderbuffer(GL_FRAMEBUFFER, part[1], GL_RENDERBUFFER, buffer);
        }
        if (glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE)
            throw new IllegalStateException("framebuffer incomplete");
        return fbo;
    }

    static void save(int source, File file) throws Exception {
        int resolved = framebuffer(0);
        glBindFramebuffer(GL_READ_FRAMEBUFFER, source);
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, resolved);
        glBlitFramebuffer(0, 0, W, H, 0, 0, W, H, GL_COLOR_BUFFER_BIT, GL_NEAREST);
        glBindFramebuffer(GL_FRAMEBUFFER, resolved);
        ByteBuffer pixels = BufferUtils.createByteBuffer(W * H * 4);
        glReadPixels(0, 0, W, H, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
        glDeleteFramebuffers(resolved);
        BufferedImage image = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < H; y++)
            for (int x = 0; x < W; x++) {
                int i = (x + (H - 1 - y) * W) * 4;
                image.setRGB(x, y, (pixels.get(i) & 255) << 16 | (pixels.get(i + 1) & 255) << 8 | pixels.get(i + 2) & 255);
            }
        ImageIO.write(image, "png", file);
    }

    /** Placeholder 16x16 textures, one array layer each. */
    static int textures() {
        int[] base = {0x74777A, 0x4C5052, 0x5D6A70, 0xFFF1C8, 0xA02C24, 0x25282A};
        int texture = glGenTextures();
        glBindTexture(GL_TEXTURE_2D_ARRAY, texture);
        ByteBuffer data = BufferUtils.createByteBuffer(16 * 16 * LAYERS * 4);
        Random random = new Random(7);
        for (int layer = 0; layer < LAYERS; layer++)
            for (int i = 0; i < 256; i++) {
                int x = i % 16, y = i / 16;
                int shade = layer == LAMP ? 0 : random.nextInt(15) - 7;
                boolean seam = layer == FLOOR && (x == 0 || y == 0) || layer == METAL && (x == 0 || x == 15 || y == 0 || y == 15);
                if (seam) shade -= 22;
                for (int shift = 16; shift >= 0; shift -= 8)
                    data.put((byte) Math.clamp((base[layer] >> shift & 255) + shade, 0, 255));
                data.put((byte) 255);
            }
        glTexImage3D(GL_TEXTURE_2D_ARRAY, 0, GL_RGBA8, 16, 16, LAYERS, 0, GL_RGBA, GL_UNSIGNED_BYTE, data.flip());
        glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        return texture;
    }

    static void buildRoom() {
        for (int x = 0; x < 8; x++)
            for (int z = 0; z < 7; z++) block(x, -1, z, FLOOR);
        for (int y = 0; y < 4; y++) {
            for (int x = -1; x < 8; x++) if (!(x == 5 && y < 2)) block(x, y, -1, CONCRETE);
            for (int z = 0; z < 7; z++) block(-1, y, z, CONCRETE);
        }
        box(5, 0, -0.6f, 6, 2, -0.4f, METAL);
        box(3.5f, 3.75f, 0, 4.5f, 4, 0.25f, LAMP);
        block(0, 0, 5, METAL);
        // 2x2x2 pixel wires, 1/8 block thick, in the corner where the walls meet the top edge.
        float p = 1 / 8f;
        box(0, 1, 5.5f, p, 4, 5.5f + p, WIRE_RED);
        box(0, 4 - p, 0, p, 4, 5.5f, WIRE_RED);
        box(p, 4 - p, 0, 3.5f, 4, p, WIRE_RED);
        box(0, 1, 5.75f, p, 4 - p, 5.75f + p, WIRE_BLACK);
        box(0, 4 - 2 * p, 0, p, 4 - p, 5.75f, WIRE_BLACK);
        box(p, 4 - 2 * p, 0, 5.5f, 4 - p, p, WIRE_BLACK);
        box(5.5f, 2, 0, 5.5f + p, 4 - p, p, WIRE_BLACK);
    }

    static void block(int x, int y, int z, int layer) { box(x, y, z, x + 1, y + 1, z + 1, layer); }

    static void box(float x0, float y0, float z0, float x1, float y1, float z1, int layer) {
        float[] lo = {x0, y0, z0}, hi = {x1, y1, z1};
        for (int axis = 0; axis < 3; axis++)
            for (int side = 0; side < 2; side++) {
                int u = axis == 0 ? 2 : 0, v = axis == 1 ? 2 : 1;
                for (int corner : new int[] {0, 1, 2, 2, 1, 3}) {
                    float[] position = new float[3], normal = new float[3];
                    position[axis] = side == 0 ? lo[axis] : hi[axis];
                    position[u] = (corner & 1) == 0 ? lo[u] : hi[u];
                    position[v] = (corner & 2) == 0 ? lo[v] : hi[v];
                    normal[axis] = side * 2 - 1;
                    if (used + FLOATS > mesh.length) mesh = java.util.Arrays.copyOf(mesh, mesh.length * 2);
                    for (float f : position) mesh[used++] = f;
                    for (float f : normal) mesh[used++] = f;
                    mesh[used++] = position[u];
                    mesh[used++] = -position[v];
                    mesh[used++] = layer;
                }
            }
    }

    static int program() {
        int program = glCreateProgram();
        shader(program, GL_VERTEX_SHADER, """
                #version 330 core
                layout(location = 0) in vec3 position;
                layout(location = 1) in vec3 normalIn;
                layout(location = 2) in vec3 uvIn;
                uniform mat4 viewProj;
                out vec3 world, normal, uv;
                void main() { world = position; normal = normalIn; uv = uvIn; gl_Position = viewProj * vec4(position, 1); }
                """);
        shader(program, GL_FRAGMENT_SHADER, """
                #version 330 core
                in vec3 world, normal, uv;
                uniform sampler2DArray blocks;
                out vec4 color;
                void main() {
                    vec3 base = texture(blocks, uv).rgb;
                    vec3 toLamp = vec3(4, 3.6, 0.6) - world;
                    float lamp = max(dot(normal, normalize(toLamp)), 0) * 5 / (1 + dot(toLamp, toLamp));
                    float sky = 0.42 + 0.14 * normal.y + 0.06 * normal.x;
                    vec3 lit = base * (sky * vec3(0.85, 0.95, 1.05) + lamp * vec3(1, 0.86, 0.6));
                    color = vec4(uv.z > 2.5 && uv.z < 3.5 ? base : lit, 1);
                }
                """);
        glLinkProgram(program);
        if (glGetProgrami(program, GL_LINK_STATUS) == 0) throw new IllegalStateException(glGetProgramInfoLog(program));
        return program;
    }

    static void shader(int program, int type, String source) {
        int shader = glCreateShader(type);
        glShaderSource(shader, source);
        glCompileShader(shader);
        if (glGetShaderi(shader, GL_COMPILE_STATUS) == 0) throw new IllegalStateException(glGetShaderInfoLog(shader));
        glAttachShader(program, shader);
    }

    /** Row-major view-projection matrix, 60 degree vertical field of view. */
    static float[] viewProj(float[] eye, float[] target) {
        float[] f = unit(target[0] - eye[0], target[1] - eye[1], target[2] - eye[2]);
        float[] s = unit(-f[2], 0, f[0]);
        float[] u = {s[1] * f[2] - s[2] * f[1], s[2] * f[0] - s[0] * f[2], s[0] * f[1] - s[1] * f[0]};
        float near = 0.05f, far = 100, scale = (float) (1 / Math.tan(Math.toRadians(30))), aspect = (float) W / H;
        float a = (far + near) / (near - far), b = 2 * far * near / (near - far);
        float es = dot(s, eye), eu = dot(u, eye), ef = dot(f, eye);
        float sx = scale / aspect;
        return new float[] {
            s[0] * sx, s[1] * sx, s[2] * sx, -es * sx,
            u[0] * scale, u[1] * scale, u[2] * scale, -eu * scale,
            -f[0] * a, -f[1] * a, -f[2] * a, ef * a + b,
            f[0], f[1], f[2], -ef};
    }

    static float[] unit(float x, float y, float z) {
        float length = (float) Math.sqrt(x * x + y * y + z * z);
        return new float[] {x / length, y / length, z / length};
    }

    static float dot(float[] a, float[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }
}
