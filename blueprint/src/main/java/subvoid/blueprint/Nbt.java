package subvoid.blueprint;

import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;

/** Writes Minecraft's binary tag format. Maps become compounds. Lists must hold values of one type. */
final class Nbt {
    private Nbt() {}

    static void write(Map<String, ?> root, OutputStream out) throws IOException {
        try (DataOutputStream data = new DataOutputStream(new GZIPOutputStream(out))) {
            data.writeByte(10);
            data.writeUTF("");
            value(root, data);
        }
    }

    private static int type(Object value) {
        return switch (value) {
            case Integer i -> 3;
            case Long l -> 4;
            case String s -> 8;
            case List<?> l -> 9;
            case Map<?, ?> m -> 10;
            case int[] a -> 11;
            default -> throw new IllegalArgumentException("No tag for " + value.getClass());
        };
    }

    private static void value(Object value, DataOutputStream out) throws IOException {
        switch (value) {
            case Integer i -> out.writeInt(i);
            case Long l -> out.writeLong(l);
            case String s -> out.writeUTF(s);
            case List<?> list -> {
                out.writeByte(list.isEmpty() ? 0 : type(list.getFirst()));
                out.writeInt(list.size());
                for (Object item : list) value(item, out);
            }
            case Map<?, ?> map -> {
                for (Map.Entry<?, ?> entry : map.entrySet()) {
                    out.writeByte(type(entry.getValue()));
                    out.writeUTF((String) entry.getKey());
                    value(entry.getValue(), out);
                }
                out.writeByte(0);
            }
            case int[] array -> {
                out.writeInt(array.length);
                for (int i : array) out.writeInt(i);
            }
            default -> throw new IllegalArgumentException("No tag for " + value.getClass());
        }
    }
}
