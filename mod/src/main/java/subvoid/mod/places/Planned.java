package subvoid.mod.places;

import java.util.Optional;
import java.util.function.IntBinaryOperator;
import net.minecraft.world.level.levelgen.structure.Structure;

/** A structure that {@link Atlas} decides about. It knows where it would stand near a chunk, without asking whether it may. */
interface Planned {
    /**
     * @param site where it stands
     * @param size how many columns or sections it has
     * @param seed for all other choices about it
     */
    record Found(Siting.Site site, int size, long seed) {}

    /** What places of its kind are called. */
    String kind();

    /** The most level place for it, or nothing if there is none. The same for the same context.
     * @param ground heights from {@link Siting#ground}
     */
    Optional<Found> find(Structure.GenerationContext context, IntBinaryOperator ground);

    /** Which pieces it has there. */
    Plan plan(Found found);

    /** How strong it is, which can be known without planning every level. */
    default int strength(Found found) { return plan(found).strength(); }
}
