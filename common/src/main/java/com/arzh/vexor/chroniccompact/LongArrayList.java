package com.arzh.vexor.chroniccompact;
import java.util.Arrays;
/** Growable primitive long list: no boxing. Not thread-safe. */
public final class LongArrayList {
    private long[] data; private int size;
    public LongArrayList(){this(16);}
    public LongArrayList(int capacity){if(capacity<0)throw new IllegalArgumentException("capacity");data=new long[capacity];}
    public int size(){return size;} public boolean isEmpty(){return size==0;} public int capacity(){return data.length;}
    public void add(long v){ensure(size+1);data[size++]=v;}
    public long get(int i){check(i);return data[i];}
    public long set(int i,long v){check(i);long old=data[i];data[i]=v;return old;}
    public long removeLast(){if(size==0)throw new IndexOutOfBoundsException("empty");return data[--size];}
    public long swapRemove(int i){check(i);long v=data[i];data[i]=data[--size];return v;}
    public boolean contains(long v){for(int i=0;i<size;i++)if(data[i]==v)return true;return false;}
    public void clear(){size=0;}
    public void trimToSize(){if(data.length>size)data=Arrays.copyOf(data,size);}
    public long[] toArray(){return Arrays.copyOf(data,size);}
    public long[] raw(){return data;}
    public void sort(){Arrays.sort(data,0,size);}
    private void ensure(int need){if(need>data.length)data=Arrays.copyOf(data,Math.max(need,data.length==0?16:data.length+(data.length>>1)+1));}
    private void check(int i){if(i<0||i>=size)throw new IndexOutOfBoundsException(i+" of "+size);}
}
