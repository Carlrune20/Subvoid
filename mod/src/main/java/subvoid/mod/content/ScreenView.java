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
 * @param columns how many letters fit across, or 0 if it is off
 */
public record ScreenView(List<String> lines, @Nullable String prompt, boolean secret, Computer.@Nullable Edit edit, int columns, int rows, int color) {
    public static final ScreenView OFF = new ScreenView(List.of(), null, false, null, 0, 0, 0);

    /** Anything a player can look at up close. */
    public interface Source {
        ScreenView view();
    }

    static ScreenView of(Computer computer, int color) {
        return new ScreenView(computer.screen(), computer.prompt(), computer.secret(), computer.edit(), computer.columns(), computer.rows(), color);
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
        if (edit == null) return;
        tag.putString("path", edit.path());
        tag.putString("text", edit.text());
    }

    static ScreenView read(CompoundTag tag) {
        if (!tag.contains("columns")) return OFF;
        String lines = tag.getString("lines");
        return new ScreenView(lines.isEmpty() ? List.of() : List.of(lines.split("\n", -1)), tag.contains("prompt") ? tag.getString("prompt") : null, tag.getBoolean("secret"),
                tag.contains("path") ? new Computer.Edit(tag.getString("path"), tag.getString("text")) : null, tag.getInt("columns"), tag.getInt("rows"), tag.getInt("color"));
    }
}
