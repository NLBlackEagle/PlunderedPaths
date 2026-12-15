package plunderedpaths.item;

import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.util.ITooltipFlag;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ActionResult;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumHand;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import plunderedpaths.PlunderedPaths;
import plunderedpaths.client.TargetText;
import plunderedpaths.compass.BiomeLookup;
import plunderedpaths.compass.BiomeRecorder;
import plunderedpaths.compass.CompassTargets;
import plunderedpaths.compass.FlavourSets;
import plunderedpaths.compass.Target;
import plunderedpaths.compass.search.ImageHearts;
import plunderedpaths.loot.LootNotes;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Forgotten Coordinates: a note holding any number of targets (biomes or structures), see {@link CompassTargets}.
 * Found in chest loot, or crafted blank (paper + ink sac) and written: right-click adds the biome the player stands
 * in, compass + blank note copies all the compass's targets. Compass + written note adds all its targets to the
 * compass. Identical notes stack; the {@code written} property switches between the blank and written model.
 */
public class ItemCoordinates extends Item {

    public ItemCoordinates(String name) {
        setRegistryName(PlunderedPaths.MODID, name);
        setTranslationKey(PlunderedPaths.MODID + "." + name);
        setMaxStackSize(16);
        setCreativeTab(CreativeTabs.MISC);
        addPropertyOverride(new ResourceLocation(PlunderedPaths.MODID, "written"),
                (stack, world, entity) -> isBlank(stack) ? 0.0F : 1.0F);
    }

    /** Blank: no targets and not a loot note still being written. */
    public static boolean isBlank(ItemStack stack) {
        return CompassTargets.getTargetCount(stack) == 0 && !LootNotes.isPending(stack);
    }

    /** A loot note is written once a player holds it ({@link LootNotes}). */
    @Override
    public void onUpdate(ItemStack stack, World world, Entity entity, int slot, boolean selected) {
        if (!world.isRemote && entity instanceof EntityPlayerMP && LootNotes.isPending(stack)) {
            LootNotes.update(stack, (EntityPlayerMP) entity);
        }
    }

    /** Right-click: add the biome the player stands in to the note. From a stack, one note is split off and written. */
    @Override
    public ActionResult<ItemStack> onItemRightClick(World world, EntityPlayer player, EnumHand hand) {
        ItemStack stack = player.getHeldItem(hand);
        if (LootNotes.isPending(stack)) return new ActionResult<>(EnumActionResult.PASS, stack);
        if (world.isRemote) return new ActionResult<>(EnumActionResult.SUCCESS, stack);

        Target target = BiomeRecorder.currentBiome(player);
        if (target != null) {
            // Where it was written: only flavour (the note's lore), compasses work it out where they point.
            boolean ancient = ImageHearts.isPainted(world, (int) Math.floor(player.posX), (int) Math.floor(player.posZ));
            target = target.withFlavour(ancient, FlavourSets.get(world));
        }
        if (target == null) {
            Biome here = BiomeLookup.getBiome(world, new BlockPos(player));
            if (here != null) {
                player.sendStatusMessage(new TextComponentTranslation("plunderedpaths.coordinates.not_writable", BiomeLookup.getName(here)), true);
            }
            return new ActionResult<>(EnumActionResult.FAIL, stack);
        }

        if (CompassTargets.contains(stack, target.kind, target.id, target.dim)) {
            player.sendStatusMessage(new TextComponentTranslation("plunderedpaths.coordinates.already_written", target.getDisplayName()), true);
            return new ActionResult<>(EnumActionResult.FAIL, stack);
        }

        ItemStack written = stack.copy();
        written.setCount(1);
        CompassTargets.addTarget(written, target);
        player.sendStatusMessage(new TextComponentTranslation("plunderedpaths.coordinates.written", target.getDisplayName()), true);
        if (stack.getCount() == 1) return new ActionResult<>(EnumActionResult.SUCCESS, written);

        stack.shrink(1);
        if (!player.inventory.addItemStackToInventory(written)) player.dropItem(written, false);
        return new ActionResult<>(EnumActionResult.SUCCESS, stack);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void addInformation(ItemStack stack, @Nullable World world, List<String> tooltip, ITooltipFlag flag) {
        if (LootNotes.isPending(stack)) {
            tooltip.add(TextFormatting.GRAY + "" + TextFormatting.ITALIC + I18n.format("plunderedpaths.coordinates.pending"));
            return;
        }
        List<Target> targets = CompassTargets.getTargets(stack);
        if (targets.isEmpty()) {
            tooltip.add(TextFormatting.GRAY + I18n.format("plunderedpaths.coordinates.blank"));
            tooltip.add(TextFormatting.DARK_GRAY + I18n.format("plunderedpaths.coordinates.write_hint"));
            return;
        }
        for (Target target : targets) {
            tooltip.add(TextFormatting.WHITE + TargetText.name(target, target.ancient) + TextFormatting.DARK_AQUA + " (" + TargetText.dimensionName(target.dim) + ")" + TargetText.debugCoords(target));
        }
        if (targets.size() == 1) {
            String lore = TargetText.noteLore(targets.get(0));
            if (!lore.isEmpty()) tooltip.add(TextFormatting.DARK_PURPLE + "" + TextFormatting.ITALIC + lore);
        }
        if (GuiScreen.isShiftKeyDown()) {
            tooltip.add(TextFormatting.DARK_GRAY + I18n.format("plunderedpaths.coordinates.write_hint"));
        } else {
            tooltip.add(TextFormatting.DARK_GRAY + I18n.format("plunderedpaths.coordinates.shift_hint"));
        }
    }
}
