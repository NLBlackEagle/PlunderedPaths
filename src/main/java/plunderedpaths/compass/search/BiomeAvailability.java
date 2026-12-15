package plunderedpaths.compass.search;

import net.minecraft.world.World;
import plunderedpaths.compass.BiomeLookup;
import plunderedpaths.compat.otg.OTGBiomeClassifier;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Whether and how a biome can exist in a world, decided before searching so a search doesn't scan its whole radius
 * for a biome that can't be there. Server thread.
 * <ul>
 *     <li>Painted: on the world's painted map (OTG FromImage), found there directly ({@link ImageHearts}).</li>
 *     <li>Generated: OTG places it outside the image (biome groups, isles, rivers, borders).</li>
 * </ul>
 * Non-OTG worlds can't tell: their biomes are searched as before.
 */
public final class BiomeAvailability {

    public enum Kind {
        /** Can't exist in this world: neither painted nor generated. */
        NONE,
        /** Only on the painted map: no need to search the generated world. */
        PAINTED_ONLY,
        /** Generated outside the painted map (and maybe painted too). */
        GENERATED,
        /** Not known (not an OTG world, or an image mode we don't read): search as usual. */
        UNKNOWN
    }

    /** Dimension -> lower-cased ids of biomes generated outside the painted map; a null value = unknown. */
    private static final Map<Integer, Set<String>> GENERATED = new HashMap<>();

    private BiomeAvailability() {}

    /** Call once the dimension's painted map state is known (not while it is still being read). */
    public static Kind get(World world, String biomeId) {
        Set<String> generated = generated(world);
        if (generated == null) return Kind.UNKNOWN;
        if (generated.contains(biomeId.toLowerCase(Locale.ROOT))) return Kind.GENERATED;
        return ImageHearts.isPaintedAnywhere(world, biomeId) ? Kind.PAINTED_ONLY : Kind.NONE;
    }

    private static Set<String> generated(World world) {
        int dim = world.provider.getDimension();
        if (GENERATED.containsKey(dim)) return GENERATED.get(dim);
        Set<String> generated = null;
        if (BiomeLookup.isOTGWorld(world)) {
            OTGBiomeClassifier.Result result = OTGBiomeClassifier.classify(world);
            if (result != null) generated = result.generated;
        }
        GENERATED.put(dim, generated);
        return generated;
    }

    public static void forget(int dim) {
        GENERATED.remove(dim);
    }

    public static void clear() {
        GENERATED.clear();
    }
}
