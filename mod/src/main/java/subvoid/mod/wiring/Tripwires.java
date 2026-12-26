package subvoid.mod.wiring;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import subvoid.api.Cell;
import subvoid.api.CellBox;
import subvoid.api.Span;
import subvoid.api.Wire;
import subvoid.mod.guard.Guard;

/** What hanging wires do to people. They stop someone who walks into them, and break under someone who falls on them. */
public final class Tripwires {
    /** How far someone has to fall to break one, in blocks. That is a little more than a jump. */
    private static final double FALL = 1.5;
    /** Where those who fall were in the last tick. */
    private static final Map<Entity, Double> FALLING = new WeakHashMap<>();

    private Tripwires() {}

    /** Adds the wires in someone's way to the other things that stop them. Guards know their way around wires. */
    public static List<VoxelShape> add(Entity entity, Vec3 way, List<VoxelShape> shapes) {
        if (!(entity instanceof LivingEntity) || entity instanceof Guard || way.y < 0 && entity.fallDistance > FALL) return shapes;
        AABB near = entity.getBoundingBox().expandTowards(way).inflate(1e-3);
        List<Wire> wires = Wiring.hanging(entity.level(), near);
        if (wires.isEmpty()) return shapes;
        CellBox reach = Wiring.cells(near);
        List<VoxelShape> all = new ArrayList<>(shapes);
        for (Wire wire : wires) for (Span span : wire.spans()) {
            if (span.bounds().clip(reach).isEmpty()) continue;
            for (Cell cell : span.cells()) {
                double size = 1.0 / Cell.PER_BLOCK, x = cell.x() * size, y = cell.y() * size, z = cell.z() * size;
                if (!CellBox.between(cell, cell).clip(reach).isEmpty()) all.add(Shapes.create(x, y, z, x + size, y + size, z + size));
            }
        }
        return all;
    }

    @SubscribeEvent
    static void onTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof LivingEntity entity) || !(entity.level() instanceof ServerLevel level)) return;
        if (entity.fallDistance <= FALL) {
            if (!FALLING.isEmpty()) FALLING.remove(entity);
            return;
        }
        Double before = FALLING.put(entity, entity.getY());
        Wiring.snap(level, entity.getBoundingBox().expandTowards(0, before == null ? 0 : Math.max(0, before - entity.getY()), 0));
    }

    /** Someone can fall through a wire and land in the same tick. */
    @SubscribeEvent
    static void onFall(LivingFallEvent event) {
        LivingEntity entity = event.getEntity();
        if (event.getDistance() <= FALL || !(entity.level() instanceof ServerLevel level)) return;
        Double before = FALLING.remove(entity);
        Wiring.snap(level, entity.getBoundingBox().expandTowards(0, Math.max(0, (before == null ? entity.getY() + event.getDistance() - FALL : before) - entity.getY()), 0));
    }
}
