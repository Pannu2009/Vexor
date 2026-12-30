package com.arzh.vexor.swiftdraw.feature.core;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.server.packs.metadata.MetadataSectionType;

import java.util.List;

/**
 * Resource-pack metadata section a pack can declare to state which
 * SwiftDraw features it is compatible with, e.g.
 * {@code "swiftdraw": {"compatible_features": ["hud_batching"]}}.
 */
public record SwiftDrawResourcePackMetadata(List<String> compatibleFeatures) {

    public static final SwiftDrawResourcePackMetadata DEFAULT = new SwiftDrawResourcePackMetadata(List.of());

    public static final Codec<SwiftDrawResourcePackMetadata> CODEC = RecordCodecBuilder.create(instance ->
        instance.group(
            Codec.STRING.listOf().fieldOf("compatible_features")
                .forGetter(SwiftDrawResourcePackMetadata::compatibleFeatures)
        ).apply(instance, SwiftDrawResourcePackMetadata::new));

    public static final MetadataSectionType<SwiftDrawResourcePackMetadata> SERIALIZER =
        MetadataSectionType.fromCodec("swiftdraw", CODEC);
}
