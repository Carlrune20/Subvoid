package subvoid.mod.content;

import java.util.Locale;
import java.util.function.Predicate;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.Vec3;
import subvoid.mod.arms.Guns;

/** The glass of one light or screen, which bullets crack and break. A wrench puts in a new one. */
public final class Glass {
    public enum State implements StringRepresentable {
        WHOLE,
        /** Still works, but a light flickers. */
        CRACKED,
        /** Dark until someone repairs it. */
        BROKEN;

        @Override public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
        /** The same as in files, like Minecraft's own. */
        @Override public String toString() { return getSerializedName(); }
    }

    public static final EnumProperty<State> STATE = EnumProperty.create("glass", State.class);
    /** Breaks at any bullet. */
    static final double THIN = 1;
    /** Takes two or three bullets from a pistol. */
    static final double GUARDED = 45;
    private static final int SHARDS = 14, SPARKS = 8;
    private static final String TAKEN = "glass_damage";

    private final MachineBlockEntity machine;
    private final double strength;
    private final int tier;
    private final Predicate<Direction> open;
    /** The damage so far. */
    private double taken;

    /**
     * @param strength the damage that breaks it, on the scale of people's health
     * @param tier the least power of a bullet that does anything to it
     * @param open whether a bullet that comes in through this side of the block meets the glass
     */
    Glass(MachineBlockEntity machine, double strength, int tier, Predicate<Direction> open) {
        this.machine = machine;
        this.strength = strength;
        this.tier = tier;
        this.open = open;
    }

    private State state() { return machine.getBlockState().getValue(STATE); }

    boolean broken() { return state() == State.BROKEN; }

    boolean damaged() { return state() != State.WHOLE; }

    /** Whether a machine in this state can light up. */
    static boolean works(BlockState state) { return !state.hasProperty(STATE) || state.getValue(STATE) != State.BROKEN; }

    void shot(Direction face, int power, double damage) {
        if (broken() || power < tier || !open.test(face)) return;
        taken += damage;
        become(taken >= strength ? State.BROKEN : State.CRACKED);
        ServerLevel level = (ServerLevel) machine.getLevel();
        Vec3 at = machine.getBlockPos().getCenter().relative(face, 0.45);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.GLASS.defaultBlockState()), at.x, at.y, at.z, broken() ? SHARDS : SHARDS / 3, 0.2, 0.2, 0.2, 0.1);
        if (broken() && machine.active()) level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, SPARKS, 0.15, 0.15, 0.15, 0.2);
        level.playSound(null, machine.getBlockPos(), Guns.sound(broken() ? "glass.break" : "glass.crack"), SoundSource.BLOCKS, 1, 0.95f + level.random.nextFloat() * 0.1f);
    }

    void repair() {
        taken = 0;
        become(State.WHOLE);
        machine.getLevel().playSound(null, machine.getBlockPos(), Guns.sound("melee.wrench"), SoundSource.BLOCKS, 1, 1);
    }

    private void become(State state) {
        machine.changed();
        if (state == state()) return;
        machine.getLevel().setBlock(machine.getBlockPos(), machine.getBlockState().setValue(STATE, state), Block.UPDATE_CLIENTS);
        machine.sync();
    }

    void save(CompoundTag tag) { if (taken > 0) tag.putDouble(TAKEN, taken); }

    void load(CompoundTag tag) { taken = tag.getDouble(TAKEN); }
}
