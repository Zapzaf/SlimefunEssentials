package me.justahuman.slimefun_essentials.compat.jei;

import me.justahuman.slimefun_essentials.utils.Utils;
import mezz.jei.api.ingredients.subtypes.ISubtypeInterpreter;
import mezz.jei.api.ingredients.subtypes.UidContext;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Tells Slimefun items apart by their Slimefun id. JEI combines this with the interpreters other plugins
 * register for the same item, so vanilla items (no Slimefun id) keep their usual subtypes.
 */
public class SlimefunIdInterpreter implements ISubtypeInterpreter<ItemStack> {
    @Override
    public @Nullable Object getSubtypeData(ItemStack ingredient, UidContext context) {
        return Utils.getSlimefunId(ingredient);
    }
}