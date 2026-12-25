package subvoid.mod.client;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import subvoid.mod.Subvoid;
import subvoid.mod.body.Body;

/** The game throws people's legs apart at every hit. With automatic fire that looks silly, so they keep their stride. */
@EventBusSubscriber(modid = Subvoid.ID, value = Dist.CLIENT)
final class Flinch {
    /** What the game makes of a movement of one block in a tick. */
    private static final float STRIDE = 4;

    private Flinch() {}

    @SubscribeEvent
    static void onTick(EntityTickEvent.Pre event) { if (event.getEntity() instanceof LivingEntity body && body.level().isClientSide) calm(body); }

    /** A hit can come between two ticks, and would show until the next one. */
    @SubscribeEvent
    static void onRender(RenderLivingEvent.Pre<?, ?> event) { calm(event.getEntity()); }

    private static void calm(LivingEntity body) {
        if (body.walkAnimation.speed() <= 1 || Body.scale(body) != 1) return;
        body.walkAnimation.setSpeed(Math.min(1, STRIDE * (float) Mth.length(body.getX() - body.xo, body.getZ() - body.zo)));
    }
}
