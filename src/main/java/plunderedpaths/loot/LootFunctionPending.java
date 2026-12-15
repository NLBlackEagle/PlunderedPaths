package plunderedpaths.loot;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonObject;
import com.google.gson.JsonSerializationContext;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.storage.loot.LootContext;
import net.minecraft.world.storage.loot.conditions.LootCondition;
import net.minecraft.world.storage.loot.functions.LootFunction;
import plunderedpaths.PlunderedPaths;

import java.util.Random;

/**
 * Loot function {@code plunderedpaths:forgotten_coordinates}: marks a Forgotten Coordinates note as not written yet.
 * It is written once a player holds it ({@link LootNotes}): a 1.12 loot context has no chest position, and loot is
 * also generated where no player is (hoppers, minecart chests). Usable in any loot table JSON.
 */
public class LootFunctionPending extends LootFunction {

    public static final String TAG_PENDING = "Pending";

    public LootFunctionPending(LootCondition[] conditions) {
        super(conditions);
    }

    @Override
    public ItemStack apply(ItemStack stack, Random rand, LootContext context) {
        if (!stack.hasTagCompound()) stack.setTagCompound(new NBTTagCompound());
        // A unique id per note: pending notes don't stack, and a finished search finds its note again.
        stack.getTagCompound().setString(TAG_PENDING, java.util.UUID.randomUUID().toString());
        return stack;
    }

    public static class Serializer extends LootFunction.Serializer<LootFunctionPending> {
        public Serializer() {
            super(new ResourceLocation(PlunderedPaths.MODID, "forgotten_coordinates"), LootFunctionPending.class);
        }

        @Override
        public void serialize(JsonObject object, LootFunctionPending function, JsonSerializationContext context) {
        }

        @Override
        public LootFunctionPending deserialize(JsonObject object, JsonDeserializationContext context, LootCondition[] conditions) {
            return new LootFunctionPending(conditions);
        }
    }
}
