package plunderedpaths.config;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A {@link SectionedListFile} of {@code name=weight} lines: whole numbers, 0 or less (or not a number) = never.
 */
public class WeightListFile extends SectionedListFile {

    public WeightListFile(File file, String... header) {
        super(file, header);
    }

    /** The name's weight, 0 if it isn't listed or not a positive number. */
    public int getWeight(String name) {
        return parse(getValue(name));
    }

    /** The name's weight, adding it to the section with the default weight if it isn't listed yet. */
    public int getOrAdd(String name, int defaultWeight, String section) {
        return parse(getOrAddValue(name, Integer.toString(defaultWeight), section));
    }

    /** @param bySection section -> (name -> default weight) */
    public void mergeSections(Map<String, Map<String, Integer>> bySection) {
        mergeValues(bySection);
    }

    /** Name as written -> weight, for the names with a weight above 0. */
    public Map<String, Integer> positiveWeights() {
        Map<String, Integer> weights = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : values().entrySet()) {
            int weight = parse(entry.getValue());
            if (weight > 0) weights.put(entry.getKey(), weight);
        }
        return weights;
    }

    private static int parse(String value) {
        if (value == null) return 0;
        try {
            return Math.max(0, Integer.parseInt(value.trim()));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
