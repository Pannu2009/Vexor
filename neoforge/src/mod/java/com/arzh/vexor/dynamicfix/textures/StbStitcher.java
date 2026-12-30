package com.arzh.vexor.dynamicfix.textures;

import com.arzh.vexor.dynamicfix.DynamicFix;
import com.google.common.collect.ImmutableList;
import com.mojang.datafixers.util.Pair;
import net.minecraft.client.renderer.texture.Stitcher;
import net.minecraft.client.renderer.texture.StitcherException;
import net.minecraft.util.Mth;
import org.lwjgl.stb.STBRPContext;
import org.lwjgl.stb.STBRPNode;
import org.lwjgl.stb.STBRPRect;
import org.lwjgl.stb.STBRectPack;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * Atlas packing on top of stb_rect_pack. LWJGL builds differ in whether rect
 * coordinates are short or int, so the accessors are probed once at class
 * load and invoked through whichever shape exists.
 */
public class StbStitcher {
    private static final MethodHandle RECT_SET_SHORT;
    private static final MethodHandle RECT_SET_INT;
    private static final MethodHandle RECT_X_SHORT;
    private static final MethodHandle RECT_X_INT;
    private static final MethodHandle RECT_Y_SHORT;
    private static final MethodHandle RECT_Y_INT;

    static {
        MethodHandle[] setters = probeOverloads("set",
                MethodType.methodType(STBRPRect.class, int.class, int.class, int.class, int.class, int.class, boolean.class),
                MethodType.methodType(STBRPRect.class, int.class, short.class, short.class, short.class, short.class, boolean.class));
        RECT_SET_INT = setters[0];
        RECT_SET_SHORT = setters[1];

        MethodHandle[] xAccessors = probeOverloads("x()",
                MethodType.methodType(int.class), MethodType.methodType(short.class));
        RECT_X_INT = xAccessors[0];
        RECT_X_SHORT = xAccessors[1];

        // Y is assumed to share X's coordinate width.
        try {
            if (RECT_X_SHORT != null) {
                RECT_Y_SHORT = lookup("y", MethodType.methodType(short.class));
                RECT_Y_INT = null;
            } else {
                RECT_Y_INT = lookup("y", MethodType.methodType(int.class));
                RECT_Y_SHORT = null;
            }
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("An STBRPRect y() method could not be located", failure);
        }
    }

    private static MethodHandle lookup(String name, MethodType type) throws ReflectiveOperationException {
        return MethodHandles.publicLookup().findVirtual(STBRPRect.class, name, type);
    }

    /** Returns {int-shaped, short-shaped}; either may be null, never both. */
    private static MethodHandle[] probeOverloads(String label, MethodType intShape, MethodType shortShape) {
        String name = label.replace("()", "");
        List<ReflectiveOperationException> failures = new ArrayList<>();
        MethodHandle intHandle = tryLookup(name, intShape, failures);
        MethodHandle shortHandle = tryLookup(name, shortShape, failures);
        if (intHandle == null && shortHandle == null) {
            IllegalStateException failure =
                    new IllegalStateException("An STBRPRect " + label + " method could not be located");
            failures.forEach(failure::addSuppressed);
            throw failure;
        }
        return new MethodHandle[]{intHandle, shortHandle};
    }

    private static MethodHandle tryLookup(String name, MethodType type,
                                            List<ReflectiveOperationException> failures) {
        try {
            return lookup(name, type);
        } catch (ReflectiveOperationException failure) {
            failures.add(failure);
            return null;
        }
    }

    public static STBRPRect setWrapper(STBRPRect rect, int id, int width, int height,
                                         int x, int y, boolean wasPacked) {
        try {
            if (RECT_SET_SHORT != null) {
                return (STBRPRect) RECT_SET_SHORT.invokeExact(rect, id,
                        (short) width, (short) height, (short) x, (short) y, wasPacked);
            }
            return (STBRPRect) RECT_SET_INT.invokeExact(rect, id, width, height, x, y, wasPacked);
        } catch (Throwable failure) {
            throw new AssertionError(failure);
        }
    }

    public static int getX(STBRPRect rect) {
        try {
            return RECT_X_SHORT != null
                    ? (short) RECT_X_SHORT.invokeExact(rect)
                    : (int) RECT_X_INT.invokeExact(rect);
        } catch (Throwable failure) {
            throw new AssertionError(failure);
        }
    }

    public static int getY(STBRPRect rect) {
        try {
            return RECT_X_SHORT != null
                    ? (short) RECT_Y_SHORT.invokeExact(rect)
                    : (int) RECT_Y_INT.invokeExact(rect);
        } catch (Throwable failure) {
            throw new AssertionError(failure);
        }
    }

    public static <T extends Stitcher.Entry> Pair<Pair<Integer, Integer>, List<LoadableSpriteInfo<T>>>
            packRects(Stitcher.Holder<T>[] holders) {
        List<LoadableSpriteInfo<T>> placed = new ArrayList<>();
        try (STBRPRect.Buffer rects = STBRPRect.malloc(holders.length);
             STBRPContext context = STBRPContext.malloc()) {
            int[] atlasSize = initialAtlasSize(holders, rects);
            int width = atlasSize[0];
            int height = atlasSize[1];

            for (int attempt = 1; ; attempt++) {
                try (STBRPNode.Buffer nodes = STBRPNode.malloc(width + 10)) {
                    STBRectPack.stbrp_init_target(context, width, height, nodes);
                    STBRectPack.stbrp_pack_rects(context, rects);
                    requireAllPacked(holders, rects);
                    for (STBRPRect rect : rects) {
                        placed.add(new LoadableSpriteInfo<>(holders[rect.id()].entry(),
                                width, height, getX(rect), getY(rect)));
                    }
                    return Pair.of(Pair.of(width, height), placed);
                } catch (StitcherException unpacked) {
                    if (attempt >= 4) {
                        logPackingFailure(holders, width, height);
                        throw unpacked;
                    }
                    if (width <= height) {
                        width *= 2;
                    } else {
                        height *= 2;
                    }
                }
            }
        }
    }

    /** Seeds the rect buffer (id = holder index) and picks a starting atlas size. */
    private static <T extends Stitcher.Entry> int[] initialAtlasSize(Stitcher.Holder<T>[] holders,
                                                                        STBRPRect.Buffer rects) {
        int totalArea = 0;
        int widest = 0;
        int tallest = 0;
        for (int i = 0; i < holders.length; i++) {
            int width = holders[i].width();
            int height = holders[i].height();
            setWrapper(rects.get(i), i, width, height, 0, 0, false);
            totalArea += width * height;
            widest = Math.max(widest, width);
            tallest = Math.max(tallest, height);
        }
        int width = Mth.smallestEncompassingPowerOfTwo(widest);
        int height = Mth.smallestEncompassingPowerOfTwo(tallest);
        while (width * height < totalArea) {
            if (width <= height) {
                width *= 2;
            } else {
                height *= 2;
            }
        }
        return new int[]{width, height};
    }

    private static <T extends Stitcher.Entry> void requireAllPacked(Stitcher.Holder<T>[] holders,
                                                                       STBRPRect.Buffer rects) {
        for (STBRPRect rect : rects) {
            if (!rect.was_packed()) {
                throw new StitcherException(holders[rect.id()].entry(),
                        Stream.of(holders).map(Stitcher.Holder::entry)
                                .collect(ImmutableList.toImmutableList()));
            }
        }
    }

    private static <T extends Stitcher.Entry> void logPackingFailure(Stitcher.Holder<T>[] holders,
                                                                        int width, int height) {
        DynamicFix.LOGGER.error("Stitcher ran out of space with target atlas size " + width + "x" + height + ":");
        for (Stitcher.Holder<T> holder : holders) {
            DynamicFix.LOGGER.error(" - " + holder.entry().name() + ", "
                    + holder.width() + "x" + holder.height());
        }
    }

    public static class LoadableSpriteInfo<T extends Stitcher.Entry> {
        public final T info;
        public final int width;
        public final int height;
        public final int x;
        public final int y;

        LoadableSpriteInfo(T info, int width, int height, int x, int y) {
            this.info = info;
            this.width = width;
            this.height = height;
            this.x = x;
            this.y = y;
        }
    }
}
