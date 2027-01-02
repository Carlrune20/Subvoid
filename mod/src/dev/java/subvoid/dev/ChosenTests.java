package subvoid.dev;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.gametest.framework.GameTestRegistry;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import subvoid.mod.Subvoid;

/** Runs only some of the in-game tests: ./gradlew :mod:runGameTest -Ptests=SteamTests,BusTests names classes in this package, and mod.places.PlaceTests one in another. SteamTests#runs is only one test. */
@EventBusSubscriber(modid = Subvoid.ID)
final class ChosenTests {
    private ChosenTests() {}

    /** The server takes the list right after it has loaded its data. */
    @SubscribeEvent
    static void onLoad(AddReloadListenerEvent event) {
        String chosen = System.getProperty("subvoid.tests", "");
        if (chosen.isEmpty()) return;
        Set<String> names = Arrays.stream(chosen.split(",")).flatMap(ChosenTests::tests).collect(Collectors.toSet());
        GameTestRegistry.getAllTestFunctions().removeIf(test -> !names.contains(test.testName().toLowerCase(Locale.ROOT)));
    }

    private static Stream<String> tests(String name) {
        int hash = name.indexOf('#');
        if (hash > 0) return tests(name.substring(0, hash)).filter(name.substring(hash + 1).toLowerCase(Locale.ROOT)::equals);
        try {
            return Arrays.stream(Class.forName(name.contains(".") ? "subvoid." + name : ChosenTests.class.getPackageName() + "." + name).getDeclaredMethods()).map(method -> method.getName().toLowerCase(Locale.ROOT));
        } catch (ClassNotFoundException e) {
            throw new IllegalArgumentException("There are no tests called " + name, e);
        }
    }
}
