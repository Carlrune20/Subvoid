package subvoid.dev;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import subvoid.api.Join;
import subvoid.api.MaterialProfile;
import subvoid.api.Port;
import subvoid.blueprint.Catalog;
import subvoid.mod.Subvoid;
import subvoid.mod.content.MachineBlock;
import subvoid.mod.content.MachineBlockEntity;
import subvoid.mod.content.Materials;
import subvoid.mod.content.WireSpoolItem;

/**
 * Writes every block, state, port, shape and material to one file for the block editor. Models and textures are not copied.
 * The editor finds them in the mod's assets through each block's id.
 */
@EventBusSubscriber(modid = Subvoid.ID)
public final class CatalogExporter {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private CatalogExporter() {}

    @SubscribeEvent
    static void onStart(ServerStartedEvent event) throws IOException {
        String target = System.getProperty("subvoid.catalog");
        if (target == null) return;
        JsonArray blocks = new JsonArray();
        BuiltInRegistries.BLOCK.entrySet().stream().filter(e -> e.getKey().location().getNamespace().equals(Subvoid.ID))
                .sorted((a, b) -> a.getKey().location().compareTo(b.getKey().location())).forEach(e -> blocks.add(block(e.getValue())));
        blocks.add(plain(Catalog.EARTH, Blocks.DIRT, new MaterialProfile(1, 30, 0.03f, 1, 0.5f, 0.15f, 0.4f, 0.6f, 40)));
        // Only still water, because the rest flows from it
        blocks.add(plain(Catalog.WATER, Blocks.WATER, new MaterialProfile(0, 0, 0.6f, 0.1f, 1, 0.01f, 0.02f, 0.05f, 6)));
        JsonObject catalog = new JsonObject();
        catalog.addProperty("format", Catalog.FORMAT);
        catalog.addProperty("dataVersion", SharedConstants.getCurrentVersion().getDataVersion().getVersion());
        catalog.add("wires", wires());
        catalog.add("blocks", blocks);
        Path file = Path.of(target);
        Files.createDirectories(file.getParent());
        Files.writeString(file, GSON.toJson(catalog) + "\n");
    }

    private static JsonArray wires() {
        JsonArray wires = new JsonArray();
        // In the order they are registered, so that the usual one comes first.
        for (Item item : BuiltInRegistries.ITEM)
            if (item instanceof WireSpoolItem spool) wires.add(GSON.toJsonTree(new Catalog.WireType(BuiltInRegistries.ITEM.getKey(item).toString(), spool.bus, spool.capacity)));
        return wires;
    }

    /** One of the few blocks of the game itself that sites need. */
    private static JsonObject plain(String id, Block block, MaterialProfile material) {
        JsonObject out = new JsonObject();
        out.addProperty("id", id);
        out.add("material", GSON.toJsonTree(material));
        JsonArray states = new JsonArray();
        states.add(state(block, block.defaultBlockState()));
        out.add("states", states);
        return out;
    }

    private static JsonObject block(Block block) {
        String id = BuiltInRegistries.BLOCK.getKey(block).toString();
        MaterialProfile material = Materials.of(block);
        if (material == null) throw new IllegalStateException(id + " has no material profile. Add it to data_maps/block/material.json.");
        JsonObject out = new JsonObject();
        out.addProperty("id", id);
        out.add("material", GSON.toJsonTree(material));
        if (block instanceof MachineBlock machine) {
            var settings = ((MachineBlockEntity) machine.newBlockEntity(BlockPos.ZERO, block.defaultBlockState())).settingNames();
            if (!settings.isEmpty()) out.add("settings", GSON.toJsonTree(settings.stream().sorted().toList()));
        }
        JsonArray states = new JsonArray();
        for (BlockState state : block.getStateDefinition().getPossibleStates()) states.add(state(block, state));
        out.add("states", states);
        return out;
    }

    private static JsonObject state(Block block, BlockState state) {
        JsonObject out = new JsonObject();
        JsonObject properties = new JsonObject();
        for (Property<?> property : state.getProperties()) properties.addProperty(property.getName(), value(state, property));
        out.add("properties", properties);
        if (state == block.defaultBlockState()) out.addProperty("default", true);
        out.addProperty("light", state.getLightEmission(EmptyBlockGetter.INSTANCE, BlockPos.ZERO));
        JsonArray boxes = new JsonArray();
        for (AABB b : state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).toAabbs())
            boxes.add(GSON.toJsonTree(List.of(b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ)));
        out.add("shape", boxes);
        if (block instanceof MachineBlock machine) {
            JsonArray ports = new JsonArray();
            for (Port port : machine.ports(state)) ports.add(GSON.toJsonTree(port));
            out.add("ports", ports);
            JsonArray joins = new JsonArray();
            for (Join join : ((MachineBlockEntity) machine.newBlockEntity(BlockPos.ZERO, state)).joins()) joins.add(GSON.toJsonTree(join));
            if (!joins.isEmpty()) out.add("joins", joins);
        }
        return out;
    }

    private static <T extends Comparable<T>> String value(BlockState state, Property<T> property) { return property.getName(state.getValue(property)); }
}
