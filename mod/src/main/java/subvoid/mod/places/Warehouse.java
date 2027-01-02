package subvoid.mod.places;

import com.mojang.serialization.MapCodec;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.IntBinaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureType;
import subvoid.api.BlockKey;
import subvoid.api.Wire;
import subvoid.mod.Convert;
import subvoid.mod.content.Router;
import subvoid.mod.wiring.Wiring;

/** A warehouse or a depot on the most level place nearby. There is none where all of the ground is too steep or too wet. */
public final class Warehouse extends Structure implements Planned {
    public static final MapCodec<Warehouse> CODEC = simpleCodec(Warehouse::new);

    /** The ground under it may be this uneven, from the lowest to the highest place, in blocks. The slope around it makes up for that. */
    private static final int UNEVEN = 9;
    /** One of this many is a depot although there is room for more. */
    private static final int DEPOTS = 4;

    public Warehouse(StructureSettings settings) { super(settings); }

    @Override public StructureType<?> type() { return Places.WAREHOUSE.get(); }

    @Override protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) { return Atlas.stub(this, context); }

    @Override public String kind() { return "warehouse"; }

    @Override
    public Optional<Found> find(GenerationContext context, IntBinaryOperator ground) {
        RandomSource random = context.random();
        int bays = random.nextInt(DEPOTS) == 0 ? 0 : Plan.FEWEST + random.nextInt(Plan.MOST - Plan.FEWEST + 1);
        Siting siting = new Siting(context, ground);
        Siting.Site site = siting.find(Plan.size(bays), UNEVEN, random);
        for (int fewer = bays - 1; site == null && bays > 0; fewer--) {
            bays = fewer < Plan.FEWEST ? 0 : fewer;
            site = siting.find(Plan.size(bays), UNEVEN, random);
        }
        return site == null ? Optional.empty() : Optional.of(new Found(site, bays, random.nextLong()));
    }

    @Override public Plan plan(Found found) { return Plan.of(found.size(), RandomSource.create(found.seed())); }

    /** For a building that is not in the {@link Atlas}. */
    static List<StructurePiece> pieces(BoundingBox box, BlockPos origin, int quarters, Plan plan, RandomSource random) { return pieces(box, origin, quarters, plan, random, Atlas.NOWHERE); }

    /** All pieces, with the one that levels the ground first.
     * @param origin the corner that it turns about, on the height of the floor
     * @param site its id in the {@link Atlas}, or {@link Atlas#NOWHERE}
     */
    static List<StructurePiece> pieces(BoundingBox box, BlockPos origin, int quarters, Plan plan, RandomSource random, long site) {
        BlockKey corner = Convert.key(origin);
        // The rest of the building is the same whether its wires are laid out or not
        RandomSource wiring = RandomSource.create(random.nextLong());
        List<Wire> wires = Outline.wanted() ? List.of() : Joiner.join(plan, wiring).stream().map(wire -> Wiring.moved(wire, wire.id(), quarters, corner)).toList();
        List<StructurePiece> pieces = new ArrayList<>();
        int wall = random.nextInt(PartPiece.WALLS.size());
        long seed = random.nextLong();
        // The first place of a region can reach a little over its edge
        int region = Router.region(box.getCenter().offset(16, 0, 16));
        for (Plan.Spot spot : plan.spots()) pieces.add(new PartPiece(spot.part(), Convert.pos(spot.at().turned(quarters).plus(corner)), (quarters + spot.quarters()) % 4, wall, seed, plan.strength(), Deep.level(spot), region, site));
        pieces.addFirst(new GroundPiece(box, origin.getY(), plan.gravel(), wires, BoundingBox.encapsulatingBoxes(pieces.stream().map(StructurePiece::getBoundingBox)::iterator).orElse(box)));
        return pieces;
    }
}
