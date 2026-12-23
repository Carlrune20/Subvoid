package subvoid.mod.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.Reader;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import subvoid.mod.Subvoid;
import subvoid.mod.content.Arms;

/** The shapes of worn armor, from {@code assets/subvoid/armor}. */
final class ArmorModels implements ResourceManagerReloadListener, IClientItemExtensions {
    private static final Map<String, PartPose> PARTS = Map.of("head", PartPose.ZERO, "hat", PartPose.ZERO, "body", PartPose.ZERO, "right_arm", PartPose.offset(-5, 2, 0),
            "left_arm", PartPose.offset(5, 2, 0), "right_leg", PartPose.offset(-1.9f, 12, 0), "left_leg", PartPose.offset(1.9f, 12, 0));

    private final Map<Arms.Armor, HumanoidModel<LivingEntity>> models = new HashMap<>();

    @Override
    public void onResourceManagerReload(ResourceManager resources) {
        models.clear();
        Map<String, JsonObject> sets = new HashMap<>();
        for (var holder : Arms.ARMOR) {
            Arms.Armor armor = holder.get();
            JsonObject set = sets.computeIfAbsent(armor.set, name -> read(resources, name));
            JsonArray size = set.getAsJsonArray("texture");
            models.put(armor, new HumanoidModel<>(LayerDefinition.create(mesh(set.getAsJsonArray(armor.piece.id)), size.get(0).getAsInt(), size.get(1).getAsInt()).bakeRoot()));
        }
    }

    private static JsonObject read(ResourceManager resources, String set) {
        try (Reader reader = resources.openAsReader(Subvoid.id("armor/" + set + ".json"))) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read the shape of the " + set + " armor", e);
        }
    }

    private static MeshDefinition mesh(JsonArray boxes) {
        Map<String, CubeListBuilder> parts = new HashMap<>();
        PARTS.keySet().forEach(part -> parts.put(part, CubeListBuilder.create()));
        for (JsonElement element : boxes) {
            JsonObject box = element.getAsJsonObject();
            float[] uv = floats(box, "uv"), at = floats(box, "at"), size = floats(box, "size"), grow = floats(box, "grow");
            parts.get(box.get("part").getAsString()).texOffs((int) uv[0], (int) uv[1]).mirror(box.has("mirror"))
                    .addBox(at[0], at[1], at[2], size[0], size[1], size[2], new CubeDeformation(grow[0], grow[1], grow[2]));
        }
        MeshDefinition mesh = new MeshDefinition();
        PARTS.forEach((part, pose) -> mesh.getRoot().addOrReplaceChild(part, parts.get(part), pose));
        return mesh;
    }

    private static float[] floats(JsonObject box, String key) {
        JsonArray array = box.getAsJsonArray(key);
        float[] values = new float[array.size()];
        for (int i = 0; i < values.length; i++) values[i] = array.get(i).getAsFloat();
        return values;
    }

    @Override
    public HumanoidModel<?> getHumanoidArmorModel(LivingEntity wearer, ItemStack stack, EquipmentSlot slot, HumanoidModel<?> original) {
        return stack.getItem() instanceof Arms.Armor armor ? models.get(armor) : original;
    }
}
