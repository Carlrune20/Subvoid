package subvoid.mod.sky;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.neoforged.neoforge.registries.DataPackRegistryEvent;
import subvoid.mod.Subvoid;
import subvoid.sim.sky.SkyPart;
import subvoid.sim.sky.SkySchedule.When;

/** A sky from {@code data/<pack>/subvoid/sky}, as a list of colors and numbers by the names in {@link SkyPart}. */
public record Sky(When when, float[] values) {
    public static final ResourceKey<Registry<Sky>> REGISTRY = ResourceKey.createRegistryKey(Subvoid.id("sky"));
    private static final String WHEN = "when";
    private static final Codec<Sky> CODEC = Codec.unboundedMap(Codec.STRING, Codec.either(Codec.FLOAT, Codec.STRING)).comapFlatMap(Sky::read, Sky::write);

    public static void register(DataPackRegistryEvent.NewRegistry event) { event.dataPackRegistry(REGISTRY, CODEC, CODEC); }

    private static DataResult<Sky> read(Map<String, Either<Float, String>> file) {
        float[] values = new float[SkyPart.VALUES];
        Set<String> unknown = new HashSet<>(file.keySet());
        unknown.remove(WHEN);
        try {
            When when = When.valueOf(text(file, WHEN).toUpperCase(Locale.ROOT));
            for (SkyPart part : SkyPart.values()) {
                if (part.color != null && unknown.remove(part.color)) {
                    int color = Integer.parseInt(text(file, part.color).substring(1), 16);
                    for (int i = 0; i < 3; i++) values[part.start() + i] = (color >> 16 - 8 * i & 255) / 255f;
                }
                for (int i = 0; i < part.numbers.size(); i++) {
                    SkyPart.Number number = part.numbers.get(i);
                    var found = file.get(number.name());
                    unknown.remove(number.name());
                    values[part.firstNumber() + i] = found == null ? number.usual() : found.left().orElseThrow(() -> new IllegalArgumentException(number.name() + " must be a number"));
                }
            }
            return unknown.isEmpty() ? DataResult.success(new Sky(when, values)) : DataResult.error(() -> "A sky knows nothing about " + unknown);
        } catch (IllegalArgumentException | IndexOutOfBoundsException e) {
            return DataResult.error(() -> "Not a sky: " + e.getMessage());
        }
    }

    private static String text(Map<String, Either<Float, String>> file, String name) {
        return file.getOrDefault(name, Either.left(0f)).right().orElseThrow(() -> new IllegalArgumentException(name + " must be a text"));
    }

    private Map<String, Either<Float, String>> write() {
        Map<String, Either<Float, String>> file = new LinkedHashMap<>();
        file.put(WHEN, Either.right(when.name().toLowerCase(Locale.ROOT)));
        for (SkyPart part : SkyPart.values()) {
            int at = part.start();
            if (part.color != null) file.put(part.color, Either.right(String.format(Locale.ROOT, "#%02x%02x%02x", whole(values[at]), whole(values[at + 1]), whole(values[at + 2]))));
            List<SkyPart.Number> numbers = part.numbers;
            for (int i = 0; i < numbers.size(); i++) file.put(numbers.get(i).name(), Either.left(values[part.firstNumber() + i]));
        }
        return file;
    }

    private static int whole(float value) { return Math.round(value * 255); }
}
