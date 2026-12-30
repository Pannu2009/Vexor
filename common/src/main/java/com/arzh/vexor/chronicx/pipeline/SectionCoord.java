package com.arzh.vexor.chronicx.pipeline;
/** Section coordinates (16^3 blocks). Own code, ChronicX lane A. */
public record SectionCoord(int x,int y,int z) implements Comparable<SectionCoord>{
 public static final int SIZE=16;
 public static SectionCoord ofBlock(int bx,int by,int bz){return new SectionCoord(Math.floorDiv(bx,SIZE),Math.floorDiv(by,SIZE),Math.floorDiv(bz,SIZE));}
 public int originX(){return x*SIZE;} public int originY(){return y*SIZE;} public int originZ(){return z*SIZE;}
 public SectionCoord offset(int dx,int dy,int dz){return new SectionCoord(x+dx,y+dy,z+dz);}
 public int compareTo(SectionCoord o){int c=Integer.compare(x,o.x);if(c!=0)return c;c=Integer.compare(y,o.y);return c!=0?c:Integer.compare(z,o.z);}
}
