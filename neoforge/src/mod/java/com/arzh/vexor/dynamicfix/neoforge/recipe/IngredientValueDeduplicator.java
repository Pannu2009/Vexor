package com.arzh.vexor.dynamicfix.neoforge.recipe;

import com.arzh.vexor.dynamicfix.common.mixin.perf.ingredient_item_deduplication.PatchedDataComponentMapAccessor;
import com.google.common.math.IntMath;
import it.unimi.dsi.fastutil.Hash;
import it.unimi.dsi.fastutil.objects.ObjectOpenCustomHashSet;
import it.unimi.dsi.fastutil.objects.Reference2ObjectMaps;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;

import java.util.Optional;

/**
 * Interns plain item ingredient values so equal stacks share one instance.
 * Equality is stricter than vanilla's: component patches must match by
 * identity, value for value. That sidesteps holder references from
 * different registries (client vs server) comparing equal when they should
 * not be treated as the same ingredient.
 */
public class IngredientValueDeduplicator {
    private static final ObjectOpenCustomHashSet<Ingredient.ItemValue> INTERNED =
            new ObjectOpenCustomHashSet<>(new Hash.Strategy<>() {
                @Override
                public int hashCode(Ingredient.ItemValue value) {
                    return value == null ? 0 : stackHash(value.item());
                }

                @Override
                public boolean equals(Ingredient.ItemValue a, Ingredient.ItemValue b) {
                    return a == b || (a != null && b != null && stacksMatch(a.item(), b.item()));
                }
            });

    public static Ingredient.Value deduplicate(Ingredient.Value value) {
        if (value == null || value.getClass() != Ingredient.ItemValue.class) {
            return value;
        }
        synchronized (INTERNED) {
            return INTERNED.addOrGet((Ingredient.ItemValue) value);
        }
    }

    private static int stackHash(ItemStack stack) {
        int hash = 31 * stack.getItem().hashCode();
        if (stack.getComponents() instanceof PatchedDataComponentMapAccessor patched) {
            for (var entry : Reference2ObjectMaps.fastIterable(patched.dynamicfix$getPatch())) {
                int exponent = System.identityHashCode(entry.getKey()) & 0xff;
                Optional<?> patchedValue = entry.getValue();
                int valueHash = patchedValue.isPresent()
                        ? System.identityHashCode(patchedValue.get()) : 0;
                hash += IntMath.pow(31, exponent) * valueHash;
            }
        } else {
            hash += System.identityHashCode(stack.getComponents());
        }
        return hash;
    }

    private static boolean stacksMatch(ItemStack a, ItemStack b) {
        return a.is(b.getItem())
                && a.isEmpty() == b.isEmpty()
                && a.getCount() == b.getCount()
                && componentsMatch(a, b);
    }

    private static boolean componentsMatch(ItemStack a, ItemStack b) {
        if (!(a.getComponents() instanceof PatchedDataComponentMapAccessor aPatched)
                || !(b.getComponents() instanceof PatchedDataComponentMapAccessor bPatched)) {
            return a.getComponents() == b.getComponents();
        }
        if (!aPatched.dynamicfix$getPrototype().equals(bPatched.dynamicfix$getPrototype())) {
            return false;
        }
        var aPatch = aPatched.dynamicfix$getPatch();
        var bPatch = bPatched.dynamicfix$getPatch();
        if (aPatch == bPatch) {
            return true;
        }
        if (aPatch.size() != bPatch.size()) {
            return false;
        }
        for (var entry : Reference2ObjectMaps.fastIterable(aPatch)) {
            Optional<?> other = bPatch.get(entry.getKey());
            if (other == null || other.isPresent() != entry.getValue().isPresent()) {
                return false;
            }
            if (other.isPresent() && other.get() != entry.getValue().get()) {
                return false;
            }
        }
        return true;
    }
}
