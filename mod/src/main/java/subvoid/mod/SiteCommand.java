package subvoid.mod;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.TemplateRotationArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Rotation;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import subvoid.mod.sky.Skies;
import subvoid.mod.sky.Winds;
import subvoid.mod.wiring.SitePlacer;

/** {@code /subvoid place <name> [position] [rotation]} builds a site that was exported to the game folder's {@code sites} folder. */
final class SiteCommand {
    private static final String ENDING = ".nbt";
    private static final int GAME_MASTER = 2;

    private SiteCommand() {}

    static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal(Subvoid.ID).requires(source -> source.hasPermission(GAME_MASTER)).then(Commands.literal("place")
                .then(Commands.argument("name", StringArgumentType.word())
                        .suggests((context, builder) -> SharedSuggestionProvider.suggest(names(), builder))
                        .executes(c -> place(c, BlockPos.containing(c.getSource().getPosition()), Rotation.NONE))
                        .then(Commands.argument("position", BlockPosArgument.blockPos())
                                .executes(c -> place(c, BlockPosArgument.getLoadedBlockPos(c, "position"), Rotation.NONE))
                                .then(Commands.argument("rotation", TemplateRotationArgument.templateRotation())
                                        .executes(c -> place(c, BlockPosArgument.getLoadedBlockPos(c, "position"), TemplateRotationArgument.getRotation(c, "rotation"))))))).then(Skies.command()).then(Winds.command()));
    }

    private static Path folder() { return FMLPaths.GAMEDIR.get().resolve("sites"); }

    private static List<String> names() {
        try (Stream<Path> files = Files.list(folder())) {
            return files.map(f -> f.getFileName().toString()).filter(f -> f.endsWith(ENDING)).map(f -> f.substring(0, f.length() - ENDING.length())).toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    private static int place(CommandContext<CommandSourceStack> context, BlockPos at, Rotation rotation) throws CommandSyntaxException {
        String name = StringArgumentType.getString(context, "name");
        if (!names().contains(name)) throw failure(Component.translatable("subvoid.site.missing", name, folder().toString()));
        try {
            SitePlacer.place(context.getSource().getLevel(), NbtIo.readCompressed(folder().resolve(name + ENDING), NbtAccounter.unlimitedHeap()), at, rotation);
        } catch (IOException | IllegalArgumentException e) {
            throw failure(Component.translatable("subvoid.site.failed", name, String.valueOf(e.getMessage())));
        }
        context.getSource().sendSuccess(() -> Component.translatable("subvoid.site.placed", name, at.toShortString()), true);
        return 1;
    }

    private static CommandSyntaxException failure(Component message) { return new SimpleCommandExceptionType(message).create(); }
}
