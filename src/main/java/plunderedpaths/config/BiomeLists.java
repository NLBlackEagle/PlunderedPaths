package plunderedpaths.config;

import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.biome.Biome;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import plunderedpaths.PlunderedPaths;
import plunderedpaths.compass.BiomeLookup;
import plunderedpaths.compat.otg.OTGBiomeClassifier;

import java.io.File;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * {@code config/plunderedpaths/coordinates/<dimension>.txt}: per dimension, which biomes compasses record and
 * Forgotten Coordinates can point to.
 * <p>
 * On OTG worlds the biomes are grouped in sections: parent, isle, river and border biomes. Other worlds list biomes
 * under "Other biomes" as they are first seen. Every biome defaults to true.
 * <p>
 * Which biome counts as which comes from the parent list ({@link ParentListFile},
 * {@code config/plunderedpaths/parents/<dimension>.txt}): a listed child records its parent, the nearest one on
 * the biome map if it has several. OTG paints a border biome over the outer rim of its parent, so the nearest
 * listed parent is the biome the rim belongs to. The toggles here then decide whether that biome can be recorded.
 */
@Mod.EventBusSubscriber(modid = PlunderedPaths.MODID)
public final class BiomeLists {

    /** Normal biomes: not isle, river or border biomes. Named "Parent biomes" before 2026-12-15 (files migrate). */
    public static final String SECTION_PARENT = "Biomes";
    public static final String SECTION_ISLE = "Isle biomes";
    public static final String SECTION_RIVER = "River biomes";
    public static final String SECTION_BORDER = "Border biomes";
    public static final String SECTION_OTHER = "Other biomes";
    public static final String[] SECTIONS = {SECTION_PARENT, SECTION_ISLE, SECTION_RIVER, SECTION_BORDER};

    /**
     * How far around the player to look for the parent of a child with several parents, in 4-block cells:
     * first close by, then wider if none was found.
     */
    private static final int[] PARENT_SEARCH_RADII = {24, 96};
    private static final int RESOLVE_CACHE_SIZE = 512;

    private static File folder;
    private static File parentsFolder;
    private static final Map<Integer, DimensionList> lists = new HashMap<>();
    /** "dim:childId:chunkX:chunkZ" -> resolved parent biome (null value: none found). */
    private static final Map<String, Biome> resolveCache = new LinkedHashMap<String, Biome>(RESOLVE_CACHE_SIZE, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Biome> eldest) {
            return size() > RESOLVE_CACHE_SIZE;
        }
    };

    private BiomeLists() {}

    private static final class DimensionList {
        final ToggleListFile file;
        final ParentListFile parents;

        DimensionList(ToggleListFile file, ParentListFile parents) {
            this.file = file;
            this.parents = parents;
        }
    }

    public static boolean defaultFor(String section) {
        return true;
    }

    public static void init(File configDir) {
        folder = new File(configDir, "coordinates");
        parentsFolder = new File(configDir, "parents");
    }

    /** Builds the lists of every world loaded right now. Call once the server has started. */
    public static void loadAll() {
        for (WorldServer world : DimensionManager.getWorlds()) get(world);
    }

    /** Forget everything: the next server (another save) may use different presets for the same dimension ids. */
    public static void clear() {
        lists.clear();
        resolveCache.clear();
    }

    @SubscribeEvent
    public static void onWorldLoad(WorldEvent.Load event) {
        if (!event.getWorld().isRemote) get(event.getWorld());
    }

    private static DimensionList get(World world) {
        int dim = world.provider.getDimension();
        DimensionList list = lists.get(dim);
        if (list != null) return list;

        String dimName = world.provider.getDimensionType().getName();
        String fileName = dimName.replaceAll("[^A-Za-z0-9_.-]", "_") + ".txt";
        ToggleListFile file = new ToggleListFile(new File(folder, fileName),
                "Plundered Paths: biomes in dimension " + dimName + " (id " + dim + ").",
                "true = compasses and Forgotten Coordinates can record it, false = they can't (\"its location seems to be drifting\").",
                "Biomes already recorded on a compass or note stay there.",
                "New biomes are added automatically, values already in this file are never changed.",
                "The sections only group the list for reading: on OTG worlds by how OTG places a biome (Biomes, isle,",
                "river and border biomes). Which biome counts as which is set in ../parents/" + fileName + ": a listed",
                "child records its parent. Biomes not known in advance are added under Other biomes when first seen.");
        file.setSectionOrder(SECTION_PARENT, SECTION_ISLE, SECTION_RIVER, SECTION_BORDER, SECTION_OTHER);

        Map<String, Set<String>> defaultChildren = Collections.emptyMap();
        if (BiomeLookup.isOTGWorld(world)) {
            OTGBiomeClassifier.Result result = OTGBiomeClassifier.classify(world);
            if (result != null) {
                file.mergeSections(result.sections);
                defaultChildren = result.children;
                PlunderedPaths.LOGGER.info("Listed OTG biomes for dimension {} ({})", dimName, dim);
            }
        }
        list = new DimensionList(file, new ParentListFile(new File(parentsFolder, fileName),
                dimName + " (id " + dim + ")", defaultChildren));
        lists.put(dim, list);
        return list;
    }

    /**
     * The biome to record for a player standing at {@code pos} in {@code biome}: its parent if the parent list names
     * one (the nearest enabled one if several), otherwise the biome itself; null if that biome is disabled or no
     * enabled parent is within reach.
     */
    public static Biome resolve(World world, BlockPos pos, Biome biome) {
        if (biome.getRegistryName() == null) return null;
        String id = biome.getRegistryName().toString();
        DimensionList list = get(world);
        if (!list.file.contains(id)) list.file.getOrAdd(id, true, SECTION_OTHER);

        Set<String> parents = list.parents.getParents(id);
        if (parents.isEmpty()) return list.file.isEnabled(id) ? biome : null;

        Set<String> enabled = new HashSet<>();
        for (String parentId : parents) {
            if (list.file.isEnabled(parentId)) enabled.add(parentId.toLowerCase(Locale.ROOT));
        }
        if (enabled.isEmpty()) return null;
        if (enabled.size() == 1) {
            // One enabled parent (e.g. a border biome with a single BiomeIsBorder entry): no need to look around.
            Biome parent = BiomeLookup.byName(world, enabled.iterator().next());
            if (parent != null) return parent;
        }

        String key = world.provider.getDimension() + ":" + id + ":" + (pos.getX() >> 4) + ":" + (pos.getZ() >> 4);
        if (resolveCache.containsKey(key)) return resolveCache.get(key);
        Biome parent = null;
        for (int radius : PARENT_SEARCH_RADII) {
            parent = findNearestParent(world, pos, enabled, radius);
            if (parent != null) break;
        }
        resolveCache.put(key, parent);
        return parent;
    }

    /** Whether the parent list makes {@code childId} count as {@code parentId}. */
    public static boolean isChildOf(World world, String childId, String parentId) {
        return get(world).parents.getParents(childId).contains(parentId.toLowerCase(Locale.ROOT));
    }

    /**
     * The lang key suffix explaining why a recorded biome differs from the one the player stands in:
     * "border", "river" or "isle" for biomes listed in those sections, "other" for any other child.
     */
    public static String getChildType(World world, Biome biome) {
        if (biome.getRegistryName() == null) return "other";
        String section = get(world).file.getSection(biome.getRegistryName().toString());
        if (SECTION_BORDER.equals(section)) return "border";
        if (SECTION_RIVER.equals(section)) return "river";
        if (SECTION_ISLE.equals(section)) return "isle";
        return "other";
    }

    /** Nearest biome around pos whose lower-cased id is in {@code parents}, or null if none is within r cells. */
    private static Biome findNearestParent(World world, BlockPos pos, Set<String> parents, int r) {
        int size = r * 2 + 1;
        int cx = pos.getX() >> 2;
        int cz = pos.getZ() >> 2;
        Biome[] cells = world.getBiomeProvider().getBiomesForGeneration(null, cx - r, cz - r, size, size);

        Biome best = null;
        int bestDist = Integer.MAX_VALUE;
        for (int i = 0; i < size * size; i++) {
            Biome cell = cells[i];
            if (cell == null || cell.getRegistryName() == null) continue;
            if (!parents.contains(cell.getRegistryName().toString().toLowerCase(Locale.ROOT))) continue;
            int dx = i % size - r;
            int dz = i / size - r;
            int dist = dx * dx + dz * dz;
            if (dist < bestDist) {
                best = cell;
                bestDist = dist;
            }
        }
        return best;
    }
}
