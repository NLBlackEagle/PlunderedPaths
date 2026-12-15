package plunderedpaths.recipe;

import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.IRecipe;
import net.minecraft.world.World;
import net.minecraftforge.registries.IForgeRegistryEntry;
import plunderedpaths.compass.CompassTargets;
import plunderedpaths.compass.Target;
import plunderedpaths.handlers.ModRegistry;
import plunderedpaths.item.ItemCoordinates;

/**
 * Two or more written Forgotten Coordinates: one note holding all their targets (duplicates once).
 * All notes are used up. Blank notes don't count, so none is wasted.
 */
public class RecipeMergeCoordinates extends IForgeRegistryEntry.Impl<IRecipe> implements IRecipe {

    @Override
    public boolean matches(InventoryCrafting inv, World world) {
        int notes = 0;
        for (int i = 0; i < inv.getSizeInventory(); i++) {
            ItemStack stack = inv.getStackInSlot(i);
            if (stack.isEmpty()) continue;
            if (stack.getItem() != ModRegistry.COORDINATES || ItemCoordinates.isBlank(stack)
                    || plunderedpaths.loot.LootNotes.isPending(stack)) return false;
            notes++;
        }
        return notes >= 2;
    }

    @Override
    public ItemStack getCraftingResult(InventoryCrafting inv) {
        if (!matches(inv, null)) return ItemStack.EMPTY;
        ItemStack merged = new ItemStack(ModRegistry.COORDINATES);
        for (int i = 0; i < inv.getSizeInventory(); i++) {
            for (Target target : CompassTargets.getTargets(inv.getStackInSlot(i))) {
                CompassTargets.addTarget(merged, target);
            }
        }
        return merged;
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
}
