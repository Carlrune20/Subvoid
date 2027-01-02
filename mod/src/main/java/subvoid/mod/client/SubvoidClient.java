package subvoid.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.FoliageColor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import net.neoforged.neoforge.client.event.AddSectionGeometryEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.client.event.RegisterDimensionSpecialEffectsEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.entity.PartEntity;
import net.neoforged.neoforge.registries.DeferredBlock;
import subvoid.api.Bus;
import subvoid.api.Cell;
import subvoid.api.CellBox;
import subvoid.api.Port;
import subvoid.api.Span;
import subvoid.api.Wire;
import subvoid.mod.Convert;
import subvoid.mod.Subvoid;
import subvoid.mod.arms.Guns;
import subvoid.mod.content.Arms;
import subvoid.mod.content.Bars;
import subvoid.mod.content.Content;
import subvoid.mod.content.HighVoltage;
import subvoid.mod.content.Lights;
import subvoid.mod.content.Laptop;
import subvoid.mod.content.MachineBlock;
import subvoid.mod.content.MachineBlockEntity;
import subvoid.mod.content.MeterItem;
import subvoid.mod.content.Moving;
import subvoid.mod.content.NoteItem;
import subvoid.mod.content.Peripherals;
import subvoid.mod.content.PowerCellItem;
import subvoid.mod.content.Swinging;
import subvoid.mod.content.TabletItem;
import subvoid.mod.content.Terminal;
import subvoid.mod.content.WireSpoolItem;
import subvoid.mod.grid.Line;
import subvoid.mod.grid.Lines;
import subvoid.mod.guard.Guards;
import subvoid.mod.wiring.WireStorage;
import subvoid.sim.arms.Mod;
import subvoid.sim.light.Glow;

/** Draws wires as part of the chunk, shows ports while the player holds a wire spool, and sets up everything else that is drawn. */
public final class SubvoidClient {
    private static final int SECTION = 16 * Cell.PER_BLOCK, ICON = 0xFFE3A6, LENS = 0x59605F;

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

    private static void redrawLines(IAttachmentHolder holder, List<Line> lines) {
        if (!(holder instanceof LevelChunk chunk)) return;
        Minecraft.getInstance().execute(() -> {
            for (Line line : lines) for (Vec3 point : line.points(4)) Minecraft.getInstance().levelRenderer.setSectionDirty(SectionPos.blockToSectionCoord(point.x), SectionPos.blockToSectionCoord(point.y), SectionPos.blockToSectionCoord(point.z));
        });
    }

    /** Draws a wire outside of a chunk. */
    static void wire(Wire wire, VertexConsumer buffer, PoseStack.Pose pose, ToIntFunction<BlockPos> light) {
        TextureAtlasSprite sprite = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(Subvoid.id("block/" + Events.texture(wire)));
        for (CellBox box : wire.lying()) Events.draw(buffer, pose, box, sprite, light);
        for (Span span : wire.spans()) {
            List<Vec3> points = SpanView.points(span);
            for (int i = 1; i < points.size(); i++) SpanView.piece(buffer, pose, points.get(i - 1), points.get(i), sprite, light);
        }
    }

    @EventBusSubscriber(modid = Subvoid.ID, value = Dist.CLIENT)
    static final class Events {
        private static final ArmorModels ARMOR = new ArmorModels();

        private record Piece(String texture, CellBox box) {}

        private static final String CABLE = "high_voltage_cable";
        private static final double CABLE_PIECE = 1.5, CABLE_HALF = 1.1 / 16;

        private record Hanging(String texture, Vec3 from, Vec3 to) {}

        @SubscribeEvent
        static void onSetup(FMLClientSetupEvent event) {
            WireStorage.clientListener = SubvoidClient::redraw;
            Lines.clientListener = SubvoidClient::redrawLines;
            Lights.clientListener = LampLight::changed;
            Moving.partsListener = Events::addParts;
            Swinging.partsListener = Events::addParts;
            NoteItem.OPENER = text -> Minecraft.getInstance().setScreen(new NoteScreen(text));
            TabletItem.OPENER = () -> Minecraft.getInstance().setScreen(TerminalScreen.tablet());
            event.enqueueWork(SkyShaders::loadPictures);
            event.enqueueWork(() -> ItemProperties.register(Content.TABLET.get(), Subvoid.id("on"), (stack, level, holder, seed) -> stack.has(Content.SWITCHED_ON) ? 1 : 0));
            event.enqueueWork(() -> { for (var cell : Content.cells()) ItemProperties.register(cell.get(), Subvoid.id("charged"), (stack, level, holder, seed) -> PowerCellItem.charged(stack) ? 1 : 0); });
            MachineBlock.OPENER = machine -> {
                Minecraft minecraft = Minecraft.getInstance();
                if (minecraft.player == null || minecraft.player.isSecondaryUseActive()) return;
                if (machine.shattered()) {
                    minecraft.player.displayClientMessage(Component.translatable("subvoid.glass.broken"), true);
                    return;
                }
                switch (machine) {
                    case Terminal terminal -> minecraft.setScreen(new TerminalScreen(terminal));
                    case Laptop laptop -> { if (laptop.open()) minecraft.setScreen(new TerminalScreen(laptop)); }
                    case Peripherals.Panel panel -> minecraft.setScreen(new TerminalScreen(panel));
                    case Peripherals.Keyboard keyboard -> minecraft.setScreen(new TerminalScreen(keyboard));
                    default -> {}
                }
            };
        }

        @SubscribeEvent
        static void onRenderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerBlockEntityRenderer(Content.MACHINE.get(), MachineRenderer::new);
            event.registerEntityRenderer(Content.MOVING.get(), MovingRenderer::new);
            event.registerEntityRenderer(Content.SWINGING.get(), SwingingRenderer::new);
            event.registerEntityRenderer(Content.LOOT_BAG.get(), LootBagRenderer::new);
            event.registerEntityRenderer(Guns.TARGET.get(), TargetRenderer::new);
            event.registerEntityRenderer(Guards.GUARD.get(), GuardRenderer::new);
        }

        /** Players can wear what glows too, and backpacks. */
        @SubscribeEvent
        static void onLayers(EntityRenderersEvent.AddLayers event) { for (var skin : event.getSkins()) if (event.getSkin(skin) instanceof PlayerRenderer renderer) {
            renderer.addLayer(new VisorLayer<>(renderer));
            renderer.addLayer(new BackpackLayer(renderer));
        } }

        @SubscribeEvent
        static void onModels(ModelEvent.BakingCompleted event) { FarLand.forget(); }

        @SubscribeEvent
        static void onSky(RegisterDimensionSpecialEffectsEvent event) {
            event.register(BuiltinDimensionTypes.OVERWORLD_EFFECTS, SkyView.OVERWORLD);
            NeoForge.EVENT_BUS.register(SkyView.class);
            NeoForge.EVENT_BUS.register(Mist.class);
            NeoForge.EVENT_BUS.register(WorldLight.class);
            NeoForge.EVENT_BUS.register(LampLight.class);
            NeoForge.EVENT_BUS.register(Surfaces.class);
            NeoForge.EVENT_BUS.register(FarLand.class);
            FarLand.listen();
        }

        @SubscribeEvent
        static void onBlockColors(RegisterColorHandlersEvent.Block event) {
            // Spruce has one green for every biome otherwise, and our forests are blue
            event.register((state, level, pos, layer) -> level == null || pos == null ? FoliageColor.getEvergreenColor() : BiomeColors.getAverageFoliageColor(level, pos), Blocks.SPRUCE_LEAVES);
            event.register((state, level, pos, layer) -> level != null && pos != null && level.getBlockEntity(pos) instanceof Lights.Light light ? light.tint() : lamp(state), lamps().toArray(Block[]::new));
        }

        @SubscribeEvent
        static void onItemColors(RegisterColorHandlersEvent.Item event) {
            // Warm, so that people can tell the glass from the metal in the small pictures
            for (Block lamp : lamps()) event.register((stack, layer) -> 0xFF000000 | (lamp == Content.EMERGENCY_LIGHT.get() ? Glow.COLORS.get("red") : ICON), lamp);
            for (var piece : Arms.ARMOR) event.register((stack, layer) -> 0xFF000000 | (layer == 1 ? Arms.visor(stack) : 0xFFFFFF), piece.get());
            for (var gun : Arms.GUNS) event.register((stack, layer) -> 0xFF000000 | (layer == 1 ? Guns.mods(stack).laser() : layer == 2 ? Guns.lit(stack, Mod.FLASHLIGHT) ? 0xFFFFFF : LENS : 0xFFFFFF), gun.get());
            for (var part : Arms.PARTS.values()) event.register((stack, layer) -> 0xFF000000 | (layer == 1 ? Guns.mods(stack).laser() : layer == 2 ? LENS : 0xFFFFFF), part.get());
        }

        private static List<Block> lamps() { return Content.everyLight().<Block>map(DeferredBlock::get).toList(); }

        /** The color of a lamp that nobody has told anything. */
        private static int lamp(BlockState state) { return !state.getValue(MachineBlock.ACTIVE) ? Glow.DARK : state.is(Content.EMERGENCY_LIGHT) ? Glow.COLORS.get("red") : Glow.COLORS.get("white"); }

        @SubscribeEvent
        static void onShaders(RegisterShadersEvent event) { SkyShaders.register(event); }

        @SubscribeEvent
        static void onMenus(RegisterMenuScreensEvent event) { 
            event.register(Content.PARTS_MENU.get(), PartsScreen::new);
            event.register(Content.CELL_MENU.get(), CellScreen::new);
            event.register(Content.LOCK_MENU.get(), LockScreen::new);
        }

        @SubscribeEvent
        static void onReloadListeners(RegisterClientReloadListenersEvent event) { event.registerReloadListener(ARMOR); }

        @SubscribeEvent
        static void onItemExtensions(RegisterClientExtensionsEvent event) {
            for (var piece : Arms.ARMOR) event.registerItem(ARMOR, piece.get());
            for (var item : Arms.GUNS) event.registerItem(GunView.EXTENSIONS, item.get());
        }

        private static void addParts(Entity entity) { for (PartEntity<?> part : entity.getParts()) ((ClientLevel) entity.level()).partEntities.put(part.getId(), part); }

        @SubscribeEvent
        static void onModels(ModelEvent.RegisterAdditional event) {
            event.register(MachineRenderer.FAN_ROTOR);
            event.register(MachineRenderer.BEARING_PLATE);
            event.register(MachineRenderer.THIN_SHAFT);
            event.register(MachineRenderer.VALVE_WHEEL);
            event.register(MachineRenderer.WINCH_CRANK);
            event.register(MachineRenderer.CHAIN_LINK);
            event.register(MachineRenderer.SHAFT_PANEL);
            event.register(MachineRenderer.PLAIN_PANEL);
            event.register(MachineRenderer.BEACON_MIRROR);
            event.register(MachineRenderer.SOLAR_NECK);
            event.register(MachineRenderer.SOLAR_FRAME);
            event.register(MachineRenderer.SOLAR_PANEL);
            MachineRenderer.WIND.forEach(event::register);
            Rotors.MODELS.forEach(event::register);
            event.register(LootBagRenderer.MODEL);
            for (Mod mod : Mod.values()) event.register(GunModel.part(mod));
        }

        @SubscribeEvent
        static void onBaked(ModelEvent.ModifyBakingResult event) {
            for (var box : List.of(Content.GEAR_CASE, Content.CORNER_GEARBOX))
                for (BlockState state : box.get().getStateDefinition().getPossibleStates()) event.getModels().computeIfPresent(BlockModelShaper.stateToModelLocation(state), (at, model) -> new PanelModel(model));
            for (var bank : Content.CELL_BANKS) {
                for (BlockState state : bank.get().getStateDefinition().getPossibleStates()) event.getModels().computeIfPresent(BlockModelShaper.stateToModelLocation(state), (at, model) -> new CellModel(model));
                event.getModels().computeIfPresent(ModelResourceLocation.inventory(bank.getId()), (at, model) -> new CellModel(model));
            }
            for (Bars.Bar bar : List.of(HighVoltage.STRUT.get(), HighVoltage.BRACE.get())) for (BlockState state : bar.getStateDefinition().getPossibleStates()) event.getModels().computeIfPresent(BlockModelShaper.stateToModelLocation(state), (at, model) -> new BarModel(model, bar));
            LampLight.forgetModels();
            Surfaces.forget();
            for (var item : Content.cellCases()) event.getModels().computeIfPresent(ModelResourceLocation.inventory(item.getId()), (at, model) -> new CellModel(model));
            for (var gun : Arms.GUNS) event.getModels().computeIfPresent(ModelResourceLocation.inventory(gun.getId()), (at, model) -> GunModel.of(model, at.id().getPath(), event.getModels()));
            event.getModels().replaceAll((at, model) -> at.id().getNamespace().equals(Subvoid.ID) && at.getVariant().equals(ModelResourceLocation.INVENTORY_VARIANT) ? new GlowModel(model) : model);
        }

        @SubscribeEvent
        static void onSection(AddSectionGeometryEvent event) {
            BlockPos origin = event.getSectionOrigin();
            Level level = event.getLevel();
            int chunkX = SectionPos.blockToSectionCoord(origin.getX()), chunkZ = SectionPos.blockToSectionCoord(origin.getZ());
            if (!level.hasChunk(chunkX, chunkZ)) return;
            int x = origin.getX() * Cell.PER_BLOCK, y = origin.getY() * Cell.PER_BLOCK, z = origin.getZ() * Cell.PER_BLOCK;
            CellBox section = new CellBox(x, y, z, x + SECTION, y + SECTION, z + SECTION);
            List<Piece> pieces = new ArrayList<>();
            List<Hanging> hanging = new ArrayList<>();
            Vec3 corner = Vec3.atLowerCornerOf(origin);
            for (Wire wire : level.getChunk(chunkX, chunkZ).getExistingData(WireStorage.WIRES).orElse(List.of())) {
                for (Span span : wire.spans()) {
                    List<Vec3> points = SpanView.points(span);
                    for (int i = 1; i < points.size(); i++) if (SectionPos.asLong(BlockPos.containing(points.get(i - 1).add(points.get(i)).scale(0.5))) == SectionPos.asLong(origin))
                        hanging.add(new Hanging(texture(wire), points.get(i - 1).subtract(corner), points.get(i).subtract(corner)));
                }
                for (CellBox box : wire.lying()) {
                    CellBox part = box.clip(section);
                    if (!part.isEmpty()) pieces.add(new Piece(texture(wire),
                            new CellBox(part.x0() - x, part.y0() - y, part.z0() - z, part.x1() - x, part.y1() - y, part.z1() - z)));
                }
            }
            List<Hanging> cables = new ArrayList<>();
            for (Line line : Lines.in(level.getChunk(chunkX, chunkZ))) {
                List<Vec3> points = line.points(CABLE_PIECE);
                for (int i = 1; i < points.size(); i++) if (SectionPos.asLong(BlockPos.containing(points.get(i - 1).add(points.get(i)).scale(0.5))) == SectionPos.asLong(origin)) cables.add(new Hanging(CABLE, points.get(i - 1).subtract(corner), points.get(i).subtract(corner)));
            }
            if (pieces.isEmpty() && hanging.isEmpty() && cables.isEmpty()) return;
            var atlas = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS);
            event.addRenderer(context -> {
                VertexConsumer buffer = context.getOrCreateChunkBuffer(RenderType.solid());
                for (Piece piece : pieces)
                    draw(buffer, context.getPoseStack().last(), piece.box, atlas.apply(Subvoid.id("block/" + piece.texture)),
                            at -> LevelRenderer.getLightColor(context.getRegion(), origin.offset(at)));
                for (Hanging piece : hanging)
                    SpanView.piece(buffer, context.getPoseStack().last(), piece.from, piece.to, atlas.apply(Subvoid.id("block/" + piece.texture)), at -> LevelRenderer.getLightColor(context.getRegion(), origin.offset(at)));
                for (Hanging piece : cables) SpanView.piece(buffer, context.getPoseStack().last(), piece.from, piece.to, CABLE_HALF, atlas.apply(Subvoid.id("block/" + piece.texture)), at -> LevelRenderer.getLightColor(context.getRegion(), origin.offset(at)));
            });
        }

        private static String texture(Wire wire) { return ResourceLocation.parse(wire.type()).getPath(); }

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

        @SubscribeEvent
        static void onHighlight(RenderHighlightEvent.Block event) {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.player == null || !MeterItem.tells(minecraft.player.getMainHandItem())) return;
            ItemStack tool = minecraft.player.getMainHandItem();
            BlockPos pos = event.getTarget().getBlockPos();
            if (!(minecraft.player.level().getBlockEntity(pos) instanceof MachineBlockEntity machine)) return;
            Vec3 camera = event.getCamera().getPosition();
            VertexConsumer lines = event.getMultiBufferSource().getBuffer(RenderType.lines());
            Port aim = MeterItem.aim(tool, machine, camera, event.getTarget().getLocation());
            for (Port port : machine.ports()) {
                if (port.bus().touches() || tool.getItem() instanceof WireSpoolItem spool && port.bus() != spool.bus) continue;
                boolean aimed = port.equals(aim);
                Cell cell = port.cell(Convert.key(pos));
                double x = (double) cell.x() / Cell.PER_BLOCK - camera.x, y = (double) cell.y() / Cell.PER_BLOCK - camera.y, z = (double) cell.z() / Cell.PER_BLOCK - camera.z;
                double size = 1.0 / Cell.PER_BLOCK;
                LevelRenderer.renderLineBox(event.getPoseStack(), lines, x, y, z, x + size, y + size, z + size, aimed ? 0.35f : 1, aimed ? 1 : 0.8f, aimed ? 0.45f : 0.2f, 1);
            }
        }
    }
}
