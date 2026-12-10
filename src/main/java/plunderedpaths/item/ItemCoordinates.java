package plunderedpaths.item;

import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.item.Item;
import plunderedpaths.PlunderedPaths;

/**
 * Forgotten Coordinates, found in chest loot. Holds a single target (biome or structure) in NBT,
 * see {@link plunderedpaths.compass.CompassTargets}. Combine with a Wanderer's Compass to add the target to it.
 */
public class ItemCoordinates extends Item {

    public ItemCoordinates(String name) {
        setRegistryName(PlunderedPaths.MODID, name);
        setTranslationKey(PlunderedPaths.MODID + "." + name);
        setMaxStackSize(1);
        setCreativeTab(CreativeTabs.MISC);
    }
}
