package subvoid.mod;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import subvoid.mod.arms.Guns;
import subvoid.mod.arms.Protection;
import subvoid.mod.arms.Shooting;
import subvoid.mod.body.Backpacks;
import subvoid.mod.body.Body;
import subvoid.mod.body.LootBag;
import subvoid.mod.body.Movement;
import subvoid.mod.body.OneHand;
import subvoid.mod.content.Arms;
import subvoid.mod.content.Content;
import subvoid.mod.content.Materials;
import subvoid.mod.content.Moving;
import subvoid.mod.content.Plugged;
import subvoid.mod.content.Tablet;
import subvoid.mod.content.MeterItem;
import subvoid.mod.content.MeterView;
import subvoid.mod.content.TabletView;
import subvoid.mod.content.TerminalInput;
import subvoid.mod.content.WeldInput;
import subvoid.mod.content.WireInput;
import subvoid.mod.content.WelderItem;
import subvoid.mod.far.FarNet;
import subvoid.mod.far.FarWorld;
import subvoid.mod.grid.Grid;
import subvoid.mod.grid.Lines;
import subvoid.mod.guard.Guards;
import subvoid.mod.land.NoMobs;
import subvoid.mod.land.Terrain;
import subvoid.mod.places.Places;
import subvoid.mod.sky.Skies;
import subvoid.mod.sky.Winds;
import subvoid.mod.wiring.LevelNetwork;
import subvoid.mod.wiring.Tripwires;
import subvoid.mod.wiring.WireStorage;

@Mod(Subvoid.ID)
public final class Subvoid {
    public static final String ID = "subvoid";

    public Subvoid(IEventBus bus) {
        Content.register(bus);
        Arms.register(bus);
        Guns.register(bus);
        Guards.register(bus);
        Body.register(bus);
        Movement.register(bus);
        Skies.register(bus);
        Winds.register(bus);
        Terrain.register(bus);
        Places.register(bus);
        Lines.register();
        WireStorage.ATTACHMENTS.register(bus);
        bus.addListener(EventPriority.LOWEST, Stacks::enlarge);
        bus.addListener(Materials::register);
        bus.addListener(Content::capabilities);
        bus.addListener(TerminalInput::register);
        bus.addListener(TabletView::register);
        bus.addListener(MeterView::register);
        bus.addListener(WeldInput::register);
        bus.addListener(WireInput::register);
        bus.addListener(FarNet::register);
        NeoForge.EVENT_BUS.register(LevelNetwork.class);
        NeoForge.EVENT_BUS.register(Tripwires.class);
        NeoForge.EVENT_BUS.register(Lines.class);
        NeoForge.EVENT_BUS.register(Grid.class);
        NeoForge.EVENT_BUS.register(MeterItem.class);
        NeoForge.EVENT_BUS.register(Body.class);
        NeoForge.EVENT_BUS.register(Movement.class);
        NeoForge.EVENT_BUS.register(OneHand.class);
        NeoForge.EVENT_BUS.register(Backpacks.class);
        NeoForge.EVENT_BUS.register(LootBag.class);
        NeoForge.EVENT_BUS.register(NoMobs.class);
        NeoForge.EVENT_BUS.register(Shooting.class);
        NeoForge.EVENT_BUS.register(Protection.class);
        NeoForge.EVENT_BUS.register(Guards.class);
        NeoForge.EVENT_BUS.register(FarWorld.class);
        NeoForge.EVENT_BUS.addListener(SiteCommand::register);
        NeoForge.EVENT_BUS.addListener(WelderItem::onPlace);
        NeoForge.EVENT_BUS.addListener(Moving::onPlayerTick);
        NeoForge.EVENT_BUS.addListener(Tablet::onServerStopped);
        NeoForge.EVENT_BUS.addListener(Plugged::onServerStopped);
    }

    public static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(ID, path); }
}
