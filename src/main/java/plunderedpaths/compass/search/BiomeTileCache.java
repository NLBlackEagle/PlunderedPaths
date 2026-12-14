package plunderedpaths.compass.search;

import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The predicted biome map of one dimension, read from the world's biome provider in tiles of
 * {@link #TILE} x {@link #TILE} cells (one cell = 4x4 blocks), so nothing has to be generated.
 * <p>
 * Each tile's cells are kept in a bounded LRU; which biomes a tile contains is kept for every tile read, so a search
 * can skip tiles without the biome without reading them again. Server thread only (biome generation isn't
 * thread-safe).
 */
public final class BiomeTileCache {

    /** Tile size in cells: 32 cells = 128 blocks. */
    public static final int TILE = 32;
    private static final int MAX_TILES_WITH_CELLS = 4096;

    private static final Map<Integer, BiomeTileCache> BY_DIMENSION = new HashMap<>();

    private final World world;
    /** Biome -> palette index. Identity: OTG biomes are distinct objects, registry names may be missing. */
    private final Map<Biome, Integer> paletteIndex = new IdentityHashMap<>();
    private final List<Biome> palette = new ArrayList<>();
    /** Tile key -> cells as palette indices, row by row (z then x). */
    private final Map<Long, short[]> cells = new LinkedHashMap<Long, short[]>(256, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, short[]> eldest) {
            return size() > MAX_TILES_WITH_CELLS;
        }
    };
    /** Tile key -> palette indices present in the tile. */
    private final Map<Long, BitSet> presence = new HashMap<>();

    private BiomeTileCache(World world) {
        this.world = world;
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

    /** The biome's palette index, adding it if needed. */
    public int indexOf(Biome biome) {
        Integer index = paletteIndex.get(biome);
        if (index != null) return index;
        palette.add(biome);
        paletteIndex.put(biome, palette.size() - 1);
        return palette.size() - 1;
    }

    public int paletteSize() {
        return palette.size();
    }

    public Biome biomeAt(int index) {
        return palette.get(index);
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

        Biome[] biomes = world.getBiomeProvider().getBiomesForGeneration(null, tileX * TILE, tileZ * TILE, TILE, TILE);
        tile = new short[TILE * TILE];
        BitSet present = new BitSet();
        for (int i = 0; i < tile.length; i++) {
            int index = indexOf(biomes[i]);
            tile[i] = (short) index;
            present.set(index);
        }
        cells.put(key, tile);
        presence.put(key, present);
        return tile;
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
