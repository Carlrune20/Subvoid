package subvoid.editor;

import java.util.Arrays;

/** A growing list of triangles or lines. */
final class Mesh {
    float[] data = new float[1024];
    int used;

    void add(float... values) {
        if (used + values.length > data.length) data = Arrays.copyOf(data, Math.max(data.length * 2, used + values.length));
        System.arraycopy(values, 0, data, used, values.length);
        used += values.length;
    }
}
