package subvoid.mod.arms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import org.jetbrains.annotations.Nullable;
import subvoid.api.MaterialProfile;
import subvoid.mod.Subvoid;
import subvoid.mod.content.Locker;
import subvoid.mod.content.Materials;
import subvoid.sim.arms.Melee;

/** A weapon for close fights. Some are also tools: a crowbar forces doors open, and a wrench takes machines apart. */
public final class MeleeItem extends Item {
    private static final Codec<Melee> CODEC = RecordCodecBuilder.create(i -> i.group(Codec.DOUBLE.fieldOf("damage").forGetter(Melee::damage), Codec.DOUBLE.fieldOf("reach").forGetter(Melee::reach), Codec.INT.fieldOf("ticks").forGetter(Melee::ticks),
            Codec.DOUBLE.fieldOf("breath").forGetter(Melee::breath), Codec.DOUBLE.optionalFieldOf("stagger", 0.0).forGetter(Melee::stagger), Codec.BOOL.optionalFieldOf("blade", false).forGetter(Melee::blade), Codec.DOUBLE.optionalFieldOf("loudness", 1.0).forGetter(Melee::loudness)).apply(i, Melee::new));
    static final DataMapType<Item, Melee> TYPE = DataMapType.builder(Subvoid.id("melee"), Registries.ITEM, CODEC).synced(CODEC, true).build();

    private static final TagKey<Block> WEAK_DOORS = TagKey.create(Registries.BLOCK, Subvoid.id("weak_doors"));
    /** Machines and shafts. Walls are too much for a wrench. */
    private static final int LOOSE = 2;
    private static final int SOUND_EVERY = 10;

    /** What a weapon does besides hitting. */
    public enum Tool {
        NONE(0), CROWBAR(50), WRENCH(20);

        private final int ticks;

        Tool(int ticks) { this.ticks = ticks; }

        private boolean works(Level level, BlockPos pos, Player player) {
            BlockState state = level.getBlockState(pos);
            Locker locker = level.getBlockEntity(pos) instanceof Locker found ? found : null;
            return switch (this) {
                case NONE -> false;
                case CROWBAR -> locker != null ? locker.pries(player.isSecondaryUseActive()) : state.is(WEAK_DOORS) && state.getOptionalValue(BlockStateProperties.OPEN).filter(open -> !open).isPresent();
                case WRENCH -> (locker == null || !locker.shut()) && Materials.of(state.getBlock()) instanceof MaterialProfile material && material.breachTier() <= LOOSE;
            };
        }
    }

    public final Tool tool;

    public MeleeItem(Properties properties, Tool tool) {
        super(properties.stacksTo(1));
        this.tool = tool;
    }

    /** Whether this adjusts machines. */
    public static boolean wrench(ItemStack stack) { return stack.getItem() instanceof MeleeItem item && item.tool == Tool.WRENCH; }

    public static @Nullable Melee melee(ItemStack stack) { return stack.getItemHolder().getData(TYPE); }

    @Override public boolean canAttackBlock(BlockState state, Level level, BlockPos pos, Player player) { return false; }

    /** The wrench needs people to sneak, because machines do something when clicked. */
    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null || tool == Tool.NONE || tool == Tool.WRENCH && !player.isSecondaryUseActive() || !player.mayBuild() || !tool.works(context.getLevel(), context.getClickedPos(), player)) return InteractionResult.PASS;
        player.startUsingItem(context.getHand());
        return InteractionResult.CONSUME;
    }

    private @Nullable BlockPos aimedAt(Level level, Player player) {
        BlockHitResult hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.NONE);
        return tool.works(level, hit.getBlockPos(), player) ? hit.getBlockPos() : null;
    }

    @Override
    public void onUseTick(Level level, LivingEntity user, ItemStack stack, int left) {
        if (!(user instanceof Player player)) return;
        if (aimedAt(level, player) == null) player.stopUsingItem();
        else if (left % SOUND_EVERY == 0) player.playSound(Guns.sound(tool == Tool.CROWBAR ? "melee.pry" : "melee.wrench"));
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity user) {
        BlockPos pos = user instanceof Player player ? aimedAt(level, player) : null;
        if (level.isClientSide || pos == null || !level.mayInteract((Player) user, pos)) return stack;
        BlockState state = level.getBlockState(pos);
        if (tool == Tool.WRENCH) {
            // Other mods may protect a place. The game's own check would refuse, because weapons cannot dig.
            if (!NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos, state, (Player) user)).isCanceled()) level.destroyBlock(pos, true, user);
            return stack;
        }
        if (level.getBlockEntity(pos) instanceof Locker locker) locker.pried((Player) user);
        else if (state.getBlock() instanceof DoorBlock door) door.setOpen(user, level, state, pos, true);
        else level.setBlockAndUpdate(pos, state.setValue(BlockStateProperties.OPEN, true));
        level.gameEvent(user, GameEvent.BLOCK_OPEN, pos);
        level.playSound(null, pos, Guns.sound("melee.forced"), SoundSource.BLOCKS, 1, 1);
        return stack;
    }

    @Override public int getUseDuration(ItemStack stack, LivingEntity user) { return tool.ticks; }
    @Override public UseAnim getUseAnimation(ItemStack stack) { return UseAnim.BRUSH; }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        Melee melee = melee(stack);
        if (melee == null) return;
        lines.add(Component.translatable("subvoid.melee.damage", Math.round(melee.damage()), "%.1f".formatted(20.0 / melee.ticks())).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("subvoid.melee.reach", "%.1f".formatted(melee.reach())).withStyle(ChatFormatting.GRAY));
        if (tool != Tool.NONE) lines.add(Component.translatable("subvoid.melee." + (tool == Tool.CROWBAR ? "crowbar" : "wrench")).withStyle(ChatFormatting.GRAY));
    }
}
