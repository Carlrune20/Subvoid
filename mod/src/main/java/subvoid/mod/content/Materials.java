package subvoid.mod.content;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;
import org.jetbrains.annotations.Nullable;
import subvoid.api.MaterialProfile;
import subvoid.mod.Subvoid;

/** Material profiles, loaded from {@code data/subvoid/data_maps/block/material.json} and sent to clients. */
public final class Materials {
    private static final Codec<MaterialProfile> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("breach_tier").forGetter(MaterialProfile::breachTier),
            Codec.FLOAT.fieldOf("toughness").forGetter(MaterialProfile::toughness),
            Codec.FLOAT.fieldOf("reflectivity").forGetter(MaterialProfile::reflectivity),
            Codec.FLOAT.fieldOf("roughness").forGetter(MaterialProfile::roughness),
            Codec.FLOAT.fieldOf("wetness").forGetter(MaterialProfile::wetness),
            Codec.FLOAT.fieldOf("absorb_low").forGetter(MaterialProfile::absorbLow),
            Codec.FLOAT.fieldOf("absorb_mid").forGetter(MaterialProfile::absorbMid),
            Codec.FLOAT.fieldOf("absorb_high").forGetter(MaterialProfile::absorbHigh),
            Codec.FLOAT.fieldOf("sound_loss").forGetter(MaterialProfile::soundLoss)).apply(i, MaterialProfile::new));

    public static final DataMapType<Block, MaterialProfile> TYPE =
            DataMapType.builder(Subvoid.id("material"), Registries.BLOCK, CODEC).synced(CODEC, true).build();

    private Materials() {}

    public static void register(RegisterDataMapTypesEvent event) { event.register(TYPE); }

    public static @Nullable MaterialProfile of(Block block) { return BuiltInRegistries.BLOCK.wrapAsHolder(block).getData(TYPE); }
}
