package spike;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Phase 0 test: chunk-stored wires and Veil lighting in a small dark room. */
@Mod(SpikeMod.ID)
public final class SpikeMod {
    static final String ID = "subvoid_spike";
    static final String WORLD = "subvoid-phase0";
    static final Logger LOG = LoggerFactory.getLogger("spike");
    /** Minimum corner of the room's air space. The room crosses the border between chunks (0,0) and (1,0). */
    static final BlockPos ROOM = new BlockPos(4, 100, 4);
    static final int LENGTH = 20, HEIGHT = 5, WIDTH = 9;

    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ID);
    static final java.util.function.Supplier<AttachmentType<Wires>> WIRES = ATTACHMENTS.register("wires",
            () -> AttachmentType.builder(() -> Wires.NONE).serialize(Wires.CODEC).sync(Wires.STREAM_CODEC).build());

    public SpikeMod(IEventBus bus) {
        ATTACHMENTS.register(bus);
        NeoForge.EVENT_BUS.addListener(SpikeMod::onLogin);
    }

    private static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        ServerPlayer player = (ServerPlayer) event.getEntity();
        ServerLevel level = player.serverLevel();
        // Never touch a world this test did not create.
        if (!level.getServer().getWorldData().getLevelName().equals(WORLD)) return;
        int saved = level.getChunk(0, 0).getData(WIRES).segments().size() + level.getChunk(1, 0).getData(WIRES).segments().size();
        LOG.info("SPIKE wire segments loaded from disk: {}", saved);
        if (saved == 0) {
            build(level);
            wire(level);
        }
        level.setDayTime(18000);
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, level.getServer());
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, level.getServer());
        player.teleportTo(level, ROOM.getX() + 16.5, ROOM.getY(), ROOM.getZ() + 4.5, 90, 0);
    }

    private static void build(ServerLevel level) {
        BlockState wall = Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState(), pillar = Blocks.POLISHED_DEEPSLATE.defaultBlockState();
        for (int x = -1; x <= LENGTH; x++)
            for (int y = -1; y <= HEIGHT; y++)
                for (int z = -1; z <= WIDTH; z++) {
                    boolean shell = x < 0 || y < 0 || z < 0 || x == LENGTH || y == HEIGHT || z == WIDTH;
                    boolean column = (x == 6 || x == 11) && (z == 2 || z == 6);
                    BlockState state = shell ? wall : column ? pillar : Blocks.AIR.defaultBlockState();
                    level.setBlock(ROOM.offset(x, y, z), state, Block.UPDATE_CLIENTS);
                }
    }

    /** Two wires along the wall-ceiling corners, crossing a chunk border, with drops to the floor. */
    private static void wire(ServerLevel level) {
        int y = (ROOM.getY() + HEIGHT) * 8, x0 = ROOM.getX() * 8, x1 = x0 + LENGTH * 8, z0 = ROOM.getZ() * 8, z1 = z0 + WIDTH * 8;
        List<Wires.Segment> all = new ArrayList<>();
        for (int row = 0; row < 2; row++) {
            boolean red = row == 0;
            int top = y - row;
            all.add(new Wires.Segment(x0, top - 1, z0, x1, top, z0 + 1, red));
            all.add(new Wires.Segment(x0, top - 1, z0 + 1, x0 + 1, top, z1, red));
            all.add(new Wires.Segment(x0 + 1, top - 1, z1 - 1, x1, top, z1, red));
            int drop = x0 + 60 + row * 4;
            all.add(new Wires.Segment(drop, ROOM.getY() * 8, z0, drop + 1, top - 1, z0 + 1, red));
        }
        for (int chunk = 0; chunk < 2; chunk++) {
            int west = chunk * 128;
            List<Wires.Segment> mine = new ArrayList<>();
            for (Wires.Segment s : all) {
                int a = Math.max(s.x0() - west, 0), b = Math.min(s.x1() - west, 128);
                if (a < b) mine.add(new Wires.Segment(a, s.y0(), s.z0(), b, s.y1(), s.z1(), s.red()));
            }
            level.getChunk(chunk, 0).setData(WIRES, new Wires(List.copyOf(mine)));
        }
    }
}
