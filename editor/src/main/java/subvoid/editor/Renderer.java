package subvoid.editor;

import static org.lwjgl.opengl.GL33C.*;

import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;
import subvoid.api.BlockKey;

/** Draws a scene with OpenGL 3.3. The window and the previews without a window both use it. */
final class Renderer {
    /** Position and color with opacity. */
    static final int LINE_FLOATS = 7;

    private static final class Buffer {
        final int array = glGenVertexArrays(), data = glGenBuffers();
        final int floats;
        int vertices;

        Buffer(int... sizes) {
            floats = java.util.Arrays.stream(sizes).sum();
            glBindVertexArray(array);
            glBindBuffer(GL_ARRAY_BUFFER, data);
            int offset = 0;
            for (int i = 0; i < sizes.length; i++) {
                glEnableVertexAttribArray(i);
                glVertexAttribPointer(i, sizes[i], GL_FLOAT, false, floats * 4, offset * 4L);
                offset += sizes[i];
            }
        }

        void load(Mesh mesh, int usage) {
            glBindBuffer(GL_ARRAY_BUFFER, data);
            glBufferData(GL_ARRAY_BUFFER, java.util.Arrays.copyOf(mesh.data, mesh.used), usage);
            vertices = mesh.used / floats;
        }

        void draw(int kind) {
            if (vertices == 0) return;
            glBindVertexArray(array);
            glDrawArrays(kind, 0, vertices);
        }

        void delete() {
            glDeleteVertexArrays(array);
            glDeleteBuffers(data);
        }
    }

    private final Map<BlockKey, Buffer> sections = new HashMap<>();
    private final Buffer wires = blocks(), overlay = new Buffer(3, 4);
    private final int blockProgram, lineProgram;
    private int textures;

    Renderer() {
        blockProgram = program("""
                #version 330 core
                layout(location = 0) in vec3 position;
                layout(location = 1) in vec3 textureAt;
                layout(location = 2) in vec2 lighting;
                uniform mat4 view;
                out vec3 uv;
                out vec2 lit;
                void main() { uv = textureAt; lit = lighting; gl_Position = view * vec4(position, 1); }
                """, """
                #version 330 core
                in vec3 uv;
                in vec2 lit;
                uniform sampler2DArray blocks;
                uniform float ambient;
                out vec4 color;
                void main() {
                    vec4 base = texture(blocks, uv);
                    if (base.a < 0.1) discard;
                    // Rises slowly at first, as Minecraft's light levels do.
                    float lamp = lit.x / (4 - 3 * lit.x);
                    vec3 light = ambient * vec3(0.9, 0.97, 1.05) + lamp * vec3(1, 0.93, 0.8);
                    color = vec4(base.rgb * min(light, vec3(1.05)) * lit.y, base.a);
                }
                """);
        lineProgram = program("""
                #version 330 core
                layout(location = 0) in vec3 position;
                layout(location = 1) in vec4 tint;
                uniform mat4 view;
                out vec4 shade;
                void main() { shade = tint; gl_Position = view * vec4(position, 1); }
                """, """
                #version 330 core
                in vec4 shade;
                out vec4 color;
                void main() { color = shade; }
                """);
    }

    private static Buffer blocks() { return new Buffer(3, 3, 2); }

    void loadTextures(List<BufferedImage> images) {
        if (textures != 0) glDeleteTextures(textures);
        textures = glGenTextures();
        glBindTexture(GL_TEXTURE_2D_ARRAY, textures);
        int size = images.getFirst().getWidth();
        ByteBuffer data = BufferUtils.createByteBuffer(size * size * images.size() * 4);
        for (BufferedImage image : images)
            for (int i = 0; i < size * size; i++) {
                int color = image.getRGB(i % size, i / size);
                data.put((byte) (color >> 16)).put((byte) (color >> 8)).put((byte) color).put((byte) (color >> 24));
            }
        glTexImage3D(GL_TEXTURE_2D_ARRAY, 0, GL_RGBA8, size, size, images.size(), 0, GL_RGBA, GL_UNSIGNED_BYTE, data.flip());
        glGenerateMipmap(GL_TEXTURE_2D_ARRAY);
        glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MIN_FILTER, GL_NEAREST_MIPMAP_LINEAR);
        glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
    }

    /** Sends the changed parts of a scene to the graphics card. */
    void load(Scene scene, List<BlockKey> changed) {
        sections.entrySet().removeIf(e -> {
            if (scene.sections.containsKey(e.getKey())) return false;
            e.getValue().delete();
            return true;
        });
        for (BlockKey key : changed) sections.computeIfAbsent(key, k -> blocks()).load(scene.sections.get(key), GL_STATIC_DRAW);
        wires.load(scene.wires, GL_DYNAMIC_DRAW);
    }

    /** @param ambient how bright places without lamps are, from 0 to 1 */
    void draw(Camera camera, int width, int height, float ambient) {
        glViewport(0, 0, width, height);
        glClearColor(0.09f, 0.1f, 0.11f, 1);
        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
        glEnable(GL_DEPTH_TEST);
        glDisable(GL_CULL_FACE);
        glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        use(blockProgram, camera, width, height);
        glUniform1f(glGetUniformLocation(blockProgram, "ambient"), ambient);
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D_ARRAY, textures);
        for (Buffer section : sections.values()) section.draw(GL_TRIANGLES);
        wires.draw(GL_TRIANGLES);
    }

    /** Draws colored lines or triangles over the scene. */
    void drawOverlay(Mesh mesh, int kind, boolean throughWalls, Camera camera, int width, int height) {
        overlay.load(mesh, GL_STREAM_DRAW);
        use(lineProgram, camera, width, height);
        if (throughWalls) glDisable(GL_DEPTH_TEST);
        glDepthMask(false);
        overlay.draw(kind);
        glDepthMask(true);
        glEnable(GL_DEPTH_TEST);
    }

    private static void use(int program, Camera camera, int width, int height) {
        glUseProgram(program);
        glUniformMatrix4fv(glGetUniformLocation(program, "view"), false, camera.matrix((float) width / height).get(new float[16]));
    }

    private static int program(String vertex, String fragment) {
        int program = glCreateProgram();
        int[] types = {GL_VERTEX_SHADER, GL_FRAGMENT_SHADER};
        String[] sources = {vertex, fragment};
        for (int i = 0; i < 2; i++) {
            int shader = glCreateShader(types[i]);
            glShaderSource(shader, sources[i]);
            glCompileShader(shader);
            if (glGetShaderi(shader, GL_COMPILE_STATUS) == 0) throw new IllegalStateException(glGetShaderInfoLog(shader));
            glAttachShader(program, shader);
        }
        glLinkProgram(program);
        if (glGetProgrami(program, GL_LINK_STATUS) == 0) throw new IllegalStateException(glGetProgramInfoLog(program));
        return program;
    }
}
