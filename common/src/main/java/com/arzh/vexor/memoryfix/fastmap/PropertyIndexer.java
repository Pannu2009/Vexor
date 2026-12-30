package com.arzh.vexor.memoryfix.fastmap;

import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

public abstract class PropertyIndexer<T extends Comparable<T>> {
    private static final Map<Property<?>, PropertyIndexer<?>> CACHE = new IdentityHashMap<>();

    private final Property<T> property;
    private final List<T> orderedValues;

    protected PropertyIndexer(Property<T> property, List<T> orderedValues) {
        this.property = property;
        this.orderedValues = orderedValues;
    }

    @SuppressWarnings("unchecked")
    public static <T extends Comparable<T>> PropertyIndexer<T> makeIndexer(Property<T> prop) {
        synchronized (CACHE) {
            PropertyIndexer<?> found = CACHE.get(prop);
            if (found == null) {
                found = build(prop);
                CACHE.put(prop, found);
            }
            return (PropertyIndexer<T>) found;
        }
    }

    private static PropertyIndexer<?> build(Property<?> prop) {
        PropertyIndexer<?> candidate = null;
        if (prop instanceof BooleanProperty boolProp) {
            candidate = new BoolIndexer(boolProp);
        } else if (prop instanceof IntegerProperty intProp) {
            candidate = new IntIndexer(intProp);
        } else if (DirectionIndexer.appliesTo(prop)) {
            @SuppressWarnings("unchecked")
            Property<Direction> dirProp = (Property<Direction>) prop;
            candidate = new DirectionIndexer(dirProp);
        } else if (prop instanceof EnumProperty<?> enumProp) {
            candidate = new EnumIndexer<>(enumProp);
        }
        if (candidate == null || !candidate.matchesPossibleValues()) {
            return new GenericIndexer<>(prop);
        }
        return candidate;
    }

    public Property<T> getProperty() {
        return property;
    }

    public int numValues() {
        return orderedValues.size();
    }

    @Nullable
    public final T byIndex(int index) {
        return index >= 0 && index < orderedValues.size() ? orderedValues.get(index) : null;
    }

    public abstract int toIndex(Comparable<?> value);

    protected boolean matchesPossibleValues() {
        int expected = 0;
        for (T value : property.getPossibleValues()) {
            if (toIndex(value) != expected || !value.equals(byIndex(expected))) {
                return false;
            }
            expected++;
        }
        return expected == numValues();
    }

    private static final class BoolIndexer extends PropertyIndexer<Boolean> {
        BoolIndexer(BooleanProperty property) {
            super(property, List.of(Boolean.TRUE, Boolean.FALSE));
        }

        @Override
        public int toIndex(Comparable<?> value) {
            if (value instanceof Boolean b) {
                return b ? 0 : 1;
            }
            return -1;
        }
    }

    private static final class IntIndexer extends PropertyIndexer<Integer> {
        private final int lowest;

        IntIndexer(IntegerProperty property) {
            super(property, List.copyOf(property.getPossibleValues()));
            int min = Integer.MAX_VALUE;
            for (Integer v : property.getPossibleValues()) {
                min = Math.min(min, v);
            }
            this.lowest = min == Integer.MAX_VALUE ? 0 : min;
        }

        @Override
        public int toIndex(Comparable<?> value) {
            return value instanceof Integer i ? i - lowest : -1;
        }
    }

    private static final class EnumIndexer<E extends Enum<E> & StringRepresentable> extends PropertyIndexer<E> {
        private final int firstOrdinal;

        EnumIndexer(EnumProperty<E> property) {
            super(property, List.copyOf(property.getPossibleValues()));
            int min = Integer.MAX_VALUE;
            for (E v : property.getPossibleValues()) {
                min = Math.min(min, v.ordinal());
            }
            this.firstOrdinal = min == Integer.MAX_VALUE ? 0 : min;
        }

        @Override
        public int toIndex(Comparable<?> value) {
            return value instanceof Enum<?> e ? e.ordinal() - firstOrdinal : -1;
        }
    }

    private static final class DirectionIndexer extends PropertyIndexer<Direction> {
        private static final List<Direction> ORDER = List.of(
                Direction.NORTH, Direction.EAST, Direction.SOUTH,
                Direction.WEST, Direction.UP, Direction.DOWN);

        DirectionIndexer(Property<Direction> property) {
            super(property, ORDER);
            if (!matchesPossibleValues()) {
                throw new IllegalStateException("Direction order does not match property " + property);
            }
        }

        static boolean appliesTo(Property<?> prop) {
            return new ArrayList<>(prop.getPossibleValues()).equals(ORDER);
        }

        @Override
        public int toIndex(Comparable<?> value) {
            return value instanceof Direction d ? ORDER.indexOf(d) : -1;
        }
    }

    private static final class GenericIndexer<T extends Comparable<T>> extends PropertyIndexer<T> {
        private final Map<Comparable<?>, Integer> positions = new IdentityHashMap<>();
        private final Map<Comparable<?>, Integer> positionsByEquals = new java.util.HashMap<>();

        GenericIndexer(Property<T> property) {
            super(property, List.copyOf(property.getPossibleValues()));
            List<T> values = List.copyOf(property.getPossibleValues());
            for (int i = 0; i < values.size(); i++) {
                positions.put(values.get(i), i);
                positionsByEquals.put(values.get(i), i);
            }
        }

        @Override
        public int toIndex(Comparable<?> value) {
            Integer byIdentity = positions.get(value);
            if (byIdentity != null) {
                return byIdentity;
            }
            Integer byEquals = positionsByEquals.get(value);
            return byEquals != null ? byEquals : -1;
        }
    }
}
