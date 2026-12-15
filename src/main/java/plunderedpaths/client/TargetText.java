package plunderedpaths.client;

import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.world.DimensionType;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import plunderedpaths.compass.CompassTargets;
import plunderedpaths.compass.DebugMode;
import plunderedpaths.compass.LiveTargets;
import plunderedpaths.compass.Target;

/**
 * Client-side text for targets: names, dimension names, the "Targeting" line.
 */
@SideOnly(Side.CLIENT)
public final class TargetText {

    private TargetText() {}

    public static String targeting(Target target) {
        return I18n.format("plunderedpaths.compass.targeting", liveName(target), dimensionName(target.dim)) + debugCoords(target);
    }

    /** The target's name, marked if it currently resolves into the ancient lands (known only once resolved). */
    public static String liveName(Target target) {
        return name(target, LiveTargets.isAncient(target));
    }

    /** The target's name, followed by the ancient marker ("✦") if {@code ancient}. */
    public static String name(Target target, boolean ancient) {
        return ancient ? target.getDisplayName() + " " + I18n.format("plunderedpaths.ancient.marker") : target.getDisplayName();
    }

    /**
     * The compass line under the selected target: {@code plunderedpaths.compass.<ancient|wilds>.<set>} for the
     * world's flavour set. Empty without a set or key.
     */
    public static String compassFlavour(LiveTargets.Position live) {
        if (live.flavour.isEmpty()) return "";
        String key = "plunderedpaths.compass." + (live.ancient ? "ancient" : "wilds") + "." + live.flavour;
        return I18n.hasKey(key) ? I18n.format(key) : "";
    }

    /**
     * A lore line for a note, picked by its target from {@code plunderedpaths.coordinates.lore.<ancient|wilds>.<set>.0},
     * {@code .1}, ... for the flavour set it was written with, so every note keeps its line. Empty without a set or lines.
     */
    public static String noteLore(Target target) {
        if (target.flavour.isEmpty()) return "";
        String prefix = "plunderedpaths.coordinates.lore." + (target.ancient ? "ancient" : "wilds") + "." + target.flavour + ".";
        int count = 0;
        while (I18n.hasKey(prefix + count)) count++;
        if (count == 0) return "";
        int pick = Math.floorMod(31 * (31 * target.id.hashCode() + target.x) + target.z, count);
        return I18n.format(prefix + pick);
    }

    /**
     * While debug mode is on ({@code /plunderedpaths debug}): where the compass points ("[x, z]"), that nothing was
     * found, or, before the server resolved it, where it was recorded. Otherwise empty.
     */
    public static String debugCoords(Target target) {
        if (!DebugMode.clientEnabled) return "";
        LiveTargets.Position pos = LiveTargets.get(target);
        String text;
        if (pos == null) text = I18n.format("plunderedpaths.debug.coords_recorded", target.x, target.z);
        else if (pos.found) text = I18n.format("plunderedpaths.debug.coords", pos.x, pos.z);
        else text = I18n.format("plunderedpaths.debug.not_found");
        return TextFormatting.GRAY + " " + text;
    }

    /** "Targeting: X (Dimension) 12/87": the selected target and its position within its dimension. */
    public static String targetingWithPosition(ItemStack stack, int index) {
        Target target = CompassTargets.getTargets(stack).get(index);
        int[] position = CompassTargets.positionInDimension(stack, index);
        return targeting(target) + TextFormatting.GRAY + " " + I18n.format("plunderedpaths.compass.position", position[0], position[1]);
    }

    /** Lang key {@code plunderedpaths.dimension.<name>} if present, else the dimension's own name made readable. */
    public static String dimensionName(int dim) {
        String name;
        try {
            DimensionType type = DimensionManager.getProviderType(dim);
            name = type != null ? type.getName() : null;
        } catch (IllegalArgumentException e) {
            name = null;
        }
        if (name == null) return I18n.format("plunderedpaths.dimension.unknown", dim);

        String key = "plunderedpaths.dimension." + name;
        return I18n.hasKey(key) ? I18n.format(key) : readable(name);
    }

    private static String readable(String name) {
        StringBuilder out = new StringBuilder();
        boolean upper = true;
        for (char c : name.replace('_', ' ').toCharArray()) {
            out.append(upper ? Character.toUpperCase(c) : c);
            upper = c == ' ';
        }
        return out.toString();
    }
}
