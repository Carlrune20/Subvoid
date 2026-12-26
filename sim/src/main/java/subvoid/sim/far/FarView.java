package subvoid.sim.far;

import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Chooses which squares of the far land someone sees. Squares split into finer ones the closer they are.
 *
 * @param reach how many blocks away the land ends
 * @param detail how many cells away land is before the next rougher level begins. It is about how many cells fit into an eighth of the view
 */
public record FarView(double blockX, double blockZ, double reach, double detail) {
    private boolean splits(FarKey key) { return key.level() > 0 && key.away(blockX, blockZ) < detail * key.cell() / 2; }

    /** Goes through all squares that are needed, the roughest first, because they fill the view before anything else is there. */
    public void wanted(Consumer<FarKey> each) {
        for (int level = FarKey.ROUGHEST; level >= 0; level--) {
            int wanted = level;
            roots(root -> wanted(root, wanted, each));
        }
    }

    private void wanted(FarKey key, int level, Consumer<FarKey> each) {
        if (key.away(blockX, blockZ) >= reach) return;
        if (key.level() == level) each.accept(key);
        else if (splits(key)) for (int i = 0; i < 4; i++) wanted(key.child(i), level, each);
    }

    /** Goes through the squares to draw now. A rough one stands in for the finer ones in it until all of them are there. */
    public void drawn(Predicate<FarKey> ready, Consumer<FarKey> each) { roots(root -> drawn(root, ready, each)); }

    private void drawn(FarKey key, Predicate<FarKey> ready, Consumer<FarKey> each) {
        if (key.away(blockX, blockZ) >= reach) return;
        boolean split = splits(key), there = ready.test(key);
        if (there && !(split && parts(key, ready))) each.accept(key);
        else if (split) for (int i = 0; i < 4; i++) drawn(key.child(i), ready, each);
    }

    private boolean parts(FarKey key, Predicate<FarKey> ready) {
        for (int i = 0; i < 4; i++) {
            FarKey child = key.child(i);
            if (child.away(blockX, blockZ) < reach && !ready.test(child) && !(splits(child) && parts(child, ready))) return false;
        }
        return true;
    }

    private void roots(Consumer<FarKey> each) {
        FarKey first = FarKey.of(FarKey.ROUGHEST, (int) Math.floor(blockX - reach), (int) Math.floor(blockZ - reach)), last = FarKey.of(FarKey.ROUGHEST, (int) Math.floor(blockX + reach), (int) Math.floor(blockZ + reach));
        for (int x = first.x(); x <= last.x(); x++) for (int z = first.z(); z <= last.z(); z++) each.accept(new FarKey(FarKey.ROUGHEST, x, z));
    }
}
