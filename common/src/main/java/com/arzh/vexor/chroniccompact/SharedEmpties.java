package com.arzh.vexor.chroniccompact;
/** Shared zero-length arrays. Callers must never write into these. */
public final class SharedEmpties {
    public static final int[] INTS=new int[0];
    public static final long[] LONGS=new long[0];
    public static final byte[] BYTES=new byte[0];
    public static final Object[] OBJECTS=new Object[0];
    private SharedEmpties(){}
}
