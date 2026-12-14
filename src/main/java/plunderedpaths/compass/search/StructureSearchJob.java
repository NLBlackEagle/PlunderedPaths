package plunderedpaths.compass.search;

import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * Finds the nearest structure through the world's own generators ({@link World#findNearestStructure}), which on
 * OTG worlds routes to OTG's replacements and their spacing and biome rules.
 * Runs in one go: vanilla's search can't be split. Strongholds are cheap; mansions can be slow (see DESIGN.md).
 */
public class StructureSearchJob extends SearchJob {

    private final World world;
    private final String name;
    private final BlockPos origin;

    public StructureSearchJob(World world, String name, int blockX, int blockZ) {
        this.world = world;
        this.name = name;
        this.origin = new BlockPos(blockX, 64, blockZ);
    }

    @Override
    public boolean step(long deadline) {
        BlockPos pos = world.findNearestStructure(name, origin, false);
        if (pos != null) setResult(pos.getX(), pos.getZ());
        return true;
    }
}
