package com.arzh.vexor.memoryfix.impl;

import com.arzh.vexor.chroniccache.WeakCanonicalMap;
import com.arzh.vexor.memoryfix.util.PredicateHelper;
import com.google.common.base.Splitter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.Property;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

public final class KeyValueConditionImpl {
    // Bounded weak tables: a shared predicate lives only while a model
    // holds it, instead of being pinned by a static map until reload.
    private static final WeakCanonicalMap<LeafKey, Predicate<BlockState>> LEAF_PREDICATES =
            new WeakCanonicalMap<>(16_384);
    private static final WeakCanonicalMap<Predicate<BlockState>, Predicate<BlockState>> NEGATED =
            new WeakCanonicalMap<>(16_384);

    private KeyValueConditionImpl() {
    }

    public static Predicate<BlockState> getPredicate(
            StateDefinition<Block, BlockState> stateContainer,
            String key, String value, Splitter splitter) {
        Property<?> property = stateContainer.getProperty(key);
        if (property == null) {
            throw new RuntimeException(String.format(
                    "Unknown property '%s' on '%s'", key, stateContainer.getOwner()));
        }
        boolean invert = value.startsWith("!");
        String plainValue = invert ? value.substring(1) : value;
        List<String> alternatives = splitter.splitToList(plainValue);
        if (alternatives.isEmpty()) {
            throw new RuntimeException(String.format(
                    "Empty value '%s' for property '%s' on '%s'",
                    value, key, stateContainer.getOwner()));
        }
        Predicate<BlockState> matched;
        if (alternatives.size() == 1) {
            matched = leafPredicate(stateContainer, property, plainValue, key, value);
        } else {
            List<Predicate<BlockState>> parts = new ArrayList<>(alternatives.size());
            for (String alternative : alternatives) {
                parts.add(leafPredicate(stateContainer, property, alternative, key, value));
            }
            PredicateHelper.canonize(parts);
            matched = Deduplicator.or(parts);
        }
        // Share one negated wrapper per shared predicate instead of
        // allocating a fresh one on every inverted condition.
        return invert ? NEGATED.canonicalize(matched, matched::negate) : matched;
    }

    private static <T extends Comparable<T>> Predicate<BlockState> leafPredicate(
            StateDefinition<Block, BlockState> container,
            Property<T> property, String subValue, String key, String value) {
        Optional<T> parsed = property.getValue(subValue);
        if (parsed.isEmpty()) {
            throw new RuntimeException(String.format(
                    "Unknown value '%s' for property '%s' on '%s' in '%s'",
                    subValue, key, container.getOwner(), value));
        }
        LeafKey leafKey = new LeafKey(property, parsed.get());
        // The lambda captures leafKey itself, so the weak entry lives
        // exactly as long as some model holds the shared predicate.
        return LEAF_PREDICATES.canonicalize(leafKey,
                () -> state -> leafKey.value().equals(state.getValue(leafKey.property())));
    }

    private record LeafKey(Property<?> property, Comparable<?> value) {
        @Override
        public boolean equals(Object other) {
            return other instanceof LeafKey that
                    && this.property == that.property
                    && this.value.equals(that.value);
        }

        @Override
        public int hashCode() {
            return 31 * System.identityHashCode(property) + value.hashCode();
        }
    }
}
