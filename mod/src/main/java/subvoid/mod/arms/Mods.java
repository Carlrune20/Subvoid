package subvoid.mod.arms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import subvoid.sim.arms.Gun;
import subvoid.sim.arms.Mod;

/**
 * What is fitted to a gun.
 *
 * @param laser the color of its laser, and of the lenses
 */
public record Mods(Set<Mod> fitted, int laser) {
    public static final int GREEN = 0x3DFF6A;
    public static final Mods NONE = new Mods(Set.of(), GREEN);

    private static final Codec<Mod> MOD = Codec.STRING.comapFlatMap(name -> Arrays.stream(Mod.values()).filter(mod -> name(mod).equals(name)).findFirst().map(DataResult::success).orElseGet(() -> DataResult.error(() -> "Nothing called " + name + " can be fitted to a gun")), Mods::name);
    static final Codec<Mods> CODEC = RecordCodecBuilder.create(i -> i.group(MOD.listOf().fieldOf("fitted").forGetter(mods -> List.copyOf(mods.fitted)), Codec.INT.optionalFieldOf("laser", GREEN).forGetter(Mods::laser)).apply(i, (fitted, laser) -> new Mods(Set.copyOf(fitted), laser)));
    static final StreamCodec<ByteBuf, Mods> STREAM = StreamCodec.composite(ByteBufCodecs.VAR_INT, Mods::bits, ByteBufCodecs.INT, Mods::laser, (bits, laser) -> new Mods(of(bits), laser));

    public Mods { fitted = Set.copyOf(fitted); }

    public static String name(Mod mod) { return mod.name().toLowerCase(Locale.ROOT); }

    public boolean has(Mod mod) { return fitted.contains(mod); }

    /** One number for every choice of what is fitted. */
    public int bits() {
        int bits = 0;
        for (Mod mod : fitted) bits |= 1 << mod.ordinal();
        return bits;
    }

    private static Set<Mod> of(int bits) {
        Set<Mod> fitted = EnumSet.noneOf(Mod.class);
        for (Mod mod : Mod.values()) if ((bits >> mod.ordinal() & 1) == 1) fitted.add(mod);
        return fitted;
    }

    /** The same with one more thing, which takes the place of whatever was there. */
    Mods with(Mod mod, int laser) {
        Set<Mod> now = EnumSet.of(mod);
        for (Mod other : fitted) if (other.place != mod.place) now.add(other);
        return new Mods(now, mod == Mod.LASER ? laser : this.laser);
    }

    Mods without(Mod mod) {
        Set<Mod> now = EnumSet.noneOf(Mod.class);
        for (Mod other : fitted) if (other != mod) now.add(other);
        return new Mods(now, laser);
    }

    Gun on(Gun gun) {
        for (Mod mod : Mod.values()) if (has(mod)) gun = mod.on(gun);
        return gun;
    }
}
