package plunderedpaths.compat.otg;

import com.pg85.otg.OTG;
import com.pg85.otg.forge.ForgeEngine;
import com.pg85.otg.forge.world.ForgeWorld;
import net.minecraft.world.World;

/**
 * OTG preset lookups. Only touch this class when OTG is loaded: it links against OTG classes.
 */
public final class OTGPresets {

    private OTGPresets() {}

    /** The name of the preset folder the world runs on (e.g. DregoraRL), or null if it isn't an OTG world. */
    public static String getPresetName(World world) {
        ForgeWorld otgWorld = ((ForgeEngine) OTG.getEngine()).getWorld(world);
        if (otgWorld == null || otgWorld.getConfigs() == null) return null;
        return otgWorld.getConfigs().getWorldConfig().settingsDir.getName();
    }
}
