package plunderedpaths.compass;

import net.minecraft.world.World;
import plunderedpaths.compat.otg.OTGPresets;
import plunderedpaths.handlers.ForgeConfigHandler;

import java.util.Locale;

/**
 * Which flavour text set a world uses, from the "Flavour Sets" config: {@code preset=set} entries, where preset is the
 * OTG preset (world folder) name or the dimension type name. The set picks the lang keys
 * {@code plunderedpaths.compass.<ancient|wilds>.<set>} and {@code plunderedpaths.coordinates.lore.<ancient|wilds>.<set>.N}.
 * Worlds not listed have no set: no flavour text. Server side; the set is sent to clients and stored on notes.
 */
public final class FlavourSets {

    private FlavourSets() {}

    /** The world's flavour set, or "" for none. */
    public static String get(World world) {
        String preset = BiomeLookup.isOTGWorld(world) ? OTGPresets.getPresetName(world) : null;
        String dimension = world.provider.getDimensionType().getName();
        for (String entry : ForgeConfigHandler.server.flavourSets) {
            int eq = entry.indexOf('=');
            if (eq <= 0) continue;
            String name = entry.substring(0, eq).trim();
            if (name.equalsIgnoreCase(dimension) || (preset != null && name.equalsIgnoreCase(preset))) {
                return entry.substring(eq + 1).trim().toLowerCase(Locale.ROOT);
            }
        }
        return "";
    }
}
