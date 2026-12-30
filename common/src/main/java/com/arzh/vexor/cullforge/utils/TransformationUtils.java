package com.arzh.vexor.cullforge.utils;

import net.minecraft.client.renderer.block.model.ItemTransform;
import org.joml.Vector3f;

public class TransformationUtils {
    public static boolean canCullTransformation(ItemTransform transform) {
        Vector3f scale = transform.scale;
        Vector3f rotation = transform.rotation;
        Vector3f translation = transform.translation;
        boolean scaleOk = scale.x() <= 1.0F && scale.y() <= 1.0F && scale.z() <= 1.0F;
        boolean rotationOk = rotation.x() % 90 == 0 && rotation.y() % 90 == 0 && rotation.z() % 90 == 0;
        boolean translationOk = translation.x() == 0 && translation.y() == 0 && translation.z() == 0;
        return scaleOk && rotationOk && translationOk;
    }
}
