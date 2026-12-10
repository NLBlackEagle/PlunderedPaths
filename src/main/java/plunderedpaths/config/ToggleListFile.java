package plunderedpaths.config;

import plunderedpaths.PlunderedPaths;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * A config file of {@code name=true|false} lines. Names compare case-insensitively.
 * Merging adds new names with their default value and never changes values already in the file.
 */
public class ToggleListFile {

    private final File file;
    private final String[] header;
    /** Lower-cased name -> entry, sorted by name. */
    private final Map<String, Entry> entries = new TreeMap<>();

    public ToggleListFile(File file, String... header) {
        this.file = file;
        this.header = header;
        read();
    }

    /** Whether the name is listed and set to true. */
    public boolean isEnabled(String name) {
        Entry entry = entries.get(name.toLowerCase(Locale.ROOT));
        return entry != null && entry.enabled;
    }

    /**
     * Adds the names that aren't listed yet, with their default value, and writes the file if anything was added.
     * @param defaults name -> default value
     */
    public void merge(Map<String, Boolean> defaults) {
        boolean changed = !file.exists();
        for (Map.Entry<String, Boolean> def : defaults.entrySet()) {
            String key = def.getKey().toLowerCase(Locale.ROOT);
            if (!entries.containsKey(key)) {
                entries.put(key, new Entry(def.getKey(), def.getValue()));
                changed = true;
            }
        }
        if (changed) write();
    }

    private void read() {
        entries.clear();
        if (!file.exists()) return;
        try (BufferedReader reader = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                int eq = line.lastIndexOf('=');
                if (eq <= 0) continue;
                String name = line.substring(0, eq).trim();
                boolean enabled = Boolean.parseBoolean(line.substring(eq + 1).trim());
                entries.put(name.toLowerCase(Locale.ROOT), new Entry(name, enabled));
            }
        } catch (IOException e) {
            PlunderedPaths.LOGGER.error("Could not read {}", file, e);
        }
    }

    private void write() {
        try {
            File parent = file.getParentFile();
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                PlunderedPaths.LOGGER.error("Could not create folder {}", parent);
                return;
            }
            try (BufferedWriter writer = Files.newBufferedWriter(file.toPath(), StandardCharsets.UTF_8)) {
                for (String line : header) {
                    writer.write("# " + line);
                    writer.newLine();
                }
                writer.newLine();
                for (Entry entry : entries.values()) {
                    writer.write(entry.name + "=" + entry.enabled);
                    writer.newLine();
                }
            }
        } catch (IOException e) {
            PlunderedPaths.LOGGER.error("Could not write {}", file, e);
        }
    }

    private static class Entry {
        final String name;
        final boolean enabled;

        Entry(String name, boolean enabled) {
            this.name = name;
            this.enabled = enabled;
        }
    }
}
