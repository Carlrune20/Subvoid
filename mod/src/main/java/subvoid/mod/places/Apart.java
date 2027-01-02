package subvoid.mod.places;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacementType;

/** Spreads places over the world like Minecraft does, but keeps them away from those of any number of other sets. Minecraft can do that with one. */
@SuppressWarnings("deprecation") // Minecraft marks its own exclusion zones that way, and has nothing else
public final class Apart extends RandomSpreadStructurePlacement {
    /** The name of the field is that of Minecraft, and what it says too: another set, and how many chunks to keep away from it. */
    public static final MapCodec<Apart> CODEC = RecordCodecBuilder.mapCodec(fields -> fields.group(
            Codec.intRange(2, 4096).fieldOf("spacing").forGetter(Apart::spacing),
            Codec.intRange(1, 4096).fieldOf("separation").forGetter(Apart::separation),
            Codec.intRange(0, Integer.MAX_VALUE).fieldOf("salt").forGetter(Apart::salt),
            ExclusionZone.CODEC.listOf().fieldOf("exclusion_zones").forGetter(placement -> placement.zones)).apply(fields, Apart::new));

    private final List<ExclusionZone> zones;

    public Apart(int spacing, int separation, int salt, List<ExclusionZone> zones) {
        super(spacing, separation, RandomSpreadType.LINEAR, salt);
        this.zones = zones;
    }

    @Override
    public boolean applyInteractionsWithOtherStructures(ChunkGeneratorStructureState state, int x, int z) {
        return zones.stream().noneMatch(zone -> state.hasStructureChunkInRange(zone.otherSet(), x, z, zone.chunkCount()));
    }

    @Override public StructurePlacementType<?> type() { return Places.APART.get(); }
}
