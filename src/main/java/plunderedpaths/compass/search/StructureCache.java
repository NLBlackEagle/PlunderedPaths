package plunderedpaths.compass.search;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.world.World;
import net.minecraft.world.storage.WorldSavedData;
import net.minecraftforge.common.util.Constants;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Remembered structure searches, per dimension, saved with the world ({@code data/plunderedpaths_structures.dat} in
 * the dimension's folder). {@link net.minecraft.world.World#findNearestStructure} gives the same answer for the same
 * spot (positions come from the seed and biomes, not from what has generated), so its answer is kept per structure
 * type and {@link #CELL}-block cell of where the search started: players searching from the same cell later, or
 * after a restart, get it at once. From elsewhere in the cell the remembered one may not be the very nearest when two
 * are almost as close.
 * <p>
 * Remembers "none within range" too. {@code /plunderedpaths clearstructures} forgets everything, e.g. after changing
 * a world's structure settings.
 */
public class StructureCache extends WorldSavedData {

    public static final String NAME = "plunderedpaths_structures";
    /** Cell size in blocks: searches started in the same cell share an answer. */
    public static final int CELL = 128;
    /** Most answers kept per dimension; the least recently used go first. */
    private static final int MAX_ENTRIES = 50_000;

    /** A remembered answer: found, and where. */
    public static final class Entry {
        public final boolean found;
        public final int x, z;

        Entry(boolean found, int x, int z) {
            this.found = found;
            this.x = x;
            this.z = z;
        }
    }

    private final Map<String, Entry> entries = new LinkedHashMap<String, Entry>(256, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Entry> eldest) {
            return size() > MAX_ENTRIES;
        }
    };

    public StructureCache(String name) {
        super(name);
    }

    public static StructureCache get(World world) {
        StructureCache cache = (StructureCache) world.getPerWorldStorage().getOrLoadData(StructureCache.class, NAME);
        if (cache == null) {
            cache = new StructureCache(NAME);
            world.getPerWorldStorage().setData(NAME, cache);
        }
        return cache;
    }

    private static String key(String structure, int blockX, int blockZ) {
        return structure.toLowerCase(java.util.Locale.ROOT) + "|" + Math.floorDiv(blockX, CELL) + "|" + Math.floorDiv(blockZ, CELL);
    }

    /** The remembered answer for a search of this structure type started at this spot, or null. */
    public Entry lookup(String structure, int blockX, int blockZ) {
        return entries.get(key(structure, blockX, blockZ));
    }

    public void remember(String structure, int blockX, int blockZ, boolean found, int x, int z) {
        entries.put(key(structure, blockX, blockZ), new Entry(found, x, z));
        markDirty();
    }

    public int clear() {
        int count = entries.size();
        entries.clear();
        markDirty();
        return count;
    }

    @Override
    public void readFromNBT(NBTTagCompound nbt) {
        entries.clear();
        NBTTagList list = nbt.getTagList("Entries", Constants.NBT.TAG_COMPOUND);
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound tag = list.getCompoundTagAt(i);
            entries.put(tag.getString("K"), new Entry(tag.getBoolean("F"), tag.getInteger("X"), tag.getInteger("Z")));
        }
    }

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound nbt) {
        NBTTagList list = new NBTTagList();
        // Oldest first, so loading keeps the order.
        for (Iterator<Map.Entry<String, Entry>> it = entries.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<String, Entry> e = it.next();
            NBTTagCompound tag = new NBTTagCompound();
            tag.setString("K", e.getKey());
            tag.setBoolean("F", e.getValue().found);
            tag.setInteger("X", e.getValue().x);
            tag.setInteger("Z", e.getValue().z);
            list.appendTag(tag);
        }
        nbt.setTag("Entries", list);
        return nbt;
    }
}
