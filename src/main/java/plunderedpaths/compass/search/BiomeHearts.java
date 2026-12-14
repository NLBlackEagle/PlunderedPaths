package plunderedpaths.compass.search;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * The heart of a biome area: the cell inside the area furthest from any edge, which always lies inside the biome
 * (unlike the centroid of a crescent-shaped area). Computed on the 1:4 map within a square window; the window
 * border counts as an edge, so in huge areas it is the deepest point of the part that was read.
 * <p>
 * The area is the target biome's cells connected to the start cell. Child cells (border, river, isle... see the
 * parent list) count as part of it, but a path may only cross {@link #MAX_CHILD_RUN} child cells in a row, so a
 * river can't chain separate areas of its parent together. The heart itself is always a cell of the target biome.
 * <p>
 * Computed areas are cached per dimension and biome; hearts are cheap enough to recompute after a restart.
 */
public final class BiomeHearts {

    /** Child cells a path may cross in a row: 6 cells = 24 blocks. */
    private static final int MAX_CHILD_RUN = 6;
    private static final int MAX_AREAS_PER_BIOME = 64;
    private static final int OUTSIDE = Integer.MAX_VALUE;

    /** A computed area: its cells within the window, and its heart in cell coordinates. */
    public static final class Area {
        final int x0, z0, size;
        final BitSet cells;
        public final int heartX, heartZ;

        Area(int x0, int z0, int size, BitSet cells, int heartX, int heartZ) {
            this.x0 = x0;
            this.z0 = z0;
            this.size = size;
            this.cells = cells;
            this.heartX = heartX;
            this.heartZ = heartZ;
        }

        boolean contains(int cellX, int cellZ) {
            int x = cellX - x0;
            int z = cellZ - z0;
            return x >= 0 && z >= 0 && x < size && z < size && cells.get(z * size + x);
        }
    }

    /** "dim:biomeId" -> areas computed so far, most recent last. */
    private static final Map<String, List<Area>> AREAS = new HashMap<>();

    private BiomeHearts() {}

    /** A cached area of the biome that contains the cell, or null. */
    public static Area findCached(int dim, String biomeId, int cellX, int cellZ) {
        List<Area> areas = AREAS.get(dim + ":" + biomeId);
        if (areas == null) return null;
        for (Area area : areas) if (area.contains(cellX, cellZ)) return area;
        return null;
    }

    public static void forget(int dim) {
        Iterator<String> keys = AREAS.keySet().iterator();
        while (keys.hasNext()) if (keys.next().startsWith(dim + ":")) keys.remove();
    }

    public static void clear() {
        AREAS.clear();
    }

    /**
     * Computes and caches the area around the start cell. All tiles covering the window must be readable from the
     * cache (the caller loads them first, spread over ticks).
     * @param target   palette index of the target biome
     * @param children palette indices that count as part of the target biome
     */
    public static Area compute(BiomeTileCache cache, int dim, String biomeId, int target, BitSet children,
                               int startX, int startZ, int windowCells) {
        int size = windowCells;
        int x0 = startX - size / 2;
        int z0 = startZ - size / 2;
        int n = size * size;

        int[] grid = new int[n];
        for (int z = 0; z < size; z++) {
            for (int x = 0; x < size; x++) grid[z * size + x] = cache.cellAt(x0 + x, z0 + z);
        }

        // Flood fill. run = child cells crossed in a row to reach the cell; smaller runs win.
        int[] run = new int[n];
        java.util.Arrays.fill(run, OUTSIDE);
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        int start = (startZ - z0) * size + (startX - x0);
        run[start] = 0;
        queue.add(start);
        int[] dx = {1, -1, 0, 0};
        int[] dz = {0, 0, 1, -1};
        while (!queue.isEmpty()) {
            int i = queue.poll();
            int x = i % size;
            int z = i / size;
            for (int d = 0; d < 4; d++) {
                int nx = x + dx[d];
                int nz = z + dz[d];
                if (nx < 0 || nz < 0 || nx >= size || nz >= size) continue;
                int j = nz * size + nx;
                int next;
                if (grid[j] == target) next = 0;
                else if (children.get(grid[j]) && run[i] < MAX_CHILD_RUN) next = run[i] + 1;
                else continue;
                if (next < run[j]) {
                    run[j] = next;
                    queue.add(j);
                }
            }
        }

        BitSet inside = new BitSet(n);
        for (int i = 0; i < n; i++) if (run[i] != OUTSIDE) inside.set(i);

        // Chamfer distance (3 straight, 4 diagonal) to the nearest cell outside the area or the window.
        int[] dist = new int[n];
        for (int i = 0; i < n; i++) dist[i] = inside.get(i) ? OUTSIDE / 2 : 0;
        for (int z = 0; z < size; z++) {
            for (int x = 0; x < size; x++) {
                int i = z * size + x;
                if (dist[i] == 0) continue;
                int d = dist[i];
                d = Math.min(d, at(dist, size, x - 1, z) + 3);
                d = Math.min(d, at(dist, size, x, z - 1) + 3);
                d = Math.min(d, at(dist, size, x - 1, z - 1) + 4);
                d = Math.min(d, at(dist, size, x + 1, z - 1) + 4);
                dist[i] = d;
            }
        }
        for (int z = size - 1; z >= 0; z--) {
            for (int x = size - 1; x >= 0; x--) {
                int i = z * size + x;
                if (dist[i] == 0) continue;
                int d = dist[i];
                d = Math.min(d, at(dist, size, x + 1, z) + 3);
                d = Math.min(d, at(dist, size, x, z + 1) + 3);
                d = Math.min(d, at(dist, size, x + 1, z + 1) + 4);
                d = Math.min(d, at(dist, size, x - 1, z + 1) + 4);
                dist[i] = d;
            }
        }

        // Deepest cell of the target biome itself; ties go to the one nearest the start.
        int best = start;
        int bestDepth = -1;
        long bestToStart = Long.MAX_VALUE;
        for (int i = inside.nextSetBit(0); i >= 0; i = inside.nextSetBit(i + 1)) {
            if (grid[i] != target) continue;
            long ex = i % size - (startX - x0);
            long ez = i / size - (startZ - z0);
            long toStart = ex * ex + ez * ez;
            if (dist[i] > bestDepth || (dist[i] == bestDepth && toStart < bestToStart)) {
                best = i;
                bestDepth = dist[i];
                bestToStart = toStart;
            }
        }

        Area area = new Area(x0, z0, size, inside, x0 + best % size, z0 + best / size);
        List<Area> areas = AREAS.computeIfAbsent(dim + ":" + biomeId, k -> new ArrayList<>());
        if (areas.size() >= MAX_AREAS_PER_BIOME) areas.remove(0);
        areas.add(area);
        return area;
    }

    /** Distance at (x, z); cells beyond the window count as outside the area. */
    private static int at(int[] dist, int size, int x, int z) {
        if (x < 0 || z < 0 || x >= size || z >= size) return 0;
        return dist[z * size + x];
    }
}
