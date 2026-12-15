package plunderedpaths.config;

import plunderedpaths.PlunderedPaths;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * {@code config/plunderedpaths/<dimension>/biome_parents.txt}: which biomes count as another biome.
 * Each line is {@code parent,child1,child2,...}; a child counts as its parent wherever it appears. A child may be
 * listed under several parents. Biomes not listed as a child count as themselves.
 * <p>
 * The file is written with defaults only when it doesn't exist, and is never changed afterwards, so removing a
 * child from a line sticks. Delete the file to have it generated again.
 * Ids are kept as written; lookups compare case-insensitively.
 */
public final class ParentListFile {

    private final File file;
    /** Lower-cased child id -> lower-cased parent ids, in file order. */
    private final Map<String, Set<String>> parentsByChild = new HashMap<>();

    /**
     * Reads the file, first writing it from the defaults if it doesn't exist yet.
     * @param defaults parent id -> child ids; may be empty
     */
    public ParentListFile(File file, String dimensionLabel, Map<String, ? extends Set<String>> defaults) {
        this.file = file;
        if (!file.exists()) write(dimensionLabel, defaults);
        read();
    }

    /** The parents (lower-cased) the biome counts as, or an empty set if it isn't listed as a child. */
    public Set<String> getParents(String id) {
        Set<String> parents = parentsByChild.get(id.toLowerCase(Locale.ROOT));
        return parents == null ? Collections.emptySet() : parents;
    }

    private void read() {
        parentsByChild.clear();
        try (BufferedReader reader = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                String[] parts = line.split(",");
                String parent = parts[0].trim();
                if (parent.isEmpty()) continue;
                for (int i = 1; i < parts.length; i++) {
                    String child = parts[i].trim();
                    if (child.isEmpty() || child.equalsIgnoreCase(parent)) continue;
                    parentsByChild.computeIfAbsent(child.toLowerCase(Locale.ROOT), k -> new LinkedHashSet<>()).add(parent.toLowerCase(Locale.ROOT));
                }
            }
        } catch (IOException e) {
            PlunderedPaths.LOGGER.error("Could not read {}", file, e);
        }
    }

    private void write(String dimensionLabel, Map<String, ? extends Set<String>> defaults) {
        File folder = file.getParentFile();
        if (folder != null && !folder.exists() && !folder.mkdirs()) {
            PlunderedPaths.LOGGER.error("Could not create folder {}", folder);
            return;
        }
        try (BufferedWriter writer = Files.newBufferedWriter(file.toPath(), StandardCharsets.UTF_8)) {
            String[] header = {
                    "Plundered Paths: biomes that count as another biome in dimension " + dimensionLabel + ".",
                    "One line per parent: parent,child1,child2,...  (biome registry names)",
                    "Standing in a child records its parent, and the parent's heart includes the child's area.",
                    "A child listed under several parents counts as the nearest of them.",
                    "Biomes not listed as a child count as themselves.",
                    "On OTG worlds the defaults come from the preset: IsleInBiome, RiverBiome and BiomeIsBorder.",
                    "This file is only generated when missing: edits are kept. Delete it to generate it again."
            };
            for (String line : header) {
                writer.write("# " + line);
                writer.newLine();
            }
            if (!defaults.isEmpty()) writer.newLine();
            for (Map.Entry<String, ? extends Set<String>> entry : defaults.entrySet()) {
                if (entry.getValue().isEmpty()) continue;
                writer.write(entry.getKey() + "," + String.join(",", entry.getValue()));
                writer.newLine();
            }
        } catch (IOException e) {
            PlunderedPaths.LOGGER.error("Could not write {}", file, e);
        }
    }
}
