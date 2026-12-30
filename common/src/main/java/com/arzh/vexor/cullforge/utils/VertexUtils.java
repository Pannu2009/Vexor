package com.arzh.vexor.cullforge.utils;

import com.arzh.vexor.cullforge.api.data.QuadBounds;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.joml.Matrix4f;
import org.joml.Vector3f;

public class VertexUtils {
    private static final int INTS_PER_VERTEX = DefaultVertexFormat.BLOCK.getVertexSize() / 4;
    public static final float FAST_NORM = 0.0625F;

    public static boolean isTriangleInvisible(Vector3f p0, Vector3f p1, Vector3f p2) {
        Vector3f firstEdge = p1.sub(p0);
        Vector3f secondEdge = p2.sub(p0);
        return firstEdge.cross(secondEdge).dot(p0) >= 0;
    }

    public static Vector3f applyTransformation(Vector3f vector, Matrix4f matrix) {
        float x = vector.x() * FAST_NORM;
        float y = vector.y() * FAST_NORM;
        float z = vector.z() * FAST_NORM;
        return new Vector3f(
                matrix.m00() * x + matrix.m10() * y + matrix.m20() * z + matrix.m30(),
                matrix.m01() * x + matrix.m11() * y + matrix.m21() * z + matrix.m31(),
                matrix.m02() * x + matrix.m12() * y + matrix.m22() * z + matrix.m32());
    }

    private static float vertexFloat(int[] data, int vertex, int offset) {
        return Float.intBitsToFloat(data[vertex * INTS_PER_VERTEX + offset]);
    }

    public static QuadBounds getQuadUvBounds(BakedQuad quad, int imageWidth, int imageHeight) {
        TextureAtlasSprite sprite = quad.getSprite();
        int[] data = quad.getVertices();
        float uSpan = sprite.getU1() - sprite.getU0();
        float vSpan = sprite.getV1() - sprite.getV0();
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int maxX = -Integer.MAX_VALUE;
        int maxY = -Integer.MAX_VALUE;
        for (int vertex = 0; vertex < 4; vertex++) {
            int pixelX = Math.round((vertexFloat(data, vertex, 4) - sprite.getU0()) / uSpan * imageWidth);
            int pixelY = Math.round((vertexFloat(data, vertex, 5) - sprite.getV0()) / vSpan * imageHeight);
            minX = Math.min(minX, pixelX);
            minY = Math.min(minY, pixelY);
            maxX = Math.max(maxX, pixelX);
            maxY = Math.max(maxY, pixelY);
        }
        return new QuadBounds(minX, minY, maxX, maxY);
    }

    public static boolean isAxisAligned(BakedQuad quad) {
        int[] data = quad.getVertices();
        float x0 = vertexFloat(data, 0, 0);
        float y0 = vertexFloat(data, 0, 1);
        float z0 = vertexFloat(data, 0, 2);
        float y1 = vertexFloat(data, 1, 1);
        float x2 = vertexFloat(data, 2, 0);
        float y2 = vertexFloat(data, 2, 1);
        float z2 = vertexFloat(data, 2, 2);
        float y3 = vertexFloat(data, 3, 1);
        if (y0 != y3 || y1 != y2) {
            return false;
        }
        return y0 == y1 || x0 == x2 || z0 == z2;
    }
}
