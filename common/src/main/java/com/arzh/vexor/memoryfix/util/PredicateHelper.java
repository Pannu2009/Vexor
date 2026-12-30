package com.arzh.vexor.memoryfix.util;

import net.minecraft.client.renderer.block.model.multipart.Condition;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

public final class PredicateHelper {
    private PredicateHelper() {
    }

    public static List<Predicate<BlockState>> toCanonicalList(
            Iterable<? extends Condition> conditions,
            StateDefinition<Block, BlockState> stateContainer) {
        List<Predicate<BlockState>> predicates = new ArrayList<>();
        for (Condition condition : conditions) {
            predicates.add(condition.getPredicate(stateContainer));
        }
        canonize(predicates);
        return predicates;
    }

    public static <T> void canonize(List<Predicate<T>> input) {
        input.sort(Comparator.comparingInt(Predicate::hashCode));
        if (input instanceof ArrayList<Predicate<T>> arrayList) {
            arrayList.trimToSize();
        }
    }

    public static <T> Predicate<T> and(List<Predicate<T>> list) {
        List<Predicate<T>> snapshot = List.copyOf(list);
        return value -> {
            for (Predicate<T> predicate : snapshot) {
                if (!predicate.test(value)) {
                    return false;
                }
            }
            return true;
        };
    }

    public static <T> Predicate<T> or(List<Predicate<T>> list) {
        List<Predicate<T>> snapshot = List.copyOf(list);
        return value -> {
            for (Predicate<T> predicate : snapshot) {
                if (predicate.test(value)) {
                    return true;
                }
            }
            return false;
        };
    }
}
