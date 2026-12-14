package plunderedpaths.config;

import plunderedpaths.PlunderedPaths;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * A config file of {@code name=true|false} lines, optionally grouped in sections marked {@code # [Section]}.
 * Names compare case-insensitively.
 * <p>
 * Merging adds new names with their default value and never changes values already in the file. A merge may move
 * an existing name to another section (when its classification changed), keeping its value.
 */
public class ToggleListFile {

    private static final String NO_SECTION = "";

    private final File file;
    private final String[] header;
    /** Lower-cased name -> entry, sorted by name. */
    private final Map<String, Entry> entries = new TreeMap<>();
    /** Section order for writing. Sections not listed here are written after these. */
    private final List<String> sectionOrder = new ArrayList<>();

    public ToggleListFile(File file, String... header) {
        this.file = file;
        this.header = header;
        read();
    }

    /** Sets the order sections are written in. */
    public void setSectionOrder(String... sections) {
        sectionOrder.clear();
        for (String section : sections) sectionOrder.add(section);
    }

    public boolean contains(String name) {
        return entries.containsKey(name.toLowerCase(Locale.ROOT));
    }

    /** The section the name is listed in, or null if it isn't listed. */
    public String getSection(String name) {
        Entry entry = entries.get(name.toLowerCase(Locale.ROOT));
        return entry == null ? null : entry.section;
    }

    /** Whether the name is listed and set to true. */
    public boolean isEnabled(String name) {
        Entry entry = entries.get(name.toLowerCase(Locale.ROOT));
        return entry != null && entry.enabled;
    }

    /** The name's value, adding it to the section with the default value if it isn't listed yet. */
    public boolean getOrAdd(String name, boolean defaultValue, String section) {
        Entry entry = entries.get(name.toLowerCase(Locale.ROOT));
        if (entry != null) return entry.enabled;
        entries.put(name.toLowerCase(Locale.ROOT), new Entry(name, defaultValue, section));
        write();
        return defaultValue;
    }

    /**
     * Adds the names that aren't listed yet, with their default value, and writes the file if anything changed.
     * @param defaults name -> default value
     */
    public void merge(Map<String, Boolean> defaults) {
        Map<String, Map<String, Boolean>> bySection = new LinkedHashMap<>();
        bySection.put(NO_SECTION, defaults);
        mergeSections(bySection);
    }

    /**
     * Like {@link #merge}, with each name in a section. Names already listed keep their value but move to the
     * given section.
     * @param bySection section -> (name -> default value)
     */
    public void mergeSections(Map<String, Map<String, Boolean>> bySection) {
        boolean changed = !file.exists();
        for (Map.Entry<String, Map<String, Boolean>> section : bySection.entrySet()) {
            for (Map.Entry<String, Boolean> def : section.getValue().entrySet()) {
                String key = def.getKey().toLowerCase(Locale.ROOT);
                Entry existing = entries.get(key);
                if (existing == null) {
                    entries.put(key, new Entry(def.getKey(), def.getValue(), section.getKey()));
                    changed = true;
                } else if (!existing.section.equals(section.getKey())) {
                    entries.put(key, new Entry(existing.name, existing.enabled, section.getKey()));
                    changed = true;
                }
            }
        }
        if (changed) write();
    }

    private void read() {
        entries.clear();
        if (!file.exists()) return;
        try (BufferedReader reader = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
            String line;
            String section = NO_SECTION;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (line.startsWith("# [") && line.endsWith("]")) {
                    section = line.substring(3, line.length() - 1).trim();
                    continue;
                }
                if (line.isEmpty() || line.startsWith("#")) continue;
                int eq = line.lastIndexOf('=');
                if (eq <= 0) continue;
                String name = line.substring(0, eq).trim();
                boolean enabled = Boolean.parseBoolean(line.substring(eq + 1).trim());
                entries.put(name.toLowerCase(Locale.ROOT), new Entry(name, enabled, section));
            }
        } catch (IOException e) {
            PlunderedPaths.LOGGER.error("Could not read {}", file, e);
        }
    }

    private void write() {
        // Group by section: the configured order first, then any other section in the order found.
        Map<String, List<Entry>> grouped = new LinkedHashMap<>();
        for (String section : sectionOrder) grouped.put(section, new ArrayList<>());
        for (Entry entry : entries.values()) {
            grouped.computeIfAbsent(entry.section, s -> new ArrayList<>()).add(entry);
        }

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
                for (Map.Entry<String, List<Entry>> section : grouped.entrySet()) {
                    if (section.getValue().isEmpty()) continue;
                    writer.newLine();
                    if (!section.getKey().isEmpty()) {
                        writer.write("# [" + section.getKey() + "]");
                        writer.newLine();
                    }
                    for (Entry entry : section.getValue()) {
                        writer.write(entry.name + "=" + entry.enabled);
                        writer.newLine();
                    }
                }
            }
        } catch (IOException e) {
            PlunderedPaths.LOGGER.error("Could not write {}", file, e);
        }
    }

    private static class Entry {
        final String name;
        final boolean enabled;
        final String section;

        Entry(String name, boolean enabled, String section) {
            this.name = name;
            this.enabled = enabled;
            this.section = section;
        }
    }
}
