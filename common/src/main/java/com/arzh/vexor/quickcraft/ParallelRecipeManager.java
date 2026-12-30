package com.arzh.vexor.quickcraft;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

import javax.annotation.Nullable;

import org.jetbrains.annotations.VisibleForTesting;

import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;

/**
 * RecipeManager that fans large lookups out over the QuickCraft pool.
 * Small recipe types, and types the config pins down, keep the vanilla
 * single-threaded path untouched.
 */
public class ParallelRecipeManager extends RecipeManager {

    private final Map<RecipeType<?>, RecipePartition<?, ?>> partitions = new ConcurrentHashMap<>();

    public ParallelRecipeManager(HolderLookup.Provider registries) {
        super(registries);
    }

    @VisibleForTesting
    public <C extends RecipeInput, T extends Recipe<C>> Optional<RecipeHolder<T>> vanillaGetRecipeFor(
            RecipeType<T> type, C input, Level level) {
        return super.getRecipeFor(type, input, level);
    }

    private <C extends RecipeInput, T extends Recipe<C>> boolean staysSerial(RecipeType<T> type) {
        return byType(type).size() < QuickCraft.PARALLEL_THRESHOLD
            || QuickCraft.serialOnlyTypes.contains(type);
    }

    @Override
    public <C extends RecipeInput, T extends Recipe<C>> Optional<RecipeHolder<T>> getRecipeFor(
            RecipeType<T> type, C input, Level level, @Nullable RecipeHolder<T> lastRecipe) {
        if (staysSerial(type)) {
            return super.getRecipeFor(type, input, level, lastRecipe);
        }
        if (lastRecipe != null && lastRecipe.value().matches(input, level)) {
            return Optional.of(lastRecipe);
        }
        setGuards(input, true);
        try {
            if (QuickCraft.parallelEverything) {
                return LookupPool.callWithDeadline(
                    () -> byType(type).parallelStream()
                        .filter(holder -> holder.value().matches(input, level))
                        .findFirst(),
                    QuickCraft.lookupDeadlineSeconds, TimeUnit.SECONDS, Optional.empty(),
                    () -> RecipePartition.deadlineMessage(type));
            }
            Optional<RecipeHolder<T>> result = partitionFor(type).findFirst(input, level);
            if (QuickCraft.TRACE_MATCHES) {
                QuickCraft.LOGGER.info("Matched recipe: " + result + " for input " + input);
            }
            return result;
        } catch (Exception e) {
            throw new RuntimeException(e);
        } finally {
            setGuards(input, false);
        }
    }

    @Override
    public <C extends RecipeInput, T extends Recipe<C>> List<RecipeHolder<T>> getRecipesFor(
            RecipeType<T> type, C input, Level level) {
        if (staysSerial(type)) {
            return super.getRecipesFor(type, input, level);
        }
        setGuards(input, true);
        try {
            if (QuickCraft.parallelEverything) {
                return LookupPool.callWithDeadline(
                    () -> {
                        List<RecipeHolder<T>> matched = byType(type).parallelStream()
                            .filter(holder -> holder.value().matches(input, level))
                            .collect(ArrayList::new, ArrayList::add, ArrayList::addAll);
                        matched.sort(Comparator.comparing(
                            holder -> holder.value().getResultItem(level.registryAccess()).getDescriptionId()));
                        return matched;
                    },
                    QuickCraft.lookupDeadlineSeconds, TimeUnit.SECONDS, Collections.emptyList(),
                    () -> RecipePartition.deadlineMessage(type));
            }
            return partitionFor(type).findAll(input, level);
        } catch (Exception e) {
            throw new RuntimeException(e);
        } finally {
            setGuards(input, false);
        }
    }

    @SuppressWarnings("unchecked")
    private <C extends RecipeInput, T extends Recipe<C>> RecipePartition<C, T> partitionFor(RecipeType<T> type) {
        return (RecipePartition<C, T>) partitions.computeIfAbsent(type,
            t -> new RecipePartition<>(type, byType(type)));
    }

    private void setGuards(RecipeInput input, boolean guarded) {
        if (!QuickCraft.guardInputStacks) {
            return;
        }
        for (int slot = 0; slot < input.size(); slot++) {
            ItemStack stack = input.getItem(slot);
            if (!stack.isEmpty()) {
                ((StackGuard) (Object) stack).quickcraft$setGuarded(guarded);
            }
        }
    }
}
