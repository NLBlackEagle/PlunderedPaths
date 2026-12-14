package plunderedpaths.handlers;

import net.minecraft.item.Item;
import net.minecraft.item.crafting.IRecipe;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import plunderedpaths.PlunderedPaths;
import plunderedpaths.item.ItemCoordinates;
import plunderedpaths.item.ItemCompass;
import plunderedpaths.recipe.RecipeAddCoordinates;
import plunderedpaths.recipe.RecipeCopyTarget;
import plunderedpaths.recipe.RecipeMergeCoordinates;

@Mod.EventBusSubscriber(modid = PlunderedPaths.MODID)
public class ModRegistry {

    public static final Item COMPASS = new ItemCompass("compass");
    public static final Item COORDINATES = new ItemCoordinates("coordinates");

    public static void init() {

    }

    @SubscribeEvent
    public static void registerItemEvent(RegistryEvent.Register<Item> event) {
        event.getRegistry().registerAll(
                COMPASS,
                COORDINATES
        );
    }

    @SubscribeEvent
    public static void registerRecipeEvent(RegistryEvent.Register<IRecipe> event) {
        event.getRegistry().register(new RecipeAddCoordinates().setRegistryName(new ResourceLocation(PlunderedPaths.MODID, "add_coordinates")));
        event.getRegistry().register(new RecipeCopyTarget().setRegistryName(new ResourceLocation(PlunderedPaths.MODID, "copy_target")));
        event.getRegistry().register(new RecipeMergeCoordinates().setRegistryName(new ResourceLocation(PlunderedPaths.MODID, "merge_coordinates")));
    }
}
