package subvoid.mod;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.event.ModifyDefaultComponentsEvent;

/** Whatever stacks to 64 in the game stacks to 128. What has a smaller limit keeps it. */
public final class Stacks {
    /** The most that fits in one slot. The game itself allows 99, see the mixins that use this. */
    public static final int MOST = 128;
    /** The limit that the game has for the size of any stack. It is written into its code in many places. */
    private static final int GAME_MOST = 99;

    private Stacks() {}

    static void enlarge(ModifyDefaultComponentsEvent event) {
        event.modifyMatching(item -> item.getDefaultMaxStackSize() == Item.DEFAULT_MAX_STACK_SIZE, item -> item.set(DataComponents.MAX_STACK_SIZE, MOST));
    }

    /** Turns the limit of the game into ours, and leaves any other limit alone. */
    public static int raise(int limit) { return limit == GAME_MOST ? MOST : limit; }
}
