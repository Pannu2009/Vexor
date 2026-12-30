package com.arzh.vexor.dynamicfix.common.mixin.perf.faster_ingredients;

import com.arzh.vexor.dynamicfix.neoforge.load.MinecraftServerReloadTracker;
import com.arzh.vexor.dynamicfix.neoforge.recipe.ExtendedIngredient;
import com.arzh.vexor.dynamicfix.neoforge.recipe.IngredientItemStacksSoftReference;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntComparators;
import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackLinkedSet;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.neoforge.common.crafting.ICustomIngredient;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Avoids materialising an ingredient's item stacks for the common cases.
 * A lone tag value can be tested, counted and turned into stacking ids
 * straight from the tag contents (while tags are settled, i.e. no reload is
 * running), and the full stack array is cached behind a soft reference so
 * it can be reclaimed under memory pressure.
 */
@Mixin(value = Ingredient.class, priority = 700)
public abstract class IngredientMixin implements ExtendedIngredient {
    @Shadow
    @Final
    private Ingredient.Value[] values;
    @Shadow
    private @Nullable IntList stackingIds;
    @Shadow
    @Nullable
    private ItemStack[] itemStacks;
    @Shadow
    private ICustomIngredient customIngredient;

    @Shadow
    public abstract boolean isCustom();

    @Unique
    private volatile IngredientItemStacksSoftReference dynamicfix$softStacks;

    @Unique
    private boolean dynamicfix$isPlain() {
        return !isCustom();
    }

    @Unique
    private static boolean dynamicfix$tagsSettled() {
        return !MinecraftServerReloadTracker.isReloadActive();
    }

    /** The single tag this ingredient consists of, when the fast path applies. */
    @Unique
    private @Nullable TagKey<Item> dynamicfix$loneTag() {
        if (!dynamicfix$isPlain() || values.length != 1 || !dynamicfix$tagsSettled()) {
            return null;
        }
        return values[0] instanceof Ingredient.TagValue tagValue ? tagValue.tag() : null;
    }

    @Unique
    private static Optional<HolderSet.Named<Item>> dynamicfix$populatedTag(TagKey<Item> tag) {
        return BuiltInRegistries.ITEM.getTag(tag).filter(holders -> holders.size() > 0);
    }

    @Inject(method = "test(Lnet/minecraft/world/item/ItemStack;)Z",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/item/crafting/Ingredient;getItems()[Lnet/minecraft/world/item/ItemStack;"),
            cancellable = true)
    private void dynamicfix$testAgainstTagDirectly(ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
        TagKey<Item> tag = dynamicfix$loneTag();
        if (tag != null) {
            cir.setReturnValue(stack.getItemHolder().is(tag));
        }
    }

    @Inject(method = "hasNoItems", at = @At("HEAD"), cancellable = true, remap = false)
    public void hasNoItems(CallbackInfoReturnable<Boolean> cir) {
        if (dynamicfix$isPlain()) {
            cir.setReturnValue(!dynamicfix$hasAnyItem());
        }
    }

    @Unique
    private boolean dynamicfix$hasAnyItem() {
        for (Ingredient.Value value : values) {
            if (dynamicfix$valueContributes(value)) {
                return true;
            }
        }
        return false;
    }

    @Unique
    private boolean dynamicfix$valueContributes(Ingredient.Value value) {
        if (value instanceof Ingredient.ItemValue) {
            return true;
        }
        if (value instanceof Ingredient.TagValue tagValue && dynamicfix$tagsSettled()) {
            return dynamicfix$populatedTag(tagValue.tag()).isPresent();
        }
        var items = value.getItems();
        return !items.isEmpty() && !dynamicfix$isEmptyTagPlaceholder(items.iterator().next());
    }

    /** Vanilla represents an empty tag with a named barrier stack. */
    @Unique
    private static boolean dynamicfix$isEmptyTagPlaceholder(ItemStack stack) {
        return stack.getItem() == Items.BARRIER
                && stack.getHoverName() instanceof MutableComponent name
                && name.getString().startsWith("Empty Tag: ");
    }

    @Inject(method = "getStackingIds",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/item/crafting/Ingredient;getItems()[Lnet/minecraft/world/item/ItemStack;"),
            cancellable = true)
    private void dynamicfix$stackingIdsFromTag(CallbackInfoReturnable<IntList> cir) {
        TagKey<Item> tag = dynamicfix$loneTag();
        if (tag == null) {
            return;
        }
        Optional<HolderSet.Named<Item>> holders = dynamicfix$populatedTag(tag);
        if (holders.isEmpty()) {
            return;
        }
        int[] ids = holders.get().stream()
                .mapToInt(holder -> BuiltInRegistries.ITEM.getId(holder.value()))
                .toArray();
        IntArrayList sorted = new IntArrayList(ids);
        sorted.sort(IntComparators.NATURAL_COMPARATOR);
        stackingIds = sorted;
        cir.setReturnValue(sorted);
    }

    @Overwrite
    public ItemStack[] getItems() {
        if (itemStacks != null) {
            // A mod forced a specific stack set; honour it as-is.
            return itemStacks;
        }
        if (customIngredient != null) {
            itemStacks = customIngredient.getItems()
                    .collect(Collectors.toCollection(ItemStackLinkedSet::createTypeAndComponentsSet))
                    .toArray(ItemStack[]::new);
            return itemStacks;
        }
        IngredientItemStacksSoftReference cached = dynamicfix$softStacks;
        if (cached != null) {
            ItemStack[] stacks = cached.get();
            if (stacks != null) {
                return stacks;
            }
        }
        IngredientItemStacksSoftReference.clearReferences();
        ItemStack[] built = dynamicfix$buildStacks();
        dynamicfix$softStacks = new IngredientItemStacksSoftReference((Ingredient) (Object) this, built);
        return built;
    }

    @Unique
    private ItemStack[] dynamicfix$buildStacks() {
        TagKey<Item> tag = values.length == 1 ? dynamicfix$loneTag() : null;
        if (tag != null) {
            Optional<HolderSet.Named<Item>> holders = dynamicfix$populatedTag(tag);
            if (holders.isPresent()) {
                HolderSet.Named<Item> members = holders.get();
                ItemStack[] stacks = new ItemStack[members.size()];
                for (int slot = 0; slot < stacks.length; slot++) {
                    stacks[slot] = new ItemStack(members.get(slot));
                }
                return stacks;
            }
        }
        ArrayList<ItemStack> gathered = new ArrayList<>(2);
        for (Ingredient.Value value : values) {
            var items = value.getItems();
            gathered.ensureCapacity(gathered.size() + items.size());
            gathered.addAll(items);
        }
        return gathered.toArray(ItemStack[]::new);
    }

    @Override
    public void dynamicfix$clearReference() {
        dynamicfix$softStacks = null;
    }
}
