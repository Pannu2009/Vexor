package com.arzh.vexor.dynamicfix.neoforge.dynresources;

import com.google.common.collect.ImmutableList;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.Property;

/**
 * Enumerates every model location a block can be referenced by: the cross
 * product of its property values, formatted the same way the block model
 * shaper formats a state. Property option strings are cached across blocks.
 */
public class ModelLocationBuilder {
    private final Map<Property<?>, PropertyOptions> optionsByProperty =
            new Object2ObjectOpenHashMap<>();

    private final StringBuilder variantBuffer = new StringBuilder();

    private record PropertyOptions(ImmutableList<String> pairs, int longestPair) {
    }

    public void generateForBlock(Set<ModelResourceLocation> destination, Block block,
            ResourceLocation baseLocation) {
        // Property order comes from the default state's value map, matching
        // how the shaper serialises a state. (StateDefinition order can
        // differ when another mod swaps the backing map implementation.)
        var properties = block.defaultBlockState().getValues().keySet();
        List<ImmutableList<String>> choicesPerProperty = new ArrayList<>(properties.size());
        int bufferSize = Math.max(0, properties.size() - 1); // separating commas
        for (Property<?> property : properties) {
            PropertyOptions options =
                    optionsByProperty.computeIfAbsent(property, ModelLocationBuilder::optionsFor);
            choicesPerProperty.add(options.pairs());
            bufferSize += options.longestPair();
        }
        variantBuffer.ensureCapacity(bufferSize);
        emitCombinations(destination, baseLocation, choicesPerProperty);
    }

    /** Odometer over the per-property choices; the last property cycles fastest. */
    private void emitCombinations(Set<ModelResourceLocation> destination,
            ResourceLocation baseLocation, List<ImmutableList<String>> choicesPerProperty) {
        int propertyCount = choicesPerProperty.size();
        for (ImmutableList<String> choices : choicesPerProperty) {
            if (choices.isEmpty()) {
                return;
            }
        }
        int[] selected = new int[propertyCount];
        while (true) {
            variantBuffer.setLength(0);
            for (int i = 0; i < propertyCount; i++) {
                if (i > 0) {
                    variantBuffer.append(',');
                }
                variantBuffer.append(choicesPerProperty.get(i).get(selected[i]));
            }
            destination.add(new ModelResourceLocation(baseLocation, variantBuffer.toString()));
            int digit = propertyCount - 1;
            while (digit >= 0 && ++selected[digit] == choicesPerProperty.get(digit).size()) {
                selected[digit] = 0;
                digit--;
            }
            if (digit < 0) {
                return;
            }
        }
    }

    private static PropertyOptions optionsFor(Property<?> property) {
        ImmutableList.Builder<String> pairs =
                ImmutableList.builderWithExpectedSize(property.getPossibleValues().size());
        int longest = 0;
        for (Comparable<?> value : property.getPossibleValues()) {
            String pair = property.getName() + "=" + valueName(property, value);
            pairs.add(pair.toLowerCase(Locale.ROOT));
            longest = Math.max(longest, pair.length());
        }
        return new PropertyOptions(pairs.build(), longest);
    }

    @SuppressWarnings("unchecked")
    private static <T extends Comparable<T>> String valueName(
            Property<T> property, Comparable<?> value) {
        return property.getName((T) value);
    }
}
