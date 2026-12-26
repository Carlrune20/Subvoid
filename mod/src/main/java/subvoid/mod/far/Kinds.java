package subvoid.mod.far;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Numbers for what the far land is made of. They are only good until the world closes, and files have names instead. */
final class Kinds {
    /** A block, in a biome that may color it. */
    record Kind(BlockState state, Biome biome) {}

    private static final String BETWEEN = "@";

    private final Registry<Biome> biomes;
    private final Map<Kind, Short> numbers = new ConcurrentHashMap<>();
    private final List<Kind> kinds = new ArrayList<>();

    Kinds(Registry<Biome> biomes) { this.biomes = biomes; }

    short number(BlockState state, Biome biome) {
        Kind kind = new Kind(state, biome);
        Short known = numbers.get(kind);
        return known != null ? known : add(kind);
    }

    private synchronized short add(Kind kind) {
        Short known = numbers.get(kind);
        if (known != null) return known;
        // Far more than anyone can build with. What comes after that looks like the first one
        if (kinds.size() == Short.MAX_VALUE) return 0;
        kinds.add(kind);
        numbers.put(kind, (short) (kinds.size() - 1));
        return (short) (kinds.size() - 1);
    }

    synchronized Kind kind(short number) { return kinds.get(number); }

    int biome(Kind kind) { return biomes.getId(kind.biome); }

    String name(short number) {
        Kind kind = kind(number);
        return BlockStateParser.serialize(kind.state) + BETWEEN + biomes.getKey(kind.biome);
    }

    /** The number of something from a file. What is no longer in the game becomes stone. */
    short read(String name) {
        int between = name.lastIndexOf(BETWEEN);
        Biome biome = biomes.get(ResourceLocation.parse(name.substring(between + 1)));
        BlockState state;
        try {
            state = BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), name.substring(0, between), false).blockState();
        } catch (CommandSyntaxException e) {
            state = Blocks.STONE.defaultBlockState();
        }
        return number(state, biome != null ? biome : biomes.iterator().next());
    }
}
