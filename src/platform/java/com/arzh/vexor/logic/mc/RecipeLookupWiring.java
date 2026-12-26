package com.arzh.vexor.logic.mc;

import com.arzh.vexor.logic.RecipeCacheService;
import com.arzh.vexor.logic.RecipeIndex;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.TagsUpdatedEvent;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Platform adapter: recipe lookup cache over vanilla's recipe manager,
 * invalidated on datapack reload. Common (both sides) code — register from
 * a common entrypoint, NOT from the Dist.CLIENT renderer entry.
 *
 * <p><b>What this does not do:</b> NeoForge exposes no event that wraps
 * vanilla recipe lookups, so crafting menus / furnaces calling the recipe
 * manager directly are NOT intercepted by this class. Only callers that go
 * through {@link #lookup} benefit. Intercepting vanilla callers would need
 * a mixin on the recipe manager — a separate owner decision, not done here.
 *
 * <p><b>Soundness restrictions</b> (why default-on is defensible):
 * <ul>
 *   <li>Only allowlisted vanilla recipe types (crafting, cooking,
 *       stonecutting). Smithing excluded: template/trim semantics ride on
 *       components.</li>
 *   <li>Only stacks with an empty component patch are signed. A stack
 *       carrying components (enchantments, custom data, …) bypasses to
 *       direct, because item id + count would not represent it exactly.</li>
 *   <li>Signature = recipe type id + grid width/height + per-slot item id
 *       and count, order-sensitive, empty slots explicit. Count is kept
 *       even though vanilla matching ignores it: a modded recipe of an
 *       allowlisted type may check counts, and correctness beats hit rate.</li>
 *   <li>Residual risk, stated plainly: a modded recipe of an allowlisted
 *       type whose match depends on level state (time, dimension, …)
 *       would be cached as if it did not. The gate
 *       ({@link #setEnabled}) is the escape hatch; no vanilla recipe of
 *       these types behaves that way.</li>
 * </ul>
 *
 * <p><b>Invalidation:</b> a reload listener invalidates both before the
 * preparation barrier and after it (listener ordering against the recipe
 * manager's own reload is not guaranteed; a generation bump is cheap, and
 * the double bump closes the window where a lookup mid-reload could cache
 * a pre-reload answer under the post-reload generation). Tag updates also
 * invalidate: ingredients match through tags, so a tag change can change
 * results without any recipe file changing.
 *
 * <p>Compile status: UNVERIFIED — no Minecraft/NeoForge jars in this tree.
 * Every platform API touchpoint is marked VERIFY in lanes/lane11/REPORT.md.
 * Own code; no FastSuite/Majium code, names, or constants consulted.
 */
public final class RecipeLookupWiring {

    private static final Logger LOGGER = LoggerFactory.getLogger("VEXOR/recipe-cache");

    /** Bounded: signatures are small; 4096 entries is a few hundred KB worst case. */
    private static final int CAPACITY = 4096;

    private static final Set<RecipeType<?>> ALLOWED_TYPES = Set.of(
            RecipeType.CRAFTING,
            RecipeType.SMELTING,
            RecipeType.BLASTING,
            RecipeType.SMOKING,
            RecipeType.CAMPFIRE_COOKING,
            RecipeType.STONECUTTING);

    private static final RecipeCacheService<RecipeHolder<?>> SERVICE =
            new RecipeCacheService<>(CAPACITY, true);

    private static boolean registered;

    private RecipeLookupWiring() {}

    /**
     * Register reload/tag invalidation on the game event bus. Call once
     * from common mod construction. Fail-open: a registration failure logs
     * and leaves lookups working direct-only via the gate being forced off,
     * because a cache that cannot hear reloads must not serve stale data.
     */
    public static synchronized void register() {
        if (registered) return;
        try {
            NeoForge.EVENT_BUS.addListener(RecipeLookupWiring::onAddReloadListener);
            NeoForge.EVENT_BUS.addListener(RecipeLookupWiring::onTagsUpdated);
            registered = true;
            LOGGER.info("VEXOR recipe cache registered (capacity {}, gate {})",
                    CAPACITY, SERVICE.isEnabled() ? "on" : "off");
        } catch (Throwable t) {
            SERVICE.setEnabled(false);
            LOGGER.warn("VEXOR recipe cache registration failed; gate forced off "
                    + "(direct lookups only)", t);
        }
    }

    public static void setEnabled(boolean enabled) { SERVICE.setEnabled(enabled); }
    public static boolean isEnabled() { return SERVICE.isEnabled(); }
    public static RecipeCacheService.Snapshot snapshot() { return SERVICE.snapshot(); }

    /** Manual invalidation, e.g. from a config reload or debug command. */
    public static void invalidateNow() {
        SERVICE.invalidate(RecipeCacheService.Invalidation.MANUAL);
    }

    /**
     * Cached equivalent of asking the level's recipe manager for a recipe.
     * Any VEXOR-side failure degrades to that direct call; a failure inside
     * the direct call propagates exactly as vanilla's would.
     */
    @SuppressWarnings("unchecked")
    public static <I extends RecipeInput, T extends Recipe<I>>
    Optional<RecipeHolder<T>> lookup(RecipeType<T> type, I input, Level level) {
        if (type == null || input == null || level == null) {
            // Let vanilla produce its own error/behaviour for bad args.
            return level.getRecipeManager().getRecipeFor(type, input, level);
        }
        if (!ALLOWED_TYPES.contains(type)) {
            return (Optional<RecipeHolder<T>>) (Optional<?>) SERVICE.lookup(
                    null, RecipeCacheService.Bypass.TYPE_NOT_ALLOWED,
                    direct(type, input, level));
        }
        return (Optional<RecipeHolder<T>>) (Optional<?>) SERVICE.lookupSigning(
                () -> signature(type, input),
                RecipeCacheService.Bypass.UNSIGNABLE_INPUT,
                direct(type, input, level));
    }

    private static <I extends RecipeInput, T extends Recipe<I>>
    Supplier<Optional<RecipeHolder<?>>> direct(RecipeType<T> type, I input, Level level) {
        return () -> level.getRecipeManager().getRecipeFor(type, input, level)
                .map(holder -> (RecipeHolder<?>) holder);
    }

    /**
     * Exact signature, or null if any stack cannot be represented exactly
     * (component patch present, or unregistered item/type).
     */
    private static RecipeIndex.RecipeSignature signature(RecipeType<?> type, RecipeInput input) {
        int typeId = BuiltInRegistries.RECIPE_TYPE.getId(type);
        if (typeId < 0) return null;
        int width = (input instanceof CraftingInput crafting) ? crafting.width() : input.size();
        int height = (input instanceof CraftingInput crafting) ? crafting.height() : 1;
        int slots = input.size();
        int[] ids = new int[slots + 3];
        int[] counts = new int[slots + 3];
        ids[0] = typeId;
        ids[1] = width;
        ids[2] = height;
        for (int i = 0; i < slots; i++) {
            ItemStack stack = input.getItem(i);
            if (stack == null || stack.isEmpty()) {
                ids[i + 3] = -1;
                counts[i + 3] = 0;
                continue;
            }
            if (!stack.getComponentsPatch().isEmpty()) return null;
            int itemId = BuiltInRegistries.ITEM.getId(stack.getItem());
            if (itemId < 0) return null;
            ids[i + 3] = itemId;
            counts[i + 3] = stack.getCount();
        }
        return new RecipeIndex.RecipeSignature(ids, counts);
    }

    private static void onAddReloadListener(AddReloadListenerEvent event) {
        // Fired for every datapack (re)load, including initial server load;
        // listeners are collected fresh each time, so add ours each time.
        event.addListener((PreparableReloadListener) (barrier, resources,
                prepProfiler, applyProfiler, backgroundExecutor, gameExecutor) -> {
            SERVICE.invalidate(RecipeCacheService.Invalidation.DATAPACK_RELOAD);
            return barrier.wait(null).thenRunAsync(
                    () -> SERVICE.invalidate(RecipeCacheService.Invalidation.DATAPACK_RELOAD),
                    gameExecutor);
        });
    }

    private static void onTagsUpdated(TagsUpdatedEvent event) {
        SERVICE.invalidate(RecipeCacheService.Invalidation.TAGS_UPDATED);
    }

    /** Client recipe-sync invalidation; call only from client-side code. */
    public static void onClientRecipesSynced() {
        SERVICE.invalidate(RecipeCacheService.Invalidation.RECIPES_SYNCED);
    }
}
