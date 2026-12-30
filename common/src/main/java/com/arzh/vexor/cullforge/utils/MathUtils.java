package com.arzh.vexor.cullforge.utils;

import net.minecraft.world.phys.Vec3;

public class MathUtils {
    public static final double ONE_SIGN_ROTATION = 0.3926991D;
    public static final double PI2 = Math.PI * 2;

    public static boolean isBehindLine(double angle, Vec3 linePos, Vec3 pos) {
        double bearing = Math.atan2(pos.z() - linePos.z(), pos.x() - linePos.x());
        bearing += Math.ceil(-bearing / PI2) * PI2;
        return bearing - angle > Math.PI;
    }

    public static boolean isAngleBetween(double angle, double start, double end) {
        double relativeAngle = (angle - start + PI2) % PI2;
        double relativeEnd = (end - start + PI2) % PI2;
        return relativeAngle > relativeEnd;
    }

    public static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    public static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
