package subvoid.mod.client;

import java.util.List;
import java.util.Set;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jetbrains.annotations.Nullable;
import subvoid.mod.content.Gearbox;

/** A gearbox without the panels that people took off. The tint index of a face says which panel it belongs to: {@link #FIRST} and the number of its side. */
final class PanelModel extends BakedModelWrapper<BakedModel> {
    private static final int FIRST = 10;

    PanelModel(BakedModel whole) { super(whole); }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random, ModelData data, @Nullable RenderType type) {
        List<BakedQuad> all = super.getQuads(state, side, random, data, type);
        Set<Direction> panels = data.get(Gearbox.PANELS);
        return panels == null ? all : all.stream().filter(quad -> quad.getTintIndex() < FIRST || panels.contains(Direction.from3DDataValue(quad.getTintIndex() - FIRST))).toList();
    }
}
