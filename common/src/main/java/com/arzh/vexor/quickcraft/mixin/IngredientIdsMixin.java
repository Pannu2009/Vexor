package com.arzh.vexor.quickcraft.mixin;

import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntComparators;
import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.world.entity.player.StackedContents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;

/**
 * Makes the stacking-id cache safe to build from several lookup threads at
 * once: the first caller builds it under lock, everyone else reuses it.
 */
@Mixin(value = Ingredient.class, priority = 500, remap = false)
public abstract class IngredientIdsMixin {

    @Shadow
    @Nullable
    private IntList stackingIds;

    @Shadow
    public abstract ItemStack[] getItems();

    /**
     * @author Arzh (Vexor QuickCraft)
     * @reason Synchronized lazy build of the stacking ids for parallel matching.
     */
    @Overwrite
    public IntList getStackingIds() {
        if (stackingIds == null) {
            // Touch getItems() first so DynamicFix's ingredient handling runs.
            getItems();
        }
        return quickcraft$buildStackingIds();
    }

    @Unique
    private IntList quickcraft$buildStackingIds() {
        synchronized (this) {
            if (stackingIds == null) {
                ItemStack[] stacks = getItems();
                IntList ids = new IntArrayList(stacks.length);
                for (ItemStack stack : stacks) {
                    ids.add(StackedContents.getStackingIndex(stack));
                }
                ids.sort(IntComparators.NATURAL_COMPARATOR);
                stackingIds = ids;
            }
            return stackingIds;
        }
    }
}
