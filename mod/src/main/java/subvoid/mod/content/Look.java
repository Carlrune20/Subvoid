package subvoid.mod.content;

import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

/**
 * What people see of a block on the move apart from its state.
 *
 * @param tint the color of its light, or white
 */
public record Look(PowerCell.Shown cells, int tint) {
    public static final Look PLAIN = new Look(PowerCell.Shown.EMPTY, 0xFFFFFF);

    static Look of(@Nullable BlockEntity entity) {
        return switch (entity) {
            case CellBank bank -> new Look(bank.shown(), PLAIN.tint);
            case Lights.Light light -> new Look(PowerCell.Shown.EMPTY, light.tint());
            case null, default -> PLAIN;
        };
    }

    /** For saving and sending. */
    int[] numbers() { return equals(PLAIN) ? new int[0] : new int[] {cells.filled(), cells.charged(), cells.steps(), tint}; }

    /** Older worlds have only the cells. */
    static Look of(int[] numbers) { return new Look(PowerCell.Shown.of(numbers), numbers.length > 3 ? numbers[3] : PLAIN.tint); }
}
