package plunderedpaths.compat.otg;

import com.pg85.otg.OTG;
import com.pg85.otg.forge.ForgeEngine;
import com.pg85.otg.forge.world.ForgeWorld;
import net.minecraft.world.World;

/**
 * OTG preset lookups. Only touch this class when OTG is loaded: it links against OTG classes.
 */
public final class OTGPresets {

    private OTGPresets() {}

    /** The world's preset folder, or null if it isn't an OTG world. Server thread. */
    public static java.io.File getSettingsDir(World world) {
        ForgeWorld otgWorld = ((ForgeEngine) OTG.getEngine()).getWorld(world);
        if (otgWorld == null || otgWorld.getConfigs() == null) return null;
        return otgWorld.getConfigs().getWorldConfig().settingsDir;
    }

    /**
     * A fingerprint of the files that decide the world's biome layout: WorldConfig.ini, the biome configs and the
     * painted map (every file of the preset folder from {@link #getSettingsDir} outside WorldObjects), by path and
     * content. By content, not by last change: presets with SettingsMode WriteAll are written again on every start.
     * Reads every file, a few hundred ms on a large preset: call it off the server thread.
     * @return null if the folder can't be read
     */
    public static String getLayoutFingerprint(java.io.File settingsDir) {
        java.nio.file.Path dir = settingsDir.toPath();
        java.nio.file.Path objects = dir.resolve("WorldObjects");
        java.util.TreeMap<String, Long> files = new java.util.TreeMap<>();
        try (java.util.stream.Stream<java.nio.file.Path> walk = java.nio.file.Files.walk(dir)) {
            for (java.nio.file.Path p : (Iterable<java.nio.file.Path>) walk::iterator) {
                if (p.startsWith(objects) || !java.nio.file.Files.isRegularFile(p)) continue;
                java.util.zip.CRC32 crc = new java.util.zip.CRC32();
                crc.update(java.nio.file.Files.readAllBytes(p));
                files.put(dir.relativize(p).toString(), crc.getValue());
            }
        } catch (java.io.IOException | java.io.UncheckedIOException e) {
            return null;
        }
        return dir.getFileName() + ":" + files.size() + ":" + Integer.toHexString(files.hashCode());
    }

    /** The name of the preset folder the world runs on (e.g. DregoraRL), or null if it isn't an OTG world. */
    public static String getPresetName(World world) {
        ForgeWorld otgWorld = ((ForgeEngine) OTG.getEngine()).getWorld(world);
        if (otgWorld == null || otgWorld.getConfigs() == null) return null;
        return otgWorld.getConfigs().getWorldConfig().settingsDir.getName();
    }
}
