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
        return I18n.format("plunderedpaths.compass.targeting", target.getDisplayName(), dimensionName(target.dim)) + debugCoords(target);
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
