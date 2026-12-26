package subvoid.mod.arms;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;

/** Someone has fired a gun. Only on the server, for those who can hear it. */
public final class ShotEvent extends Event {
    public final ServerLevel level;
    public final LivingEntity shooter;
    public final Vec3 from, to;
    /** Whether the gun has a suppressor. */
    public final boolean quiet;

    ShotEvent(ServerLevel level, LivingEntity shooter, Vec3 from, Vec3 to, boolean quiet) {
        this.level = level;
        this.shooter = shooter;
        this.from = from;
        this.to = to;
        this.quiet = quiet;
    }
}
