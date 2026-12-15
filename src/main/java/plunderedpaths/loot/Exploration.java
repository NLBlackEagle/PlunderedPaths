package plunderedpaths.loot;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import plunderedpaths.PlunderedPaths;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Where players have been, in regions of {@link #REGION} x {@link #REGION} blocks (the size of Minecraft's region
 * files), per dimension and per player. Saved with the world in {@code data/plunderedpaths/exploration.dat}.
 * <ul>
 *     <li>All players together: which regions somebody has been near. Loot notes lead to regions nobody has been
 *     near, which works in pre-generated worlds too (unlike "not generated yet").</li>
 *     <li>Per player: how many regions, over all dimensions, they have explored. Loot notes they find hold more
 *     entries the more they have explored.</li>
 * </ul>
 * Every second each player marks the regions within {@link #SEEN} blocks of them: roughly what they could see.
 * Server thread.
 */
@Mod.EventBusSubscriber(modid = PlunderedPaths.MODID)
public final class Exploration {

    public static final int REGION = 512;
    private static final int SEEN = 128;
    private static final int MARK_INTERVAL = 20;
    private static final int FILE_MAGIC = 0x50504558; // "PPEX"
    private static final int FILE_VERSION = 1;

    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "PlunderedPaths exploration");
        thread.setDaemon(true);
        return thread;
    });

    /** Dimension -> regions somebody has been near. */
    private static final Map<Integer, Set<Long>> ANYONE = new HashMap<>();
    /** Player -> dimension -> regions they have been near. */
    private static final Map<UUID, Map<Integer, Set<Long>>> PLAYERS = new HashMap<>();
    /** Player -> regions explored over all dimensions. */
    private static final Map<UUID, Integer> COUNTS = new HashMap<>();
    private static boolean loaded = false;
    private static boolean dirty = false;
    private static int ticks = 0;

    private Exploration() {}

    /** Whether somebody has been near the block position's region in the dimension. */
    public static boolean isExplored(int dim, int x, int z) {
        Set<Long> regions = ANYONE.get(dim);
        return regions != null && regions.contains(key(Math.floorDiv(x, REGION), Math.floorDiv(z, REGION)));
    }

    /** How many regions the player has explored, over all dimensions. */
    public static int getExploredRegions(UUID player) {
        Integer count = COUNTS.get(player);
        return count == null ? 0 : count;
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ++ticks < MARK_INTERVAL) return;
        ticks = 0;
        MinecraftServer server = FMLCommonHandler.instance().getMinecraftServerInstance();
        if (server == null) return;
        if (!loaded) load();
        for (EntityPlayerMP player : server.getPlayerList().getPlayers()) mark(player);
    }

    private static void mark(EntityPlayerMP player) {
        int dim = player.dimension;
        int x = (int) Math.floor(player.posX);
        int z = (int) Math.floor(player.posZ);
        int minX = Math.floorDiv(x - SEEN, REGION), maxX = Math.floorDiv(x + SEEN, REGION);
        int minZ = Math.floorDiv(z - SEEN, REGION), maxZ = Math.floorDiv(z + SEEN, REGION);
        Set<Long> own = PLAYERS.computeIfAbsent(player.getUniqueID(), k -> new HashMap<>())
                .computeIfAbsent(dim, k -> new HashSet<>());
        for (int rx = minX; rx <= maxX; rx++) {
            for (int rz = minZ; rz <= maxZ; rz++) {
                long key = key(rx, rz);
                if (own.add(key)) {
                    COUNTS.merge(player.getUniqueID(), 1, Integer::sum);
                    dirty = true;
                }
                if (ANYONE.computeIfAbsent(dim, k -> new HashSet<>()).add(key)) dirty = true;
            }
        }
    }

    private static long key(int rx, int rz) {
        return ((long) rx << 32) | (rz & 0xFFFFFFFFL);
    }

    private static File file() {
        File root = DimensionManager.getCurrentSaveRootDirectory();
        return root == null ? null : new File(root, "data/plunderedpaths/exploration.dat");
    }

    private static void load() {
        loaded = true;
        File file = file();
        if (file == null || !file.isFile()) return;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(file.toPath()), 1 << 16)))) {
            if (in.readInt() != FILE_MAGIC || in.readInt() != FILE_VERSION) return;
            int players = in.readInt();
            for (int p = 0; p < players; p++) {
                UUID id = new UUID(in.readLong(), in.readLong());
                Map<Integer, Set<Long>> dims = new HashMap<>();
                int dimCount = in.readInt();
                int total = 0;
                for (int d = 0; d < dimCount; d++) {
                    int dim = in.readInt();
                    int count = in.readInt();
                    Set<Long> regions = new HashSet<>(count * 2);
                    Set<Long> anyone = ANYONE.computeIfAbsent(dim, k -> new HashSet<>());
                    for (int i = 0; i < count; i++) {
                        long key = in.readLong();
                        regions.add(key);
                        anyone.add(key);
                    }
                    dims.put(dim, regions);
                    total += count;
                }
                PLAYERS.put(id, dims);
                COUNTS.put(id, total);
            }
        } catch (IOException | RuntimeException e) {
            PlunderedPaths.LOGGER.warn("Could not read {}, exploration starts over", file, e);
            ANYONE.clear();
            PLAYERS.clear();
            COUNTS.clear();
        }
    }

    /** World save (the overworld's, so once per save): write in the background if anything changed. */
    @SubscribeEvent
    public static void onWorldSave(WorldEvent.Save event) {
        if (event.getWorld().isRemote || event.getWorld().provider.getDimension() != 0) return;
        save(false);
    }

    /** Overworld unload (server stopping): write and wait. */
    @SubscribeEvent
    public static void onWorldUnload(WorldEvent.Unload event) {
        if (event.getWorld().isRemote || event.getWorld().provider.getDimension() != 0) return;
        save(true);
    }

    private static void save(boolean wait) {
        if (!dirty || !loaded) return;
        File file = file();
        if (file == null) return;
        dirty = false;
        byte[] data;
        try {
            data = pack();
        } catch (IOException e) {
            PlunderedPaths.LOGGER.error("Could not save {}", file, e);
            return;
        }
        Future<?> write = IO.submit(() -> write(file, data));
        if (!wait) return;
        try {
            write.get();
        } catch (Exception e) {
            PlunderedPaths.LOGGER.error("Could not save {}", file, e);
        }
    }

    private static byte[] pack() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(1 << 14);
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeInt(FILE_MAGIC);
            out.writeInt(FILE_VERSION);
            out.writeInt(PLAYERS.size());
            for (Map.Entry<UUID, Map<Integer, Set<Long>>> player : PLAYERS.entrySet()) {
                out.writeLong(player.getKey().getMostSignificantBits());
                out.writeLong(player.getKey().getLeastSignificantBits());
                out.writeInt(player.getValue().size());
                for (Map.Entry<Integer, Set<Long>> dim : player.getValue().entrySet()) {
                    out.writeInt(dim.getKey());
                    out.writeInt(dim.getValue().size());
                    for (long key : dim.getValue()) out.writeLong(key);
                }
            }
        }
        return bytes.toByteArray();
    }

    private static void write(File file, byte[] data) {
        try {
            File folder = file.getParentFile();
            if (!folder.exists() && !folder.mkdirs()) throw new IOException("Could not create folder " + folder);
            File temp = new File(folder, file.getName() + ".tmp");
            try (GZIPOutputStream out = new GZIPOutputStream(new BufferedOutputStream(Files.newOutputStream(temp.toPath())), 1 << 16)) {
                out.write(data);
            }
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            PlunderedPaths.LOGGER.error("Could not save {}", file, e);
        }
    }

    /** Server stopped: forget everything, the next server may be another save. */
    public static void clear() {
        ANYONE.clear();
        PLAYERS.clear();
        COUNTS.clear();
        loaded = false;
        dirty = false;
        ticks = 0;
    }
}
