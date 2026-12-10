package plunderedpaths.item;

import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.item.Item;
import plunderedpaths.PlunderedPaths;

/**
 * The Wanderer's Compass. Its recorded biome and structure targets are stored on the stack, see {@link plunderedpaths.compass.CompassTargets}.
 */
public class ItemCompass extends Item {

    public ItemCompass(String name) {
        setRegistryName(PlunderedPaths.MODID, name);
        setTranslationKey(PlunderedPaths.MODID + "." + name);
        setMaxStackSize(1);
        setCreativeTab(CreativeTabs.TOOLS);
    }
}
