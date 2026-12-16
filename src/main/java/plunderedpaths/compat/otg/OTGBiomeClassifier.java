package plunderedpaths.compat.otg;

import com.pg85.otg.OTG;
import com.pg85.otg.common.LocalBiome;
import com.pg85.otg.configuration.biome.BiomeConfig;
import com.pg85.otg.configuration.biome.BiomeGroup;
import com.pg85.otg.configuration.world.WorldConfig;
import com.pg85.otg.forge.ForgeEngine;
import com.pg85.otg.forge.biomes.ForgeBiome;
import com.pg85.otg.forge.world.ForgeWorld;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;
import plunderedpaths.config.BiomeLists;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Sorts an OTG world's biomes by how OTG places them: parent (biome groups), isle, river and border biomes,
 * and lists the isle, river and border biomes each biome can hold (the default parent list).
 * Only touch this class when OTG is loaded: it links against OTG classes.
 */
public final class OTGBiomeClassifier {

    public static final class Result {
        /** Section -> (biome registry name -> default value), in section order. */
        public final Map<String, Map<String, Boolean>> sections = new LinkedHashMap<>();
        /** Parent registry name -> registry names of the isle, river and border biomes that can sit in it, sorted. */
        public final Map<String, Set<String>> children = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        /**
         * Lower-cased registry names of the biomes OTG generates outside a painted map (biome groups, isles, rivers,
         * borders; FillEmpty: only the fill biome), or null if unknown (ImageMode Repeat/Mirror). Painted biomes are
         * not included: the painted map itself says which those are.
         */
        public Set<String> generated;
    }

    private OTGBiomeClassifier() {}

    /**
     * Classifies the world's biomes, or returns null if the world isn't an OTG world.
     * A biome that fits several sections goes in the first: parent, isle, river, border.
     * Biomes that are loaded but never placed are left out, except in FromImage mode where the image may place them.
     */
    public static Result classify(World world) {
        ForgeWorld otgWorld = ((ForgeEngine) OTG.getEngine()).getWorld(world);
        if (otgWorld == null) return null;

        WorldConfig worldConfig = otgWorld.getConfigs().getWorldConfig();

        // Config name -> registry name and config, for every biome loaded in this world.
        Map<String, String> ids = new HashMap<>();
        Map<String, BiomeConfig> configs = new HashMap<>();
        for (LocalBiome biome : otgWorld.getConfigs().getBiomeArrayByOTGId()) {
            if (biome == null || biome.getBiomeConfig() == null || !(biome instanceof ForgeBiome)) continue;
            ResourceLocation id = ((ForgeBiome) biome).getHandle().getRegistryName();
            if (id == null) continue;
            ids.put(biome.getBiomeConfig().getName(), id.toString());
            configs.put(biome.getBiomeConfig().getName(), biome.getBiomeConfig());
        }

        Result result = new Result();
        for (String section : BiomeLists.SECTIONS) result.sections.put(section, new TreeMap<>(String.CASE_INSENSITIVE_ORDER));
        Set<String> placed = new HashSet<>();

        Set<String> parentBiomes = new HashSet<>();
        for (String name : ids.keySet()) {
            for (BiomeGroup group : worldConfig.biomeGroupManager.getGroups()) {
                if (group.containsBiome(name)) {
                    add(result, BiomeLists.SECTION_PARENT, name, ids, placed);
                    parentBiomes.add(name);
                    break;
                }
            }
        }

        for (String name : worldConfig.isleBiomes) {
            add(result, BiomeLists.SECTION_ISLE, name, ids, placed);
            BiomeConfig config = configs.get(name);
            if (config != null) addParents(result, name, config.isleInBiome, ids);
        }

        // A river belongs to every placed biome that names it as its RiverBiome. Presets often set RiverBiome to a
        // surrounding biome to turn rivers off (e.g. an isle naming the biome it sits in): a RiverBiome that is
        // itself placed as a group, isle or border biome is not a river.
        Set<String> notRivers = new HashSet<>(parentBiomes);
        notRivers.addAll(worldConfig.isleBiomes);
        notRivers.addAll(worldConfig.borderBiomes);
        for (String name : new HashSet<>(placed)) {
            BiomeConfig config = configs.get(name);
            if (config == null || config.riverBiome == null || config.riverBiome.isEmpty()) continue;
            if (notRivers.contains(config.riverBiome)) continue;
            add(result, BiomeLists.SECTION_RIVER, config.riverBiome, ids, placed);
            String riverId = ids.get(config.riverBiome);
            String parentId = ids.get(name);
            if (riverId != null && parentId != null && !riverId.equals(parentId)) {
                addChild(result, parentId, riverId);
            }
        }

        for (String name : worldConfig.borderBiomes) {
            add(result, BiomeLists.SECTION_BORDER, name, ids, placed);
            BiomeConfig config = configs.get(name);
            if (config != null) addParents(result, name, config.biomeIsBorder, ids);
        }

        Set<String> generated = new HashSet<>();
        for (String name : placed) {
            String id = ids.get(name);
            if (id != null) generated.add(id.toLowerCase(java.util.Locale.ROOT));
        }
        result.generated = generated;
        if (worldConfig.biomeMode == OTG.getBiomeModeManager().FROM_IMAGE) {
            if (worldConfig.imageMode == WorldConfig.ImageMode.FillEmpty) {
                // Outside the image only the fill biome; unknown if it isn't one of this world's biomes.
                String fill = ids.get(worldConfig.imageFillBiome);
                result.generated = fill == null ? null : new HashSet<>(java.util.Collections.singleton(fill.toLowerCase(java.util.Locale.ROOT)));
            } else if (worldConfig.imageMode != WorldConfig.ImageMode.ContinueNormal) {
                result.generated = null; // Repeat/Mirror: the image tiles the world, not covered by our image search
            }
        }

        // FromImage: the image can place any loaded biome (and with ImageMode ContinueNormal, groups, isles,
        // rivers and borders still apply outside it). Biomes that fit none of the lists count as parents, except
        // painted edges and borders (named "... Edge", "... Border"): those go with the border biomes, so loot notes
        // don't land on them. They have no parent: a compass records them as themselves.
        if (worldConfig.biomeMode == OTG.getBiomeModeManager().FROM_IMAGE) {
            for (String name : ids.keySet()) {
                add(result, isPaintedBorder(name) ? BiomeLists.SECTION_BORDER : BiomeLists.SECTION_PARENT, name, ids, placed);
            }
        }
        return result;
    }

    /**
     * A biome named as an edge or border ("Bog Forest Edge", "Crystal Abyss Region Border", "Ice Volcano CalderaEdge").
     * Case-sensitive on the capital, so words like "Hedge" don't count.
     */
    private static boolean isPaintedBorder(String name) {
        return name.contains("Edge") || name.contains("Border");
    }

    private static void add(Result result, String section, String configName, Map<String, String> ids, Set<String> placed) {
        String id = ids.get(configName);
        if (id == null || !placed.add(configName)) return;
        result.sections.get(section).put(id, BiomeLists.defaultFor(section));
    }

    private static void addParents(Result result, String childName, List<String> parentNames, Map<String, String> ids) {
        String childId = ids.get(childName);
        if (childId == null || parentNames == null) return;
        for (String parentName : parentNames) {
            String parentId = ids.get(parentName);
            if (parentId != null && !parentId.equals(childId)) {
                addChild(result, parentId, childId);
            }
        }
    }

    private static void addChild(Result result, String parentId, String childId) {
        result.children.computeIfAbsent(parentId, k -> new TreeSet<>(String.CASE_INSENSITIVE_ORDER)).add(childId);
    }
}
