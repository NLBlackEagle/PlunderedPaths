package plunderedpaths.compat.otg;

import com.pg85.otg.OTG;
import com.pg85.otg.common.LocalBiome;
import com.pg85.otg.forge.ForgeEngine;
import com.pg85.otg.forge.biomes.ForgeBiome;
import com.pg85.otg.forge.world.ForgeWorld;
import com.pg85.otg.generator.biome.BiomeGenerator;
import com.pg85.otg.generator.biome.OutputType;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;

/**
 * Reads an OTG world's predicted biome map straight from OTG's biome generator, as OTG biome ids into a reused buffer.
 * Gives the same biomes as {@code OTGBiomeProvider.getBiomesForGeneration} (which calls the same method with the same
 * output type), without turning every cell into a Biome object. Same approach as EagleMixins' /otg tp search.
 * Server thread only. Only touch this class when OTG is loaded: it links against OTG classes.
 */
public final class OTGBiomeReader {

    private final ForgeWorld world;
    private final BiomeGenerator generator;
    private int[] buffer = new int[0];

    private OTGBiomeReader(ForgeWorld world, BiomeGenerator generator) {
        this.world = world;
        this.generator = generator;
    }

    /** A reader for the world, or null if it isn't an OTG world or its biome mode can't generate unzoomed. */
    public static OTGBiomeReader create(World world) {
        ForgeWorld otgWorld = ((ForgeEngine) OTG.getEngine()).getWorld(world);
        if (otgWorld == null) return null;
        BiomeGenerator generator = otgWorld.getBiomeGenerator();
        if (generator == null || !generator.canGenerateUnZoomed()) return null;
        return new OTGBiomeReader(otgWorld, generator.unwrap());
    }

    /** OTG biome ids of the size x size cells from (cellX, cellZ), row by row. The array is reused by the next call. */
    public int[] read(int cellX, int cellZ, int size) {
        if (buffer.length < size * size) buffer = new int[size * size];
        return generator.getBiomesUnZoomed(buffer, cellX, cellZ, size, size, OutputType.DEFAULT_FOR_WORLD);
    }

    /** The world's OTG biome with this registry name (case ignored), virtual ones included, or null. */
    public static Biome findBiome(World world, String registryName) {
        ForgeWorld otgWorld = ((ForgeEngine) OTG.getEngine()).getWorld(world);
        if (otgWorld == null) return null;
        for (LocalBiome biome : otgWorld.getConfigs().getBiomeArrayByOTGId()) {
            if (!(biome instanceof ForgeBiome)) continue;
            Biome handle = ((ForgeBiome) biome).getHandle();
            if (handle.getRegistryName() != null && handle.getRegistryName().toString().equalsIgnoreCase(registryName)) return handle;
        }
        return null;
    }

    /** The Minecraft biome of an OTG biome id, or null. */
    public Biome biome(int id) {
        LocalBiome biome = world.getBiomeByOTGIdOrNull(id);
        return biome instanceof ForgeBiome ? ((ForgeBiome) biome).getHandle() : null;
    }
}
