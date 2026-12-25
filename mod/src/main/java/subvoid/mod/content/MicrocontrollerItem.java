package subvoid.mod.content;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;
import subvoid.sim.hardware.Chip;
import subvoid.sim.shell.Firmware;

/** A microcontroller in someone's hand. What it was flashed with stays on it. */
public final class MicrocontrollerItem extends BlockItem {
    /** The path of a folder ends in this when it is saved. */
    private static final String FOLDER = "/";
    private static final Codec<Map<String, String>> FILES = Codec.unboundedMap(Codec.STRING, Codec.STRING).xmap(MicrocontrollerItem::read, MicrocontrollerItem::write);
    static final Codec<Firmware> CODEC = RecordCodecBuilder.create(i -> i.group(FILES.fieldOf("files").forGetter(Firmware::files),
            Codec.BOOL.optionalFieldOf("locked", false).forGetter(Firmware::locked)).apply(i, Firmware::new));
    static final StreamCodec<ByteBuf, Firmware> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.<ByteBuf, String, String, Map<String, String>>map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.STRING_UTF8).map(MicrocontrollerItem::read, MicrocontrollerItem::write), Firmware::files,
            ByteBufCodecs.BOOL, Firmware::locked, Firmware::new);

    public final Chip chip;

    MicrocontrollerItem(Block block, Properties properties, Chip chip) {
        super(block, properties);
        this.chip = chip;
    }

    private static Map<String, String> read(Map<String, String> saved) {
        Map<String, String> files = new HashMap<>();
        saved.forEach((path, text) -> files.put(path.endsWith(FOLDER) ? path.substring(0, path.length() - 1) : path, path.endsWith(FOLDER) ? null : text));
        return files;
    }

    private static Map<String, String> write(Map<String, String> files) {
        Map<String, String> saved = new HashMap<>();
        files.forEach((path, text) -> saved.put(text == null ? path + FOLDER : path, text == null ? "" : text));
        return saved;
    }

    static Firmware firmware(ItemStack stack) { return stack.getOrDefault(Content.FIRMWARE, Firmware.BLANK); }

    /** Blank ones carry nothing, so that they stack with new ones. */
    static void flash(ItemStack stack, Firmware firmware) {
        if (firmware.blank()) stack.remove(Content.FIRMWARE);
        else stack.set(Content.FIRMWARE, firmware);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        Firmware firmware = firmware(stack);
        lines.add((firmware.blank() ? Component.translatable("subvoid.chip.blank", number(chip.firmware)) : Component.translatable("subvoid.chip.firmware", number(firmware.letters()), number(chip.firmware))).withStyle(ChatFormatting.GRAY));
        // The first remark in a script says what it is for.
        if (!firmware.locked()) firmware.script().lines().filter(line -> line.matches("# *[^!# ].*")).findFirst().ifPresent(line -> lines.add(Component.literal(line.substring(1).strip()).withStyle(ChatFormatting.WHITE)));
        else lines.add(Component.translatable("subvoid.chip.locked").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("subvoid.chip.steps", chip.steps).withStyle(ChatFormatting.GRAY));
        if (chip != Chip.BASIC) lines.add(Component.translatable("subvoid.chip." + chip.id(), chip.radio).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("subvoid.part.tier", chip.tier.number()).withStyle(ChatFormatting.GRAY));
    }

    private static String number(int number) { return String.format(Locale.ROOT, "%,d", number); }
}
