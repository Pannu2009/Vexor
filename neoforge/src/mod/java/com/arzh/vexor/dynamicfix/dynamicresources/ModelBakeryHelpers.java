package com.arzh.vexor.dynamicfix.dynamicresources;

import com.google.common.collect.ImmutableList;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.Property;

/** Shared limits and variant parsing for on-demand model baking. */
public class ModelBakeryHelpers {
    public static final int MAX_BAKED_MODEL_COUNT = 10000;
    public static final int MAX_UNBAKED_MODEL_COUNT = 10000;
    public static final int MAX_MODEL_LIFETIME_SECS = 300;

    /** Texture folders some mods use that must be stitched even though nothing references them eagerly. */
    public static String[] getExtraTextureFolders() {
        return new String[] {
                "attachment",
                "bettergrass",
                "block",
                "blocks",
                "cape",
                "entity/bed",
                "entity/chest",
                "item",
                "items",
                "model",
                "models",
                "part",
                "pipe",
                "ropebridge",
                "runes",
                "solid_block",
                "spell_effect",
                "spell_projectile"
        };
    }

    @SuppressWarnings("unchecked")
    private static <T extends Comparable<T>> BlockState withValue(
            BlockState state, Property<T> property, Object value) {
        return state.setValue(property, (T) value);
    }

    /**
     * Every state matching a model location's variant string. Properties the
     * variant does not mention are expanded over all their values; the
     * inventory variant matches no block states at all.
     */
    public static ImmutableList<BlockState> getBlockStatesForMRL(
            StateDefinition<Block, BlockState> stateDefinition, ModelResourceLocation location) {
        String variant = location.getVariant();
        if ("inventory".equals(variant)) {
            return ImmutableList.of();
        }
        Set<Property<?>> pinned = new HashSet<>();
        BlockState base = stateDefinition.any();
        for (String assignment : variant.split(",", -1)) {
            int equals = assignment.indexOf('=');
            String propertyName = equals < 0 ? assignment : assignment.substring(0, equals);
            Property<?> property = stateDefinition.getProperty(propertyName);
            if (property != null && equals >= 0) {
                String valueName = assignment.substring(equals + 1);
                Object value = property.getValue(valueName).orElse(null);
                if (value == null) {
                    throw new RuntimeException("Unknown value: '" + valueName
                            + "' for blockstate property: '" + propertyName + "' "
                            + property.getPossibleValues());
                }
                base = withValue(base, property, value);
                pinned.add(property);
            } else if (!propertyName.isEmpty()) {
                throw new RuntimeException("Unknown blockstate property: '" + propertyName + "'");
            }
        }
        List<Property<?>> unpinned = new ArrayList<>();
        for (Property<?> property : stateDefinition.getProperties()) {
            if (!pinned.contains(property)) {
                unpinned.add(property);
            }
        }
        if (unpinned.isEmpty()) {
            return ImmutableList.of(base);
        }
        // Grow the result one property at a time: each round replaces every
        // state with one copy per value of the next unpinned property.
        List<BlockState> states = new ArrayList<>();
        states.add(base);
        for (Property<?> property : unpinned) {
            List<BlockState> expanded = new ArrayList<>(states.size() * property.getPossibleValues().size());
            for (BlockState state : states) {
                for (Comparable<?> value : property.getPossibleValues()) {
                    expanded.add(withValue(state, property, value));
                }
            }
            states = expanded;
        }
        return ImmutableList.copyOf(states);
    }
}
