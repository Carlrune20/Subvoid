package subvoid.mod.arms;

import java.util.ArrayDeque;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.Vec3;

/** Where someone was in the last second. Shooters see everyone a little late, and their shots should hit what they see. */
public final class Past {
    /** Nobody may shoot at what is older than this. */
    static final int TICKS = 12;

    /** @param yaw where the body faces */
    public record Moment(double time, Vec3 at, float yaw, float height, boolean lying) {
        public static Moment of(LivingEntity entity) {
            return new Moment(entity.level().getGameTime(), entity.position(), entity.yBodyRot, entity.getBbHeight(), entity.hasPose(Pose.SWIMMING) || entity.hasPose(Pose.FALL_FLYING));
        }

        private Moment towards(Moment next, double time) {
            float part = (float) ((time - this.time) / (next.time - this.time));
            Moment near = part < 0.5 ? this : next;
            return new Moment(time, at.lerp(next.at, part), Mth.rotLerp(part, yaw, next.yaw), near.height, near.lying);
        }
    }

    private final ArrayDeque<Moment> moments = new ArrayDeque<>();

    void remember(LivingEntity entity) {
        moments.addLast(Moment.of(entity));
        while (moments.size() > TICKS + 2) moments.removeFirst();
    }

    /** Where they were at a time, or null if they were not there yet. */
    Moment at(double time) {
        Moment after = null;
        for (var newest = moments.descendingIterator(); newest.hasNext();) {
            Moment moment = newest.next();
            if (moment.time <= time) return after == null ? moment : moment.towards(after, time);
            after = moment;
        }
        return after;
    }
}
