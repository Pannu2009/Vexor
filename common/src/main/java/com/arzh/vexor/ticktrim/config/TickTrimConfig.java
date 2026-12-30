package com.arzh.vexor.ticktrim.config;

import com.arzh.vexor.ticktrim.TickTrim;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * TickTrim settings. Field names are the JSON keys in
 * config/immersive_optimization.json and must not change.
 *
 * Rule maps: a value of true means "throttle matching things", false means
 * "always tick at full rate". Keys may be a full id (namespace:path), a
 * #tag, a bare namespace, or "*" as the catch-all.
 */
public final class TickTrimConfig extends JsonSettings {

    private static volatile TickTrimConfig instance = sanitized(loadOrCreate(new TickTrimConfig(), TickTrimConfig.class));
    private static TickTrimConfig sanitized(TickTrimConfig c) { c.sanitize(); return c; }

    /** Bumped whenever block-entity rules change, so tickers re-resolve. */
    public static final AtomicInteger BLOCK_ENTITY_RULE_VERSION = new AtomicInteger();

    public TickTrimConfig() {
        super(TickTrim.CONFIG_NAME);
    }

    public static TickTrimConfig get() {
        return instance; // sanitized once at load, not per hot-path call
    }

    private void sanitize() {
        if (dimensions == null) dimensions = new HashMap<>();
        if (entities == null) entities = new HashMap<>();
        if (blockEntities == null) blockEntities = new HashMap<>();
        maxLevel = Math.max(1, Math.min(100, maxLevel));
        blocksPerLevel = Math.max(1, blocksPerLevel);
        blocksPerLevelBlockEntities = Math.max(1, blocksPerLevelBlockEntities);
        minDecreaseFactor = Math.max(0f, Math.min(1f, minDecreaseFactor));
        dimensions.values().removeIf(v -> v == null);
        entities.values().removeIf(v -> v == null);
        blockEntities.values().removeIf(v -> v == null);
    }

    @Override
    int expectedVersion() {
        return 2;
    }

    public String _documentation = "vexor entity tick settings";

    public volatile boolean enableEntities = false;
    public volatile boolean enableBlockEntities = false;
    public volatile boolean optimizeForceLoadedChunks = false;

    public boolean enableDistanceCulling = true;
    public boolean enableTrackingCulling = true;
    public boolean enableViewportCulling = true;

    public int minDistance = 6;
    public int blocksPerLevel = 64;
    public int blocksPerLevelDistanceCulled = 10;
    public int blocksPerLevelTrackingCulled = 10;
    public int blocksPerLevelViewportCulled = 20;
    public int maxLevel = 20;

    public int blocksPerLevelBlockEntities = 32;

    public int stressedThreshold = 45;
    public float minDecreaseFactor = 0.25f;

    public boolean cullProjectiles = false;

    public Map<String, Boolean> dimensions = new HashMap<>();
    public Map<String, Boolean> entities = new HashMap<>();
    public Map<String, Boolean> blockEntities = new HashMap<>();

    {
        dimensions.put("minecraft:overworld", true);
        dimensions.put("minecraft:the_nether", true);
        dimensions.put("minecraft:the_end", true);

        entities.put("minecraft:player", false);
        entities.put("minecraft:ender_dragon", false);
        entities.put("minecraft:ender_pearl", false);
        entities.put("fromanotherworld:starship", false);
        entities.put("create", false);
        entities.put("valkyrienskies", false);
        entities.put("#minecraft:arrows", false);
        entities.put("*", true);

        blockEntities.put("the_bumblezone:essence_block", false);
        blockEntities.put("the_bumblezone:potion_candle", false);
        blockEntities.put("*", true);
    }

    private final transient Map<EntityType<?>, Boolean> entityExemptCache = new ConcurrentHashMap<>();

    public void reload() {
        instance = sanitized(loadOrCreate(new TickTrimConfig(), TickTrimConfig.class));
        BLOCK_ENTITY_RULE_VERSION.incrementAndGet();
    }

    /** True when this entity type is exempt from throttling. */
    public boolean isExempt(EntityType<?> type) {
        return entityExemptCache.computeIfAbsent(type, this::resolveEntityRule);
    }

    private boolean resolveEntityRule(EntityType<?> type) {
        ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
        if (id == null) {
            return !entities.getOrDefault("*", true);
        }

        Boolean exact = entities.get(id.toString());
        if (exact != null) {
            return !exact;
        }

        // Among matching tag rules the most specific (smallest) tag wins;
        // alphabetical order breaks ties so the result is stable.
        List<TagKey<EntityType<?>>> matching = new ArrayList<>();
        Holder<EntityType<?>> holder = BuiltInRegistries.ENTITY_TYPE.wrapAsHolder(type);
        holder.tags().forEach(tag -> {
            if (entities.containsKey("#" + tag.location())) {
                matching.add(tag);
            }
        });
        if (!matching.isEmpty()) {
            matching.sort(Comparator
                    .comparingInt(this::entityTagSize)
                    .thenComparing(tag -> tag.location().toString()));
            return !entities.get("#" + matching.get(0).location());
        }

        Boolean byNamespace = entities.get(id.getNamespace());
        if (byNamespace != null) {
            return !byNamespace;
        }
        return !entities.getOrDefault("*", true);
    }

    private int entityTagSize(TagKey<EntityType<?>> tag) {
        return BuiltInRegistries.ENTITY_TYPE.getTag(tag)
                .map(set -> set.size())
                .orElse(Integer.MAX_VALUE);
    }

    /** True when this block entity is exempt from throttling. */
    public boolean isExempt(BlockEntity blockEntity) {
        ResourceLocation typeId = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(blockEntity.getType());
        if (typeId != null) {
            Boolean byType = blockEntities.get(typeId.toString());
            if (byType != null) {
                return !byType;
            }
        }

        Block block = blockEntity.getBlockState().getBlock();
        ResourceLocation blockId = BuiltInRegistries.BLOCK.getKey(block);
        if (blockId != null) {
            Boolean byBlock = blockEntities.get(blockId.toString());
            if (byBlock != null) {
                return !byBlock;
            }
        }

        List<String> matchingTags = new ArrayList<>();
        BuiltInRegistries.BLOCK.wrapAsHolder(block).tags().forEach(tag -> {
            String key = "#" + tag.location();
            if (blockEntities.containsKey(key)) {
                matchingTags.add(key);
            }
        });
        if (!matchingTags.isEmpty()) {
            matchingTags.sort(String::compareTo);
            return !blockEntities.get(matchingTags.get(0));
        }

        if (typeId != null) {
            Boolean byNamespace = blockEntities.get(typeId.getNamespace());
            if (byNamespace != null) {
                return !byNamespace;
            }
        }
        return !blockEntities.getOrDefault("*", true);
    }

    /**
     * Applies a rule toggle. Returns true when an entry was added or
     * changed, false when an identical entry was removed instead.
     */
    public synchronized boolean toggleEntityRule(String id, boolean throttle) {
        boolean added = applyToggle(entities, id, throttle);
        entityExemptCache.clear();
        return added;
    }

    public synchronized boolean toggleBlockEntityRule(String id, boolean throttle) {
        boolean added = applyToggle(blockEntities, id, throttle);
        BLOCK_ENTITY_RULE_VERSION.incrementAndGet();
        return added;
    }

    private static boolean applyToggle(Map<String, Boolean> rules, String id, boolean throttle) {
        if (Objects.equals(rules.get(id), throttle)) {
            rules.remove(id);
            return false;
        }
        rules.put(id, throttle);
        return true;
    }
}
