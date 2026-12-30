package com.arzh.vexor.swiftdraw.injection;

import com.arzh.vexor.debugmodule.SafeMode;
import com.arzh.vexor.swiftdraw.SwiftDraw;
import com.arzh.vexor.swiftdraw.service.PlatformService;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * Decides which SwiftDraw mixins may apply. A mixin is skipped when its
 * feature is switched off in the config file, or when a compat mixin's
 * target mod is not installed. Everything else applies.
 */
public class SwiftDrawMixinPlugin implements IMixinConfigPlugin {

    /** Sub-package prefix -> config flag that must be on for it to apply. */
    private static final Map<String, BooleanSupplier> FEATURE_GATES = Map.of(
        "font_atlas_resizing", () -> SwiftDraw.config.font_atlas_resizing,
        "map_atlas_generation", () -> SwiftDraw.config.map_atlas_generation,
        "hud_batching", () -> SwiftDraw.config.hud_batching,
        "fast_text_lookup", () -> SwiftDraw.config.fast_text_lookup,
        "fast_buffer_upload", () -> SwiftDraw.config.fast_buffer_upload,
        "disable_error_checking", () -> SwiftDraw.config.experimental_disable_error_checking,
        "sign_text_buffering", () -> SwiftDraw.config.experimental_sign_text_buffering,
        "screen_batching", () -> SwiftDraw.config.experimental_screen_batching
    );

    /** Compat sub-package prefix -> mod id that must be present. */
    private static final Map<String, String> COMPAT_MODS = Map.of(
        "core.compat.iris", "iris",
        "core.compat.rei", "roughlyenoughitems",
        "core.compat.kupe", "kupe",
        "hud_batching.compat.appleskin", "appleskin",
        "hud_batching.compat.journeymap", "journeymap",
        "hud_batching.compat.xaerominimap", "xaerominimap",
        "hud_batching.compat.ftbchunks", "ftbchunks",
        "hud_batching.compat.irons_spellbooks", "irons_spellbooks"
    );

    private String ownedPrefix;

    @Override
    public void onLoad(String mixinPackage) {
        this.ownedPrefix = mixinPackage + ".";
        // The config has to exist before any gating question is asked.
        SwiftDraw.earlyInit();
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (SafeMode.isEnabled()) {
            return false;
        }
        if (!mixinClassName.startsWith(this.ownedPrefix)) {
            return false;
        }
        String relative = mixinClassName.substring(this.ownedPrefix.length());
        int lastDot = relative.lastIndexOf('.');
        String group = lastDot < 0 ? relative : relative.substring(0, lastDot);

        for (Map.Entry<String, BooleanSupplier> gate : FEATURE_GATES.entrySet()) {
            if (group.startsWith(gate.getKey()) && !gate.getValue().getAsBoolean()) {
                return false;
            }
        }
        for (Map.Entry<String, String> compat : COMPAT_MODS.entrySet()) {
            if (group.startsWith(compat.getKey())
                    && PlatformService.INSTANCE.getModVersion(compat.getValue()).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}
