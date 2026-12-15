package plunderedpaths.compass.search;

import java.util.Arrays;
import java.util.Locale;

/**
 * A painted biome map (OTG's FromImage mode) as the world generator sees it: one pixel per cell (4x4 blocks), each
 * pixel a biome id or {@link #UNPAINTED}. Stored as runs per row, so even a 10000 x 10000 map takes a few tens of
 * megabytes. Immutable once built, so it can be read from any thread.
 */
public final class ImageMap {

    public static final int UNPAINTED = -1;

    /** Cell coordinates of the image's pixel (0, 0). */
    public final int offsetX, offsetZ;
    public final int width, height;

    /** Row z's runs are indices rowStart[z] (inclusive) to rowStart[z + 1] (exclusive). */
    private final int[] rowStart;
    /** First column of each run. */
    private final char[] runX;
    /** Biome id of each run. */
    private final short[] runValue;
    /** Biome id -> registry name, or null. */
    private final String[] names;

    private ImageMap(int offsetX, int offsetZ, int width, int height, int[] rowStart, char[] runX, short[] runValue, String[] names) {
        this.offsetX = offsetX;
        this.offsetZ = offsetZ;
        this.width = width;
        this.height = height;
        this.rowStart = rowStart;
        this.runX = runX;
        this.runValue = runValue;
        this.names = names;
    }

    /** Whether the cell lies on a painted pixel. */
    public boolean isPainted(int cellX, int cellZ) {
        return getCell(cellX, cellZ) != UNPAINTED;
    }

    /** The biome id painted at the cell, or {@link #UNPAINTED} (also outside the image). */
    public int getCell(int cellX, int cellZ) {
        return get(cellX - offsetX, cellZ - offsetZ);
    }

    /** The biome id at the pixel, or {@link #UNPAINTED} (also outside the image). */
    public int get(int x, int z) {
        if (x < 0 || z < 0 || x >= width || z >= height) return UNPAINTED;
        int lo = rowStart[z];
        int hi = rowStart[z + 1] - 1;
        // Last run starting at or before x; the first run of a row always starts at 0.
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (runX[mid] <= x) lo = mid;
            else hi = mid - 1;
        }
        return runValue[lo];
    }

    /** Copies row z, columns x0 to x0 + out.length - 1, into out; pixels outside the image are {@link #UNPAINTED}. */
    public void readRow(int z, int x0, short[] out) {
        Arrays.fill(out, (short) UNPAINTED);
        if (z < 0 || z >= height) return;
        int end = rowStart[z + 1];
        for (int r = rowStart[z]; r < end; r++) {
            int from = Math.max(runX[r], x0);
            int to = Math.min(r + 1 < end ? runX[r + 1] : width, x0 + out.length);
            if (to <= from) {
                if (from >= x0 + out.length) break;
                continue;
            }
            Arrays.fill(out, from - x0, to - x0, runValue[r]);
        }
    }

    /** The registry name of the biome id, or null. */
    public String getName(int id) {
        return id >= 0 && id < names.length ? names[id] : null;
    }

    /** The biome id with the registry name (case ignored), or {@link #UNPAINTED}. */
    public int getId(String registryName) {
        String lower = registryName.toLowerCase(Locale.ROOT);
        for (int i = 0; i < names.length; i++) {
            if (names[i] != null && names[i].toLowerCase(Locale.ROOT).equals(lower)) return i;
        }
        return UNPAINTED;
    }

    public int idCount() {
        return names.length;
    }

    /** Builds a map row by row. */
    public static final class Builder {
        private final int offsetX, offsetZ, width, height;
        private final String[] names;
        private final int[] rowStart;
        private char[] runX = new char[1 << 16];
        private short[] runValue = new short[1 << 16];
        private int runs = 0;
        private int rows = 0;

        public Builder(int offsetX, int offsetZ, int width, int height, String[] names) {
            if (width > Character.MAX_VALUE) throw new IllegalArgumentException("Image too wide: " + width);
            this.offsetX = offsetX;
            this.offsetZ = offsetZ;
            this.width = width;
            this.height = height;
            this.names = names;
            this.rowStart = new int[height + 1];
        }

        /** Adds the next row: width biome ids. */
        public void addRow(short[] row) {
            rowStart[rows++] = runs;
            for (int x = 0; x < width; x++) {
                if (x > 0 && row[x] == row[x - 1]) continue;
                if (runs == runX.length) {
                    runX = Arrays.copyOf(runX, runs * 2);
                    runValue = Arrays.copyOf(runValue, runs * 2);
                }
                runX[runs] = (char) x;
                runValue[runs] = row[x];
                runs++;
            }
        }

        public ImageMap build() {
            if (rows != height) throw new IllegalStateException("Expected " + height + " rows, got " + rows);
            rowStart[height] = runs;
            return new ImageMap(offsetX, offsetZ, width, height, rowStart,
                    Arrays.copyOf(runX, runs), Arrays.copyOf(runValue, runs), names);
        }
    }
}
