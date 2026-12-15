package plunderedpaths.config;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;

/** A {@link SectionedListFile} of {@code name=true|false} lines. */
public class ToggleListFile extends SectionedListFile {

    public ToggleListFile(File file, String... header) {
        super(file, header);
    }

    /** Whether the name is listed and set to true. */
    public boolean isEnabled(String name) {
        return Boolean.parseBoolean(getValue(name));
    }

    /** The name's value, adding it to the section with the default value if it isn't listed yet. */
    public boolean getOrAdd(String name, boolean defaultValue, String section) {
        return Boolean.parseBoolean(getOrAddValue(name, Boolean.toString(defaultValue), section));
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
        mergeValues(bySection);
    }
}
