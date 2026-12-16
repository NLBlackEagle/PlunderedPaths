package plunderedpaths.compass.search;

import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * Finds the nearest structure through the world's own generators ({@link World#findNearestStructure}), which on
 * OTG worlds routes to OTG's replacements and their spacing and biome rules. Answers are remembered per cell
 * ({@link StructureCache}), so only the first search from a cell pays for it.
 * Runs in one go: vanilla's search can't be split. Strongholds are cheap; mansions can be slow (see DESIGN.md).
 */
public class StructureSearchJob extends SearchJob {

    private final World world;
    private final String name;
    private final int blockX, blockZ;

    public StructureSearchJob(World world, String name, int blockX, int blockZ) {
        this.world = world;
        this.name = name;
        this.blockX = blockX;
        this.blockZ = blockZ;
    }

    @Override
    public boolean step(long deadline) {
        StructureCache cache = StructureCache.get(world);
        StructureCache.Entry known = cache.lookup(name, blockX, blockZ);
        if (known != null) {
            if (known.found) setResult(known.x, known.z);
            noteKey = "plunderedpaths.debug.search.structure_cached";
            return true;
        }
        BlockPos pos = world.findNearestStructure(name, new BlockPos(blockX, 64, blockZ), false);
        if (pos != null) setResult(pos.getX(), pos.getZ());
        cache.remember(name, blockX, blockZ, pos != null, pos == null ? 0 : pos.getX(), pos == null ? 0 : pos.getZ());
        return true;
    }
}
