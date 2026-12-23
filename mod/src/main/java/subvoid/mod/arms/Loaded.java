package subvoid.mod.arms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * What changes about a gun when it is used.
 *
 * @param ammo what the rounds are, which means nothing without any
 * @param shots all shots so far. Chance depends on it, and clients see from it which of their shots the server knows
 * @param dirt shots since it was cleaned
 */
public record Loaded(int rounds, Item ammo, int shots, int dirt, boolean jammed) {
    public static final Loaded NEW = new Loaded(0, Items.AIR, 0, 0, false);

    static final Codec<Loaded> CODEC = RecordCodecBuilder.create(i -> i.group(Codec.INT.fieldOf("rounds").forGetter(Loaded::rounds), BuiltInRegistries.ITEM.byNameCodec().optionalFieldOf("ammo", Items.AIR).forGetter(Loaded::ammo),
            Codec.INT.optionalFieldOf("shots", 0).forGetter(Loaded::shots), Codec.INT.optionalFieldOf("dirt", 0).forGetter(Loaded::dirt), Codec.BOOL.optionalFieldOf("jammed", false).forGetter(Loaded::jammed)).apply(i, Loaded::new));
    static final StreamCodec<RegistryFriendlyByteBuf, Loaded> STREAM = StreamCodec.composite(ByteBufCodecs.VAR_INT, Loaded::rounds, ByteBufCodecs.registry(Registries.ITEM), Loaded::ammo,
            ByteBufCodecs.VAR_INT, Loaded::shots, ByteBufCodecs.VAR_INT, Loaded::dirt, ByteBufCodecs.BOOL, Loaded::jammed, Loaded::new);

    Loaded fire(boolean jams) { return new Loaded(rounds - 1, ammo, shots + 1, dirt + 1, jams); }

    Loaded with(int rounds, Item ammo) { return new Loaded(rounds, ammo, shots, dirt, jammed); }

    Loaded cleared() { return new Loaded(rounds, ammo, shots, dirt, false); }

    Loaded cleaned() { return new Loaded(rounds, ammo, shots, 0, false); }
}
