package com.arzh.vexor.chroniccompact;
import java.util.Arrays;
/** Open-addressing primitive int set. Not thread-safe. */
public final class IntSet {
    private static final byte EMPTY=0,USED=1,TOMB=2;
    private int[] keys;private byte[] state;private int size,tombs,mask;
    public IntSet(){this(64);}
    public IntSet(int expected){int cap=16;while(cap<expected/0.7+1)cap<<=1;keys=new int[cap];state=new byte[cap];mask=cap-1;}
    public int size(){return size;} public boolean isEmpty(){return size==0;}
    private static int hash(int k){k^=k>>>16;k*=0x7feb352d;k^=k>>>15;return k;}
    public boolean contains(int key){int i=hash(key)&mask;while(true){byte s=state[i];if(s==EMPTY)return false;if(s==USED&&keys[i]==key)return true;i=(i+1)&mask;}}
    public boolean add(int key){
        if((size+tombs+1)*10>keys.length*7)rehash(size*10>keys.length*5?keys.length<<1:keys.length);
        int i=hash(key)&mask,firstTomb=-1;
        while(true){byte s=state[i];
            if(s==USED&&keys[i]==key)return false;
            if(s==TOMB&&firstTomb<0)firstTomb=i;
            if(s==EMPTY){int at=firstTomb>=0?firstTomb:i;if(firstTomb>=0)tombs--;state[at]=USED;keys[at]=key;size++;return true;}
            i=(i+1)&mask;}
    }
    public boolean remove(int key){int i=hash(key)&mask;while(true){byte s=state[i];if(s==EMPTY)return false;if(s==USED&&keys[i]==key){state[i]=TOMB;size--;tombs++;return true;}i=(i+1)&mask;}}
    public void clear(){Arrays.fill(state,EMPTY);size=0;tombs=0;}
    public int[] toArray(){int[] out=new int[size];int n=0;for(int i=0;i<keys.length;i++)if(state[i]==USED)out[n++]=keys[i];return out;}
    private void rehash(int cap){int[] ok=keys;byte[] os=state;keys=new int[cap];state=new byte[cap];mask=cap-1;size=0;tombs=0;
        for(int i=0;i<ok.length;i++)if(os[i]==USED)add(ok[i]);}
}
