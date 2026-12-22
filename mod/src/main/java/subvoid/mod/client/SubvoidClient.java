package subvoid.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import net.neoforged.neoforge.client.event.AddSectionGeometryEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import net.neoforged.neoforge.entity.PartEntity;
import subvoid.api.Bus;
import subvoid.api.Cell;
import subvoid.api.CellBox;
import subvoid.api.Port;
import subvoid.api.Wire;
import subvoid.mod.Convert;
import subvoid.mod.Subvoid;
import subvoid.mod.content.Content;
import subvoid.mod.content.MachineBlock;
import subvoid.mod.content.Pulleys;
import subvoid.mod.content.Terminal;
import subvoid.mod.content.WireSpoolItem;
import subvoid.mod.wiring.Glue;
import subvoid.mod.wiring.WireStorage;

/** Draws wires as part of the chunk, shows ports while the player holds a wire spool, and sets up everything else that is drawn. */
public final class SubvoidClient {
    private static final int SECTION = 16 * Cell.PER_BLOCK;

    private SubvoidClient() {}

    private static void redraw(IAttachmentHolder holder, List<Wire> wires) {
        if (!(holder instanceof LevelChunk chunk)) return;
        Minecraft.getInstance().execute(() -> {
            for (Wire wire : wires)
                for (CellBox box : wire.boxes())
                    for (int y = Math.floorDiv(box.y0(), SECTION); y <= Math.floorDiv(box.y1() - 1, SECTION); y++)
                        Minecraft.getInstance().levelRenderer.setSectionDirty(chunk.getPos().x, y, chunk.getPos().z);
        });
    }

    /** Draws a piece of wire outside of a chunk. */
    static void wire(Wire wire, CellBox box, VertexConsumer buffer, PoseStack.Pose pose, ToIntFunction<BlockPos> light) {
        Events.draw(buffer, pose, box, Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(Subvoid.id("block/" + Events.texture(wire))), light);
    }

    @EventBusSubscriber(modid = Subvoid.ID, value = Dist.CLIENT)
    static final class Events {
        private record Piece(String texture, CellBox box) {}

        @SubscribeEvent
        static void onSetup(FMLClientSetupEvent event) {
            WireStorage.clientListener = SubvoidClient::redraw;
            Pulleys.Moving.partsListener = moving -> { for (PartEntity<?> part : moving.getParts()) ((ClientLevel) moving.level()).partEntities.put(part.getId(), part); };
            MachineBlock.OPENER = machine -> {
                Minecraft minecraft = Minecraft.getInstance();
                if (machine instanceof Terminal terminal && minecraft.player != null && !minecraft.player.isSecondaryUseActive()) minecraft.setScreen(new TerminalScreen(terminal));
            };
        }

        @SubscribeEvent
        static void onRenderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerBlockEntityRenderer(Content.MACHINE.get(), MachineRenderer::new);
            event.registerEntityRenderer(Content.MOVING.get(), MovingRenderer::new);
        }

        @SubscribeEvent
        static void onModels(ModelEvent.RegisterAdditional event) { event.register(MachineRenderer.FAN_ROTOR); }

        @SubscribeEvent
        static void onSection(AddSectionGeometryEvent event) {
            BlockPos origin = event.getSectionOrigin();
            Level level = event.getLevel();
            int chunkX = SectionPos.blockToSectionCoord(origin.getX()), chunkZ = SectionPos.blockToSectionCoord(origin.getZ());
            if (!level.hasChunk(chunkX, chunkZ)) return;
            int x = origin.getX() * Cell.PER_BLOCK, y = origin.getY() * Cell.PER_BLOCK, z = origin.getZ() * Cell.PER_BLOCK;
            CellBox section = new CellBox(x, y, z, x + SECTION, y + SECTION, z + SECTION);
            List<Piece> pieces = new ArrayList<>();
            for (Wire wire : level.getChunk(chunkX, chunkZ).getExistingData(WireStorage.WIRES).orElse(List.of()))
                for (CellBox box : wire.boxes()) {
                    CellBox part = box.clip(section);
                    if (!part.isEmpty()) pieces.add(new Piece(texture(wire),
                            new CellBox(part.x0() - x, part.y0() - y, part.z0() - z, part.x1() - x, part.y1() - y, part.z1() - z)));
                }
            if (pieces.isEmpty()) return;
            var atlas = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS);
            event.addRenderer(context -> {
                VertexConsumer buffer = context.getOrCreateChunkBuffer(RenderType.solid());
                for (Piece piece : pieces)
                    draw(buffer, context.getPoseStack().last(), piece.box, atlas.apply(Subvoid.id("block/" + piece.texture)),
                            at -> LevelRenderer.getLightColor(context.getRegion(), origin.offset(at)));
            });
        }

        private static String texture(Wire wire) {
            if (wire.bus() == Bus.DATA) return "data_wire";
            return wire.capacity() > Content.THIN_POWER_WIRE.get().capacity ? "power_wire" : "thin_power_wire";
        }

        /** Draws a run of wire in one piece per block, so each piece takes the light of its own block. */
        private static void draw(VertexConsumer buffer, PoseStack.Pose pose, CellBox box, TextureAtlasSprite sprite, ToIntFunction<BlockPos> light) {
            for (int x = box.x0(); x < box.x1(); x = after(x))
                for (int y = box.y0(); y < box.y1(); y = after(y))
                    for (int z = box.z0(); z < box.z1(); z = after(z)) {
                        int[] lo = {x, y, z}, hi = {Math.min(after(x), box.x1()), Math.min(after(y), box.y1()), Math.min(after(z), box.z1())};
                        int packed = light.applyAsInt(new BlockPos(Math.floorDiv(x, Cell.PER_BLOCK), Math.floorDiv(y, Cell.PER_BLOCK), Math.floorDiv(z, Cell.PER_BLOCK)));
                        for (Direction side : Direction.values()) face(buffer, pose, lo, hi, side, sprite, packed);
                    }
        }

        private static int after(int cell) { return (Math.floorDiv(cell, Cell.PER_BLOCK) + 1) * Cell.PER_BLOCK; }

        private static void face(VertexConsumer buffer, PoseStack.Pose pose, int[] lo, int[] hi, Direction side, TextureAtlasSprite sprite, int light) {
            int axis = side.getAxis().ordinal(), u = (axis + 1) % 3, v = (axis + 2) % 3;
            boolean positive = side.getAxisDirection() == Direction.AxisDirection.POSITIVE;
            float shade = side == Direction.UP ? 1 : side == Direction.DOWN ? 0.5f : side.getAxis() == Direction.Axis.Z ? 0.8f : 0.6f;
            for (int i = 0; i < 4; i++) {
                int corner = positive ? i : 3 - i;
                boolean farU = corner == 1 || corner == 2, farV = corner >= 2;
                float[] at = new float[3];
                at[axis] = (float) (positive ? hi : lo)[axis] / Cell.PER_BLOCK;
                at[u] = (float) (farU ? hi : lo)[u] / Cell.PER_BLOCK;
                at[v] = (float) (farV ? hi : lo)[v] / Cell.PER_BLOCK;
                buffer.addVertex(pose, at[0], at[1], at[2]).setColor(shade, shade, shade, 1)
                        .setUv(sprite.getU(farU ? (float) (hi[u] - lo[u]) / Cell.PER_BLOCK : 0), sprite.getV(farV ? (float) (hi[v] - lo[v]) / Cell.PER_BLOCK : 0))
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, side.getStepX(), side.getStepY(), side.getStepZ());
            }
        }

        private static void showGlue(RenderHighlightEvent.Block event, Level level) {
            Vec3 camera = event.getCamera().getPosition();
            ChunkPos here = new ChunkPos(event.getTarget().getBlockPos());
            ChunkPos.rangeClosed(here, 1).filter(at -> level.hasChunk(at.x, at.z)).flatMap(at -> Glue.in(level.getChunk(at.x, at.z)).stream()).distinct().forEach(glue -> {
                AABB box = AABB.encapsulatingFullBlocks(Convert.pos(glue.min()), Convert.pos(glue.max())).inflate(0.02).move(camera.reverse());
                LevelRenderer.renderLineBox(event.getPoseStack(), event.getMultiBufferSource().getBuffer(RenderType.lines()), box, 0.45f, 0.9f, 0.75f, 1);
            });
        }

        @SubscribeEvent
        static void onHighlight(RenderHighlightEvent.Block event) {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.player != null && minecraft.player.getMainHandItem().is(Content.GLUE)) showGlue(event, minecraft.player.level());
            if (minecraft.player == null || !(minecraft.player.getMainHandItem().getItem() instanceof WireSpoolItem spool)) return;
            BlockPos pos = event.getTarget().getBlockPos();
            var state = minecraft.player.level().getBlockState(pos);
            if (!(state.getBlock() instanceof MachineBlock block)) return;
            Vec3 camera = event.getCamera().getPosition();
            VertexConsumer lines = event.getMultiBufferSource().getBuffer(RenderType.lines());
            for (Port port : block.ports(state)) {
                if (port.bus() != spool.bus) continue;
                Cell cell = port.cell(Convert.key(pos));
                double x = (double) cell.x() / Cell.PER_BLOCK - camera.x, y = (double) cell.y() / Cell.PER_BLOCK - camera.y, z = (double) cell.z() / Cell.PER_BLOCK - camera.z;
                double size = 1.0 / Cell.PER_BLOCK;
                LevelRenderer.renderLineBox(event.getPoseStack(), lines, x, y, z, x + size, y + size, z + size, 1, 0.8f, 0.2f, 1);
            }
        }
    }
}
