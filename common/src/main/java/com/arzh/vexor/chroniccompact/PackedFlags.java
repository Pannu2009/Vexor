package com.arzh.vexor.chroniccompact;
/** Named bit flags in an int/long word, plus small unsigned fields. No allocation on read/write. */
public final class PackedFlags {
    private PackedFlags(){}
    public static boolean get(int word,int bit){checkBit(bit,32);return (word&(1<<bit))!=0;}
    public static int set(int word,int bit,boolean v){checkBit(bit,32);return v?word|(1<<bit):word&~(1<<bit);}
    public static int toggle(int word,int bit){checkBit(bit,32);return word^(1<<bit);}
    public static boolean get(long word,int bit){checkBit(bit,64);return (word&(1L<<bit))!=0;}
    public static long set(long word,int bit,boolean v){checkBit(bit,64);return v?word|(1L<<bit):word&~(1L<<bit);}
    /** Unsigned field of {@code width} bits starting at {@code shift} in a long. */
    public static long field(long word,int shift,int width){
        checkField(shift,width,64); long mask=width==64?-1L:((1L<<width)-1); return (word>>>shift)&mask;
    }
    public static long withField(long word,int shift,int width,long value){
        checkField(shift,width,64);
        if(width<64&&(value<0||value>=(1L<<width)))throw new IllegalArgumentException("value "+value+" does not fit "+width+" bits");
        long mask=width==64?-1L:(((1L<<width)-1)<<shift); return (word&~mask)|((value<<shift)&mask);
    }
    public static int field(int word,int shift,int width){return (int)field((long)word&0xFFFFFFFFL,shift,width);}
    public static int withField(int word,int shift,int width,int value){
        checkField(shift,width,32);
        if(width<32&&(value<0||value>=(1<<width)))throw new IllegalArgumentException("value "+value+" does not fit "+width+" bits");
        int mask=width==32?-1:(((1<<width)-1)<<shift); return (word&~mask)|((value<<shift)&mask);
    }
    private static void checkBit(int bit,int bits){if(bit<0||bit>=bits)throw new IllegalArgumentException("bit "+bit);}
    private static void checkField(int shift,int width,int bits){
        if(shift<0||width<=0||shift+width>bits)throw new IllegalArgumentException("field shift="+shift+" width="+width);
    }
}
