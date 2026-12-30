package com.arzh.vexor.chroniccompact;
import java.util.Arrays;
/** Structure-of-arrays section metadata: parallel primitive columns instead of one object per section.
 * Column layout v1 per row: stateId (int), biomeId (short-range int), light (0..15), flags (int bits).
 * Rows are swap-removed. Not thread-safe. */
public final class SectionStore {
    public static final int FLAG_DIRTY=1,FLAG_LOADED=2,FLAG_TICKING=4;
    private int[] stateIds=new int[64],biomeIds=new int[64],flags=new int[64];
    private byte[] light=new byte[64];
    private int size;
    public int size(){return size;}
    public int add(int stateId,int biomeId,int lightLevel,int rowFlags){
        checkLight(lightLevel); ensure(size+1);
        stateIds[size]=stateId;biomeIds[size]=biomeId;light[size]=(byte)lightLevel;flags[size]=rowFlags;
        return size++;
    }
    public int stateId(int row){check(row);return stateIds[row];}
    public int biomeId(int row){check(row);return biomeIds[row];}
    public int light(int row){check(row);return light[row];}
    public int flags(int row){check(row);return flags[row];}
    public void setStateId(int row,int v){check(row);stateIds[row]=v;}
    public void setLight(int row,int v){check(row);checkLight(v);light[row]=(byte)v;}
    public void setFlag(int row,int flag,boolean on){check(row);flags[row]=on?flags[row]|flag:flags[row]&~flag;}
    public boolean hasFlag(int row,int flag){check(row);return (flags[row]&flag)!=0;}
    public void swapRemove(int row){check(row);int last=--size;
        stateIds[row]=stateIds[last];biomeIds[row]=biomeIds[last];light[row]=light[last];flags[row]=flags[last];}
    public void clear(){size=0;}
    /** Shrink column capacity to the live row count (idle maintenance).
     *  Rows are live data and are never dropped by trimming; only the
     *  spare capacity goes. Owner thread only, like the whole class. */
    public void trimCapacity(){
        if(stateIds.length<=size)return;
        int cap=Math.max(16,size);
        stateIds=Arrays.copyOf(stateIds,cap);biomeIds=Arrays.copyOf(biomeIds,cap);
        flags=Arrays.copyOf(flags,cap);light=Arrays.copyOf(light,cap);
    }
    public int capacity(){return stateIds.length;}
    /** Rough retained bytes of the columns at current capacity (excludes object headers). */
    public long retainedBytes(){return 4L*(stateIds.length+biomeIds.length+flags.length)+light.length;}
    private void ensure(int need){if(need<=stateIds.length)return;int cap=Math.max(need,stateIds.length*2);
        stateIds=Arrays.copyOf(stateIds,cap);biomeIds=Arrays.copyOf(biomeIds,cap);
        flags=Arrays.copyOf(flags,cap);light=Arrays.copyOf(light,cap);}
    private void check(int row){if(row<0||row>=size)throw new IndexOutOfBoundsException(row+" of "+size);}
    private static void checkLight(int v){if(v<0||v>15)throw new IllegalArgumentException("light "+v);}
}
