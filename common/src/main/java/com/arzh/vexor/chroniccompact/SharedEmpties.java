package com.arzh.vexor.chroniccompact;

/** Shared zero-length arrays. Callers must never write into these. */
public final class SharedEmpties {
    public static final byte[] BYTES = new byte[0];
    public static final short[] SHORTS = new short[0];
    public static final int[] INTS = new int[0];
    public static final long[] LONGS = new long[0];
    public static final float[] FLOATS = new float[0];
    public static final double[] DOUBLES = new double[0];
    public static final Object[] OBJECTS = new Object[0];
    public static final String[] STRINGS = new String[0];

    private SharedEmpties() {}
}
