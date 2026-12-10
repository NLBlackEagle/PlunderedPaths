package plunderedpaths;

import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.Mod.Instance;
import net.minecraftforge.fml.common.SidedProxy;
import net.minecraftforge.fml.common.event.FMLPostInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.event.FMLServerStartedEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import plunderedpaths.compat.otg.OTGStructureLists;
import plunderedpaths.config.VanillaStructureList;
import plunderedpaths.handlers.ModRegistry;
import plunderedpaths.proxy.CommonProxy;

import java.io.File;

@Mod(modid = PlunderedPaths.MODID, version = PlunderedPaths.VERSION, name = PlunderedPaths.NAME, dependencies = "required-after:fermiumbooter@[1.5.2,);after:openterraingenerator")
public class PlunderedPaths {
    public static final String MODID = "plunderedpaths";
    public static final String VERSION = "0.1.0";
    public static final String NAME = "Plundered Paths";
    public static final Logger LOGGER = LogManager.getLogger(NAME);
    public static final String OTG_MODID = "openterraingenerator";
    public static boolean completedLoading = false;

    /** config/plunderedpaths, for the mod's own list files. */
    public static File configDir;

    @SidedProxy(clientSide = "plunderedpaths.proxy.ClientProxy", serverSide = "plunderedpaths.proxy.CommonProxy")
    public static CommonProxy PROXY;

    @Instance(MODID)
    public static PlunderedPaths instance;

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        configDir = new File(event.getModConfigurationDirectory(), MODID);
        ModRegistry.init();
        PROXY.preInit();

        VanillaStructureList.init(configDir);
        if (isOTGLoaded()) OTGStructureLists.init(configDir);
    }

    @Mod.EventHandler
    public void postInit(FMLPostInitializationEvent event) {
        completedLoading = true;
    }

    @Mod.EventHandler
    public void serverStarted(FMLServerStartedEvent event) {
        if (isOTGLoaded()) OTGStructureLists.get().scanLoadedWorlds();
    }

    public static boolean isOTGLoaded() {
        return Loader.isModLoaded(OTG_MODID);
    }
}
