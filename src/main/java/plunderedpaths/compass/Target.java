package plunderedpaths.compass;

import net.minecraft.nbt.NBTTagCompound;

/**
 * One location a compass or note can point to.
 * <ul>
 *     <li>{@code Kind}: what it is, e.g. {@link #KIND_BIOME}</li>
 *     <li>{@code Id}: registry name of the biome (or structure name later)</li>
 *     <li>{@code Name}: display name, stored when recorded because the client may not know the biome (OTG virtual biomes)</li>
 *     <li>{@code Dim}: the dimension it belongs to</li>
 *     <li>{@code X}, {@code Z}: where it was recorded or found. The compass points to the nearest instance
 *     around the player instead, resolved by the server (see {@code TargetResolver})</li>
 *     <li>{@code Ancient}: X/Z lies in the ancient lands (a painted biome map); only flavour for notes. A compass
 *     shows where its target resolves to right now instead (see {@code LiveTargets})</li>
 *     <li>{@code Flavour}: the flavour set of the world it was written in ({@link FlavourSets}), for a note's lore</li>
 * </ul>
 */
public final class Target {

    public static final String KIND_BIOME = "biome";
    /** A structure type, by the name {@code World.findNearestStructure} takes (Village, Stronghold, ...). */
    public static final String KIND_STRUCTURE = "structure";

    private static final String TAG_KIND = "Kind";
    private static final String TAG_ID = "Id";
    private static final String TAG_NAME = "Name";
    private static final String TAG_DIM = "Dim";
    private static final String TAG_X = "X";
    private static final String TAG_Z = "Z";
    private static final String TAG_ANCIENT = "Ancient";
    private static final String TAG_FLAVOUR = "Flavour";

    public final String kind;
    public final String id;
    public final String name;
    public final int dim;
    public final int x;
    public final int z;
    public final boolean ancient;
    /** Flavour set, "" for none. */
    public final String flavour;

    public Target(String kind, String id, String name, int dim, int x, int z) {
        this(kind, id, name, dim, x, z, false, "");
    }

    public Target(String kind, String id, String name, int dim, int x, int z, boolean ancient, String flavour) {
        this.kind = kind;
        this.id = id;
        this.name = name;
        this.dim = dim;
        this.x = x;
        this.z = z;
        this.ancient = ancient;
        this.flavour = flavour;
    }

    /** A copy carrying the note flavour of where it was written. */
    public Target withFlavour(boolean ancient, String flavour) {
        return new Target(kind, id, name, dim, x, z, ancient, flavour);
    }

    public static Target fromNBT(NBTTagCompound tag) {
        return new Target(tag.getString(TAG_KIND), tag.getString(TAG_ID), tag.getString(TAG_NAME),
                tag.getInteger(TAG_DIM), tag.getInteger(TAG_X), tag.getInteger(TAG_Z), tag.getBoolean(TAG_ANCIENT), tag.getString(TAG_FLAVOUR));
    }

    public NBTTagCompound toNBT() {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setString(TAG_KIND, kind);
        tag.setString(TAG_ID, id);
        tag.setString(TAG_NAME, name);
        tag.setInteger(TAG_DIM, dim);
        tag.setInteger(TAG_X, x);
        tag.setInteger(TAG_Z, z);
        if (ancient) tag.setBoolean(TAG_ANCIENT, true);
        if (!flavour.isEmpty()) tag.setString(TAG_FLAVOUR, flavour);
        return tag;
    }

    /** Same kind, id and dimension: a compass holds each biome once per dimension. */
    public boolean sameAs(Target other) {
        return kind.equals(other.kind) && id.equals(other.id) && dim == other.dim;
    }

    /** Cheap check against a stored tag, without building a Target. */
    static boolean matches(NBTTagCompound tag, String kind, String id, int dim) {
        return tag.getInteger(TAG_DIM) == dim && id.equals(tag.getString(TAG_ID)) && kind.equals(tag.getString(TAG_KIND));
    }

    /** Sort order: by dimension, then biomes before structures, then by display name. */
    public static int compare(Target a, Target b) {
        int byDim = Integer.compare(a.dim, b.dim);
        if (byDim != 0) return byDim;
        int byKind = Integer.compare(kindOrder(a.kind), kindOrder(b.kind));
        if (byKind != 0) return byKind;
        return a.getDisplayName().compareToIgnoreCase(b.getDisplayName());
    }

    private static int kindOrder(String kind) {
        if (KIND_BIOME.equals(kind)) return 0;
        if (KIND_STRUCTURE.equals(kind)) return 1;
        return 2;
    }

    public boolean isStructure() {
        return KIND_STRUCTURE.equals(kind);
    }

    /** Display name, falling back to the id. */
    public String getDisplayName() {
        return name.isEmpty() ? id : name;
    }
}
