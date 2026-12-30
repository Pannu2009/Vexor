package com.arzh.vexor.chroniccompact;
/** Packed block position in one long. Layout v1: x bits 38..63 (26, signed), z bits 12..37 (26, signed), y bits 0..11 (12, signed).
 * Ranges: x/z [-33_554_432, 33_554_431], y [-2048, 2047]. Out-of-range input is rejected, never silently truncated. */
public final class PackedPos {
    public static final int VERSION=1;
    private PackedPos(){}
    public static long pack(int x,int y,int z){
        if(x<-(1<<25)||x>=(1<<25)||z<-(1<<25)||z>=(1<<25)||y<-(1<<11)||y>=(1<<11))
            throw new IllegalArgumentException("position out of packed range: "+x+","+y+","+z);
        return ((long)(x&0x3FFFFFF)<<38)|((long)(z&0x3FFFFFF)<<12)|(y&0xFFF);
    }
    public static int x(long p){return (int)(p>>38);}
    public static int z(long p){return (int)((p<<26)>>38);}
    public static int y(long p){return (int)((p<<52)>>52);}
    public static long offset(long p,int dx,int dy,int dz){return pack(x(p)+dx,y(p)+dy,z(p)+dz);}
    public static long sectionOf(long p){return pack(x(p)>>4,y(p)>>4,z(p)>>4);} // section coords, still in range
}
