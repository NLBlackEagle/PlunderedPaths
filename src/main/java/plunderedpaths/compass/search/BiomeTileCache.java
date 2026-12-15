package plunderedpaths.compass.search;

import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import plunderedpaths.compass.BiomeLookup;
import plunderedpaths.compat.otg.OTGBiomeReader;

import java.util.ArrayList;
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
 */
public final class BiomeTileCache {

    /** Tile size in cells: 128 cells = 512 blocks. */
    public static final int TILE = 128;
    /** Tiles whose cells are kept: 32 KB each, so 8 MB. Must hold a whole heart window (4096 blocks = 81 tiles). */
    private static final int MAX_TILES_WITH_CELLS = 256;

    private static final Map<Integer, BiomeTileCache> BY_DIMENSION = new HashMap<>();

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

    private BiomeTileCache(World world) {
        this.world = world;
        this.otgReader = BiomeLookup.isOTGWorld(world) ? OTGBiomeReader.create(world) : null;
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

    public static void forget(int dim) {
        BY_DIMENSION.remove(dim);
    }

    public static void clear() {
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
