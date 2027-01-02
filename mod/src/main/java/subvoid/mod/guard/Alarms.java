package subvoid.mod.guard;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;

/** Keeps a site from raising the same alarm again and again. */
final class Alarms {
    private static final int AGAIN = 2400;
    private static final double SITE = 160;

    private record Raised(Guard by, Vec3 at, long when) {}

    private static final Map<ServerLevel, List<Raised>> ALL = new WeakHashMap<>();

    private Alarms() {}

    static void raise(Guard by, Vec3 where) {
        ServerLevel level = (ServerLevel) by.level();
        long now = level.getGameTime();
        List<Raised> raised = ALL.computeIfAbsent(level, l -> new ArrayList<>());
        raised.removeIf(old -> now - old.when > AGAIN);
        if (raised.stream().anyMatch(old -> old.by.friend(by) && old.at.distanceTo(by.position()) < SITE)) return;
        raised.add(new Raised(by, by.position(), now));
        NeoForge.EVENT_BUS.post(new AlarmEvent(level, by, where));
    }
}
