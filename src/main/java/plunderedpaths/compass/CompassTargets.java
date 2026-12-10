package plunderedpaths.compass;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.common.util.Constants;

/**
 * NBT layout shared by the Wanderer's Compass and Forgotten Coordinates.
 * <p>
 * A target is a compound with a "Name" and the target's "X"/"Z" coordinates.
 * Forgotten Coordinates hold one target under {@link #TAG_TARGET}; the compass holds a list under {@link #TAG_TARGETS}.
 */
public final class CompassTargets {

    public static final String TAG_TARGET = "Target";
    public static final String TAG_TARGETS = "Targets";

    private CompassTargets() {}

    /** The target written on a Forgotten Coordinates stack, or null if it has none. */
    public static NBTTagCompound getTarget(ItemStack coordinates) {
        NBTTagCompound tag = coordinates.getTagCompound();
        return tag != null && tag.hasKey(TAG_TARGET, Constants.NBT.TAG_COMPOUND) ? tag.getCompoundTag(TAG_TARGET) : null;
    }

    /** The targets recorded on a compass stack. Never null; empty when the compass has none. */
    public static NBTTagList getTargets(ItemStack compass) {
        NBTTagCompound tag = compass.getTagCompound();
        return tag != null ? tag.getTagList(TAG_TARGETS, Constants.NBT.TAG_COMPOUND) : new NBTTagList();
    }

    /** Adds a target to a compass stack, skipping it if the compass already holds an identical one. */
    public static void addTarget(ItemStack compass, NBTTagCompound target) {
        NBTTagList targets = getTargets(compass);
        for (int i = 0; i < targets.tagCount(); i++) {
            if (targets.getCompoundTagAt(i).equals(target)) return;
        }
        targets.appendTag(target.copy());
        if (!compass.hasTagCompound()) compass.setTagCompound(new NBTTagCompound());
        compass.getTagCompound().setTag(TAG_TARGETS, targets);
    }
}
