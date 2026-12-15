package plunderedpaths.compass;

import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import plunderedpaths.compat.otg.OTGBiomeReader;
import net.minecraftforge.fml.common.registry.ForgeRegistries;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.biome.Biome;
import plunderedpaths.PlunderedPaths;

import java.lang.reflect.Field;

/**
 * Biome lookups that also work for OTG virtual biomes.
 */
public final class BiomeLookup {

    /** Biome.biomeName: the getter is client-only, so the server reads the field. */
    private static final Field BIOME_NAME = findBiomeNameField();

    private BiomeLookup() {}

    /**
     * The biome at a position. On OTG worlds a chunk's stored biome only holds the ReplaceToBiomeName biome,
     * so the biome provider is asked instead, which returns the virtual biome. Other worlds read the chunk,
     * which also reflects mods that change biomes after generation.
     */
    public static Biome getBiome(World world, BlockPos pos) {
        if (isOTGWorld(world)) {
            return world.getBiomeProvider().getBiome(pos);
        }
        return world.getBiome(pos);
    }

    /** Checked by class name so this works without OTG installed. */
    /**
     * The biome with this registry name: asked from the OTG world first, since OTG's virtual biomes
     * (ReplaceToBiomeName) are patched into Forge's registry by reflection and may be missing there or be another
     * object; then Forge's registry. Null if unknown. {@code world} may be null (registry only).
     */
    public static Biome byName(World world, String registryName) {
        if (world != null && isOTGWorld(world)) {
            Biome biome = OTGBiomeReader.findBiome(world, registryName);
            if (biome != null) return biome;
        }
        return ForgeRegistries.BIOMES.getValue(new ResourceLocation(registryName));
    }

    public static boolean isOTGWorld(World world) {
        return PlunderedPaths.isOTGLoaded() && world.getBiomeProvider().getClass().getName().startsWith("com.pg85.otg.");
    }

    /** Dev environments use MCP names, released games SRG names. */
    private static Field findBiomeNameField() {
        for (String name : new String[]{"biomeName", "field_76791_y"}) {
            try {
                Field field = Biome.class.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) {
            }
        }
        PlunderedPaths.LOGGER.error("Could not find the biome name field, biome names fall back to registry names");
        return null;
    }

    /** The biome's display name, on either side. */
    public static String getName(Biome biome) {
        if (BIOME_NAME != null) try {
            String name = (String) BIOME_NAME.get(biome);
            if (name != null && !name.isEmpty()) return name;
        } catch (IllegalAccessException e) {
            PlunderedPaths.LOGGER.error("Could not read biome name", e);
        }
        return String.valueOf(biome.getRegistryName());
    }
}
