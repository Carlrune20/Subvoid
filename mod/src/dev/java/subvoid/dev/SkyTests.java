package subvoid.dev;

import java.util.Arrays;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import subvoid.mod.Subvoid;
import subvoid.mod.sky.Skies;
import subvoid.mod.sky.Sky;
import subvoid.sim.sky.SkyPart;
import subvoid.sim.sky.SkySchedule.When;

/** The skies as data. How they look is up to {@link Showcase}. */
@GameTestHolder(Subvoid.ID)
@PrefixGameTestTemplate(false)
public final class SkyTests {
    private static final int EACH = 5;

    private SkyTests() {}

    @GameTest(template = "empty")
    public static void everyPartOfTheDayHasFiveSkies(GameTestHelper t) {
        var skies = t.getLevel().registryAccess().registryOrThrow(Sky.REGISTRY);
        for (When when : When.values()) t.assertValueEqual((int) skies.stream().filter(sky -> sky.when() == when).count(), EACH, "skies for " + when);
        t.succeed();
    }

    @GameTest(template = "empty")
    public static void aCommandKeepsOneSkyUntilTheTimeDecidesAgain(GameTestHelper t) {
        var level = t.getLevel();
        var commands = level.getServer().getCommands();
        var source = level.getServer().createCommandSourceStack().withSuppressedOutput();
        commands.performPrefixedCommand(source, "subvoid sky ionic_storm");
        float[] storm = level.registryAccess().registryOrThrow(Sky.REGISTRY).getOrThrow(ResourceKey.create(Sky.REGISTRY, Subvoid.id("ionic_storm"))).values();
        boolean kept = Arrays.equals(storm, Skies.values(level, 0));
        commands.performPrefixedCommand(source, "subvoid sky auto");
        t.assertTrue(kept, "The chosen sky is not up");
        t.assertTrue(Skies.values(level, 0)[SkyPart.STORM.firstNumber()] == 0, "The storm stays"); // Tests run in the morning
        t.succeed();
    }
}
