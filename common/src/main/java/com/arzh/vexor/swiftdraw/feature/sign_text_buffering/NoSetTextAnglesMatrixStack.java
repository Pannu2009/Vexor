package com.arzh.vexor.swiftdraw.feature.sign_text_buffering;

import com.mojang.blaze3d.vertex.PoseStack;

/**
 * Marker pose stack: sign text rendered into the atlas must not get the
 * per-face text angle applied, and the mixin lane recognises this type
 * to skip that step.
 */
public class NoSetTextAnglesMatrixStack extends PoseStack {
}
