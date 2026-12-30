package com.arzh.vexor.dynamicfix.common.mixin.perf.lazy_search_tree_registry;

import com.arzh.vexor.dynamicfix.DynamicFix;
import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import com.google.common.base.Stopwatch;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.gui.screens.recipebook.RecipeCollection;
import net.minecraft.client.multiplayer.SessionSearchTrees;
import net.minecraft.client.searchtree.SearchTree;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/**
 * The recipe-book search tree is only built when the recipe book is first
 * opened. Until then the async build is replaced with an empty tree and the
 * real supplier is parked here.
 */
@Mixin(SessionSearchTrees.class)
@ClientOnlyMixin
public class SessionSearchTreesMixin {
    @Shadow
    private CompletableFuture<SearchTree<RecipeCollection>> recipeSearch;

    @Unique
    private Supplier<SearchTree<RecipeCollection>> dynamicfix$parkedBuild;

    @ModifyArg(method = {"method_60367", "lambda$updateRecipes$8"},
            at = @At(value = "INVOKE",
                    target = "Ljava/util/concurrent/CompletableFuture;supplyAsync(Ljava/util/function/Supplier;Ljava/util/concurrent/Executor;)Ljava/util/concurrent/CompletableFuture;"))
    private Supplier<SearchTree<RecipeCollection>> dynamicfix$parkBuild(
            Supplier<SearchTree<RecipeCollection>> supplier) {
        dynamicfix$parkedBuild = supplier;
        return SearchTree::empty;
    }

    @WrapMethod(method = "recipes")
    private SearchTree<RecipeCollection> dynamicfix$buildOnFirstUse(
            Operation<SearchTree<RecipeCollection>> original) {
        synchronized (this) {
            Supplier<SearchTree<RecipeCollection>> parked = dynamicfix$parkedBuild;
            if (parked != null) {
                Stopwatch watch = Stopwatch.createStarted();
                recipeSearch = CompletableFuture.completedFuture(parked.get());
                watch.stop();
                DynamicFix.LOGGER.info("Building recipe book search tree took {}", watch);
                dynamicfix$parkedBuild = null;
            }
            return original.call();
        }
    }
}
