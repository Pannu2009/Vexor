package com.arzh.vexor.chronicx.sink;
import java.util.Arrays;
/**
 * Per-frame values the host supplies at draw time.
 * modelViewProjection is column-major and camera-relative: projection *
 * model-view with NO world-space camera translation (see chunk.vert).
 * cameraX/Y/Z are world coordinates, used only to compute each section's
 * camera-relative offset on the CPU in double precision.
 */
public final class FrameParams {
    public final float[] modelViewProjection;
    public final double cameraX, cameraY, cameraZ;
    public final int atlasTexture;       // GL texture handle, must be > 0 to draw
    public final int atlasTextureUnit;
    public final float alphaCutoff, ambient, skyBrightness;
    public final float fogR, fogG, fogB, fogStart, fogEnd;
    /** Max camera-to-section distance in blocks; <=0 = frustum far plane only. */
    public final double maxDrawDistance;
    private FrameParams(Builder b) {
        modelViewProjection = b.mvp.clone();
        cameraX=b.cx; cameraY=b.cy; cameraZ=b.cz;
        atlasTexture=b.atlas; atlasTextureUnit=b.unit;
        alphaCutoff=b.cutoff; ambient=b.ambient; skyBrightness=b.sky;
        fogR=b.fr; fogG=b.fg; fogB=b.fb; fogStart=b.fs; fogEnd=b.fe;
        maxDrawDistance=b.maxDist;
    }
    public static final class Builder {
        private float[] mvp; private double cx,cy,cz; private int atlas, unit;
        private float cutoff=0.5f, ambient=0.08f, sky=1f, fr=0.7f,fg=0.8f,fb=0.9f,fs=96f,fe=160f;
        private double maxDist=0;
        public Builder mvp(float[] v){mvp=v;return this;}
        public Builder camera(double x,double y,double z){cx=x;cy=y;cz=z;return this;}
        public Builder atlas(int texture,int unit){atlas=texture;this.unit=unit;return this;}
        public Builder alphaCutoff(float v){cutoff=v;return this;}
        public Builder ambient(float v){ambient=v;return this;}
        public Builder skyBrightness(float v){sky=v;return this;}
        public Builder fog(float r,float g,float b,float start,float end){fr=r;fg=g;fb=b;fs=start;fe=end;return this;}
        public Builder maxDrawDistance(double v){maxDist=v;return this;}
        public FrameParams build(){
            if(mvp==null||mvp.length!=16) throw new IllegalArgumentException("mvp must be float[16]");
            if(unit<0||unit>31) throw new IllegalArgumentException("texture unit "+unit);
            return new FrameParams(this);
        }
    }
    @Override public String toString(){return "FrameParams{cam="+cameraX+","+cameraY+","+cameraZ
        +" atlas="+atlasTexture+"@"+atlasTextureUnit+" mvp="+Arrays.toString(modelViewProjection)+"}";}
}
