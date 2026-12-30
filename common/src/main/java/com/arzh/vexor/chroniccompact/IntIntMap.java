package com.arzh.vexor.chroniccompact;
import java.util.Arrays;
/** Open-addressing int->int map (linear probing, power-of-two table, load factor 0.7).
 * No boxing, no per-entry objects. Missing keys return the caller-supplied default.
 * Deletion uses tombstones; table rehashes when tombstones dominate. Not thread-safe. */
public final class IntIntMap {
    private static final byte EMPTY=0,USED=1,TOMB=2;
    private int[] keys,values; private byte[] state; private int size,tombs,mask;
    public IntIntMap(){this(64);}
    public IntIntMap(int expected){
        int cap=16; while(cap<expected/0.7+1)cap<<=1;
        keys=new int[cap];values=new int[cap];state=new byte[cap];mask=cap-1;
    }
    public int size(){return size;} public boolean isEmpty(){return size==0;}
    private static int hash(int k){k^=k>>>16;k*=0x7feb352d;k^=k>>>15;return k;}
    public int get(int key,int def){int i=hash(key)&mask;while(true){byte s=state[i];if(s==EMPTY)return def;if(s==USED&&keys[i]==key)return values[i];i=(i+1)&mask;}}
    public boolean containsKey(int key){int i=hash(key)&mask;while(true){byte s=state[i];if(s==EMPTY)return false;if(s==USED&&keys[i]==key)return true;i=(i+1)&mask;}}
    /** @return previous value, or {@code def} if absent. */
    public int put(int key,int value,int def){
        if((size+tombs+1)*10>keys.length*7)rehash(size*10>keys.length*5?keys.length<<1:keys.length);
        int i=hash(key)&mask,firstTomb=-1;
        while(true){byte s=state[i];
            if(s==USED&&keys[i]==key){int old=values[i];values[i]=value;return old;}
            if(s==TOMB&&firstTomb<0)firstTomb=i;
            if(s==EMPTY){int at=firstTomb>=0?firstTomb:i;if(firstTomb>=0)tombs--;state[at]=USED;keys[at]=key;values[at]=value;size++;return def;}
            i=(i+1)&mask;}
    }
    public int addTo(int key,int delta,int def){int cur=get(key,def);put(key,cur+delta,def);return cur+delta;}
    public boolean remove(int key){int i=hash(key)&mask;while(true){byte s=state[i];if(s==EMPTY)return false;if(s==USED&&keys[i]==key){state[i]=TOMB;size--;tombs++;return true;}i=(i+1)&mask;}}
    public void clear(){Arrays.fill(state,EMPTY);size=0;tombs=0;}
    /** Visits entries without allocating an iterator. */
    public void forEach(IntIntConsumer c){for(int i=0;i<keys.length;i++)if(state[i]==USED)c.accept(keys[i],values[i]);}
    public interface IntIntConsumer{void accept(int key,int value);}
    private void rehash(int cap){
        int[] ok=keys,ov=values;byte[] os=state;
        keys=new int[cap];values=new int[cap];state=new byte[cap];mask=cap-1;size=0;tombs=0;
        for(int i=0;i<ok.length;i++)if(os[i]==USED)put(ok[i],ov[i],0);
    }
}
