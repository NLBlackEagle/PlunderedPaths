package plunderedpaths.compass.search;

import net.minecraft.world.World;
import plunderedpaths.PlunderedPaths;
import plunderedpaths.config.BiomeLists;

import java.util.BitSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;

/**
 * Finds the nearest area of a biome around a position and its heart.
 * <ol>
 *     <li>Check whether the biome can exist here ({@link BiomeAvailability}): if not, stop at once. If it is painted on
 *     the world's painted map, its nearest painted spot is looked up there, at any distance, on a background thread.
 *     If it is only painted, that is the result.</li>
 *     <li>Ring search over tiles of the predicted biome map, nearest first, until no closer cell is possible (also not
 *     closer than the nearest painted spot), the radius is covered, or the time limit is reached.</li>
 *     <li>If the nearest cell lies in an area computed before, its heart is known.</li>
 *     <li>If it lies on a painted map (OTG FromImage), the heart of the whole painted area comes from
 *     {@link ImageHearts}, computed on a background thread.</li>
 *     <li>Otherwise read every tile of the heart window (spread over ticks), then compute the heart.</li>
 * </ol>
 */
public class BiomeSearchJob extends SearchJob {

    private static final int TILE = BiomeTileCache.TILE;

    private final BiomeTileCache cache;
    private final int dim;
    private final String biomeId;
    private final int originX, originZ; // cells
    private final int maxRing;
    /** Search radius in cells, squared: matches further away don't count. */
    private final long radiusSq;
    private final int windowCells;

    private int target = -1;
    private int ring = 0;
    private int ringIndex = 0;
    private int bestX, bestZ;
    private long bestDist = Long.MAX_VALUE;

    private boolean scanning = true;
    private int windowTile = 0;

    private boolean imageChecked = false;
    /** The painted area around the nearest cell, when that cell lies on a FromImage map. */
    private Future<ImageHearts.Area> imageArea;

    /** Whether the availability check ran. */
    private boolean checked = false;
    /** The nearest painted spot anywhere on the painted map, if the biome is painted; null otherwise. */
    private Future<ImageHearts.Nearest> painted;
    /** Squared distance in cells to the nearest painted spot, once known. */
    private long paintedDist = Long.MAX_VALUE;
    /** Whether the result between ring search and painted spot is decided. */
    private boolean chosen = false;
    private final long timeLimitNanos;

    /**
     * @param radiusBlocks how far to search
     * @param windowBlocks size of the heart window
     */
    public BiomeSearchJob(World world, String biomeId, int blockX, int blockZ, int radiusBlocks, int windowBlocks,
                          int timeLimitSeconds) {
        this.cache = BiomeTileCache.get(world);
        this.dim = world.provider.getDimension();
        this.biomeId = biomeId;
        this.originX = blockX >> 2;
        this.originZ = blockZ >> 2;
        int radiusCells = Math.max(1, radiusBlocks / 4);
        // Ring r's tiles are at least (r - 1) tiles away, so this ring is the first entirely beyond the radius.
        this.maxRing = (radiusCells + TILE - 1) / TILE + 1;
        this.radiusSq = (long) radiusCells * radiusCells;
        this.windowCells = Math.max(32, windowBlocks / 4);
        this.timeLimitNanos = timeLimitSeconds * 1_000_000_000L;
    }

    @Override
    public boolean step(long deadline) {
        long before = cache.getTilesRead();
        try {
            return run(deadline);
        } finally {
            tilesRead += cache.getTilesRead() - before;
        }
    }

    private boolean run(long deadline) {
        waiting = false;
        if (target < 0) {
            // By name, not through Forge's registry: OTG's virtual biomes may be missing there or be another object.
            target = cache.indexOf(biomeId);
        }
        if (!checked && !check()) return false;
        if (scanning) {
            if (!scan(deadline)) return false;
            scanning = false;
        }
        if (!chosen) {
            if (painted != null && !painted.isDone()) {
                waiting = true;
                return false;
            }
            chosen = true;
            ImageHearts.Nearest nearest = paintedResult();
            if (nearest != null && distSq(nearest.cellX, nearest.cellZ) < bestDist) {
                setResult(nearest.area.heartX * 4 + 2, nearest.area.heartZ * 4 + 2);
                return true;
            }
            if (bestDist == Long.MAX_VALUE) return true; // not within range
        }
        if (!imageChecked) {
            if (!checkImage()) return false;
            if (imageArea != null) return awaitImageArea();
            BiomeHearts.Area cached = BiomeHearts.findCached(dim, biomeId, bestX, bestZ);
            if (cached != null) {
                setResult(cached.heartX * 4 + 2, cached.heartZ * 4 + 2);
                return true;
            }
        }
        if (imageArea != null) return awaitImageArea();
        return heart(deadline);
    }

    /**
     * The availability check: stops searches for biomes that can't exist here, starts the painted-map lookup and
     * skips the ring search for biomes that are only painted.
     * @return false while the painted map is still being read
     */
    private boolean check() {
        World world = cache.getWorld();
        ImageHearts.MapState state = ImageHearts.getState(world);
        if (state == ImageHearts.MapState.LOADING) {
            waiting = true;
            return false;
        }
        checked = true;
        BiomeAvailability.Kind kind = BiomeAvailability.get(world, biomeId);
        if (kind == BiomeAvailability.Kind.NONE) {
            noteKey = "plunderedpaths.debug.search.not_generated";
            scanning = false;
            return true;
        }
        if (state == ImageHearts.MapState.READY) painted = ImageHearts.requestNearest(world, biomeId, originX, originZ);
        if (kind == BiomeAvailability.Kind.PAINTED_ONLY) {
            noteKey = "plunderedpaths.debug.search.painted_only";
            scanning = false;
        }
        return true;
    }

    /** The nearest painted spot, if the lookup finished with one. */
    private ImageHearts.Nearest paintedResult() {
        if (painted == null || !painted.isDone()) return null;
        try {
            return painted.get();
        } catch (Exception e) {
            PlunderedPaths.LOGGER.error("Looking up painted areas of {} failed", biomeId, e);
            return null;
        }
    }

    private long distSq(int cellX, int cellZ) {
        long dx = cellX - originX;
        long dz = cellZ - originZ;
        return dx * dx + dz * dz;
    }

    /**
     * Whether the nearest cell lies in a painted area: then its heart comes from {@link ImageHearts}.
     * @return false while the painted map is still being read
     */
    private boolean checkImage() {
        World world = cache.getWorld();
        ImageHearts.MapState state = ImageHearts.getState(world);
        if (state == ImageHearts.MapState.LOADING) {
            waiting = true;
            return false;
        }
        imageChecked = true;
        if (state != ImageHearts.MapState.READY) return true;

        ImageHearts.Area cached = ImageHearts.findCached(dim, biomeId, bestX, bestZ);
        if (cached != null) {
            setResult(cached.heartX * 4 + 2, cached.heartZ * 4 + 2);
            imageArea = CompletableFuture.completedFuture(cached);
            return true;
        }
        // Null when the cell isn't painted (outside the image, or painted with another biome than predicted).
        imageArea = ImageHearts.request(world, biomeId, bestX, bestZ);
        return true;
    }

    /** @return true when the painted area is computed (or failed) */
    private boolean awaitImageArea() {
        if (!imageArea.isDone()) {
            waiting = true;
            return false;
        }
        waiting = false;
        try {
            ImageHearts.Area area = imageArea.get();
            setResult(area.heartX * 4 + 2, area.heartZ * 4 + 2);
        } catch (Exception e) {
            PlunderedPaths.LOGGER.error("Computing the painted area of {} failed", biomeId, e);
        }
        return true;
    }

    /** @return true when the scan is finished */
    private boolean scan(long deadline) {
        int originTileX = Math.floorDiv(originX, TILE);
        int originTileZ = Math.floorDiv(originZ, TILE);
        while (ring <= maxRing) {
            if (getElapsedNanos() > timeLimitNanos) {
                // Keep what was found so far; the tiles read stay cached, so the next search gets further.
                noteKey = "plunderedpaths.debug.search.time_limit";
                return true;
            }
            if (paintedDist == Long.MAX_VALUE) {
                ImageHearts.Nearest nearest = paintedResult();
                if (nearest != null) paintedDist = distSq(nearest.cellX, nearest.cellZ);
            }
            long cap = Math.min(bestDist, paintedDist);
            // Cells in this ring are at least (ring - 1) tiles away: stop once that can't beat the best.
            if (cap != Long.MAX_VALUE) {
                long minDist = (long) Math.max(0, ring - 1) * TILE;
                if (minDist * minDist > cap) return true;
            }
            int count = ring == 0 ? 1 : ring * 8;
            while (ringIndex < count) {
                int[] offset = ringOffset(ring, ringIndex);
                int tileX = originTileX + offset[0];
                int tileZ = originTileZ + offset[1];
                // Skip tiles that lie wholly outside the radius circle or further than the best match so far.
                long near = nearestDistSq(tileX, tileZ);
                if (near > radiusSq || near >= cap) {
                    ringIndex++;
                    continue;
                }
                boolean wasKnown = cache.isKnown(tileX, tileZ);
                if (cache.contains(tileX, tileZ, target)) checkTile(tileX, tileZ);
                ringIndex++;
                if (!wasKnown && System.nanoTime() > deadline) return false;
            }
            ring++;
            ringIndex = 0;
        }
        return true;
    }

    private void checkTile(int tileX, int tileZ) {
        short[] cells = cache.getTile(tileX, tileZ);
        for (int i = 0; i < cells.length; i++) {
            if (cells[i] != target) continue;
            long dx = tileX * TILE + i % TILE - originX;
            long dz = tileZ * TILE + i / TILE - originZ;
            long dist = dx * dx + dz * dz;
            if (dist <= radiusSq && dist < bestDist) {
                bestDist = dist;
                bestX = tileX * TILE + i % TILE;
                bestZ = tileZ * TILE + i / TILE;
            }
        }
    }

    /** @return true when done */
    private boolean heart(long deadline) {
        int x0 = bestX - windowCells / 2;
        int z0 = bestZ - windowCells / 2;
        int fromTileX = Math.floorDiv(x0, TILE);
        int fromTileZ = Math.floorDiv(z0, TILE);
        int tilesX = Math.floorDiv(x0 + windowCells - 1, TILE) - fromTileX + 1;
        int tilesZ = Math.floorDiv(z0 + windowCells - 1, TILE) - fromTileZ + 1;
        while (windowTile < tilesX * tilesZ) {
            cache.getTile(fromTileX + windowTile % tilesX, fromTileZ + windowTile / tilesX);
            windowTile++;
            if (System.nanoTime() > deadline) return false;
        }

        BitSet children = new BitSet();
        World world = cache.getWorld();
        for (int i = 0; i < cache.paletteSize(); i++) {
            if (i != target && BiomeLists.isChildOf(world, cache.nameAt(i), biomeId)) children.set(i);
        }
        BiomeHearts.Area area = BiomeHearts.compute(cache, dim, biomeId, target, children, bestX, bestZ, windowCells);
        setResult(area.heartX * 4 + 2, area.heartZ * 4 + 2);
        return true;
    }

    /** Squared distance in cells from the origin to the tile's nearest cell. */
    private long nearestDistSq(int tileX, int tileZ) {
        long dx = Math.max(0, Math.max(tileX * TILE - originX, originX - (tileX * TILE + TILE - 1)));
        long dz = Math.max(0, Math.max(tileZ * TILE - originZ, originZ - (tileZ * TILE + TILE - 1)));
        return dx * dx + dz * dz;
    }

    /** The index-th tile of a ring around (0, 0): top row, right column, bottom row, left column. */
    private static int[] ringOffset(int ring, int index) {
        if (ring == 0) return new int[]{0, 0};
        int side = ring * 2;
        int edge = index / side;
        int along = index % side;
        switch (edge) {
            case 0: return new int[]{-ring + along, -ring};
            case 1: return new int[]{ring, -ring + along};
            case 2: return new int[]{ring - along, ring};
            default: return new int[]{-ring, ring - along};
        }
    }
}
