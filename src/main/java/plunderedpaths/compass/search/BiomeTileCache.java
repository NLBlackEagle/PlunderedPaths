package plunderedpaths.compass.search;

import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.fml.common.registry.ForgeRegistries;
import plunderedpaths.PlunderedPaths;
import plunderedpaths.compass.BiomeLookup;
import plunderedpaths.compat.otg.OTGBiomeReader;
import plunderedpaths.compat.otg.OTGPresets;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.TreeSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import java.util.BitSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The predicted biome map of one dimension, read in tiles of {@link #TILE} x {@link #TILE} cells (one cell = 4x4
 * blocks), so nothing has to be generated. OTG worlds are read straight from OTG's biome generator
 * ({@link OTGBiomeReader}), other worlds from the world's biome provider. Large tiles keep the generator's per-call
 * overhead (each layer computes a margin around the requested area) small.
 * <p>
 * Each tile's cells are kept in a bounded LRU; which biomes a tile contains is kept for every tile read, so a search
 * can skip tiles without the biome without reading them again. Server thread only (biome generation isn't
 * thread-safe).
 * <p>
 * Which biomes each tile contains is saved with the world ({@code data/plunderedpaths/biome_tiles_<dim>.dat}), so
 * searches don't read the same tiles again after a restart. The file holds a fingerprint of what decides the biome
 * layout (seed, generator, OTG preset files or the registered biomes); if that changed, the file is ignored.
 */
public final class BiomeTileCache {

    /** Tile size in cells: 128 cells = 512 blocks. */
    public static final int TILE = 128;
    /** Tiles whose cells are kept: 32 KB each, so 8 MB. Must hold a whole heart window (4096 blocks = 81 tiles). */
    private static final int MAX_TILES_WITH_CELLS = 256;

    private static final Map<Integer, BiomeTileCache> BY_DIMENSION = new HashMap<>();
    private static final int FILE_MAGIC = 0x50504254; // "PPBT"
    private static final int FILE_VERSION = 1;
    /** Reads and writes saved tile lists off the server thread, one at a time. */
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "PlunderedPaths biome cache");
        thread.setDaemon(true);
        return thread;
    });

    private final World world;
    /**
     * Biome key -> palette index. Keyed by registry name, not by object: OTG's virtual biomes (ReplaceToBiomeName) are
     * patched into Forge's registry by reflection, so the registry may hold a different object, or none, for the name
     * the generator's biome carries. Biomes without a registry name are keyed by identity.
     */
    private final Map<String, Integer> paletteIndex = new HashMap<>();
    /** Palette index -> biome, null for a name looked up before any cell held it. */
    private final List<Biome> palette = new ArrayList<>();
    private final List<String> paletteNames = new ArrayList<>();
    /** Tile key -> cells as palette indices, row by row (z then x). */
    private final Map<Long, short[]> cells = new LinkedHashMap<Long, short[]>(256, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, short[]> eldest) {
            return size() > MAX_TILES_WITH_CELLS;
        }
    };
    /** Tile key -> palette indices present in the tile. */
    private final Map<Long, BitSet> presence = new HashMap<>();
    /** OTG worlds: reads OTG's generator directly; null for other worlds. */
    private final OTGBiomeReader otgReader;
    /** OTG biome id -> palette index + 1 (0 = not seen yet). */
    private int[] otgPalette = new int[0];
    /** Tiles generated so far, for search statistics. */
    private long tilesRead;
    /** Where the tile lists are saved; null if there is no save folder. */
    private final File file;
    /** The layout fingerprint and the saved tiles, being read in the background; null once merged. */
    private Future<Saved> loading;
    /** Set once loading finished; null until then. */
    private String fingerprint;
    /** Whether tiles were read since the last save. */
    private boolean dirty;

    private BiomeTileCache(World world) {
        this.world = world;
        this.otgReader = BiomeLookup.isOTGWorld(world) ? OTGBiomeReader.create(world) : null;
        File root = DimensionManager.getCurrentSaveRootDirectory();
        this.file = root == null ? null : new File(root, "data/plunderedpaths/biome_tiles_dim"
                + world.provider.getDimension() + ".dat");
        // What decides the predicted biome layout: if any of it changes, saved tile lists are wrong. The quick part
        // here, the OTG preset files (a few hundred ms to read) on the background thread.
        String base = world.getSeed() + "|" + world.provider.getDimensionType().getName() + "|"
                + world.getWorldType().getName() + "|" + world.getBiomeProvider().getClass().getName() + "|"
                + otgVersion() + "|";
        File settingsDir = PlunderedPaths.isOTGLoaded() && BiomeLookup.isOTGWorld(world)
                ? OTGPresets.getSettingsDir(world) : null;
        String biomes = null;
        if (settingsDir == null) {
            TreeSet<String> names = new TreeSet<>();
            for (ResourceLocation name : ForgeRegistries.BIOMES.getKeys()) names.add(name.toString());
            biomes = Integer.toHexString(names.hashCode());
        }
        String registryHash = biomes;
        int dim = world.provider.getDimension();
        File saveFile = file;
        this.loading = IO.submit(() -> {
            String otg = settingsDir == null ? null : OTGPresets.getLayoutFingerprint(settingsDir);
            String fingerprint = base + (otg != null ? otg : registryHash != null ? registryHash : "unknown");
            return read(saveFile, fingerprint, dim);
        });
    }

    /** OTG's version: an OTG update may generate differently with the same preset. Empty without OTG. */
    private static String otgVersion() {
        net.minecraftforge.fml.common.ModContainer otg = net.minecraftforge.fml.common.Loader.instance()
                .getIndexedModList().get(PlunderedPaths.OTG_MODID);
        return otg == null ? "" : otg.getVersion();
    }

    /** What was read in the background: the fingerprint, and the saved tiles if they match it. */
    private static final class Saved {
        final String fingerprint;
        String[] names;
        long[] keys;
        short[][] tiles;

        Saved(String fingerprint) {
            this.fingerprint = fingerprint;
        }
    }

    /** Background thread. */
    private static Saved read(File file, String fingerprint, int dim) {
        Saved saved = new Saved(fingerprint);
        if (file == null || !file.isFile()) return saved;
        long start = System.currentTimeMillis();
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(file.toPath()), 1 << 16)))) {
            if (in.readInt() != FILE_MAGIC || in.readInt() != FILE_VERSION) return saved;
            if (!fingerprint.equals(in.readUTF())) {
                PlunderedPaths.LOGGER.info("Biome layout of dimension {} changed, not using its saved biome tiles", dim);
                return saved;
            }
            String[] names = new String[in.readInt()];
            for (int i = 0; i < names.length; i++) names[i] = in.readUTF();
            int count = in.readInt();
            long[] keys = new long[count];
            short[][] tiles = new short[count][];
            for (int t = 0; t < count; t++) {
                keys[t] = in.readLong();
                short[] indices = new short[in.readUnsignedShort()];
                for (int i = 0; i < indices.length; i++) indices[i] = (short) in.readUnsignedShort();
                tiles[t] = indices;
            }
            saved.names = names;
            saved.keys = keys;
            saved.tiles = tiles;
            PlunderedPaths.LOGGER.info("Read {} saved biome tiles of dimension {} in {} ms", count, dim,
                    System.currentTimeMillis() - start);
        } catch (IOException | RuntimeException e) {
            PlunderedPaths.LOGGER.warn("Could not read saved biome tiles {}, starting over", file, e);
        }
        return saved;
    }

    /** Whether the saved tiles are still being read. Merges them once they are. Server thread. */
    public boolean isLoading() {
        if (loading == null) return false;
        if (!loading.isDone()) return true;
        merge();
        return false;
    }

    /** Waits for the saved tiles and merges them; tiles read in the meantime keep what was read. */
    private void merge() {
        Saved saved;
        try {
            saved = loading.get();
        } catch (Exception e) {
            PlunderedPaths.LOGGER.error("Reading saved biome tiles {} failed", file, e);
            saved = null;
        }
        loading = null;
        if (saved == null) return; // fingerprint unknown: never save over the file this session
        fingerprint = saved.fingerprint;
        if (saved.keys == null) return;
        int[] indexOfName = new int[saved.names.length];
        for (int i = 0; i < indexOfName.length; i++) indexOfName[i] = indexOf(saved.names[i]);
        for (int t = 0; t < saved.keys.length; t++) {
            if (presence.containsKey(saved.keys[t])) continue;
            BitSet present = new BitSet();
            for (short index : saved.tiles[t]) present.set(indexOfName[index]);
            presence.put(saved.keys[t], present);
        }
    }

    /**
     * Saves the tile lists if tiles were read since the last save. Packs them on the server thread, writes them on
     * a background thread unless {@code wait} (world unload: the server may stop right after).
     */
    private void save(boolean wait) {
        if (!dirty || file == null) return;
        if (loading != null) {
            if (!wait && !loading.isDone()) return; // try again at the next save
            merge();
        }
        if (fingerprint == null) return;
        dirty = false;
        byte[] data;
        try {
            data = pack();
        } catch (IOException e) {
            PlunderedPaths.LOGGER.error("Could not save biome tiles {}", file, e);
            return;
        }
        // Always on the one background thread, so saves are written in order; on unload wait for it.
        Future<?> write = IO.submit(() -> write(file, data));
        if (!wait) return;
        try {
            write.get();
        } catch (Exception e) {
            PlunderedPaths.LOGGER.error("Could not save biome tiles {}", file, e);
        }
    }

    private byte[] pack() throws IOException {
        // Only named biomes: identity keys of unnamed biomes mean nothing after a restart.
        int[] nameIndex = new int[palette.size()];
        List<String> names = new ArrayList<>();
        for (int i = 0; i < paletteNames.size(); i++) {
            String name = paletteNames.get(i);
            nameIndex[i] = name.startsWith("#") ? -1 : names.size();
            if (nameIndex[i] >= 0) names.add(name);
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(1 << 16);
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeInt(FILE_MAGIC);
            out.writeInt(FILE_VERSION);
            out.writeUTF(fingerprint);
            out.writeInt(names.size());
            for (String name : names) out.writeUTF(name);
            List<Map.Entry<Long, BitSet>> tiles = new ArrayList<>();
            outer:
            for (Map.Entry<Long, BitSet> entry : presence.entrySet()) {
                // A tile with an unnamed biome can't be restored correctly: leave it out, it is read again if needed.
                BitSet present = entry.getValue();
                for (int i = present.nextSetBit(0); i >= 0; i = present.nextSetBit(i + 1)) {
                    if (i >= nameIndex.length || nameIndex[i] < 0) continue outer;
                }
                tiles.add(entry);
            }
            out.writeInt(tiles.size());
            for (Map.Entry<Long, BitSet> entry : tiles) {
                BitSet present = entry.getValue();
                out.writeLong(entry.getKey());
                out.writeShort(present.cardinality());
                for (int i = present.nextSetBit(0); i >= 0; i = present.nextSetBit(i + 1)) out.writeShort(nameIndex[i]);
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
            PlunderedPaths.LOGGER.error("Could not save biome tiles {}", file, e);
        }
    }

    /** Saves the dimension's tile lists in the background, if it has a cache with new tiles. */
    public static void save(int dim) {
        BiomeTileCache cache = BY_DIMENSION.get(dim);
        if (cache != null) cache.save(false);
    }

    public static BiomeTileCache get(World world) {
        int dim = world.provider.getDimension();
        BiomeTileCache cache = BY_DIMENSION.get(dim);
        if (cache == null || cache.world != world) {
            cache = new BiomeTileCache(world);
            BY_DIMENSION.put(dim, cache);
        }
        return cache;
    }

    /** Saves (and waits for it) and drops the dimension's cache: its world unloads. */
    public static void forget(int dim) {
        BiomeTileCache cache = BY_DIMENSION.remove(dim);
        if (cache != null) cache.save(true);
    }

    /** Saves (and waits) and drops every cache: the server stops. */
    public static void clear() {
        for (BiomeTileCache cache : BY_DIMENSION.values()) cache.save(true);
        BY_DIMENSION.clear();
    }

    public World getWorld() {
        return world;
    }

    /** Tiles generated since the cache was made. */
    public long getTilesRead() {
        return tilesRead;
    }

    /** The biome's palette index, adding it if needed. */
    public int indexOf(Biome biome) {
        String key = biome.getRegistryName() != null ? biome.getRegistryName().toString().toLowerCase(Locale.ROOT)
                : "#" + System.identityHashCode(biome);
        Integer index = paletteIndex.get(key);
        if (index != null) {
            if (palette.get(index) == null) palette.set(index, biome);
            return index;
        }
        return add(key, biome);
    }

    /**
     * The palette index of the biome with this registry name (case ignored), adding an empty slot if no cell held it
     * yet: cells read later with that biome get the same index. Works for OTG virtual biomes, which Forge's
     * registry may not return.
     */
    public int indexOf(String registryName) {
        String key = registryName.toLowerCase(Locale.ROOT);
        Integer index = paletteIndex.get(key);
        return index != null ? index : add(key, null);
    }

    private int add(String key, Biome biome) {
        palette.add(biome);
        paletteNames.add(key);
        paletteIndex.put(key, palette.size() - 1);
        return palette.size() - 1;
    }

    public int paletteSize() {
        return palette.size();
    }

    /** The biome at the index, or null if only its name is known so far. */
    public Biome biomeAt(int index) {
        return palette.get(index);
    }

    /** The lower-cased registry name at the index (or an identity key for unnamed biomes). */
    public String nameAt(int index) {
        return paletteNames.get(index);
    }

    /** Keys (tileX << 32 | tileZ) of every known tile that contains the biome. */
    public long[] knownTilesWith(int paletteIndex) {
        long[] keys = new long[16];
        int count = 0;
        for (Map.Entry<Long, BitSet> entry : presence.entrySet()) {
            if (!entry.getValue().get(paletteIndex)) continue;
            if (count == keys.length) keys = java.util.Arrays.copyOf(keys, count * 2);
            keys[count++] = entry.getKey();
        }
        return java.util.Arrays.copyOf(keys, count);
    }

    /** Whether the tile's contents are known without generating it. */
    public boolean isKnown(int tileX, int tileZ) {
        return presence.containsKey(key(tileX, tileZ));
    }

    /** Whether the tile contains the biome; reads the tile if it wasn't read before. */
    public boolean contains(int tileX, int tileZ, int paletteIndex) {
        BitSet present = presence.get(key(tileX, tileZ));
        if (present == null) {
            getTile(tileX, tileZ);
            present = presence.get(key(tileX, tileZ));
        }
        return present.get(paletteIndex);
    }

    /** The tile's cells as palette indices, row by row: index = z * TILE + x. */
    public short[] getTile(int tileX, int tileZ) {
        long key = key(tileX, tileZ);
        short[] tile = cells.get(key);
        if (tile != null) return tile;

        tile = new short[TILE * TILE];
        if (otgReader == null || !readOTG(tileX, tileZ, tile)) {
            Biome[] biomes = world.getBiomeProvider().getBiomesForGeneration(null, tileX * TILE, tileZ * TILE, TILE, TILE);
            for (int i = 0; i < tile.length; i++) tile[i] = (short) indexOf(biomes[i]);
        }
        tilesRead++;
        dirty = true;
        BitSet present = new BitSet();
        for (short index : tile) present.set(index);
        cells.put(key, tile);
        presence.put(key, present);
        return tile;
    }

    /** Fills the tile from OTG's generator; false if an id has no biome (then the provider is used instead). */
    private boolean readOTG(int tileX, int tileZ, short[] tile) {
        int[] ids = otgReader.read(tileX * TILE, tileZ * TILE, TILE);
        for (int i = 0; i < tile.length; i++) {
            int id = ids[i];
            if (id < 0) return false;
            if (id >= otgPalette.length) otgPalette = java.util.Arrays.copyOf(otgPalette, Math.max(id + 1, otgPalette.length * 2));
            int index = otgPalette[id] - 1;
            if (index < 0) {
                Biome biome = otgReader.biome(id);
                if (biome == null) return false;
                index = indexOf(biome);
                otgPalette[id] = index + 1;
            }
            tile[i] = (short) index;
        }
        return true;
    }

    /** Palette index of the cell at cell coordinates (1:4 block scale). */
    public int cellAt(int cellX, int cellZ) {
        int tileX = Math.floorDiv(cellX, TILE);
        int tileZ = Math.floorDiv(cellZ, TILE);
        return getTile(tileX, tileZ)[(cellZ - tileZ * TILE) * TILE + (cellX - tileX * TILE)];
    }

    private static long key(int tileX, int tileZ) {
        return ((long) tileX << 32) | (tileZ & 0xFFFFFFFFL);
    }
}
