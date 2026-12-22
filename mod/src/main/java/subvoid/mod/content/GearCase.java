package subvoid.mod.content;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import subvoid.api.Gear;
import subvoid.api.GearTrain;
import subvoid.api.Join;
import subvoid.api.RotationResult;

/** An open case with nine pins. People put gears on the pins, which decides how its shafts turn each other. */
public final class GearCase extends MachineBlockEntity {
    /** Distance between two pins, in pixels. */
    public static final double SPACING = 4.2;
    /** Middle of the gears at the back and in front, from the open side, in pixels. */
    private static final double[] DEPTHS = {10.2, 4.4};
    public static final double THICKNESS = 4;

    /**
     * What someone points at.
     *
     * @param layer of the gear there, or -1 for a bare pin
     */
    public record Pick(int pin, int layer) {}

    private final LooseGear[][] gears = new LooseGear[GearTrain.PINS][GearTrain.LAYERS];
    private GearTrain train = new GearTrain(new Gear[GearTrain.PINS][GearTrain.LAYERS]);
    private final Map<String, RotationResult> turning = new HashMap<>();
    private boolean loadChanged;
    private double[][] torques = new double[GearTrain.PINS][GearTrain.LAYERS];
    /** Speed of each pin. */
    private double[] speeds = new double[GearTrain.PINS];

    GearCase(BlockPos pos, BlockState state) { super(pos, state); }

    // Where the pins are, seen from the open side

    /** From the left as the case sees it, in pixels. */
    public static double x(int pin) { return 8 + (1 - pin % GearTrain.ROW) * SPACING; }

    public static double y(int pin) { return 8 + (1 - pin / GearTrain.ROW) * SPACING; }

    public static double z(int layer) { return DEPTHS[layer]; }

    private static double radius(LooseGear gear) { return gear.gear.size().teeth * SPACING / Gear.BESIDE; }

    /** What a look through this point falls on, or null. */
    public Pick pick(Vec3 eye, Vec3 point) {
        float turn = (float) Math.toRadians(getBlockState().getValue(MachineBlock.Facing.FACING).toYRot() - 180);
        Vec3 from = eye.subtract(worldPosition.getCenter()).yRot(turn).scale(16).add(8, 8, 8), to = point.subtract(worldPosition.getCenter()).yRot(turn).scale(16).add(8, 8, 8);
        Vec3 way = to.subtract(from);
        // Only from the open side.
        if (way.z < 1e-3 || from.z > 0) return null;
        for (int layer = GearTrain.LAYERS - 1; layer >= 0; layer--) {
            Vec3 at = from.add(way.scale((DEPTHS[layer] - THICKNESS / 2 - from.z) / way.z));
            for (int pin = 0; pin < GearTrain.PINS; pin++)
                if (gears[pin][layer] != null && Math.hypot(at.x - x(pin), at.y - y(pin)) < radius(gears[pin][layer])) return new Pick(pin, layer);
        }
        Vec3 at = from.add(way.scale((DEPTHS[0] - from.z) / way.z));
        long column = Math.round((8 - at.x) / SPACING) + 1, row = Math.round((8 - at.y) / SPACING) + 1;
        return column < 0 || column >= GearTrain.ROW || row < 0 || row >= GearTrain.ROW ? null : new Pick((int) (row * GearTrain.ROW + column), -1);
    }

    /** The gear there, or null. */
    public LooseGear gear(int pin, int layer) { return gears[pin][layer]; }

    public double rpm(int pin) { return speeds[pin]; }

    // People

    @Override public boolean usable(Player player, Vec3 point) { return player.getMainHandItem().isEmpty() && pick(player.getEyePosition(), point) != null; }

    /** Takes a gear out. */
    @Override
    public void use(Player player, Vec3 point) {
        Pick pick = pick(player.getEyePosition(), point);
        if (pick == null) return;
        // A pin gives the gear that is in front.
        int layer = pick.layer >= 0 ? pick.layer : gears[pick.pin][1] != null ? 1 : 0;
        if (gears[pick.pin][layer] == null) return;
        player.getInventory().placeItemBackInInventory(gears[pick.pin][layer].stack());
        gears[pick.pin][layer] = null;
        rearranged();
    }

    @Override public boolean accepts(ItemStack stack, Player player, Vec3 point) { return stack.getItem() instanceof GearItem && pick(player.getEyePosition(), point) != null; }

    @Override
    public void insert(Player player, ItemStack stack, Vec3 point) {
        Pick pick = pick(player.getEyePosition(), point);
        LooseGear gear = LooseGear.of(stack);
        if (pick == null || gear == null) return;
        int layer = GearTrain.layer(sizes(), pick.pin, gear.gear.size());
        if (layer < 0) {
            player.displayClientMessage(Component.translatable("subvoid.gear.no_room"), true);
            return;
        }
        gears[pick.pin][layer] = gear;
        stack.consume(1, player);
        rearranged();
    }

    private Gear.Size[][] sizes() {
        return Arrays.stream(gears).map(pin -> Arrays.stream(pin).map(gear -> gear == null ? null : gear.gear.size()).toArray(Gear.Size[]::new)).toArray(Gear.Size[][]::new);
    }

    private void rearranged() {
        solve();
        GearedShaft.CLINK.play(this);
        setChanged();
        rejoin();
        sync();
    }

    private void solve() {
        train = new GearTrain(Arrays.stream(gears).map(pin -> Arrays.stream(pin).map(gear -> gear == null || gear.stripped() ? null : gear.gear).toArray(Gear[]::new)).toArray(Gear[][]::new));
        loadChanged = true;
    }

    @Override
    protected void broken() {
        for (LooseGear[] pin : gears) for (LooseGear gear : pin) if (gear != null) Block.popResource(level, worldPosition, gear.stack());
    }

    // Turning

    @Override public List<Join> joins() { return train.joins(); }

    @Override
    public void rotated(String port, RotationResult result) { if (!Objects.equals(turning.put(port, result), result)) loadChanged = true; }

    @Override
    protected void run(Outbox outbox) {
        if (!setting("gears").isEmpty()) setUp(take("gears").get("gears"));
        if (loadChanged) {
            loadChanged = false;
            torques = train.torques(shaft -> turning.getOrDefault(shaft, RotationResult.IDLE).torque());
            double[] before = speeds;
            speeds = new double[GearTrain.PINS];
            GearTrain.SHAFTS.forEach((shaft, from) -> {
                for (int pin = 0; pin < GearTrain.PINS; pin++) if (train.ratio(from, pin) != 0) speeds[pin] = turning.getOrDefault(shaft, RotationResult.IDLE).rpm() * train.ratio(from, pin);
            });
            if (!Arrays.equals(before, speeds)) sync();
        }
        boolean broke = false;
        for (int pin = 0; pin < GearTrain.PINS; pin++) for (int layer = 0; layer < GearTrain.LAYERS; layer++)
            if (gears[pin][layer] != null && torques[pin][layer] > 0) broke |= GearedShaft.wear(this, gears[pin][layer], torques[pin][layer]);
        if (!broke) return;
        solve();
        rejoin();
        sync();
    }

    private void setUp(String text) {
        Gear[][] wanted;
        try {
            wanted = GearTrain.parse(text);
        } catch (IllegalArgumentException e) {
            return;
        }
        for (int pin = 0; pin < GearTrain.PINS; pin++) for (int layer = 0; layer < GearTrain.LAYERS; layer++)
            gears[pin][layer] = wanted[pin][layer] == null ? null : new LooseGear(wanted[pin][layer], 0);
        rearranged();
    }

    private RotationResult middle() { return turning.getOrDefault("front", RotationResult.IDLE); }

    /** Speed of the middle pin, and load. */
    @Override protected String state() { return String.format(Locale.ROOT, "%.0f %.0f", middle().rpm(), middle().effort() * 100); }

    @Override
    public String reading() {
        StringBuilder text = new StringBuilder(Machines.turn(middle()));
        for (Map.Entry<String, Integer> shaft : GearTrain.SHAFTS.entrySet()) {
            double rpm = turning.getOrDefault(shaft.getKey(), RotationResult.IDLE).rpm();
            if (shaft.getValue() != GearTrain.SHAFTS.get("front") && rpm != 0) text.append(String.format(Locale.ROOT, ", %s %.0f rpm", shaft.getKey(), rpm));
        }
        for (LooseGear[] pin : gears) for (LooseGear gear : pin) if (gear != null && gear.stripped()) return text + ", " + gear.reading();
        return text.toString();
    }

    // Saving, and what clients need to draw it

    @Override public Set<String> settingNames() { return Set.of(NAME, "gears"); }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        writeGears(tag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        readGears(tag);
        super.loadAdditional(tag, registries);
    }

    private void writeGears(CompoundTag tag) {
        for (int pin = 0; pin < GearTrain.PINS; pin++) for (int layer = 0; layer < GearTrain.LAYERS; layer++)
            if (gears[pin][layer] != null) tag.put("pin" + pin + "_" + layer, gears[pin][layer].save());
    }

    private void readGears(CompoundTag tag) {
        for (int pin = 0; pin < GearTrain.PINS; pin++) for (int layer = 0; layer < GearTrain.LAYERS; layer++)
            gears[pin][layer] = LooseGear.load(tag.getCompound("pin" + pin + "_" + layer));
        solve();
    }

    @Override
    protected void writeClient(CompoundTag tag) {
        writeGears(tag);
        for (int pin = 0; pin < GearTrain.PINS; pin++) if (speeds[pin] != 0) tag.putDouble("rpm" + pin, speeds[pin]);
    }

    @Override
    protected void readClient(CompoundTag tag) {
        readGears(tag);
        for (int pin = 0; pin < GearTrain.PINS; pin++) speeds[pin] = tag.getDouble("rpm" + pin);
    }

    /** Which way its pins point, compared to the axis they turn around. */
    public boolean reversed() { return getBlockState().getValue(MachineBlock.Facing.FACING).getAxisDirection() == Direction.AxisDirection.POSITIVE; }
}
