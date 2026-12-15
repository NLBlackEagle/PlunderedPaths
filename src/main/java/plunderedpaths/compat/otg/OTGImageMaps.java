package plunderedpaths.compat.otg;

import com.pg85.otg.OTG;
import com.pg85.otg.common.LocalBiome;
import com.pg85.otg.configuration.world.WorldConfig;
import com.pg85.otg.forge.ForgeEngine;
import com.pg85.otg.forge.biomes.ForgeBiome;
import com.pg85.otg.forge.world.ForgeWorld;
import it.unimi.dsi.fastutil.ints.Int2IntMap;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;
import plunderedpaths.PlunderedPaths;
import plunderedpaths.compass.search.ImageMap;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import java.util.zip.GZIPInputStream;

/**
 * Reads the painted biome map of an OTG world in FromImage mode.
 * <p>
 * Reads OTG's own converted copy ({@code .otg/images/<world>/} in the server folder), which OTG writes when the world
 * loads: colours already turned into OTG biome ids, orientation already applied, split into gzipped 256 x 256 chunks
 * of big-endian shorts. Using it means the map matches what OTG generates, quirks included. The copy is only used if
 * its hash matches the current image and biome colours, computed the same way OTG does.
 * <p>
 * Only touch this class when OTG is loaded: it links against OTG classes.
 */
public final class OTGImageMaps {

    private static final int CHUNK_SHIFT = 8;
    private static final int CHUNK_SIZE = 1 << CHUNK_SHIFT;
    private static final int CHUNK_MASK = CHUNK_SIZE - 1;

    private OTGImageMaps() {}

    /**
     * Collects what is needed from OTG on the calling (server) thread and returns the file reading as a task for
     * another thread; null if the world has no painted map that can be used.
     */
    public static Callable<ImageMap> prepare(World world) {
        ForgeWorld otgWorld = ((ForgeEngine) OTG.getEngine()).getWorld(world);
        if (otgWorld == null) return null;
        WorldConfig config = otgWorld.getConfigs().getWorldConfig();
        if (config.biomeMode != OTG.getBiomeModeManager().FROM_IMAGE) return null;
        if (config.imageMode != WorldConfig.ImageMode.ContinueNormal && config.imageMode != WorldConfig.ImageMode.FillEmpty) {
            // Repeat and Mirror tile the image endlessly: areas wrap around its edges. Not supported (yet).
            PlunderedPaths.LOGGER.info("Image hearts off for {}: ImageMode {} is not supported", config.getName(), config.imageMode);
            return null;
        }

        LocalBiome[] biomes = otgWorld.getConfigs().getBiomeArrayByOTGId();
        int maxId = 0;
        for (LocalBiome biome : biomes) if (biome != null) maxId = Math.max(maxId, biome.getIds().getOTGBiomeId());
        String[] names = new String[maxId + 1];
        for (LocalBiome biome : biomes) {
            if (!(biome instanceof ForgeBiome)) continue;
            ResourceLocation id = ((ForgeBiome) biome).getHandle().getRegistryName();
            if (id != null) names[biome.getIds().getOTGBiomeId()] = id.toString();
        }

        Path cacheDir = Paths.get(".").resolve(".otg").resolve("images").resolve(config.getName());
        Path imageFile = new File(config.settingsDir, config.imageFile).toPath();
        Map<Integer, Integer> colors = readColorMap(config);
        int offsetX = config.imageXOffset;
        int offsetZ = config.imageZOffset;
        String label = config.getName();
        return () -> read(label, cacheDir, imageFile, colors, offsetX, offsetZ, names);
    }

    /** OTG's colour -> biome id map, sorted by colour (the order OTG hashes it in). */
    private static Map<Integer, Integer> readColorMap(WorldConfig config) {
        Map<Integer, Integer> sorted = new TreeMap<>();
        for (Int2IntMap.Entry entry : config.biomeColorMap.int2IntEntrySet()) sorted.put(entry.getIntKey(), entry.getIntValue());
        return sorted;
    }

    private static ImageMap read(String label, Path cacheDir, Path imageFile, Map<Integer, Integer> colors, int offsetX, int offsetZ,
                                 String[] names) throws IOException {
        Path infoFile = cacheDir.resolve("info");
        if (!Files.exists(infoFile)) {
            PlunderedPaths.LOGGER.warn("Image hearts off for {}: OTG's image cache {} is missing", label, cacheDir);
            return null;
        }
        List<String> lines = Files.readAllLines(infoFile);
        if (lines.size() < 3 || !lines.get(0).equals(sha256(colors, imageFile))) {
            PlunderedPaths.LOGGER.warn("Image hearts off for {}: OTG's image cache {} doesn't match the current image", label, cacheDir);
            return null;
        }
        int width = Integer.parseInt(lines.get(1).trim());
        int height = Integer.parseInt(lines.get(2).trim());
        int chunksX = (width + CHUNK_MASK) >> CHUNK_SHIFT;
        int chunksZ = (height + CHUNK_MASK) >> CHUNK_SHIFT;

        long start = System.currentTimeMillis();
        ImageMap.Builder builder = new ImageMap.Builder(offsetX, offsetZ, width, height, names);
        // One band of chunks at a time, buffers reused: reading a large map creates next to no garbage, so it doesn't
        // cause garbage collection pauses on the server thread.
        short[][] band = new short[chunksX][CHUNK_SIZE * CHUNK_SIZE];
        byte[] bytes = new byte[CHUNK_SIZE * CHUNK_SIZE * 2];
        short[] row = new short[width];
        for (int cz = 0; cz < chunksZ; cz++) {
            for (int cx = 0; cx < chunksX; cx++) readChunk(cacheDir.resolve(Integer.toString(cz * chunksX + cx)), bytes, band[cx]);
            int rows = Math.min(CHUNK_SIZE, height - (cz << CHUNK_SHIFT));
            for (int z0 = 0; z0 < rows; z0++) {
                for (int x = 0; x < width; x++) row[x] = band[x >> CHUNK_SHIFT][(z0 << CHUNK_SHIFT) | (x & CHUNK_MASK)];
                builder.addRow(row);
            }
        }
        ImageMap map = builder.build();
        PlunderedPaths.LOGGER.info("Read painted biome map of {} ({} x {} pixels) in {} ms",
                label, width, height, System.currentTimeMillis() - start);
        return map;
    }

    /** Reads one chunk file (gzipped big-endian shorts) into {@code into}, using {@code bytes} as buffer. */
    private static void readChunk(Path file, byte[] bytes, short[] into) throws IOException {
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(Files.newInputStream(file), 1 << 16))) {
            in.readFully(bytes);
        }
        for (int i = 0; i < into.length; i++) into[i] = (short) ((bytes[2 * i] << 8) | (bytes[2 * i + 1] & 0xFF));
    }

    /**
     * OTG's cache hash (LayerFromImage.Image.sha256): the colour map sorted by colour, then the image file.
     * @param colors sorted by colour
     */
    private static String sha256(Map<Integer, Integer> colors, Path imageFile) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new UnsupportedOperationException(e);
        }
        for (Map.Entry<Integer, Integer> entry : colors.entrySet()) {
            putInt(digest, entry.getKey());
            putInt(digest, entry.getValue());
        }
        try (InputStream in = new BufferedInputStream(Files.newInputStream(imageFile))) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) >= 0) digest.update(buf, 0, n);
        }
        StringBuilder hex = new StringBuilder();
        for (byte b : digest.digest()) hex.append(String.format("%02x", b));
        return hex.toString();
    }

    private static void putInt(MessageDigest digest, int value) {
        digest.update((byte) (value >>> 24));
        digest.update((byte) (value >>> 16));
        digest.update((byte) (value >>> 8));
        digest.update((byte) value);
    }
}
