package subvoid.mod.places;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import java.util.function.IntBinaryOperator;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

/** Several buildings that belong together. What they are is up to its {@link CompoundKind}. */
public final class Compound extends Structure implements Planned {
    public static final MapCodec<Compound> CODEC = RecordCodecBuilder.mapCodec(fields -> fields.group(settingsCodec(fields), CompoundKind.CODEC.fieldOf("kind").forGetter(compound -> compound.kind)).apply(fields, Compound::new));

    private final CompoundKind kind;

    public Compound(StructureSettings settings, CompoundKind kind) {
        super(settings);
        this.kind = kind;
    }

    @Override public StructureType<?> type() { return Places.COMPOUND.get(); }

    @Override protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) { return Atlas.stub(this, context); }

    @Override public String kind() { return kind.getSerializedName(); }

    @Override
    public Optional<Found> find(GenerationContext context, IntBinaryOperator ground) {
        // Someone who just arrived should not walk into an army
        if (Math.hypot(context.chunkPos().getMiddleBlockX(), context.chunkPos().getMiddleBlockZ()) < kind.away) return Optional.empty();
        RandomSource random = context.random();
        Siting siting = new Siting(context, ground);
        for (int size = kind.smallest + random.nextInt(kind.largest - kind.smallest + 1); size >= kind.smallest; size--) {
            Siting.Site site = siting.find(kind.size(size), kind.uneven, random);
            if (site != null) return Optional.of(new Found(site, size, random.nextLong()));
        }
        return Optional.empty();
    }

    @Override public Plan plan(Found found) { return kind.plan(found.size(), RandomSource.create(found.seed())); }
    @Override public int strength(Found found) { return kind.strength; }
}
