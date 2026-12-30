package com.arzh.vexor.memoryfix.impl;

import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.Direction;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

public final class ModelSidesImpl {
    private static final Map<Direction, List<BakedQuad>> SHARED_EMPTY = emptySides();

    private ModelSidesImpl() {
    }

    private static Map<Direction, List<BakedQuad>> emptySides() {
        Map<Direction, List<BakedQuad>> result = new EnumMap<>(Direction.class);
        for (Direction side : Direction.values()) {
            result.put(side, List.of());
        }
        return result;
    }

    public static List<BakedQuad> minimizeUnculled(List<BakedQuad> quads) {
        return quads.isEmpty() ? List.of() : List.copyOf(quads);
    }

    public static Map<Direction, List<BakedQuad>> minimizeCulled(
            Map<Direction, List<BakedQuad>> quadsBySide) {
        if (quadsBySide.isEmpty()) {
            return quadsBySide;
        }
        boolean anyQuads = false;
        for (Direction side : Direction.values()) {
            List<BakedQuad> sideQuads = quadsBySide.get(side);
            List<BakedQuad> minimized = sideQuads == null || sideQuads.isEmpty()
                    ? List.of() : List.copyOf(sideQuads);
            quadsBySide.put(side, minimized);
            anyQuads |= !minimized.isEmpty();
        }
        return anyQuads ? quadsBySide : SHARED_EMPTY;
    }
}
