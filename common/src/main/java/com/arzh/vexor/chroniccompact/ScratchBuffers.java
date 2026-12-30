package com.arzh.vexor.chroniccompact;
import java.util.Arrays;
/** Reusable per-thread scratch arrays so hot paths stop allocating temporaries.
 * Borrow, use, and do not retain references across calls on the same thread. */
public final class ScratchBuffers {
    private static final ThreadLocal<ScratchBuffers> LOCAL=ThreadLocal.withInitial(ScratchBuffers::new);
    private int[] ints=new int[256]; private long[] longs=new long[256]; private byte[] bytes=new byte[1024];
    private ScratchBuffers(){}
    public static ScratchBuffers current(){return LOCAL.get();}
    public int[] ints(int minLength){if(ints.length<minLength)ints=new int[grow(ints.length,minLength)];return ints;}
    public long[] longs(int minLength){if(longs.length<minLength)longs=new long[grow(longs.length,minLength)];return longs;}
    public byte[] bytes(int minLength){if(bytes.length<minLength)bytes=new byte[grow(bytes.length,minLength)];return bytes;}
    /** Zeroes the first {@code length} ints of the scratch array (scratch is dirty by design). */
    public int[] intsZeroed(int length){int[] a=ints(length);Arrays.fill(a,0,length,0);return a;}
    public void releaseOversized(int maxInts,int maxBytes){
        if(ints.length>maxInts)ints=new int[maxInts];
        if(longs.length>maxInts)longs=new long[maxInts];
        if(bytes.length>maxBytes)bytes=new byte[maxBytes];
    }
    private static int grow(int cur,int need){int n=Math.max(cur,16);while(n<need)n=n+(n>>1)+1;return n;}
}
