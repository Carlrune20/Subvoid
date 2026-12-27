package subvoid.mod.arms;

import io.netty.buffer.ByteBuf;
import java.util.function.Consumer;
import net.minecraft.Util;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import subvoid.mod.Subvoid;

/** What players do with their weapons, told to the server, and shots, told to everyone who can see them. */
public final class GunInput {
    private static final StreamCodec<ByteBuf, Vec3> POINT = StreamCodec.composite(ByteBufCodecs.DOUBLE, Vec3::x, ByteBufCodecs.DOUBLE, Vec3::y, ByteBufCodecs.DOUBLE, Vec3::z, Vec3::new);

    /** How a gun was held for a shot. */
    public record Aimed(Vec3 from, float yaw, float pitch, float spread) {
        private static final StreamCodec<ByteBuf, Aimed> CODEC = StreamCodec.composite(POINT, Aimed::from, ByteBufCodecs.FLOAT, Aimed::yaw, ByteBufCodecs.FLOAT, Aimed::pitch, ByteBufCodecs.FLOAT, Aimed::spread, Aimed::new);
    }

    /** @param seen the time on the server that the shooter saw around them */
    public record Shoot(Aimed aimed, double seen) implements CustomPacketPayload {
        private static final Type<Shoot> TYPE = new Type<>(Subvoid.id("shoot"));

        @Override public Type<Shoot> type() { return TYPE; }
    }

    /** A blow with a melee weapon. Bullets need the same to be known. */
    public record Swing(Aimed aimed, double seen) implements CustomPacketPayload {
        private static final Type<Swing> TYPE = new Type<>(Subvoid.id("swing"));

        @Override public Type<Swing> type() { return TYPE; }
    }

    /** @param other whether to load another kind of ammo */
    public record Reload(boolean other) implements CustomPacketPayload {
        private static final Type<Reload> TYPE = new Type<>(Subvoid.id("reload"));

        @Override public Type<Reload> type() { return TYPE; }
    }

    public record Aim(boolean up) implements CustomPacketPayload {
        private static final Type<Aim> TYPE = new Type<>(Subvoid.id("aim"));

        @Override public Type<Aim> type() { return TYPE; }
    }

    /** A shot of someone else. @param quiet whether the gun has a suppressor */
    public record Shot(int shooter, Aimed aimed, int number, Item gun, Item ammo, boolean quiet) implements CustomPacketPayload {
        private static final Type<Shot> TYPE = new Type<>(Subvoid.id("shot"));
        private static final StreamCodec<RegistryFriendlyByteBuf, Shot> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Shot::shooter, Aimed.CODEC, Shot::aimed, ByteBufCodecs.VAR_INT, Shot::number,
                ByteBufCodecs.registry(Registries.ITEM), Shot::gun, ByteBufCodecs.registry(Registries.ITEM), Shot::ammo, ByteBufCodecs.BOOL, Shot::quiet, Shot::new);

        @Override public Type<Shot> type() { return TYPE; }
    }

    /** Draws and plays a shot. Set by the client. */
    public static Consumer<Shot> listener = shot -> {};

    private GunInput() {}

    static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        registrar.playToServer(Shoot.TYPE, StreamCodec.composite(Aimed.CODEC, Shoot::aimed, ByteBufCodecs.DOUBLE, Shoot::seen, Shoot::new), (input, context) -> Shooting.shoot((ServerPlayer) context.player(), input.aimed, input.seen, Util.getMillis()));
        registrar.playToServer(Swing.TYPE, StreamCodec.composite(Aimed.CODEC, Swing::aimed, ByteBufCodecs.DOUBLE, Swing::seen, Swing::new), (input, context) -> Fighting.swing((ServerPlayer) context.player(), input.aimed, input.seen, Util.getMillis()));
        registrar.playToServer(Reload.TYPE, StreamCodec.composite(ByteBufCodecs.BOOL, Reload::other, Reload::new), (input, context) -> Shooting.reload((ServerPlayer) context.player(), input.other));
        registrar.playToServer(Aim.TYPE, StreamCodec.composite(ByteBufCodecs.BOOL, Aim::up, Aim::new), (input, context) -> Shooting.aim((ServerPlayer) context.player(), input.up));
        registrar.playToClient(Shot.TYPE, Shot.CODEC, (shot, context) -> listener.accept(shot));
    }
}
