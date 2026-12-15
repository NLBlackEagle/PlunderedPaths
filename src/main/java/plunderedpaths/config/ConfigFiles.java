package plunderedpaths.config;

import net.minecraft.world.World;
import plunderedpaths.PlunderedPaths;

import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Where the mod's list files live, in {@code config/plunderedpaths}:
 * <pre>
 * README.txt                      what every file is for, rewritten on every start
 * &lt;dimension&gt;/recordable_biomes.txt  {@link BiomeLists}
 * &lt;dimension&gt;/biome_parents.txt      {@link ParentListFile}
 * &lt;dimension&gt;/loot_biomes.txt        {@link BiomeLists}, loot weights
 * structures/vanilla.txt, bo3.txt, bo4.txt
 * </pre>
 * Moves files from the layout before 2026-12-15 ({@code coordinates/<dim>.txt}, {@code parents/<dim>.txt},
 * structure lists in the root) to their new place on start.
 */
public final class ConfigFiles {

    public static final String RECORDABLE_BIOMES = "recordable_biomes.txt";
    public static final String BIOME_PARENTS = "biome_parents.txt";
    public static final String LOOT_BIOMES = "loot_biomes.txt";

    private static File root;

    private ConfigFiles() {}

    public static void init(File configDir) {
        root = configDir;
        migrate();
        writeReadme();
    }

    public static File structures() {
        return new File(root, "structures");
    }

    /** The dimension's folder name: its dimension type name, made safe for file names. */
    public static String dimensionFolderName(World world) {
        return world.provider.getDimensionType().getName().replaceAll("[^A-Za-z0-9_.-]", "_");
    }

    public static File dimensionFile(World world, String fileName) {
        return new File(new File(root, dimensionFolderName(world)), fileName);
    }

    private static void migrate() {
        for (String name : new String[]{"vanilla.txt", "bo3.txt", "bo4.txt"}) {
            move(new File(root, name), new File(structures(), name));
        }
        migrateDimensionFolder("coordinates", RECORDABLE_BIOMES);
        migrateDimensionFolder("parents", BIOME_PARENTS);
    }

    /** Moves {@code old/<dim>.txt} to {@code <dim>/<fileName>} and removes the old folder once empty. */
    private static void migrateDimensionFolder(String oldFolder, String fileName) {
        File folder = new File(root, oldFolder);
        File[] files = folder.listFiles((dir, name) -> name.endsWith(".txt"));
        if (files == null) return;
        for (File file : files) {
            String dim = file.getName().substring(0, file.getName().length() - 4);
            move(file, new File(new File(root, dim), fileName));
        }
        String[] left = folder.list();
        if (left != null && left.length == 0 && !folder.delete()) {
            PlunderedPaths.LOGGER.warn("Could not remove the empty old folder {}", folder);
        }
    }

    private static void move(File from, File to) {
        if (!from.isFile() || to.exists()) return;
        File parent = to.getParentFile();
        if (!parent.exists() && !parent.mkdirs()) {
            PlunderedPaths.LOGGER.error("Could not create folder {}", parent);
            return;
        }
        try {
            Files.move(from.toPath(), to.toPath());
            PlunderedPaths.LOGGER.info("Moved {} to {}", from, to);
        } catch (IOException e) {
            PlunderedPaths.LOGGER.error("Could not move {} to {}", from, to, e);
        }
    }

    private static final String[] README = {
            "Plundered Paths config files",
            "============================",
            "This file is rewritten on every start: edits here are lost. The settings themselves are in",
            "config/plunderedpaths.cfg, the lists below decide which places compasses and Forgotten Coordinates",
            "can lead to.",
            "",
            "All lists are generated and kept up to date automatically: new entries are added with a default value,",
            "values already in a file are never changed. Edit the values freely. Delete a file to generate it again",
            "with the defaults.",
            "",
            "One folder per dimension (named after the dimension, created once it is first loaded)",
            "-------------------------------------------------------------------------------",
            "recordable_biomes.txt",
            "    Which biomes compasses and Forgotten Coordinates can record.",
            "    true = can be recorded, false = can't (\"its location seems to be drifting\").",
            "    Biomes already recorded on a compass or note stay there. Loot never points to a biome set to false.",
            "",
            "biome_parents.txt",
            "    Biomes that count as another biome: one line per biome, followed by the biomes that count as it",
            "    (parent,child1,child2,...). Standing in a child records its parent, and the parent's area includes",
            "    the child. On OTG worlds the defaults come from the preset: isle, river and border biomes.",
            "    Only generated when missing, so removed lines stay removed.",
            "",
            "loot_biomes.txt",
            "    How often a Forgotten Coordinates note found in loot points to a biome, relative to the others.",
            "    A biome with weight 20 is picked twice as often as one with weight 10; 0 = never.",
            "    Defaults: 10 for biomes, 0 for isle, river and border biomes (they record as their parent).",
            "    Which chests hold notes is set with Coordinate Loot Tables in plunderedpaths.cfg.",
            "",
            "In both biome lists the sections only group the list for reading: on OTG worlds by how OTG places",
            "the biome. Biomes not known in advance (worlds without OTG) are added under Other biomes once a",
            "player has been in them.",
            "",
            "structures/",
            "----------",
            "vanilla.txt   vanilla structure types",
            "bo3.txt       OTG BO3 structures (only with OTG), from the biome configs of every loaded OTG world",
            "bo4.txt       OTG BO4 structures (only with OTG)",
            "    true = Forgotten Coordinates can point to it, false = they can't. These apply to every dimension.",
    };

    private static void writeReadme() {
        File file = new File(root, "README.txt");
        if (!root.exists() && !root.mkdirs()) {
            PlunderedPaths.LOGGER.error("Could not create folder {}", root);
            return;
        }
        try (BufferedWriter writer = Files.newBufferedWriter(file.toPath(), StandardCharsets.UTF_8)) {
            for (String line : README) {
                writer.write(line);
                writer.newLine();
            }
        } catch (IOException e) {
            PlunderedPaths.LOGGER.error("Could not write {}", file, e);
        }
    }
}
