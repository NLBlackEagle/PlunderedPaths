package plunderedpaths.item;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityItemFrame;
import net.minecraft.item.IItemPropertyGetter;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.World;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import plunderedpaths.compass.CompassTargets;
import plunderedpaths.compass.LiveTargets;
import plunderedpaths.compass.Target;

import javax.annotation.Nullable;

/**
 * The compass needle: vanilla's compass angle logic, aimed at the selected target instead of world spawn.
 * Points to the nearest instance of the target, as resolved by the server ({@link LiveTargets}). Spins steadily
 * when it can't point: nothing selected, the target is in another dimension, the search is still running, or
 * nothing was found within range.
 */
public class CompassAngle implements IItemPropertyGetter {

    /** Milliseconds for one full turn while spinning. */
    private static final double SPIN_PERIOD_MS = 1200.0D;

    private double rotation;
    private double rota;
    private long lastUpdateTick;

    @Override
    @SideOnly(Side.CLIENT)
    public float apply(ItemStack stack, @Nullable World world, @Nullable EntityLivingBase holder) {
        if (holder == null && !stack.isOnItemFrame()) return 0.0F;

        boolean held = holder != null;
        Entity entity = held ? holder : stack.getItemFrame();
        if (world == null) world = entity.world;

        Target target = CompassTargets.getSelectedTarget(stack);
        LiveTargets.Position pos = target == null || target.dim != world.provider.getDimension() ? null : LiveTargets.get(target);
        if (pos == null || !pos.found) {
            return (float) ((System.currentTimeMillis() % (long) SPIN_PERIOD_MS) / SPIN_PERIOD_MS);
        }

        double yaw = held ? entity.rotationYaw : getFrameRotation((EntityItemFrame) entity);
        yaw = MathHelper.positiveModulo(yaw / 360.0D, 1.0D);
        double toTarget = Math.atan2(pos.z + 0.5D - entity.posZ, pos.x + 0.5D - entity.posX) / (Math.PI * 2D);
        double angle = 0.5D - (yaw - 0.25D - toTarget);

        if (held) angle = wobble(world, angle);
        return MathHelper.positiveModulo((float) angle, 1.0F);
    }

    @SideOnly(Side.CLIENT)
    private double wobble(World world, double angle) {
        if (world.getTotalWorldTime() != lastUpdateTick) {
            lastUpdateTick = world.getTotalWorldTime();
            double delta = MathHelper.positiveModulo(angle - rotation + 0.5D, 1.0D) - 0.5D;
            rota += delta * 0.1D;
            rota *= 0.8D;
            rotation = MathHelper.positiveModulo(rotation + rota, 1.0D);
        }
        return rotation;
    }

    @SideOnly(Side.CLIENT)
    private static double getFrameRotation(EntityItemFrame frame) {
        return MathHelper.wrapDegrees(180 + frame.facingDirection.getHorizontalIndex() * 90);
    }
}
