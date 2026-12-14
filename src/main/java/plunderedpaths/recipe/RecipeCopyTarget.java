package plunderedpaths.recipe;

import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.IRecipe;
import net.minecraft.util.NonNullList;
import net.minecraft.world.World;
import net.minecraftforge.registries.IForgeRegistryEntry;
import plunderedpaths.compass.CompassTargets;
import plunderedpaths.compass.Target;
import plunderedpaths.handlers.ModRegistry;
import plunderedpaths.item.ItemCoordinates;

/**
 * Wanderer's Compass + blank Forgotten Coordinates: a note holding all of the compass's targets.
 * The compass stays in the grid; one blank note is used. This is how targets move between compasses:
 * copy them out, then craft the note into another compass ({@link RecipeAddCoordinates}).
 */
public class RecipeCopyTarget extends IForgeRegistryEntry.Impl<IRecipe> implements IRecipe {

    @Override
    public boolean matches(InventoryCrafting inv, World world) {
        return findCompass(inv) >= 0;
    }

    @Override
    public ItemStack getCraftingResult(InventoryCrafting inv) {
        int slot = findCompass(inv);
        if (slot < 0) return ItemStack.EMPTY;
        ItemStack note = new ItemStack(ModRegistry.COORDINATES);
        for (Target target : CompassTargets.getTargets(inv.getStackInSlot(slot))) {
            CompassTargets.addTarget(note, target);
        }
        return note;
    }

    /** The compass goes back into its slot. */
    @Override
    public NonNullList<ItemStack> getRemainingItems(InventoryCrafting inv) {
        NonNullList<ItemStack> remaining = NonNullList.withSize(inv.getSizeInventory(), ItemStack.EMPTY);
        int slot = findCompass(inv);
        if (slot >= 0) {
            ItemStack compass = inv.getStackInSlot(slot).copy();
            compass.setCount(1);
            remaining.set(slot, compass);
        }
        return remaining;
    }

    @Override
    public boolean canFit(int width, int height) {
        return width * height >= 2;
    }

    @Override
    public ItemStack getRecipeOutput() {
        return new ItemStack(ModRegistry.COORDINATES);
    }

    @Override
    public boolean isDynamic() {
        return true;
    }

    /** Slot of the compass when the grid holds exactly one compass with targets and one blank note, else -1. */
    private static int findCompass(InventoryCrafting inv) {
        int compass = -1;
        boolean note = false;
        for (int i = 0; i < inv.getSizeInventory(); i++) {
            ItemStack stack = inv.getStackInSlot(i);
            if (stack.isEmpty()) continue;
            if (stack.getItem() == ModRegistry.COMPASS && compass < 0) compass = i;
            else if (stack.getItem() == ModRegistry.COORDINATES && ItemCoordinates.isBlank(stack) && !note) note = true;
            else return -1;
        }
        if (compass < 0 || !note) return -1;
        return CompassTargets.getTargetCount(inv.getStackInSlot(compass)) > 0 ? compass : -1;
    }
}
