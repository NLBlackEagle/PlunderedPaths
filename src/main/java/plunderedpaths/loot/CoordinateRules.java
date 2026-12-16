package plunderedpaths.loot;

import plunderedpaths.handlers.ForgeConfigHandler;

/**
 * Configs "Biome Coordinates" and "Structure Coordinates": bit 1 = found in loot, bit 2 = written on a blank note.
 * Copying, merging and adding notes to a compass don't depend on them.
 */
public final class CoordinateRules {

    private static final int LOOT = 1;
    private static final int WRITE = 2;

    private CoordinateRules() {}

    public static boolean biomesFromLoot() {
        return (ForgeConfigHandler.server.biomeCoordinates & LOOT) != 0;
    }

    public static boolean structuresFromLoot() {
        return (ForgeConfigHandler.server.structureCoordinates & LOOT) != 0;
    }

    public static boolean biomesWritten() {
        return (ForgeConfigHandler.server.biomeCoordinates & WRITE) != 0;
    }

    public static boolean structuresWritten() {
        return (ForgeConfigHandler.server.structureCoordinates & WRITE) != 0;
    }

    /** Whether loot holds notes at all. */
    public static boolean anyFromLoot() {
        return biomesFromLoot() || structuresFromLoot();
    }
}
