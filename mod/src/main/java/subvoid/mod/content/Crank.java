package subvoid.mod.content;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import subvoid.api.RotationResult;
import subvoid.api.RotationSpec;

/** Turns a shaft for as long as someone holds the use button on it. It lets go as soon as a machine turns the shaft. */
public final class Crank extends Machines.Turning {
    /** How long one push lasts. A held button pushes every four ticks. */
    private static final int PUSH_TICKS = 8, CLICK_TICKS = 10;

    private final double speed, torque;
    /** How many people can turn it together. */
    private final int places;
    /** Ticks until each person has let go. */
    private final Map<UUID, Integer> people = new HashMap<>();
    /** 1 if they turn it clockwise and -1 if they do not, as they see it. */
    private int way = 1;

    private Crank(BlockPos pos, BlockState state, double speed, double torque, int places) {
        super(pos, state);
        this.speed = speed;
        this.torque = torque;
        this.places = places;
    }

    static Crank valve(BlockPos pos, BlockState state) { return new Crank(pos, state, 40, 12, 1); }

    static Crank winch(BlockPos pos, BlockState state) { return new Crank(pos, state, 20, 30, 2); }

    /** What a turn clockwise is about the world's axis, for someone who looks at a shaft from this side. 1 or -1. */
    private static int clockwise(Direction side) { return side.getAxisDirection() == Direction.AxisDirection.NEGATIVE ? 1 : -1; }

    /** Which way people turn a machine with its shaft at the back: 1 if it is clockwise from behind, -1 if it is not, and 0 if they do not turn it. */
    static int way(RotationResult turning, Direction front) { return turning.hand() ? (int) Math.signum(turning.rpm()) * clockwise(front.getOpposite()) : 0; }

    /** The side that people stand on. */
    public Direction front() { return Bearing.front(getBlockState()); }

    @Override public boolean usable() { return true; }

    /** Someone who sneaks turns it the other way. */
    @Override
    public void use(Player player) {
        int to = player.isSecondaryUseActive() ? -1 : 1;
        if (to != way) people.clear();
        way = to;
        if (people.size() < places || people.containsKey(player.getUUID())) people.put(player.getUUID(), PUSH_TICKS);
        String trouble = switch (turning().state()) {
            case STALLED -> "heavy";
            case JAMMED -> "jammed";
            case TURNING -> turning().hand() ? "" : "machine";
            case IDLE -> "";
        };
        if (!trouble.isEmpty()) player.displayClientMessage(Component.translatable("subvoid.crank." + trouble), true);
    }

    @Override
    protected void run(Outbox outbox) {
        people.replaceAll((person, left) -> left - 1);
        people.values().removeIf(left -> left <= 0);
        active(!people.isEmpty());
        if (turning().hand() && !people.isEmpty() && level.getGameTime() % CLICK_TICKS == 0) level.playSound(null, worldPosition, SoundEvents.CHAIN_STEP, SoundSource.BLOCKS, 0.5f, 0.8f);
    }

    @Override public RotationSpec rotation(String port) { return people.isEmpty() ? RotationSpec.NONE : RotationSpec.byHand(speed * way * clockwise(front()), torque * people.size()); }
    @Override public void rotated(String port, RotationResult result) { turning(result); }
    @Override public String reading() { return (people.isEmpty() ? "let go, " : people.size() == 1 ? "turned by hand, " : "turned by " + people.size() + " people, ") + super.reading(); }
}
