package subvoid.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import subvoid.mod.Subvoid;

/** Remembers where the guns of others were drawn, so that lasers and flashes come out of them. */
@EventBusSubscriber(modid = Subvoid.ID, value = Dist.CLIENT)
final class Held {
    /** Where a gun was a moment ago, in milliseconds. */
    record Gun(Vec3 muzzle, Vec3 laser, long time) {}

    private static final long OLD = 150;
    private static final Map<LivingEntity, Gun> GUNS = new WeakHashMap<>();
    private static @Nullable LivingEntity holder;

    private Held() {}

    /** The gun of someone who was just drawn with one, or null. */
    static @Nullable Gun of(@Nullable LivingEntity holder) {
        Gun gun = GUNS.get(holder);
        return gun == null || Util.getMillis() - gun.time > OLD ? null : gun;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void before(RenderLivingEvent.Pre<?, ?> event) {
        Minecraft minecraft = Minecraft.getInstance();
        // In the inventory they are drawn on the screen and not in the world.
        holder = event.getEntity() == minecraft.player && minecraft.screen != null ? null : event.getEntity();
    }

    @SubscribeEvent static void after(RenderLivingEvent.Post<?, ?> event) { holder = null; }

    /** @param pose of a gun in a hand, which is seen from the camera */
    static void drawn(ItemDisplayContext context, PoseStack pose, GunView.Mounts mounts) {
        if (holder == null || context != ItemDisplayContext.THIRD_PERSON_RIGHT_HAND && context != ItemDisplayContext.THIRD_PERSON_LEFT_HAND) return;
        GUNS.put(holder, new Gun(place(pose, mounts.muzzle(), mounts.end()), place(pose, mounts.under() - 1.45, mounts.front() - 0.1), Util.getMillis()));
    }

    private static Vec3 place(PoseStack pose, double y, double z) {
        return Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().add(new Vec3(pose.last().pose().transformPosition(new Vector3f(0, (float) (y / 16 - 0.5), (float) (z / 16 - 0.5)))));
    }
}
