package subvoid.mod.sky;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.serialization.Codec;
import java.util.Locale;
import java.util.function.Supplier;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import subvoid.mod.Subvoid;
import subvoid.sim.sky.Wind;

/** The wind of a world, in meters a second: how hard it blows by the weather or by a command, and what of it reaches a place. */
public final class Winds {
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, Subvoid.ID);
    /** What {@link #CHOSEN} is while the weather decides. */
    private static final double AUTO = -1;
    private static final Supplier<AttachmentType<Double>> CHOSEN = ATTACHMENTS.register("wind", () -> AttachmentType.builder(() -> AUTO).serialize(Codec.DOUBLE, wind -> wind >= 0).build());
    private static final int MOST = 60;
    /** How far away something can still take the wind, in blocks. */
    public static final int REACH = 12;

    private Winds() {}

    public static void register(IEventBus bus) { ATTACHMENTS.register(bus); }

    /** The wind over open land. */
    public static double over(Level level) {
        double chosen = level.getExistingData(CHOSEN).orElse(AUTO);
        return chosen >= 0 ? chosen : Wind.strength(level.getGameTime(), level.getRainLevel(1), level.getThunderLevel(1));
    }

    /** What of it there is at this height, if there is sky above. Under a roof there is less of it the farther the sky is, and none in a closed room. */
    public static double share(Level level, BlockPos pos) { return Wind.high(pos.getY()) * level.getBrightness(LightLayer.SKY, pos) / level.getMaxLightLevel(); }

    /** How far it is free from a place to one side, as a share of {@link #REACH}. */
    public static double free(Level level, BlockPos pos, Direction side) {
        for (int i = 1; i <= REACH; i++) if (blocks(level, pos.relative(side, i))) return (i - 1.0) / REACH;
        return 1;
    }

    /** Whether something there is in the way. Grass and wires are not. */
    public static boolean blocks(Level level, BlockPos pos) { return level.isLoaded(pos) && !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty(); }

    public static String text(double wind) { return String.format(Locale.ROOT, "%.1f m/s", wind); }

    /** Keeps the wind at this strength, or lets the weather decide for anything below 0. */
    public static void set(ServerLevel level, double wind) { level.setData(CHOSEN, wind); }

    /** {@code /subvoid wind <strength>} keeps the wind as it is, and {@code /subvoid wind auto} lets the weather decide again. */
    public static ArgumentBuilder<CommandSourceStack, ?> command() {
        return Commands.literal("wind").then(Commands.literal("auto").executes(context -> choose(context.getSource(), AUTO)))
                .then(Commands.argument("strength", DoubleArgumentType.doubleArg(0, MOST)).executes(context -> choose(context.getSource(), DoubleArgumentType.getDouble(context, "strength"))));
    }

    private static int choose(CommandSourceStack source, double wind) {
        set(source.getLevel(), wind);
        source.sendSuccess(() -> wind < 0 ? Component.translatable("subvoid.wind.auto") : Component.translatable("subvoid.wind.chosen", text(wind)), true);
        return 1;
    }
}
