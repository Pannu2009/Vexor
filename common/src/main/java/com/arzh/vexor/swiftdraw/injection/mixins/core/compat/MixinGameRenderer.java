package com.arzh.vexor.swiftdraw.injection.mixins.core.compat;

import com.arzh.vexor.swiftdraw.SwiftDraw;
import com.arzh.vexor.swiftdraw.compat.CoreShaderBlacklist;
import com.arzh.vexor.swiftdraw.feature.core.SwiftDrawResourcePackMetadata;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceProvider;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.io.IOException;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Core-shader resource packs can break features that rely on vanilla
 * shaders. After every shader reload, work out which packs override a
 * blacklisted shader without declaring compatibility, and switch the
 * affected features off at runtime (back on when the pack goes away).
 */
@Mixin(GameRenderer.class)
public abstract class MixinGameRenderer {

    @Shadow
    @Final
    private Map<String, ShaderInstance> shaders;

    /** One feature that a shader pack can break. */
    @Unique
    private record GuardedFeature(String metadataKey, String label,
                                  BooleanSupplier configEnabled,
                                  BooleanSupplier runtimeEnabled,
                                  Consumer<Boolean> setRuntime,
                                  Runnable afterToggle) {
    }

    @Inject(method = "reloadShaders", at = @At("RETURN"))
    private void swiftdraw$recheckShaderPacks(ResourceProvider factory, CallbackInfo ci) {
        if (SwiftDraw.config.experimental_disable_resource_pack_conflict_handling) {
            return;
        }
        Map<String, PackResources> breakerByFeature = new java.util.HashMap<>();
        try {
            for (PackResources pack : this.swiftdraw$packsOverridingCoreShaders(factory)) {
                SwiftDrawResourcePackMetadata metadata = pack.getMetadataSection(SwiftDrawResourcePackMetadata.SERIALIZER);
                if (metadata == null) {
                    metadata = SwiftDrawResourcePackMetadata.DEFAULT;
                }
                for (GuardedFeature feature : this.swiftdraw$guardedFeatures()) {
                    if (!metadata.compatibleFeatures().contains(feature.metadataKey())) {
                        breakerByFeature.put(feature.metadataKey(), pack);
                    }
                }
            }
        } catch (IOException e) {
            SwiftDraw.LOGGER.error("Failed to check for core shader modifications", e);
        }
        for (GuardedFeature feature : this.swiftdraw$guardedFeatures()) {
            this.swiftdraw$applyFeatureState(feature, breakerByFeature.get(feature.metadataKey()));
        }
    }

    @Unique
    private GuardedFeature[] swiftdraw$guardedFeatures() {
        return new GuardedFeature[] {
            new GuardedFeature("font_atlas_resizing", "font atlas resizing",
                () -> SwiftDraw.config.font_atlas_resizing,
                () -> SwiftDraw.runtimeConfig.font_atlas_resizing,
                value -> SwiftDraw.runtimeConfig.font_atlas_resizing = value,
                this::swiftdraw$rebuildFontAtlases),
            new GuardedFeature("hud_batching", "HUD batching",
                () -> SwiftDraw.config.hud_batching,
                () -> SwiftDraw.runtimeConfig.hud_batching,
                value -> SwiftDraw.runtimeConfig.hud_batching = value,
                () -> { }),
            new GuardedFeature("experimental_screen_batching", "experimental screen batching",
                () -> SwiftDraw.config.experimental_screen_batching,
                () -> SwiftDraw.runtimeConfig.experimental_screen_batching,
                value -> SwiftDraw.runtimeConfig.experimental_screen_batching = value,
                () -> { })
        };
    }

    @Unique
    private void swiftdraw$applyFeatureState(GuardedFeature feature, PackResources breaker) {
        if (!feature.configEnabled().getAsBoolean()) {
            return;
        }
        if (breaker != null) {
            SwiftDraw.LOGGER.warn("Resource pack " + breaker.packId() + " is not compatible with "
                + feature.label() + ". Temporarily disabling " + feature.label() + ".");
            if (feature.runtimeEnabled().getAsBoolean()) {
                feature.setRuntime().accept(false);
                feature.afterToggle().run();
            }
        } else if (!feature.runtimeEnabled().getAsBoolean()) {
            SwiftDraw.LOGGER.info("Re-enabling " + feature.label()
                + " because no incompatible resource packs are loaded.");
            feature.setRuntime().accept(true);
            feature.afterToggle().run();
        }
    }

    /** Non-vanilla packs supplying a blacklisted core shader stage. */
    @Unique
    private Set<PackResources> swiftdraw$packsOverridingCoreShaders(ResourceProvider factory) throws IOException {
        Set<PackResources> packs = new HashSet<>();
        PackResources vanilla = Minecraft.getInstance().getVanillaPackResources();
        for (Map.Entry<String, ShaderInstance> entry : this.shaders.entrySet()) {
            if (!CoreShaderBlacklist.isBlacklisted(entry.getKey())) {
                continue;
            }
            ShaderInstance shader = entry.getValue();
            this.swiftdraw$collectPack(factory, vanilla, packs,
                "shaders/core/" + shader.getVertexProgram().getName() + ".vsh");
            this.swiftdraw$collectPack(factory, vanilla, packs,
                "shaders/core/" + shader.getFragmentProgram().getName() + ".fsh");
        }
        return packs;
    }

    @Unique
    private void swiftdraw$collectPack(ResourceProvider factory, PackResources vanilla,
                                       Set<PackResources> packs, String path) throws IOException {
        PackResources source = factory.getResource(ResourceLocation.parse(path))
            .map(Resource::source).orElse(null);
        if (source != null && !source.equals(vanilla)) {
            packs.add(source);
        }
    }

    @Unique
    private void swiftdraw$rebuildFontAtlases() {
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.fontManager.updateOptions(minecraft.options);
    }
}
