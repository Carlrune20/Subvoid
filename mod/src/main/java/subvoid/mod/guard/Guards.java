package subvoid.mod.guard;

import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import subvoid.mod.Subvoid;
import subvoid.mod.arms.ShotEvent;

/** Registers the guards, and lets them hear shots. */
public final class Guards {
    /** How far away shots are heard, in blocks. */
    private static final double LOUD = 64, QUIET = 14;

    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, Subvoid.ID);
    public static final Supplier<EntityType<Guard>> GUARD = ENTITIES.register("guard", () -> EntityType.Builder.of(Guard::new, MobCategory.MISC).sized(0.6f, 1.8f).eyeHeight(1.62f).clientTrackingRange(10).updateInterval(2).build("guard"));

    private Guards() {}

    public static void register(IEventBus bus) {
        ENTITIES.register(bus);
        bus.addListener((EntityAttributeCreationEvent event) -> event.put(GUARD.get(), Guard.attributes().build()));
    }

    @SubscribeEvent
    static void onShot(ShotEvent event) {
        double reach = event.quiet ? QUIET : LOUD;
        for (Guard guard : event.level.getEntitiesOfClass(Guard.class, new AABB(event.from, event.to).inflate(reach), other -> other != event.shooter && other.isAlive())) guard.mind.shot(event, reach);
    }
}
