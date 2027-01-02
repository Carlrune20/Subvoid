package subvoid.mod.guard;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;

/** The guards of a site raise the alarm, by radio or on a computer. This happens at most once every two minutes for one site. */
public final class AlarmEvent extends Event {
    public final ServerLevel level;
    /** Who raised it. */
    public final Guard guard;
    /** Where the intruder was last seen. */
    public final Vec3 where;

    AlarmEvent(ServerLevel level, Guard guard, Vec3 where) {
        this.level = level;
        this.guard = guard;
        this.where = where;
    }
}
