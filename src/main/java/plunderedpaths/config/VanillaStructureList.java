package plunderedpaths.config;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * {@code config/plunderedpaths/structures/vanilla.txt}: the vanilla structure types Forgotten Coordinates can point to.
 * Names are the ones {@code World.findNearestStructure} takes, which OTG also accepts.
 */
public final class VanillaStructureList {

    private static final String[] HEADER = {
            "Plundered Paths: vanilla structures that Forgotten Coordinates can point to.",
            "true = enabled, false = disabled. Names are the vanilla structure names (also used on OTG worlds).",
            "Temple covers desert pyramids, jungle temples, witch huts and igloos.",
            "Missing names are added again with their default value, values already in this file are never changed."
    };

    private static ToggleListFile file;

    private VanillaStructureList() {}

    public static void init(File folder) {
        Map<String, Boolean> defaults = new LinkedHashMap<>();
        defaults.put("Village", true);
        defaults.put("Temple", true);
        defaults.put("Mansion", true);
        defaults.put("Monument", true);
        defaults.put("Stronghold", true);
        defaults.put("Fortress", true);
        defaults.put("EndCity", true);
        defaults.put("Mineshaft", false);

        file = new ToggleListFile(new File(folder, "vanilla.txt"), HEADER);
        file.merge(defaults);
    }

    public static ToggleListFile get() {
        return file;
    }
}
