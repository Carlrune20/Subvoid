package subvoid.mod.places;

import com.mojang.serialization.MapCodec;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

/** A small building that nobody uses anymore. Some have a cellar. {@link Wear} makes each of them fall apart in its own way. */
public final class Ruin extends Structure {
    public static final MapCodec<Ruin> CODEC = simpleCodec(Ruin::new);
    static final String FOLDER = "ruin";
    private static final String CELLAR = "_cellar";
    private static final int UNEVEN = 6;
    /** Of a hundred. */
    private static final int CELLARS = 65;

    static final List<String> KINDS = List.of("homestead", "filling", "relay", "checkpoint", "pumphouse", "garage", "lookout", "refuge", "tent_signals", "tent_medical", "tent_stores");

    /** Nobody digs under a tent. */
    static boolean digs(String kind) { return !kind.startsWith("tent_"); }

    public Ruin(StructureSettings settings) { super(settings); }

    @Override public StructureType<?> type() { return Places.RUIN.get(); }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        RandomSource random = context.random();
        String kind = Plan.pick(KINDS, random);
        boolean cellar = random.nextInt(100) < CELLARS && digs(kind);
        Siting.Site site = new Siting(context, Siting.ground(context)).find(Part.get(FOLDER + "/" + kind).size(), UNEVEN, random, clear(context));
        if (site == null) return Optional.empty();
        long seed = random.nextLong();
        return Optional.of(new GenerationStub(site.box().getCenter().atY(site.origin().getY()), builder -> Warehouse.pieces(site.box(), site.origin(), site.quarters(), plan(kind, cellar), RandomSource.create(seed)).forEach(builder::addPiece)));
    }

    /** Where no high-voltage line stands. */
    static Predicate<BoundingBox> clear(GenerationContext context) {
        Atlas atlas = Atlas.of(context);
        return atlas == null ? box -> true : atlas::clear;
    }

    static Plan plan(String kind, boolean cellar) {
        Plan.Builder b = new Plan.Builder(FOLDER);
        b.add(kind, 0, 0, 0);
        // The ceiling of a cellar is the floor of the building
        if (cellar) b.add(kind + CELLAR, 0, -depth(kind), 0);
        return b.plan(Puzzle.EASIEST, Part.get(FOLDER + "/" + kind).size());
    }

    /** How far the floor of the cellar is under that of the building. A mark says it, because some pieces go on above that. */
    private static int depth(String kind) {
        Part part = Part.get(FOLDER + "/" + kind + CELLAR);
        return part.gaps().stream().filter(gap -> gap.name().equals("floor")).mapToInt(gap -> gap.at().y()).findFirst().orElseThrow(() -> new IllegalStateException("No mark for the floor over " + kind));
    }
}
