package subvoid.mod.content;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** A machine with toothed wheels that chains can run on. Each wheel has a number and takes one chain. */
public interface Chained {
    BlockPos getBlockPos();

    /** The chains that end here. */
    Chains chains();

    /** The wheel with this number, or null. */
    @Nullable LooseGear wheel(int number);

    /** The middle of a wheel, in blocks from the corner of this block. */
    Vec3 hub(int number);

    /** What a wheel turns around. */
    Direction.Axis axle(int number);

    /** The rotation port or inner shaft that a wheel turns with. */
    String port(int number);

    /** The wheel that a site means by this name, or -1. */
    int named(String name);

    /** Speed of a wheel on the client. */
    double angle(int number, float partialTick);

    /** The wheel that someone points at, or -1. */
    int pointed(Player player, Vec3 point);

    /** Whether something is inside this machine where a chain between two of its wheels would run. */
    default boolean crowded(int from, int to) { return false; }

    /** Whether a panel closes the side where a straight chain would leave this block. Both points are in blocks from its corner, and the first is inside. */
    default boolean closed(Vec3 from, Vec3 to) { return false; }

    /** Takes that panel off. */
    default void open(Vec3 from, Vec3 to) {}

    /** Its chains are not the same as before. */
    void rechained();
}
