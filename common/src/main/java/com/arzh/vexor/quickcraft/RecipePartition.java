package com.arzh.vexor.quickcraft;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import com.google.common.base.Stopwatch;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;

/**
 * One recipe type split in two: recipes known safe to match on worker
 * threads, and everything else, which stays on the calling thread. Vanilla
 * recipe classes with vanilla or NeoForge ingredients are trusted; modded
 * classes are not, unless registered through QuickCraft's allow-list calls.
 */
final class RecipePartition<C extends RecipeInput, T extends Recipe<C>> {

    static final Map<Class<?>, Boolean> RECIPE_SAFETY = Collections.synchronizedMap(new IdentityHashMap<>());
    static final Map<Class<?>, Boolean> INGREDIENT_SAFETY = Collections.synchronizedMap(new IdentityHashMap<>());

    private static final String VANILLA_RECIPE_PACKAGE = "net.minecraft.world.item.crafting.";
    private static final String NEOFORGE_INGREDIENT_PACKAGE = "net.neoforged.neoforge.common.crafting.";

    private final RecipeType<T> type;
    private final List<RecipeHolder<T>> parallelSafe;
    private final List<RecipeHolder<T>> callingThreadOnly;

    RecipePartition(RecipeType<T> type, Collection<RecipeHolder<T>> recipes) {
        this.type = type;
        this.parallelSafe = new ArrayList<>();
        this.callingThreadOnly = new ArrayList<>();
        Stopwatch watch = Stopwatch.createStarted();
        for (RecipeHolder<T> holder : recipes) {
            (canMatchInParallel(holder.value()) ? parallelSafe : callingThreadOnly).add(holder);
        }
        watch.stop();
        QuickCraft.LOGGER.info("Constructed recipe list for {} in {}. {}/{} recipes are parallelized.",
            BuiltInRegistries.RECIPE_TYPE.getKey(type), watch, parallelSafe.size(), recipes.size());
    }

    Optional<RecipeHolder<T>> findFirst(C input, Level level) {
        Optional<RecipeHolder<T>> hit = LookupPool.callWithDeadline(
            () -> parallelSafe.parallelStream()
                .filter(holder -> holder.value().matches(input, level))
                .findFirst(),
            QuickCraft.lookupDeadlineSeconds, TimeUnit.SECONDS, Optional.empty(),
            () -> deadlineMessage(type));
        if (hit.isPresent()) {
            return hit;
        }
        for (RecipeHolder<T> holder : callingThreadOnly) {
            if (holder.value().matches(input, level)) {
                return Optional.of(holder);
            }
        }
        return Optional.empty();
    }

    List<RecipeHolder<T>> findAll(C input, Level level) {
        List<RecipeHolder<T>> results = LookupPool.callWithDeadline(
            () -> parallelSafe.parallelStream()
                .filter(holder -> holder.value().matches(input, level))
                .collect(ArrayList::new, ArrayList::add, ArrayList::addAll),
            QuickCraft.lookupDeadlineSeconds, TimeUnit.SECONDS, Collections.emptyList(),
            () -> deadlineMessage(type));
        // The deadline fallback is an immutable empty list; copy before adding.
        results = new ArrayList<>(results);
        for (RecipeHolder<T> holder : callingThreadOnly) {
            if (holder.value().matches(input, level)) {
                results.add(holder);
            }
        }
        results.sort(Comparator.comparing(
            holder -> holder.value().getResultItem(level.registryAccess()).getDescriptionId()));
        return results;
    }

    private boolean canMatchInParallel(T recipe) {
        boolean recipeTrusted = RECIPE_SAFETY.computeIfAbsent(recipe.getClass(),
            clazz -> clazz.getName().startsWith(VANILLA_RECIPE_PACKAGE));
        if (!recipeTrusted) {
            return false;
        }
        for (Ingredient ingredient : recipe.getIngredients()) {
            if (!ingredientTrusted(ingredient)) {
                return false;
            }
        }
        return true;
    }

    private static boolean ingredientTrusted(Ingredient ingredient) {
        if (!ingredient.isCustom()) {
            return true;
        }
        return INGREDIENT_SAFETY.computeIfAbsent(ingredient.getCustomIngredient().getClass(),
            clazz -> clazz.getName().startsWith(NEOFORGE_INGREDIENT_PACKAGE));
    }

    static String deadlineMessage(RecipeType<?> type) {
        return String.format(
            "Multithreaded recipe lookup took longer than %d seconds - aborting and returning nothing. "
                + "Consider blacklisting this recipe type (%s) in the config.",
            QuickCraft.lookupDeadlineSeconds, BuiltInRegistries.RECIPE_TYPE.getKey(type));
    }
}
