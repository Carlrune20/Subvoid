package subvoid.mod.sky;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import com.mojang.serialization.Codec;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Stream;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import subvoid.mod.Subvoid;
import subvoid.sim.sky.SkyPart;
import subvoid.sim.sky.SkySchedule;
import subvoid.sim.sky.SkySchedule.When;
import subvoid.sim.sky.SkyWeather;
import subvoid.sim.sky.Sun;

/** The skies of a world: which one is up, by the time or by a command. */
public final class Skies {
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, Subvoid.ID);
    /** The sky a command asked for, or an empty text while the time decides. */
    private static final Supplier<AttachmentType<String>> CHOSEN = ATTACHMENTS.register("sky", () -> AttachmentType.builder(() -> "").serialize(Codec.STRING, name -> !name.isEmpty()).sync(ByteBufCodecs.STRING_UTF8).build());
    private static final String AUTO = "auto";
    /** Sunlight of a clear day, and how much of it rain takes away. */
    private static final double BRIGHT = 1.2, RAIN_TAKES = 0.9;

    private Skies() {}

    public static void register(IEventBus bus) {
        ATTACHMENTS.register(bus);
        bus.addListener(Sky::register);
    }

    /** The values of the sky at this moment, blended while one sky fades into the next. */
    public static float[] values(Level level, float partialTick) {
        List<Holder.Reference<Sky>> all = sorted(level);
        String chosen = level.getExistingData(CHOSEN).orElse("");
        for (var sky : all) if (name(sky).equals(chosen)) return sky.value().values().clone();
        Map<When, List<Sky>> skies = new EnumMap<>(When.class);
        for (When when : When.values()) skies.put(when, all.stream().map(Holder::value).filter(sky -> sky.when() == when).toList());
        SkySchedule.Moment moment = SkySchedule.at(level.getDayTime() + (double) partialTick, when -> skies.get(when).size());
        float[] before = values(skies, moment.before()), now = values(skies, moment.now());
        for (int i = 0; i < now.length; i++) now[i] = before[i] + (now[i] - before[i]) * moment.faded();
        return now;
    }

    /** Where the sun is at a time of day from 0 to 1, as {@link Level#getTimeOfDay} counts it. */
    public static Sun.Way sun(float timeOfDay) { return Sun.at(timeOfDay * 2 * Math.PI); }

    /** How much of its light the clouds and the rain let through now, from 0 to 1. The sky that people see decides. */
    public static double sunlight(Level level) {
        if (!level.dimensionType().hasSkyLight()) return 0;
        float[] sky = values(level, 0);
        SkyWeather.breakThrough(sky, SkyWeather.sunOut(level.getGameTime()));
        return Math.clamp(sky[SkyPart.SUNLIGHT.firstNumber()] / BRIGHT * (1 - RAIN_TAKES * level.getRainLevel(1)), 0, 1);
    }

    /** A data pack could take away every sky of some part of the day. That leaves a black one. */
    private static float[] values(Map<When, List<Sky>> skies, SkySchedule.Pick pick) {
        List<Sky> list = skies.get(pick.when());
        if (list.isEmpty()) return new float[SkyPart.VALUES];
        float[] values = list.get(pick.index()).values().clone();
        SkyWeather.vary(values, pick);
        return values;
    }

    /** In the same order for the server and everyone on it. */
    private static List<Holder.Reference<Sky>> sorted(Level level) {
        return level.registryAccess().registryOrThrow(Sky.REGISTRY).holders().sorted(Comparator.comparing(sky -> sky.key().location())).toList();
    }

    /** The short name of our own skies, and the full one of others. */
    private static String name(Holder.Reference<Sky> sky) {
        ResourceLocation id = sky.key().location();
        return id.getNamespace().equals(Subvoid.ID) ? id.getPath() : id.toString();
    }

    /** {@code /subvoid sky <name>} keeps one sky, and {@code /subvoid sky auto} lets the time decide again. */
    public static ArgumentBuilder<CommandSourceStack, ?> command() {
        return Commands.literal("sky").then(Commands.argument("name", StringArgumentType.greedyString())
                .suggests((context, builder) -> SharedSuggestionProvider.suggest(Stream.concat(Stream.of(AUTO), sorted(context.getSource().getLevel()).stream().map(Skies::name)), builder))
                .executes(context -> choose(context.getSource(), StringArgumentType.getString(context, "name"))));
    }

    private static int choose(CommandSourceStack source, String name) throws CommandSyntaxException {
        ServerLevel level = source.getServer().overworld();
        if (name.equals(AUTO)) {
            set(level, "");
            source.sendSuccess(() -> Component.translatable("subvoid.sky.auto"), true);
            return 1;
        }
        Sky sky = sorted(level).stream().filter(s -> name(s).equals(name)).findFirst().map(Holder::value)
                .orElseThrow(() -> new SimpleCommandExceptionType(Component.translatable("subvoid.sky.missing", name)).create());
        set(level, name);
        source.sendSuccess(() -> Component.translatable("subvoid.sky.chosen", name, Component.translatable("subvoid.sky." + sky.when().name().toLowerCase(Locale.ROOT))), true);
        return 1;
    }

    /** Keeps the sky with this name for everyone, or none for an empty text. */
    public static void set(ServerLevel level, String name) { level.setData(CHOSEN, name); }
}
