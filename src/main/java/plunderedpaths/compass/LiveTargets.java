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

        Position(boolean found, int x, int z) {
            this.found = found;
            this.x = x;
            this.z = z;
        }
    }

    public static final Position NOT_FOUND = new Position(false, 0, 0);

    private static final Map<String, Position> POSITIONS = new ConcurrentHashMap<>();

    private LiveTargets() {}

    public static String key(int dim, String kind, String id) {
        return dim + "|" + kind + "|" + id;
    }

    public static void set(String key, boolean found, int x, int z) {
        POSITIONS.put(key, found ? new Position(true, x, z) : NOT_FOUND);
    }

    /** The resolved position, {@link #NOT_FOUND}, or null while not resolved yet. */
    public static Position get(Target target) {
        return POSITIONS.get(key(target.dim, target.kind, target.id));
    }

    public static void clear() {
        POSITIONS.clear();
    }
}
