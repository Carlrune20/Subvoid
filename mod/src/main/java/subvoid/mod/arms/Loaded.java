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
 */
public record Loaded(int rounds, Item ammo, int shots) {
    public static final Loaded NEW = new Loaded(0, Items.AIR, 0);

    static final Codec<Loaded> CODEC = RecordCodecBuilder.create(i -> i.group(Codec.INT.fieldOf("rounds").forGetter(Loaded::rounds), BuiltInRegistries.ITEM.byNameCodec().optionalFieldOf("ammo", Items.AIR).forGetter(Loaded::ammo),
            Codec.INT.optionalFieldOf("shots", 0).forGetter(Loaded::shots)).apply(i, Loaded::new));
    static final StreamCodec<RegistryFriendlyByteBuf, Loaded> STREAM = StreamCodec.composite(ByteBufCodecs.VAR_INT, Loaded::rounds, ByteBufCodecs.registry(Registries.ITEM), Loaded::ammo,
            ByteBufCodecs.VAR_INT, Loaded::shots, Loaded::new);

    Loaded fire() { return new Loaded(rounds - 1, ammo, shots + 1); }

    Loaded with(int rounds, Item ammo) { return new Loaded(rounds, ammo, shots); }
}
