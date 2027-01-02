package subvoid.mod.places;

import com.mojang.serialization.MapCodec;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacementType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import subvoid.mod.Subvoid;
import subvoid.mod.content.ComputerMachine;
import subvoid.mod.content.Dish;

/** Buildings that the world has from the beginning. Where they appear is in {@code data/subvoid/worldgen/structure_set}. */
public final class Places {
    private static final DeferredRegister<StructureType<?>> TYPES = DeferredRegister.create(Registries.STRUCTURE_TYPE, Subvoid.ID);
    private static final DeferredRegister<StructurePieceType> PIECES = DeferredRegister.create(Registries.STRUCTURE_PIECE, Subvoid.ID);
    private static final DeferredRegister<StructurePlacementType<?>> PLACEMENTS = DeferredRegister.create(Registries.STRUCTURE_PLACEMENT, Subvoid.ID);

    static final Supplier<StructureType<Warehouse>> WAREHOUSE = TYPES.register("warehouse", () -> type(Warehouse.CODEC));
    static final Supplier<StructureType<Compound>> COMPOUND = TYPES.register("compound", () -> type(Compound.CODEC));
    static final Supplier<StructureType<Ruin>> RUIN = TYPES.register("ruin", () -> type(Ruin.CODEC));
    static final Supplier<StructureType<Tunnel>> TUNNEL = TYPES.register("tunnel", () -> type(Tunnel.CODEC));
    static final Supplier<StructurePlacementType<Apart>> APART = PLACEMENTS.register("apart", () -> () -> Apart.CODEC);
    static final Supplier<StructurePieceType> PART = PIECES.register("part", () -> PartPiece::new), GROUND = PIECES.register("ground", () -> GroundPiece::new);

    private static final DeferredRegister<Feature<?>> FEATURES = DeferredRegister.create(Registries.FEATURE, Subvoid.ID);

    private Places() {}

    private static <S extends Structure> StructureType<S> type(MapCodec<S> codec) { return () -> codec; }

    public static void register(IEventBus bus) {
        TYPES.register(bus);
        PIECES.register(bus);
        PLACEMENTS.register(bus);
        FEATURES.register("power_lines", () -> new PowerFeature(NoneFeatureConfiguration.CODEC));
        FEATURES.register(bus);
        Dish.surveyor = (level, pos) -> {
            Survey.next(level, pos);
            Comms.dish(level, pos);
        };
        ComputerMachine.postman = Comms::visit;
        NeoForge.EVENT_BUS.addListener((AddReloadListenerEvent event) -> event.addListener((ResourceManagerReloadListener) resources -> Part.forget()));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> {
            Atlas.forget();
            Groups.forget();
        });
    }
}
