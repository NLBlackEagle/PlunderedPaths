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
 * dimension sit together, then biomes before structures, then alphabetically (see {@link Target#compare}).
 * Scrolling moves within one dimension and kind (its biomes, or its structures); Alt switches kind. The compass also stores the index of the selected target under {@link #TAG_SELECTED}.
 */
public final class CompassTargets {

    public static final String TAG_TARGETS = "Targets";
    public static final String TAG_SELECTED = "Selected";
    /** Per dimension, the id of the target last selected there, so switching dimension returns to it. */
    public static final String TAG_DIM_SELECTION = "DimSelection";
    /** Per dimension and kind ("0|structure"), the id of the target last selected there. */
    public static final String TAG_KIND_SELECTION = "KindSelection";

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

        // Sorted as a whole, which also puts lists from before structures sorted apart in order.
        Target selectedTarget = getSelectedTarget(stack);
        List<Target> targets = getTargets(stack);
        targets.add(target);
        targets.sort(Target::compare);

        NBTTagList newList = new NBTTagList();
        for (Target t : targets) newList.appendTag(t.toNBT());
        getOrCreateTag(stack).setTag(TAG_TARGETS, newList);

        Target keep = selectedTarget != null ? selectedTarget : target;
        for (int i = 0; i < targets.size(); i++) {
            if (targets.get(i).sameAs(keep)) {
                setSelected(stack, i);
                break;
            }
        }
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
            NBTTagCompound kindSelection = tag.getCompoundTag(TAG_KIND_SELECTION);
            kindSelection.setString(target.dim + "|" + target.kind, target.id);
            tag.setTag(TAG_KIND_SELECTION, kindSelection);
        }
    }

    /**
     * The index {@code step} targets away from the selected one, staying within the selected target's dimension and
     * kind (its biomes, or its structures). Returns -1 if there are no targets.
     */
    public static int stepWithinDimension(ItemStack stack, int step) {
        List<Target> targets = getTargets(stack);
        if (targets.isEmpty()) return -1;
        int selected = getSelected(stack);
        if (selected < 0) return 0;

        Target current = targets.get(selected);
        List<Integer> inDim = new ArrayList<>();
        for (int i = 0; i < targets.size(); i++) {
            if (targets.get(i).dim == current.dim && targets.get(i).kind.equals(current.kind)) inDim.add(i);
        }
        int pos = inDim.indexOf(selected);
        return inDim.get(Math.floorMod(pos + step, inDim.size()));
    }

    /**
     * The index to select after moving {@code step} dimensions away from the selected target's dimension. Keeps the
     * kind if that dimension has targets of it (the one last selected of that kind there, or its first), otherwise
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
        if (selected >= 0) {
            int sameKind = indexForKind(stack, targets, dim, targets.get(selected).kind);
            if (sameKind >= 0) return sameKind;
        }
        return indexForDimension(stack, targets, dim);
    }

    /**
     * Alt: the index to select when switching between the selected dimension's biomes and structures: the target
     * last selected of the other kind there, or its first. Returns -1 if the dimension holds only one kind.
     */
    public static int switchKind(ItemStack stack) {
        List<Target> targets = getTargets(stack);
        int selected = getSelected(stack);
        if (selected < 0) return -1;
        Target current = targets.get(selected);
        // Kinds present in this dimension, in list order; take the next one after the current.
        List<String> kinds = new ArrayList<>();
        for (Target target : targets) {
            if (target.dim == current.dim && !kinds.contains(target.kind)) kinds.add(target.kind);
        }
        if (kinds.size() < 2) return -1;
        String next = kinds.get((kinds.indexOf(current.kind) + 1) % kinds.size());
        return indexForKind(stack, targets, current.dim, next);
    }

    /** The target last selected of this kind in a dimension, or the first of that kind there; -1 if none. */
    private static int indexForKind(ItemStack stack, List<Target> targets, int dim, String kind) {
        NBTTagCompound tag = stack.getTagCompound();
        String remembered = tag != null ? tag.getCompoundTag(TAG_KIND_SELECTION).getString(dim + "|" + kind) : "";
        int first = -1;
        for (int i = 0; i < targets.size(); i++) {
            Target target = targets.get(i);
            if (target.dim != dim || !target.kind.equals(kind)) continue;
            if (first < 0) first = i;
            if (target.id.equals(remembered)) return i;
        }
        return first;
    }

    /** The target last selected in a dimension, or its first target. Returns -1 if it has none there. */
    public static int indexForDimension(ItemStack stack, int dim) {
        return indexForDimension(stack, getTargets(stack), dim);
    }

    private static int indexForDimension(ItemStack stack, List<Target> targets, int dim) {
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

    /** Index of the same target (kind, id, dimension), or -1. */
    public static int indexOf(ItemStack stack, Target target) {
        NBTTagList list = getList(stack);
        for (int i = 0; i < list.tagCount(); i++) {
            if (Target.matches(list.getCompoundTagAt(i), target.kind, target.id, target.dim)) return i;
        }
        return -1;
    }

    /**
     * Where a target sits within its own dimension and kind (the list Ctrl + scroll goes through):
     * {position (1-based), count}. Returns {0, 0} for an invalid index.
     */
    public static int[] positionInDimension(ItemStack stack, int index) {
        List<Target> targets = getTargets(stack);
        if (index < 0 || index >= targets.size()) return new int[]{0, 0};
        Target at = targets.get(index);
        int position = 0;
        int count = 0;
        for (int i = 0; i < targets.size(); i++) {
            if (targets.get(i).dim != at.dim || !targets.get(i).kind.equals(at.kind)) continue;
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
