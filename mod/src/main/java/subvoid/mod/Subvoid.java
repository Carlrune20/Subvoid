package subvoid.mod;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import subvoid.mod.content.Content;
import subvoid.mod.content.Materials;
import subvoid.mod.content.TerminalInput;
import subvoid.mod.wiring.LevelNetwork;
import subvoid.mod.wiring.WireStorage;

@Mod(Subvoid.ID)
public final class Subvoid {
    public static final String ID = "subvoid";

    public Subvoid(IEventBus bus) {
        Content.register(bus);
        WireStorage.ATTACHMENTS.register(bus);
        bus.addListener(Materials::register);
        bus.addListener(TerminalInput::register);
        NeoForge.EVENT_BUS.register(LevelNetwork.class);
        NeoForge.EVENT_BUS.addListener(SiteCommand::register);
    }

    public static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(ID, path); }
}
