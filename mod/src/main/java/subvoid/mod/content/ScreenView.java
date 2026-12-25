package subvoid.mod.content;

import java.util.List;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;
import subvoid.sim.shell.Computer;

/**
 * What a computer shows.
 *
 * @param prompt what stands before the line being typed, or null while it is busy
 * @param secret whether what is typed must not be shown
 * @param keys whether each key counts by itself, because a program takes the whole screen
 * @param fill what should stand on the line being typed, each time {@code fills} changes
 * @param columns how many letters fit across, or 0 if it is off
 */
public record ScreenView(List<String> lines, @Nullable String prompt, boolean secret, Computer.@Nullable Edit edit, int columns, int rows, int color, boolean keys, String fill, int fills) {
    public static final ScreenView OFF = new ScreenView(List.of(), null, false, null, 0, 0, 0, false, "", 0);

    /** Anything a player can look at up close. */
    public interface Source {
        ScreenView view();
    }

    /** @param color what it is unless someone chose another at the keyboard */
    static ScreenView of(Computer computer, int color) {
        return new ScreenView(computer.screen(), computer.prompt(), computer.secret(), computer.edit(), computer.columns(), computer.rows(), computer.color() == null ? color : computer.color().rgb, computer.keys(), computer.fill(), computer.fills());
    }

    public boolean on() { return columns > 0; }

    void write(CompoundTag tag) {
        if (!on()) return;
        tag.putInt("columns", columns);
        tag.putInt("rows", rows);
        tag.putInt("color", color);
        tag.putString("lines", String.join("\n", lines));
        if (prompt != null) tag.putString("prompt", prompt);
        if (secret) tag.putBoolean("secret", true);
        if (keys) tag.putBoolean("keys", true);
        tag.putString("fill", fill);
        tag.putInt("fills", fills);
        if (edit == null) return;
        tag.putString("path", edit.path());
        tag.putString("text", edit.text());
    }

    static ScreenView read(CompoundTag tag) {
        if (!tag.contains("columns")) return OFF;
        String lines = tag.getString("lines");
        return new ScreenView(lines.isEmpty() ? List.of() : List.of(lines.split("\n", -1)), tag.contains("prompt") ? tag.getString("prompt") : null, tag.getBoolean("secret"),
                tag.contains("path") ? new Computer.Edit(tag.getString("path"), tag.getString("text")) : null, tag.getInt("columns"), tag.getInt("rows"), tag.getInt("color"), tag.getBoolean("keys"), tag.getString("fill"), tag.getInt("fills"));
    }
}
