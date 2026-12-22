/*
 * Adapted from SuperGlueSelectionPacket and SuperGlueRemovalPacket in Create, https://github.com/Creators-of-Create/Create
 * at commit c09e7a396d1a979ccd8637fd85551fa54132c33a, src/main/java/com/simibubi/create/content/contraptions/glue
 * Copyright (c) The Create Team / The Creators of Create. MIT licence, see licenses/Create.md.
 */
package subvoid.mod.content;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import subvoid.api.BlockKey;
import subvoid.blueprint.Area;
import subvoid.blueprint.Welded;
import subvoid.mod.Convert;
import subvoid.mod.Subvoid;
import subvoid.mod.wiring.Welds;

/** A box that a player welds, or a weld that they remove, sent to the server. */
public record WeldInput(boolean remove, BlockPos from, BlockPos to) implements CustomPacketPayload {
    private static final Type<WeldInput> TYPE = new Type<>(Subvoid.id("weld_input"));
    private static final StreamCodec<ByteBuf, WeldInput> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, WeldInput::remove, BlockPos.STREAM_CODEC, WeldInput::from, BlockPos.STREAM_CODEC, WeldInput::to, WeldInput::new);
    private static final double SLACK = 2, REMOVE_RANGE = 32;

    public static void register(RegisterPayloadHandlersEvent event) { event.registrar("1").playToServer(TYPE, CODEC, WeldInput::handle); }

    private static void handle(WeldInput input, IPayloadContext context) {
        ServerPlayer player = (ServerPlayer) context.player();
        if (player.isSpectator() || !player.mayBuild() || !player.getMainHandItem().is(Content.WELDER)) return;
        ServerLevel level = player.serverLevel();
        BlockKey from = Convert.key(input.from), to = Convert.key(input.to);
        Area area = Area.between(from, to);
        if (input.remove) {
            if (AABB.encapsulatingFullBlocks(input.from, input.to).distanceToSqr(player.getEyePosition()) > REMOVE_RANGE * REMOVE_RANGE || !Welds.at(level, from).contains(area)) return;
            Welds.remove(level, area);
            WelderItem.sparks(level, area, 0.5f);
            return;
        }
        if (!player.canInteractWithBlock(input.to, SLACK) || !Welded.inReach(from, to) || from.equals(to)) return;
        if (!level.isLoaded(input.from) || !Welded.joined(from, to, Welds.blocks(level)).contains(to)) return;
        Welds.add(level, area);
        player.getMainHandItem().hurtAndBreak(1, player, EquipmentSlot.MAINHAND);
        WelderItem.sparks(level, area, 0.95f);
    }

    @Override public Type<WeldInput> type() { return TYPE; }
}
