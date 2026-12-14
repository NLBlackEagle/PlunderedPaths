package plunderedpaths.compass;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.common.util.Constants;

import java.util.ArrayList;
import java.util.List;

/**
 * Target list stored on the Wanderer's Compass and on Forgotten Coordinates.
 * <p>
 * Both items keep a list of {@link Target}s under {@link #TAG_TARGETS}, sorted by dimension so targets of one
 * dimension sit together, then alphabetically. The compass also stores the index of the selected target under {@link #TAG_SELECTED}.
 */
public final class CompassTargets {

    public static final String TAG_TARGETS = "Targets";
    public static final String TAG_SELECTED = "Selected";
    /** Per dimension, the id of the target last selected there, so switching dimension returns to it. */
    public static final String TAG_DIM_SELECTION = "DimSelection";

    private CompassTargets() {}

    private static NBTTagList getList(ItemStack stack) {
        NBTTagCompound tag = stack.getTagCompound();
        return tag != null ? tag.getTagList(TAG_TARGETS, Constants.NBT.TAG_COMPOUND) : new NBTTagList();
    }

    private static NBTTagCompound getOrCreateTag(ItemStack stack) {
        if (!stack.hasTagCompound()) stack.setTagCompound(new NBTTagCompound());
        return stack.getTagCompound();
    }

    public static List<Target> getTargets(ItemStack stack) {
        NBTTagList list = getList(stack);
        List<Target> targets = new ArrayList<>(list.tagCount());
        for (int i = 0; i < list.tagCount(); i++) {
            targets.add(Target.fromNBT(list.getCompoundTagAt(i)));
        }
        return targets;
    }

    public static int getTargetCount(ItemStack stack) {
        return getList(stack).tagCount();
    }

    public static boolean contains(ItemStack stack, String kind, String id, int dim) {
        NBTTagList list = getList(stack);
        for (int i = 0; i < list.tagCount(); i++) {
            if (Target.matches(list.getCompoundTagAt(i), kind, id, dim)) return true;
        }
        return false;
    }

    /**
     * Adds a target unless the stack already holds the same one. Keeps the list sorted by dimension, then
     * alphabetically, and keeps the selection on the same target. If nothing was selected yet, the new target becomes selected.
     * @return true if it was added
     */
    public static boolean addTarget(ItemStack stack, Target target) {
        if (contains(stack, target.kind, target.id, target.dim)) return false;

        NBTTagList list = getList(stack);
        int insertAt = list.tagCount();
        for (int i = 0; i < list.tagCount(); i++) {
            if (Target.compare(list.getCompoundTagAt(i), target) > 0) {
                insertAt = i;
                break;
            }
        }

        NBTTagList newList = new NBTTagList();
        for (int i = 0; i < list.tagCount(); i++) {
            if (i == insertAt) newList.appendTag(target.toNBT());
            newList.appendTag(list.getCompoundTagAt(i));
        }
        if (insertAt == list.tagCount()) newList.appendTag(target.toNBT());

        NBTTagCompound tag = getOrCreateTag(stack);
        int selected = getSelected(stack);
        tag.setTag(TAG_TARGETS, newList);
        if (selected < 0) setSelected(stack, insertAt);
        else if (insertAt <= selected) setSelected(stack, selected + 1);
        return true;
    }

    /** Index of the selected target, or -1 if none. */
    public static int getSelected(ItemStack stack) {
        NBTTagCompound tag = stack.getTagCompound();
        if (tag == null || !tag.hasKey(TAG_SELECTED, Constants.NBT.TAG_INT)) return -1;
        int selected = tag.getInteger(TAG_SELECTED);
        return selected >= 0 && selected < getTargetCount(stack) ? selected : -1;
    }

    public static void setSelected(ItemStack stack, int index) {
        NBTTagCompound tag = getOrCreateTag(stack);
        tag.setInteger(TAG_SELECTED, index);

        NBTTagList list = getList(stack);
        if (index >= 0 && index < list.tagCount()) {
            Target target = Target.fromNBT(list.getCompoundTagAt(index));
            NBTTagCompound dimSelection = tag.getCompoundTag(TAG_DIM_SELECTION);
            dimSelection.setString(String.valueOf(target.dim), target.id);
            tag.setTag(TAG_DIM_SELECTION, dimSelection);
        }
    }

    /**
     * The index {@code step} targets away from the selected one, staying within the selected target's dimension.
     * Returns -1 if there are no targets.
     */
    public static int stepWithinDimension(ItemStack stack, int step) {
        List<Target> targets = getTargets(stack);
        if (targets.isEmpty()) return -1;
        int selected = getSelected(stack);
        if (selected < 0) return 0;

        int dim = targets.get(selected).dim;
        List<Integer> inDim = new ArrayList<>();
        for (int i = 0; i < targets.size(); i++) {
            if (targets.get(i).dim == dim) inDim.add(i);
        }
        int pos = inDim.indexOf(selected);
        return inDim.get(Math.floorMod(pos + step, inDim.size()));
    }

    /**
     * The index to select after moving {@code step} dimensions away from the selected target's dimension:
     * the target last selected in that dimension, or its first target. Returns -1 if there are no targets.
     */
    public static int stepDimension(ItemStack stack, int step) {
        List<Target> targets = getTargets(stack);
        if (targets.isEmpty()) return -1;

        List<Integer> dims = new ArrayList<>();
        for (Target target : targets) {
            if (!dims.contains(target.dim)) dims.add(target.dim);
        }
        int selected = getSelected(stack);
        int current = selected < 0 ? 0 : dims.indexOf(targets.get(selected).dim);
        int dim = dims.get(Math.floorMod(current + (selected < 0 ? 0 : step), dims.size()));

        NBTTagCompound tag = stack.getTagCompound();
        String remembered = tag != null ? tag.getCompoundTag(TAG_DIM_SELECTION).getString(String.valueOf(dim)) : "";
        int first = -1;
        for (int i = 0; i < targets.size(); i++) {
            Target target = targets.get(i);
            if (target.dim != dim) continue;
            if (first < 0) first = i;
            if (target.id.equals(remembered)) return i;
        }
        return first;
    }

    /**
     * Where a target sits within its own dimension: {position (1-based), count in that dimension}.
     * Returns {0, 0} for an invalid index.
     */
    public static int[] positionInDimension(ItemStack stack, int index) {
        NBTTagList list = getList(stack);
        if (index < 0 || index >= list.tagCount()) return new int[]{0, 0};
        int dim = Target.dimOf(list.getCompoundTagAt(index));
        int position = 0;
        int count = 0;
        for (int i = 0; i < list.tagCount(); i++) {
            if (Target.dimOf(list.getCompoundTagAt(i)) != dim) continue;
            count++;
            if (i <= index) position = count;
        }
        return new int[]{position, count};
    }

    /** The selected target, or null if none. */
    public static Target getSelectedTarget(ItemStack stack) {
        int selected = getSelected(stack);
        return selected < 0 ? null : Target.fromNBT(getList(stack).getCompoundTagAt(selected));
    }
}
