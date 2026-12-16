package plunderedpaths.config;

import java.util.ArrayList;
import java.util.List;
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

    /** The names in the case {@code World.findNearestStructure} needs. */
    private static final String[] NAMES = {"Village", "Temple", "Mansion", "Monument", "Stronghold", "Fortress", "EndCity", "Mineshaft"};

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

    /** The structure types set to true. */
    public static List<String> enabledNames() {
        List<String> names = new ArrayList<>();
        if (file == null) return names;
        for (String name : NAMES) {
            if (file.isEnabled(name)) names.add(name);
        }
        return names;
    }

    /** The name in the case {@code World.findNearestStructure} needs, or null if it isn't a vanilla type. */
    public static String canonical(String name) {
        for (String n : NAMES) {
            if (n.equalsIgnoreCase(name)) return n;
        }
        return null;
    }

    /** The name shown to players: "End City" for EndCity, otherwise the type name. */
    public static String displayName(String type) {
        return "EndCity".equalsIgnoreCase(type) ? "End City" : type;
    }

    public static ToggleListFile get() {
        return file;
    }
}
