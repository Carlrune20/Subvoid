package subvoid.mod.land;

import java.util.EnumSet;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.MobSpawnType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.FinalizeSpawnEvent;

/** Minecraft's animals and monsters do not live here. They only appear when somebody asks for one, with an egg or a command. */
public final class NoMobs {
    private static final Set<MobSpawnType> ASKED_FOR = EnumSet.of(MobSpawnType.SPAWN_EGG, MobSpawnType.COMMAND, MobSpawnType.DISPENSER, MobSpawnType.BUCKET, MobSpawnType.BREEDING, MobSpawnType.CONVERSION, MobSpawnType.MOB_SUMMONED);

    private NoMobs() {}

    @SubscribeEvent
    static void onSpawn(FinalizeSpawnEvent event) {
        boolean minecrafts = BuiltInRegistries.ENTITY_TYPE.getKey(event.getEntity().getType()).getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE);
        if (minecrafts && !ASKED_FOR.contains(event.getSpawnType())) event.setSpawnCancelled(true);
    }
}
