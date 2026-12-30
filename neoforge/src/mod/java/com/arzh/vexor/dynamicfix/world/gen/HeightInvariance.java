package com.arzh.vexor.dynamicfix.world.gen;

import net.minecraft.util.CubicSpline;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Decides whether a density function can produce different values at
 * different heights. Functions proven height-independent can be cached per
 * column instead of per block.
 */
public final class HeightInvariance {

    private HeightInvariance() {
    }

    public static boolean ignoresY(DensityFunction function) {
        return evaluate(function, new IdentityHashMap<>());
    }

    private static boolean evaluate(DensityFunction function, Map<Object, Boolean> verdicts) {
        Boolean known = verdicts.get(function);
        if (known != null) {
            return known;
        }
        // Provisional verdict: a cycle back to this node counts as
        // height-dependent, since such a graph cannot be evaluated anyway.
        verdicts.put(function, false);
        boolean verdict = evaluateNode(function, verdicts);
        verdicts.put(function, verdict);
        return verdict;
    }

    private static boolean evaluateNode(DensityFunction function, Map<Object, Boolean> verdicts) {
        if (function instanceof DensityFunctions.HolderHolder holder) {
            return evaluate(holder.function().value(), verdicts);
        }
        if (function instanceof DensityFunctions.MarkerOrMarked marker) {
            return switch (marker.type()) {
                case FlatCache, Cache2D, CacheOnce -> evaluate(marker.wrapped(), verdicts);
                default -> false;
            };
        }
        // ShiftA and ShiftB sample their noise at y = 0.
        if (function instanceof DensityFunctions.Constant
                || function instanceof DensityFunctions.ShiftA
                || function instanceof DensityFunctions.ShiftB) {
            return true;
        }
        if (function instanceof DensityFunctions.Noise noise) {
            return noise.yScale() == 0.0D;
        }
        if (function instanceof DensityFunctions.ShiftedNoise noise) {
            return noise.yScale() == 0.0D
                    && evaluate(noise.shiftX(), verdicts)
                    && evaluate(noise.shiftY(), verdicts)
                    && evaluate(noise.shiftZ(), verdicts);
        }
        if (function instanceof DensityFunctions.Ap2 pair) {
            return evaluate(pair.argument1(), verdicts) && evaluate(pair.argument2(), verdicts);
        }
        if (function instanceof DensityFunctions.MulOrAdd scaled) {
            return evaluate(scaled.input(), verdicts);
        }
        if (function instanceof DensityFunctions.Mapped mapped) {
            return evaluate(mapped.input(), verdicts);
        }
        if (function instanceof DensityFunctions.Clamp clamped) {
            return evaluate(clamped.input(), verdicts);
        }
        if (function instanceof DensityFunctions.RangeChoice choice) {
            return evaluate(choice.input(), verdicts)
                    && evaluate(choice.whenInRange(), verdicts)
                    && evaluate(choice.whenOutOfRange(), verdicts);
        }
        if (function instanceof DensityFunctions.Spline spline) {
            return evaluateSpline(spline.spline(), verdicts);
        }
        return false;
    }

    private static boolean evaluateSpline(
            CubicSpline<DensityFunctions.Spline.Point, DensityFunctions.Spline.Coordinate> spline,
            Map<Object, Boolean> verdicts) {
        if (spline instanceof CubicSpline.Constant) {
            return true;
        }
        if (!(spline instanceof CubicSpline.Multipoint<DensityFunctions.Spline.Point,
                DensityFunctions.Spline.Coordinate> multipoint)) {
            return false;
        }
        if (!evaluate(multipoint.coordinate().function().value(), verdicts)) {
            return false;
        }
        for (var value : multipoint.values()) {
            if (!evaluateSpline(value, verdicts)) {
                return false;
            }
        }
        return true;
    }
}
