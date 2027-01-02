package subvoid.mod.client;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import subvoid.mod.Subvoid;

/** What a player can change for their own screen, in the list of mods. */
@Mod(value = Subvoid.ID, dist = Dist.CLIENT)
public final class SubvoidOptions {
    public SubvoidOptions(ModContainer container, IEventBus bus) {
        container.registerConfig(ModConfig.Type.CLIENT, WorldLight.CONFIG);
        container.registerConfig(ModConfig.Type.CLIENT, Hearing.CONFIG, "subvoid-sound.toml");
        bus.addListener(Hearing::onEngine);
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
    }
}
