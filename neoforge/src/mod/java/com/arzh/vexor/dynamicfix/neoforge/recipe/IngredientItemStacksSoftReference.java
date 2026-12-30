package com.arzh.vexor.dynamicfix.neoforge.recipe;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;

import java.lang.ref.Reference;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.SoftReference;

/**
 * Softly-held ingredient item stacks. When the GC reclaims the stacks, the
 * owning ingredient is told to drop its pointer to this reference so the
 * reference object itself can be collected too.
 */
public class IngredientItemStacksSoftReference extends SoftReference<ItemStack[]> {
    private static final ReferenceQueue<ItemStack[]> CLEARED = new ReferenceQueue<>();

    private final Ingredient owner;

    public IngredientItemStacksSoftReference(Ingredient ingredient, ItemStack[] stacks) {
        super(stacks, CLEARED);
        this.owner = ingredient;
    }

    /** Drains the queue of reclaimed references, notifying each owner. */
    public static void clearReferences() {
        Reference<? extends ItemStack[]> cleared;
        while ((cleared = CLEARED.poll()) != null) {
            if (cleared instanceof IngredientItemStacksSoftReference reference
                    && (Object) reference.owner instanceof ExtendedIngredient extended) {
                extended.dynamicfix$clearReference();
            }
        }
    }
}
