package plunderedpaths.compass.search;

import net.minecraft.world.World;
import plunderedpaths.PlunderedPaths;
import plunderedpaths.compass.BiomeLookup;
import plunderedpaths.compat.otg.OTGImageMaps;
import plunderedpaths.config.BiomeLists;

import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Hearts of painted areas: biome areas inside an OTG FromImage map.
 * <p>
 * The painted map doesn't depend on the seed, so its areas are fixed landmarks. Their hearts are computed over the
 * whole area within the image, not within the heart window, so an area has the same heart wherever the player comes
 * from. The image edge and unpainted pixels count as the area's edge.
 * <p>
 * Areas follow the same rules as {@link BiomeHearts}: the target biome's pixels plus its children, crossing at most
 * {@link BiomeHearts#MAX_CHILD_RUN} child pixels in a row. Since the map is our own copy and never changes, the work
 * runs on a background thread. Areas are computed the first time a search lands in them and kept until the server
 * stops.
 */
public final class ImageHearts {

    /** Largest distance grid in cells; bigger areas are measured on a coarser grid. 4M cells = 16 MB. */
    private static final int MAX_GRID = 1 << 22;
    private static final int BLOCK_SHIFT = 8;
    private static final int BLOCK_SIZE = 1 << BLOCK_SHIFT;
    private static final int BLOCK_MASK = BLOCK_SIZE - 1;
    private static final byte NOT_REACHED = Byte.MAX_VALUE;

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "Plundered Paths image hearts");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY + 1);
        return thread;
    });

    /** Dimension -> painted map (null result: none), being read or read. Server thread. */
    private static final Map<Integer, Future<ImageMap>> MAPS = new HashMap<>();
    /** "dim:biome" -> computed areas. Written by the background thread. */
    private static final Map<String, List<Area>> AREAS = new ConcurrentHashMap<>();
    /** Bumped when the server stops, so work of an old server isn't cached for the next. */
    private static volatile int session = 0;

    /** A painted area: which pixels it holds and its heart in cell coordinates. */
    public static final class Area {
        private final int offsetX, offsetZ;
        /** Block key -> pixels of the area within that 256 x 256 block of the image. */
        private final Map<Integer, BitSet> blocks;
        public final int heartX, heartZ;

        Area(int offsetX, int offsetZ, Map<Integer, BitSet> blocks, int heartX, int heartZ) {
            this.offsetX = offsetX;
            this.offsetZ = offsetZ;
            this.blocks = blocks;
            this.heartX = heartX;
            this.heartZ = heartZ;
        }

        public boolean contains(int cellX, int cellZ) {
            int x = cellX - offsetX;
            int z = cellZ - offsetZ;
            if (x < 0 || z < 0) return false;
            BitSet bits = blocks.get(blockKey(x >> BLOCK_SHIFT, z >> BLOCK_SHIFT));
            return bits != null && bits.get(((z & BLOCK_MASK) << BLOCK_SHIFT) | (x & BLOCK_MASK));
        }
    }

    public enum MapState { NONE, LOADING, READY }

    private ImageHearts() {}

    /**
     * The dimension's painted map: starts reading it on first use (on the background thread). OTG writes the copy we
     * read when the world's biome generator is created, so it is complete by the time a search runs.
     */
    private static Future<ImageMap> mapFuture(World world) {
        int dim = world.provider.getDimension();
        Future<ImageMap> future = MAPS.get(dim);
        if (future != null) return future;
        Callable<ImageMap> task = null;
        if (BiomeLookup.isOTGWorld(world)) {
            try {
                task = OTGImageMaps.prepare(world);
            } catch (RuntimeException e) {
                PlunderedPaths.LOGGER.error("Could not read the painted biome map of dimension {}", dim, e);
            }
        }
        if (task == null) {
            future = CompletableFuture.completedFuture(null);
        } else {
            Callable<ImageMap> read = task;
            future = EXECUTOR.submit(() -> {
                try {
                    return read.call();
                } catch (Exception e) {
                    PlunderedPaths.LOGGER.error("Could not read the painted biome map of dimension {}", dim, e);
                    return null;
                }
            });
        }
        MAPS.put(dim, future);
        return future;
    }

    /** Whether the dimension has a painted map, and whether it is read yet. Server thread. */
    public static MapState getState(World world) {
        Future<ImageMap> future = mapFuture(world);
        if (!future.isDone()) return MapState.LOADING;
        return getMap(world) == null ? MapState.NONE : MapState.READY;
    }

    /** The dimension's painted map, or null if it has none or it isn't read yet. Server thread. */
    public static ImageMap getMap(World world) {
        Future<ImageMap> future = mapFuture(world);
        if (!future.isDone()) return null;
        try {
            return future.get();
        } catch (Exception e) {
            return null;
        }
    }

    /** Whether the block lies on a painted pixel of the dimension's map (false while it is read). Server thread. */
    public static boolean isPainted(World world, int blockX, int blockZ) {
        ImageMap map = getMap(world);
        return map != null && map.isPainted(blockX >> 2, blockZ >> 2);
    }

    /** A computed area of the biome that contains the cell, or null. */
    public static Area findCached(int dim, String biomeId, int cellX, int cellZ) {
        List<Area> areas = AREAS.get(key(dim, biomeId));
        if (areas == null) return null;
        for (Area area : areas) if (area.contains(cellX, cellZ)) return area;
        return null;
    }

    /**
     * Starts computing the area of the biome around the cell, on the background thread. Server thread.
     * @return the area to come, or null if the map isn't ready or the cell isn't painted with that biome
     */
    public static Future<Area> request(World world, String biomeId, int cellX, int cellZ) {
        ImageMap map = getMap(world);
        if (map == null) return null;
        int target = map.getId(biomeId);
        if (target == ImageMap.UNPAINTED || map.getCell(cellX, cellZ) != target) return null;
        boolean[] children = children(world, map, target, biomeId);
        int dim = world.provider.getDimension();
        int startSession = session;
        return EXECUTOR.submit(() -> areaAt(dim, biomeId, map, target, children, cellX, cellZ, startSession));
    }

    /** The nearest painted spot of a biome: the nearest painted cell and the heart of its area. */
    public static final class Nearest {
        public final int cellX, cellZ;
        public final Area area;

        Nearest(int cellX, int cellZ, Area area) {
            this.cellX = cellX;
            this.cellZ = cellZ;
            this.area = area;
        }
    }

    /**
     * Starts finding the biome's nearest painted cell to the given cell, anywhere on the map, and its area, on the
     * background thread. Server thread. The future gives null if the biome isn't painted.
     * @return null if the map isn't ready
     */
    public static Future<Nearest> requestNearest(World world, String biomeId, int cellX, int cellZ) {
        ImageMap map = getMap(world);
        if (map == null) return null;
        int target = map.getId(biomeId);
        if (!map.isPaintedAnywhere(target)) return CompletableFuture.completedFuture(null);
        boolean[] children = children(world, map, target, biomeId);
        int dim = world.provider.getDimension();
        int startSession = session;
        return EXECUTOR.submit(() -> {
            int[] pixel = map.nearestPixel(target, cellX - map.offsetX, cellZ - map.offsetZ);
            if (pixel == null) return null;
            int x = pixel[0] + map.offsetX;
            int z = pixel[1] + map.offsetZ;
            return new Nearest(x, z, areaAt(dim, biomeId, map, target, children, x, z, startSession));
        });
    }

    /** Whether the biome is painted anywhere on the dimension's map; false if there is none or it isn't read yet. */
    public static boolean isPaintedAnywhere(World world, String biomeId) {
        ImageMap map = getMap(world);
        return map != null && map.isPaintedAnywhere(map.getId(biomeId));
    }

    /** Which biome ids count as part of the target's areas. Server thread (reads the parent list). */
    private static boolean[] children(World world, ImageMap map, int target, String biomeId) {
        boolean[] children = new boolean[map.idCount()];
        for (int id = 0; id < children.length; id++) {
            String name = map.getName(id);
            if (name != null && id != target) children[id] = BiomeLists.isChildOf(world, name, biomeId);
        }
        return children;
    }

    /** The cached area holding the cell, or a newly computed (and cached) one. Background thread. */
    private static Area areaAt(int dim, String biomeId, ImageMap map, int target, boolean[] children,
                               int cellX, int cellZ, int startSession) {
        Area cached = findCached(dim, biomeId, cellX, cellZ);
        if (cached != null) return cached;
        long start = System.currentTimeMillis();
        Area area = compute(map, target, children, cellX - map.offsetX, cellZ - map.offsetZ);
        PlunderedPaths.LOGGER.debug("Painted area of {} at {}, {}: heart at {}, {} in {} ms", biomeId,
                cellX * 4, cellZ * 4, area.heartX * 4 + 2, area.heartZ * 4 + 2, System.currentTimeMillis() - start);
        if (session == startSession) AREAS.computeIfAbsent(key(dim, biomeId), k -> new CopyOnWriteArrayList<>()).add(area);
        return area;
    }

    /** Forget everything: the next server may be another save. */
    public static void clear() {
        session++;
        for (Future<ImageMap> future : MAPS.values()) future.cancel(true);
        MAPS.clear();
        AREAS.clear();
    }

    private static String key(int dim, String biomeId) {
        return dim + ":" + biomeId.toLowerCase(Locale.ROOT);
    }

    private static int blockKey(int bx, int bz) {
        return bz * 65536 + bx;
    }

    // ---- Computation (background thread) ----

    /** Pixels of the map, decoded block by block as they are needed. */
    private static final class Pixels {
        final ImageMap map;
        final Map<Integer, short[]> blocks = new HashMap<>();

        Pixels(ImageMap map) {
            this.map = map;
        }

        int get(int x, int z) {
            if (x < 0 || z < 0 || x >= map.width || z >= map.height) return ImageMap.UNPAINTED;
            int bx = x >> BLOCK_SHIFT;
            int bz = z >> BLOCK_SHIFT;
            short[] block = blocks.computeIfAbsent(blockKey(bx, bz), k -> decode(bx, bz));
            return block[((z & BLOCK_MASK) << BLOCK_SHIFT) | (x & BLOCK_MASK)];
        }

        private short[] decode(int bx, int bz) {
            short[] block = new short[BLOCK_SIZE * BLOCK_SIZE];
            short[] row = new short[BLOCK_SIZE];
            for (int z0 = 0; z0 < BLOCK_SIZE; z0++) {
                map.readRow((bz << BLOCK_SHIFT) + z0, bx << BLOCK_SHIFT, row);
                System.arraycopy(row, 0, block, z0 << BLOCK_SHIFT, BLOCK_SIZE);
            }
            return block;
        }
    }

    /** Growable ring buffer of ints. */
    private static final class IntQueue {
        int[] items = new int[1 << 12];
        int head, size;

        void add(int value) {
            if (size == items.length) {
                int[] grown = new int[items.length * 2];
                for (int i = 0; i < size; i++) grown[i] = items[(head + i) & (items.length - 1)];
                items = grown;
                head = 0;
            }
            items[(head + size++) & (items.length - 1)] = value;
        }

        int poll() {
            int value = items[head];
            head = (head + 1) & (items.length - 1);
            size--;
            return value;
        }
    }

    static Area compute(ImageMap map, int target, boolean[] children, int startX, int startZ) {
        Pixels pixels = new Pixels(map);
        int width = map.width;

        // Flood fill. Per pixel: child pixels crossed in a row to reach it; smaller runs win.
        Map<Integer, byte[]> runs = new HashMap<>();
        int minX = startX, maxX = startX, minZ = startZ, maxZ = startZ;
        IntQueue queue = new IntQueue();
        setRun(runs, startX, startZ, (byte) 0);
        queue.add(startZ * width + startX);
        int[] dx = {1, -1, 0, 0};
        int[] dz = {0, 0, 1, -1};
        while (queue.size > 0) {
            int i = queue.poll();
            int x = i % width;
            int z = i / width;
            int run = getRun(runs, x, z);
            for (int d = 0; d < 4; d++) {
                int nx = x + dx[d];
                int nz = z + dz[d];
                int value = pixels.get(nx, nz);
                int next;
                if (value == target) next = 0;
                else if (value >= 0 && value < children.length && children[value] && run < BiomeHearts.MAX_CHILD_RUN) next = run + 1;
                else continue;
                if (next < getRun(runs, nx, nz)) {
                    setRun(runs, nx, nz, (byte) next);
                    queue.add(nz * width + nx);
                    if (nx < minX) minX = nx;
                    if (nx > maxX) maxX = nx;
                    if (nz < minZ) minZ = nz;
                    if (nz > maxZ) maxZ = nz;
                }
            }
        }

        Map<Integer, BitSet> members = new HashMap<>();
        for (Map.Entry<Integer, byte[]> entry : runs.entrySet()) {
            byte[] block = entry.getValue();
            BitSet bits = new BitSet(block.length);
            for (int i = 0; i < block.length; i++) if (block[i] != NOT_REACHED) bits.set(i);
            members.put(entry.getKey(), bits);
        }
        Area shape = new Area(0, 0, members, 0, 0);

        int boxW = maxX - minX + 1;
        int boxH = maxZ - minZ + 1;
        int scale = 1;
        while ((long) ((boxW + scale - 1) / scale) * ((boxH + scale - 1) / scale) > MAX_GRID) scale *= 2;
        int[] heart = null;
        for (; heart == null; scale /= 2) {
            heart = deepest(shape, pixels, target, minX, minZ, boxW, boxH, scale, startX, startZ);
            if (scale == 1) break;
        }
        if (heart == null) heart = new int[]{startX, startZ}; // can't happen: the start pixel is the target biome
        return new Area(map.offsetX, map.offsetZ, members, heart[0] + map.offsetX, heart[1] + map.offsetZ);
    }

    private static int getRun(Map<Integer, byte[]> runs, int x, int z) {
        byte[] block = runs.get(blockKey(x >> BLOCK_SHIFT, z >> BLOCK_SHIFT));
        return block == null ? NOT_REACHED : block[((z & BLOCK_MASK) << BLOCK_SHIFT) | (x & BLOCK_MASK)];
    }

    private static void setRun(Map<Integer, byte[]> runs, int x, int z, byte run) {
        byte[] block = runs.computeIfAbsent(blockKey(x >> BLOCK_SHIFT, z >> BLOCK_SHIFT), k -> {
            byte[] fresh = new byte[BLOCK_SIZE * BLOCK_SIZE];
            Arrays.fill(fresh, NOT_REACHED);
            return fresh;
        });
        block[((z & BLOCK_MASK) << BLOCK_SHIFT) | (x & BLOCK_MASK)] = run;
    }

    /**
     * The target pixel at the deepest point of the area, measured on a grid of scale x scale pixel cells (a cell
     * counts as inside only if all its pixels are). Null if no cell is fully inside at this scale.
     */
    private static int[] deepest(Area shape, Pixels pixels, int target, int minX, int minZ, int boxW, int boxH,
                                 int scale, int startX, int startZ) {
        int w = (boxW + scale - 1) / scale;
        int h = (boxH + scale - 1) / scale;
        int[] dist = new int[w * h];
        boolean any = false;
        for (int gz = 0; gz < h; gz++) {
            for (int gx = 0; gx < w; gx++) {
                if (allInside(shape, minX + gx * scale, minZ + gz * scale, scale, minX + boxW, minZ + boxH)) {
                    dist[gz * w + gx] = Integer.MAX_VALUE / 2;
                    any = true;
                }
            }
        }
        if (!any) return null;

        // Chamfer distance (3 straight, 4 diagonal) to the nearest cell outside the area.
        for (int z = 0; z < h; z++) {
            for (int x = 0; x < w; x++) {
                int i = z * w + x;
                if (dist[i] == 0) continue;
                int d = dist[i];
                d = Math.min(d, at(dist, w, h, x - 1, z) + 3);
                d = Math.min(d, at(dist, w, h, x, z - 1) + 3);
                d = Math.min(d, at(dist, w, h, x - 1, z - 1) + 4);
                d = Math.min(d, at(dist, w, h, x + 1, z - 1) + 4);
                dist[i] = d;
            }
        }
        for (int z = h - 1; z >= 0; z--) {
            for (int x = w - 1; x >= 0; x--) {
                int i = z * w + x;
                if (dist[i] == 0) continue;
                int d = dist[i];
                d = Math.min(d, at(dist, w, h, x + 1, z) + 3);
                d = Math.min(d, at(dist, w, h, x, z + 1) + 3);
                d = Math.min(d, at(dist, w, h, x + 1, z + 1) + 4);
                d = Math.min(d, at(dist, w, h, x - 1, z + 1) + 4);
                dist[i] = d;
            }
        }

        // Deepest cell holding a pixel of the target biome itself; ties go to the one nearest the start.
        int[] best = null;
        int bestDepth = 0;
        long bestToStart = Long.MAX_VALUE;
        for (int i = 0; i < dist.length; i++) {
            if (dist[i] == 0 || dist[i] < bestDepth) continue;
            int cx = minX + (i % w) * scale + scale / 2;
            int cz = minZ + (i / w) * scale + scale / 2;
            long ex = cx - startX;
            long ez = cz - startZ;
            long toStart = ex * ex + ez * ez;
            if (dist[i] == bestDepth && toStart >= bestToStart) continue;
            int[] pixel = targetPixel(pixels, target, minX + (i % w) * scale, minZ + (i / w) * scale, scale);
            if (pixel == null) continue;
            best = pixel;
            bestDepth = dist[i];
            bestToStart = toStart;
        }
        return best;
    }

    private static boolean allInside(Area shape, int x0, int z0, int scale, int endX, int endZ) {
        if (x0 + scale > endX || z0 + scale > endZ) return false;
        for (int z = z0; z < z0 + scale; z++) {
            for (int x = x0; x < x0 + scale; x++) if (!shape.contains(x, z)) return false;
        }
        return true;
    }

    /** The target biome's pixel nearest the middle of the cell, or null if it has none. */
    private static int[] targetPixel(Pixels pixels, int target, int x0, int z0, int scale) {
        if (scale == 1) return pixels.get(x0, z0) == target ? new int[]{x0, z0} : null;
        int mid = scale / 2;
        int[] best = null;
        int bestDist = Integer.MAX_VALUE;
        for (int z = 0; z < scale; z++) {
            for (int x = 0; x < scale; x++) {
                if (pixels.get(x0 + x, z0 + z) != target) continue;
                int d = (x - mid) * (x - mid) + (z - mid) * (z - mid);
                if (d < bestDist) {
                    bestDist = d;
                    best = new int[]{x0 + x, z0 + z};
                }
            }
        }
        return best;
    }

    /** Distance at (x, z); cells beyond the grid count as outside the area. */
    private static int at(int[] dist, int w, int h, int x, int z) {
        if (x < 0 || z < 0 || x >= w || z >= h) return 0;
        return dist[z * w + x];
    }
}
