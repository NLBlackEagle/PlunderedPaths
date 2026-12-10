package plunderedpaths.recipe;

import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.IRecipe;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraftforge.registries.IForgeRegistryEntry;
import plunderedpaths.compass.CompassTargets;
import plunderedpaths.handlers.ModRegistry;

/**
 * Wanderer's Compass + Forgotten Coordinates: adds the coordinates' target to the compass.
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
        CompassTargets.addTarget(result, CompassTargets.getTarget(inputs[1]));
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

    /** Returns {compass, coordinates} when the grid holds exactly one of each and the coordinates carry a target, else null. */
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
        NBTTagCompound target = CompassTargets.getTarget(coordinates);
        return target != null ? new ItemStack[]{compass, coordinates} : null;
    }
}
