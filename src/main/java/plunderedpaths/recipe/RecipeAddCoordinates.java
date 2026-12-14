package plunderedpaths.recipe;

import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.IRecipe;
import net.minecraft.world.World;
import net.minecraftforge.registries.IForgeRegistryEntry;
import plunderedpaths.compass.CompassTargets;
import plunderedpaths.compass.Target;
import plunderedpaths.handlers.ModRegistry;

/**
 * Wanderer's Compass + written Forgotten Coordinates: adds all the note's targets to the compass (the note is used up).
 * Compass + blank note is {@link RecipeCopyTarget}.
 */
public class RecipeAddCoordinates extends IForgeRegistryEntry.Impl<IRecipe> implements IRecipe {

    @Override
    public boolean matches(InventoryCrafting inv, World worldIn) {
        return findInputs(inv) != null;
    }

    @Override
    public ItemStack getCraftingResult(InventoryCrafting inv) {
        ItemStack[] inputs = findInputs(inv);
        if (inputs == null) return ItemStack.EMPTY;

        ItemStack result = inputs[0].copy();
        result.setCount(1);
        for (Target target : CompassTargets.getTargets(inputs[1])) {
            CompassTargets.addTarget(result, target);
        }
        return result;
    }

    @Override
    public boolean canFit(int width, int height) {
        return width * height >= 2;
    }

    @Override
    public ItemStack getRecipeOutput() {
        return new ItemStack(ModRegistry.COMPASS);
    }

    @Override
    public boolean isDynamic() {
        return true;
    }

    /** Returns {compass, coordinates} when the grid holds exactly one of each and the coordinates hold at least one target, else null. */
    private static ItemStack[] findInputs(InventoryCrafting inv) {
        ItemStack compass = ItemStack.EMPTY;
        ItemStack coordinates = ItemStack.EMPTY;

        for (int i = 0; i < inv.getSizeInventory(); i++) {
            ItemStack stack = inv.getStackInSlot(i);
            if (stack.isEmpty()) continue;

            if (stack.getItem() == ModRegistry.COMPASS && compass.isEmpty()) compass = stack;
            else if (stack.getItem() == ModRegistry.COORDINATES && coordinates.isEmpty()) coordinates = stack;
            else return null;
        }

        if (compass.isEmpty() || coordinates.isEmpty()) return null;
        return CompassTargets.getTargetCount(coordinates) > 0 ? new ItemStack[]{compass, coordinates} : null;
    }
}
