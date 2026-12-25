package subvoid.mod.wiring;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ExtraCodecs;
import net.neoforged.neoforge.attachment.AttachmentSyncHandler;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.jetbrains.annotations.Nullable;
import subvoid.api.BlockKey;
import subvoid.api.Bus;
import subvoid.api.Cell;
import subvoid.api.PortKey;
import subvoid.api.Span;
import subvoid.api.Wire;
import subvoid.mod.Subvoid;

/** Saves wires on chunks and sends them to clients. Every chunk a wire crosses holds the whole wire. */
public final class WireStorage {
    private static final Codec<Bus> BUS = Codec.stringResolver(Bus::name, Bus::valueOf);
    private static final Codec<BlockKey> BLOCK = triple(BlockKey::new, BlockKey::x, BlockKey::y, BlockKey::z);
    private static final Codec<Cell> CELL = triple(Cell::new, Cell::x, Cell::y, Cell::z);
    private static final Codec<PortKey> PORT = RecordCodecBuilder.create(i -> i.group(
            BLOCK.fieldOf("block").forGetter(PortKey::block), Codec.STRING.fieldOf("port").forGetter(PortKey::port)).apply(i, PortKey::new));
    private static final Codec<Span> SPAN = RecordCodecBuilder.create(i -> i.group(CELL.fieldOf("from").forGetter(Span::from), CELL.fieldOf("to").forGetter(Span::to), Codec.INT.fieldOf("sag").forGetter(Span::sag)).apply(i, Span::new));
    private static final Codec<Wire> WIRE = RecordCodecBuilder.create(i -> i.group(
            UUIDUtil.CODEC.fieldOf("id").forGetter(Wire::id), Codec.STRING.optionalFieldOf("type", "").forGetter(Wire::type), BUS.fieldOf("bus").forGetter(Wire::bus),
            PORT.fieldOf("a").forGetter(Wire::a), PORT.fieldOf("b").forGetter(Wire::b),
            Codec.LONG.fieldOf("capacity").forGetter(Wire::capacity),
            ExtraCodecs.nonEmptyList(CELL.listOf()).fieldOf("corners").forGetter(Wire::corners), SPAN.listOf().optionalFieldOf("spans", List.of()).forGetter(Wire::spans)).apply(i, WireStorage::wire));
    public static final Codec<List<Wire>> CODEC = WIRE.listOf();

    /** Told about a chunk and its wires when they change on a client. Set by client code only. */
    public static BiConsumer<IAttachmentHolder, List<Wire>> clientListener = (chunk, wires) -> {};

    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, Subvoid.ID);
    public static final Supplier<AttachmentType<List<Wire>>> WIRES = ATTACHMENTS.register("wires",
            () -> AttachmentType.<List<Wire>>builder(() -> List.of()).serialize(CODEC, wires -> !wires.isEmpty()).sync(new Sync()).build());

    static { Welds.register(); }

    private WireStorage() {}

    /** Wires saved before they had colors get the usual one. */
    private static Wire wire(UUID id, String type, Bus bus, PortKey a, PortKey b, long capacity, List<Cell> corners, List<Span> spans) {
        return new Wire(id, !type.isEmpty() ? type : bus == Bus.DATA ? "subvoid:data_wire" : "subvoid:red_wire", bus, a, b, capacity, corners, spans);
    }

    private interface Three<T> {
        T make(int x, int y, int z);
    }

    private static <T> Codec<T> triple(Three<T> maker, ToIntFunction<T> x, ToIntFunction<T> y,
            ToIntFunction<T> z) {
        return Codec.INT.listOf(3, 3).xmap(l -> maker.make(l.get(0), l.get(1), l.get(2)),
                t -> List.of(x.applyAsInt(t), y.applyAsInt(t), z.applyAsInt(t)));
    }

    private static final class Sync implements AttachmentSyncHandler<List<Wire>> {
        private static final StreamCodec<RegistryFriendlyByteBuf, List<Wire>> STREAM = ByteBufCodecs.fromCodecWithRegistries(CODEC);

        @Override
        public void write(RegistryFriendlyByteBuf buffer, List<Wire> wires, boolean first) { STREAM.encode(buffer, wires); }

        @Override
        public List<Wire> read(IAttachmentHolder holder, RegistryFriendlyByteBuf buffer, @Nullable List<Wire> before) {
            List<Wire> wires = STREAM.decode(buffer);
            if (before != null) clientListener.accept(holder, before);
            clientListener.accept(holder, wires);
            return wires;
        }
    }
}
