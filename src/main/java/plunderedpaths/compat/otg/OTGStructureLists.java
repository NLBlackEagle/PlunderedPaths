package plunderedpaths.compat.otg;

import com.pg85.otg.OTG;
import com.pg85.otg.common.LocalBiome;
import com.pg85.otg.configuration.ConfigFunction;
import com.pg85.otg.configuration.biome.BiomeConfig;
import com.pg85.otg.customobjects.CustomObject;
import com.pg85.otg.customobjects.bo3.BO3;
import com.pg85.otg.customobjects.bo4.BO4;
import com.pg85.otg.forge.ForgeEngine;
import com.pg85.otg.forge.world.ForgeWorld;
import com.pg85.otg.generator.resource.CustomObjectGen;
import com.pg85.otg.generator.resource.CustomStructureGen;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import plunderedpaths.PlunderedPaths;
import plunderedpaths.config.ToggleListFile;

import java.io.File;
import java.lang.reflect.Field;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Collects the BO3 and BO4 names that OTG biome configs can place, and lists them in
 * {@code config/plunderedpaths/structures/bo3.txt} and {@code bo4.txt}.
 * <p>
 * Only touch this class when OTG is loaded: it links against OTG classes.
 */
public class OTGStructureLists {

    private static final String[] BO3_HEADER = {
            "Plundered Paths: OTG BO3 structures that Forgotten Coordinates can point to.",
            "Generated from the biome configs of every loaded OTG world. New names are added automatically,",
            "values already in this file are never changed. true = enabled, false = disabled.",
            "BO3s from CustomStructure(...) default to true. BO3s only found in CustomObject(...) default to false,",
            "because CustomObject(...) also places trees and small decorations: enable the ones that are structures.",
            "Accuracy: BO3s may be inaccurate.",
            "- CustomStructure(...) BO3s: the spot OTG picks is known in advance, but OTG can still refuse it when the",
            "  chunk generates (terrain, height, source blocks), so the note is uncertain until someone gets there.",
            "  OTG doesn't use CustomStructure(...) in BO4 worlds (IsOTGPlus: true).",
            "- CustomObject(...) BO3s: can't be predicted. The note points to an area of a biome that can hold it, and",
            "  sharpens to a real one once one has generated there."
    };

    private static final String[] BO4_HEADER = {
            "Plundered Paths: OTG BO4 structures that Forgotten Coordinates can point to.",
            "Generated from the biome configs of every loaded OTG world. New names are added automatically,",
            "values already in this file are never changed. true = enabled, false = disabled.",
            "Accuracy: BO4s are always inaccurate at first. OTG decides where a BO4 goes only shortly before the",
            "chunks around it generate, depending on what was placed before, so where one will be isn't known in",
            "advance. The note points to an area of a biome that can hold it, and sharpens to a real one once one has",
            "been placed there."
    };

    private static Field customObjectNamesField;
    private static OTGStructureLists instance;

    /** Creates the lists and starts listening for dimension loads. */
    public static void init(File folder) {
        instance = new OTGStructureLists(folder);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(instance);
    }

    /** The lists, or null when OTG isn't loaded. */
    public static OTGStructureLists get() {
        return instance;
    }

    private final ToggleListFile bo3File;
    private final ToggleListFile bo4File;
    /** OTG world names already scanned this session. */
    private final Set<String> scannedWorlds = new HashSet<>();

    public OTGStructureLists(File folder) {
        this.bo3File = new ToggleListFile(new File(folder, "bo3.txt"), BO3_HEADER);
        this.bo4File = new ToggleListFile(new File(folder, "bo4.txt"), BO4_HEADER);
    }

    public ToggleListFile getBo3File() {
        return bo3File;
    }

    public ToggleListFile getBo4File() {
        return bo4File;
    }

    /** Scans every world loaded right now. Call once the server has started. */
    public void scanLoadedWorlds() {
        for (WorldServer world : DimensionManager.getWorlds()) {
            scan(world);
        }
    }

    /** Dimensions that load later. */
    @SubscribeEvent
    public void onWorldLoad(WorldEvent.Load event) {
        if (!event.getWorld().isRemote) scan(event.getWorld());
    }

    private void scan(World world) {
        ForgeWorld otgWorld = ((ForgeEngine) OTG.getEngine()).getWorld(world);
        if (otgWorld == null || !scannedWorlds.add(otgWorld.getName())) return;

        Map<String, Boolean> bo3s = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        Map<String, Boolean> bo4s = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);

        for (LocalBiome biome : otgWorld.getConfigs().getBiomeArrayByOTGId()) {
            if (biome == null) continue;
            BiomeConfig biomeConfig = biome.getBiomeConfig();
            if (biomeConfig == null) continue;

            for (ConfigFunction<BiomeConfig> resource : biomeConfig.resourceSequence) {
                if (resource instanceof CustomStructureGen) {
                    for (String name : ((CustomStructureGen) resource).objectNames) {
                        add(otgWorld, name, true, bo3s, bo4s);
                    }
                } else if (resource instanceof CustomObjectGen) {
                    for (String name : getCustomObjectNames((CustomObjectGen) resource)) {
                        add(otgWorld, name, false, bo3s, bo4s);
                    }
                }
            }
        }

        bo3File.merge(bo3s);
        bo4File.merge(bo4s);
        PlunderedPaths.LOGGER.info("Listed {} BO3 and {} BO4 structure names from OTG world {}", bo3s.size(), bo4s.size(), otgWorld.getName());
    }

    /**
     * Sorts a name into the BO3 or BO4 list. The file extension isn't reliable (older BO4s are .bo3 files),
     * so the object is resolved through OTG. A BO3 is enabled if any entry for it defaults to enabled.
     */
    private static void add(ForgeWorld otgWorld, String rawName, boolean bo3Default, Map<String, Boolean> bo3s, Map<String, Boolean> bo4s) {
        String name = rawName.trim();
        if (name.isEmpty() || name.equalsIgnoreCase("UseWorld") || name.equalsIgnoreCase("UseWorldAll")
                || name.equalsIgnoreCase("UseBiome") || name.equalsIgnoreCase("UseBiomeAll")) return;

        CustomObject object = OTG.getCustomObjectManager().getGlobalObjects().getObjectByName(name, otgWorld.getName());
        if (object instanceof BO4) {
            bo4s.put(object.getName(), true);
        } else if (object instanceof BO3) {
            bo3s.merge(object.getName(), bo3Default, Boolean::logicalOr);
        }
    }

    @SuppressWarnings("unchecked")
    private static List<String> getCustomObjectNames(CustomObjectGen resource) {
        try {
            if (customObjectNamesField == null) {
                customObjectNamesField = CustomObjectGen.class.getDeclaredField("objectNames");
                customObjectNamesField.setAccessible(true);
            }
            List<String> names = (List<String>) customObjectNamesField.get(resource);
            return names != null ? names : Collections.<String>emptyList();
        } catch (ReflectiveOperationException e) {
            PlunderedPaths.LOGGER.error("Could not read CustomObject names from OTG", e);
            return Collections.emptyList();
        }
    }
}
