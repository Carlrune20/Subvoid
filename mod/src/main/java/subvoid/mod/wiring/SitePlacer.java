package subvoid.mod.wiring;

import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import subvoid.api.BlockKey;
import subvoid.api.Chain;
import subvoid.api.Wire;
import subvoid.blueprint.Area;
import subvoid.blueprint.StructureFile;
import subvoid.mod.Convert;
import subvoid.mod.Subvoid;
import subvoid.mod.content.MachineBlockEntity;
import subvoid.mod.places.Story;

/** Builds a site from the block editor in a world, with its wires and welds. */
public final class SitePlacer {
    private SitePlacer() {}

    /**
     * @param site a whole structure file from the editor
     * @param origin where the site's lowest corner goes. The site turns about this block
     */
    public static void place(ServerLevel level, CompoundTag site, BlockPos origin, Rotation rotation) {
        CompoundTag extra = site.getCompound(Subvoid.ID);
        if (extra.getInt("format") != StructureFile.FORMAT) throw new IllegalArgumentException("This file was not made by this version of the block editor");
        List<Wire> wires = WireStorage.CODEC.parse(NbtOps.INSTANCE, extra.get("wires")).getOrThrow(IllegalArgumentException::new);

        List<Area> welds = extra.contains("welds") ? Welds.CODEC.parse(NbtOps.INSTANCE, extra.get("welds")).getOrThrow(IllegalArgumentException::new) : List.of();

        // The pieces of generated buildings have blanks for codes and names
        Story story = new Story(level.random.nextLong());
        for (Tag each : site.getList("blocks", Tag.TAG_COMPOUND)) {
            CompoundTag settings = ((CompoundTag) each).getCompound("nbt").getCompound("settings");
            for (String name : settings.getAllKeys()) settings.putString(name, story.fill(settings.getString(name)));
        }

        StructureTemplate template = new StructureTemplate();
        HolderLookup.RegistryLookup<Block> blocks = level.registryAccess().lookupOrThrow(Registries.BLOCK);
        template.load(blocks, site);
        template.placeInWorld(level, origin, origin, new StructurePlaceSettings().setRotation(rotation).setKnownShape(true), level.random, Block.UPDATE_CLIENTS);

        int quarters = rotation.ordinal();
        BlockKey at = Convert.key(origin);
        for (Wire wire : wires) Wiring.add(level, Wiring.moved(wire, UUID.randomUUID(), quarters, at));
        if (quarters != 0) for (Tag each : site.getList("blocks", Tag.TAG_COMPOUND)) {
            CompoundTag block = (CompoundTag) each;
            String chain = block.getCompound("nbt").getCompound("settings").getString("chain");
            ListTag pos = block.getList("pos", Tag.TAG_INT);
            if (!chain.isEmpty() && level.getBlockEntity(Convert.pos(new BlockKey(pos.getInt(0), pos.getInt(1), pos.getInt(2)).turned(quarters).plus(at))) instanceof MachineBlockEntity machine) turn(machine, chain, quarters);
        }
        for (Area area : welds) Welds.add(level, Welds.moved(area, quarters, at));
    }

    /** The way of a chain turns with its site. */
    private static void turn(MachineBlockEntity machine, String chain, int quarters) {
        try {
            machine.configure("chain", Chain.write(Chain.parse(chain).stream().map(plan -> new Chain.Plan(plan.from(), plan.way().turned(quarters), plan.to())).toList()));
        } catch (IllegalArgumentException e) {
            // The block editor warns about these.
        }
    }
}
