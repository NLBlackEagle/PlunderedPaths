package plunderedpaths.compass;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client side: where the server resolved each target to, for the needle and debug text.
 * Written from the network thread, read on the render thread. Free of client classes so the packet handler can
 * use it on either side.
 */
public final class LiveTargets {

    /** Resolved position, or {@link #NOT_FOUND}. */
    public static final class Position {
        public final boolean found;
        public final int x, z;
        /** The position lies in the ancient lands (a painted biome map). */
        public final boolean ancient;
        /** The world's flavour set ({@link FlavourSets}), "" for none. */
        public final String flavour;

        Position(boolean found, int x, int z, boolean ancient, String flavour) {
            this.found = found;
            this.x = x;
            this.z = z;
            this.ancient = ancient;
            this.flavour = flavour;
        }
    }

    public static final Position NOT_FOUND = new Position(false, 0, 0, false, "");

    private static final Map<String, Position> POSITIONS = new ConcurrentHashMap<>();

    private LiveTargets() {}

    public static String key(int dim, String kind, String id) {
        return dim + "|" + kind + "|" + id;
    }

    public static void set(String key, boolean found, int x, int z, boolean ancient, String flavour) {
        POSITIONS.put(key, found ? new Position(true, x, z, ancient, flavour) : NOT_FOUND);
    }

    /** Whether the target currently resolves into the ancient lands (false while unknown). */
    public static boolean isAncient(Target target) {
        Position pos = get(target);
        return pos != null && pos.ancient;
    }

    /** The resolved position, {@link #NOT_FOUND}, or null while not resolved yet. */
    public static Position get(Target target) {
        return POSITIONS.get(key(target.dim, target.kind, target.id));
    }

    public static void clear() {
        POSITIONS.clear();
    }
}
