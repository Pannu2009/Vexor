package com.arzh.vexor.quickcraft;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/**
 * QuickCraft: parallel recipe lookup for large recipe sets.
 * Original Vexor code. Behaviour: recipe types with at least
 * {@link #PARALLEL_THRESHOLD} recipes are matched on a small worker pool
 * unless the config pins them to the calling thread.
 */
public final class QuickCraft {

    public static final Logger LOGGER = LogManager.getLogger("vexor");
    public static final boolean DEBUG = false;
    public static final int PARALLEL_THRESHOLD = 100;
    public static final boolean TRACE_MATCHES = "on".equalsIgnoreCase(System.getenv("VEXOR_DEBUG_MATCHING"));

    /** Seconds a parallel lookup may run before it is abandoned. */
    public static int lookupDeadlineSeconds = 25;
    /** Recipe types that must never leave the calling thread. */
    public static final Set<RecipeType<?>> serialOnlyTypes = new HashSet<>();
    /** When true, input stacks throw if anything mutates them mid-match. */
    public static boolean guardInputStacks = false;
    /** When true, every recipe is matched in parallel, safe or not. */
    public static boolean parallelEverything = false;

    private static final ModConfigSpec SPEC;
    private static final ModConfigSpec.ConfigValue<List<? extends String>> CFG_SERIAL_TYPES;
    private static final ModConfigSpec.IntValue CFG_DEADLINE;
    private static final ModConfigSpec.BooleanValue CFG_GUARD;
    private static final ModConfigSpec.BooleanValue CFG_PARALLEL_ALL;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        CFG_SERIAL_TYPES = builder.defineList("singleThreadedRecipeTypes", List.of(), () -> "", o -> o instanceof String);
        CFG_DEADLINE = builder.defineInRange("maxRecipeLookupTime", 25, 1, 300);
        CFG_GUARD = builder.define("lockInputStacks", false);
        CFG_PARALLEL_ALL = builder.define("unsafeMode", false);
        SPEC = builder.build();
    }

    private static final QuickCraft INSTANCE = new QuickCraft();

    private QuickCraft() {
    }

    /** Called from the Vexor mod constructor. */
    public static void init(IEventBus bus, ModContainer container) {
        container.registerConfig(ModConfig.Type.COMMON, SPEC, "vexor-recipes.toml");
        LookupPool.start(INSTANCE);
        bus.register(INSTANCE);
        if (DEBUG) {
            NeoForge.EVENT_BUS.addListener(INSTANCE::runBenchmarks);
        }
    }

    @SubscribeEvent
    public void onCommonSetup(FMLCommonSetupEvent event) {
        for (String name : CFG_SERIAL_TYPES.get()) {
            try {
                serialOnlyTypes.add(BuiltInRegistries.RECIPE_TYPE.get(ResourceLocation.parse(name)));
            } catch (Exception e) {
                LOGGER.error("Invalid single threaded recipe type name {} will be ignored.", name);
            }
        }
        lookupDeadlineSeconds = CFG_DEADLINE.get();
        guardInputStacks = CFG_GUARD.get();
        parallelEverything = CFG_PARALLEL_ALL.get();
    }

    /** Marks a recipe class as safe to match off-thread. */
    public static void allowParallelRecipeClass(Class<?> clazz) {
        RecipePartition.RECIPE_SAFETY.put(clazz, true);
    }

    /** Marks a custom ingredient class as safe to test off-thread. */
    public static void allowParallelIngredientClass(Class<?> clazz) {
        RecipePartition.INGREDIENT_SAFETY.put(clazz, true);
    }

    // ---- debug benchmark harness (only wired up when DEBUG is true) ----

    private static final class BenchMenu extends AbstractContainerMenu {
        BenchMenu() {
            super(null, -1);
        }

        @Override
        public ItemStack quickMoveStack(Player player, int index) {
            return ItemStack.EMPTY;
        }

        @Override
        public boolean stillValid(Player player) {
            return true;
        }
    }

    private record BenchCase(String label, int size, ItemStack... slots) {
        CraftingInput input() {
            CraftingContainer grid = new TransientCraftingContainer(new BenchMenu(), size, size);
            for (int i = 0; i < slots.length; i++) {
                if (slots[i] != null) {
                    grid.setItem(i, slots[i]);
                }
            }
            return grid.asCraftInput();
        }
    }

    @SuppressWarnings({ "rawtypes", "unchecked" })
    public void runBenchmarks(ServerStartedEvent event) {
        LOGGER.info("vexor Debug Recipe Counts:");
        for (RecipeType type : BuiltInRegistries.RECIPE_TYPE) {
            LOGGER.info("{}: {}", BuiltInRegistries.RECIPE_TYPE.getKey(type),
                event.getServer().getRecipeManager().getAllRecipesFor(type).size());
        }

        LOGGER.info("Initiating vexor Tests...");
        ParallelRecipeManager manager = (ParallelRecipeManager) event.getServer().getRecipeManager();
        Level world = event.getServer().getLevel(Level.OVERWORLD);

        List<BenchCase> cases = List.of(
            new BenchCase("acacia planks", 2, new ItemStack(Items.ACACIA_LOG)),
            new BenchCase("sticks", 2, new ItemStack(Items.BIRCH_PLANKS), null, new ItemStack(Items.BIRCH_PLANKS)),
            new BenchCase("crafting table", 2,
                new ItemStack(Items.OAK_PLANKS), new ItemStack(Items.OAK_PLANKS),
                new ItemStack(Items.OAK_PLANKS), new ItemStack(Items.OAK_PLANKS)),
            new BenchCase("black shulker box", 2,
                new ItemStack(Items.SHULKER_BOX), null, null, new ItemStack(Items.BLACK_DYE)),
            new BenchCase("failed match", 3,
                new ItemStack(Items.STICK), new ItemStack(Items.STICKY_PISTON), new ItemStack(Items.ACACIA_FENCE),
                new ItemStack(Items.ACACIA_LEAVES), new ItemStack(Items.APPLE), new ItemStack(Items.BEEHIVE),
                new ItemStack(Items.BEE_NEST), new ItemStack(Items.BLACK_DYE), new ItemStack(Items.SHULKER_BOX)));

        for (BenchCase bench : cases) {
            CraftingInput input = bench.input();
            timeLookups(manager, world, input, bench.label(), true);
            timeLookups(manager, world, input, bench.label(), false);
        }
    }

    private void timeLookups(ParallelRecipeManager manager, Level level, CraftingInput input, String label, boolean parallel) {
        int iterations = 10000;
        long totalNanos = 0;
        for (int i = 0; i < iterations; i++) {
            long start = System.nanoTime();
            if (parallel) {
                manager.getRecipeFor(RecipeType.CRAFTING, input, level);
            } else {
                manager.vanillaGetRecipeFor(RecipeType.CRAFTING, input, level);
            }
            totalNanos += System.nanoTime() - start;
        }
        LOGGER.info("[{} Test] - Took an average of {} ns to find the recipe for {}",
            parallel ? "Multithreaded" : "Singlethreaded", totalNanos / (float) iterations, label);
    }
}
