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
import subvoid.sim.BusNetwork;

/** Turns a shaft for as long as someone holds the use button on it. It lets go as soon as a machine turns the shaft. */
public final class Crank extends Machines.Turning {
    /** How long one push lasts. A held button pushes every four ticks. */
    private static final int PUSH_TICKS = 6, CLICK_TICKS = 10;
    /** It only stops after whole parts of a turn, in degrees. So a short push turns it this far. */
    private static final double PART = 90, CLOSE = 1e-3;

    private final double speed, torque;
    /** How many people can turn it together. */
    private final int places;
    /** Ticks until each person has let go. */
    private final Map<UUID, Integer> people = new HashMap<>();
    /** 1 if they turn it clockwise and -1 if they do not, as they see it. */
    private int way = 1;
    /** How far it has turned since the last whole part, and how many people still finish that. */
    private double since;
    private int finishing;

    private Crank(BlockPos pos, BlockState state, double speed, double torque, int places) {
        super(pos, state);
        this.speed = speed;
        this.torque = torque;
        this.places = places;
    }

    static Crank valve(BlockPos pos, BlockState state) { return new Crank(pos, state, 40, 12, 1); }

    static Crank winch(BlockPos pos, BlockState state) { return new Crank(pos, state, 20, 30, 2); }

    /** The side that people stand on. */
    public Direction front() { return Bearing.front(getBlockState()); }

    @Override public boolean usable() { return true; }

    /** Someone who sneaks turns it the other way. */
    @Override
    public void use(Player player) {
        int to = player.isSecondaryUseActive() ? -1 : 1;
        if (to != way) {
            people.clear();
            finishing = 0;
            since = (PART - since) % PART;
        }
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
        int before = people.size();
        people.replaceAll((person, left) -> left - 1);
        people.values().removeIf(left -> left <= 0);
        if (!people.isEmpty()) finishing = 0;
        else if (before > 0) finishing = before;
        if (finishing > 0 && (since == 0 || !turning().hand())) finishing = 0;
        active(!people.isEmpty());
        if (turning().hand() && !people.isEmpty() && level.getGameTime() % CLICK_TICKS == 0) level.playSound(null, worldPosition, SoundEvents.CHAIN_STEP, SoundSource.BLOCKS, 0.5f, 0.8f);
    }

    @Override
    public RotationSpec rotation(String port) {
        if (people.isEmpty() && finishing == 0) return RotationSpec.NONE;
        double rpm = finishing == 0 ? speed : Math.min(speed, (PART - since) / BusNetwork.DEGREES);
        return RotationSpec.byHand(-rpm * way * Machines.clockwise(front()), torque * Math.max(people.size(), finishing));
    }

    @Override
    public void rotated(String port, RotationResult result) {
        turning(result);
        since = result.hand() ? (since + Math.abs(result.rpm()) * BusNetwork.DEGREES) % PART : 0;
        if (since < CLOSE || since > PART - CLOSE) since = 0;
    }
    @Override public String reading() { return (people.isEmpty() ? "let go, " : people.size() == 1 ? "turned by hand, " : "turned by " + people.size() + " people, ") + super.reading(); }
}
