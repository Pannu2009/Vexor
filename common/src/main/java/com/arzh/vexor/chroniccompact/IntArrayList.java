package com.arzh.vexor.chroniccompact;
import java.util.Arrays;
/** Growable primitive int list: no boxing. Not thread-safe; confine to one thread or guard externally. */
public final class IntArrayList {
    private int[] data; private int size;
    public IntArrayList(){this(16);}
    public IntArrayList(int capacity){if(capacity<0)throw new IllegalArgumentException("capacity");data=new int[capacity];}
    public int size(){return size;} public boolean isEmpty(){return size==0;} public int capacity(){return data.length;}
    public void add(int v){ensure(size+1);data[size++]=v;}
    public void addAll(int[] vs){ensure(size+vs.length);System.arraycopy(vs,0,data,size,vs.length);size+=vs.length;}
    public int get(int i){check(i);return data[i];}
    public int set(int i,int v){check(i);int old=data[i];data[i]=v;return old;}
    public int removeLast(){if(size==0)throw new IndexOutOfBoundsException("empty");return data[--size];}
    /** Swap-with-last removal: O(1), does not preserve order. */
    public int swapRemove(int i){check(i);int v=data[i];data[i]=data[--size];return v;}
    public boolean contains(int v){return indexOf(v)>=0;}
    public int indexOf(int v){for(int i=0;i<size;i++)if(data[i]==v)return i;return -1;}
    public void clear(){size=0;}
    public void trimToSize(){if(data.length>size)data=Arrays.copyOf(data,size);}
    public int[] toArray(){return Arrays.copyOf(data,size);}
    /** Live backing array (length may exceed size). For hot loops only; do not retain across adds. */
    public int[] raw(){return data;}
    public void sort(){Arrays.sort(data,0,size);}
    private void ensure(int need){if(need>data.length)data=Arrays.copyOf(data,Math.max(need,data.length==0?16:data.length+(data.length>>1)+1));}
    private void check(int i){if(i<0||i>=size)throw new IndexOutOfBoundsException(i+" of "+size);}
}
