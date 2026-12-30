package com.arzh.vexor.dynamicfix.common.mixin.perf.compact_mojang_registries;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.datafix.fixes.BlockStateData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The block-state fix-up table parses many small, heavily repeated NBT
 * compounds. Interning each child tag (and each key string) while parsing
 * collapses those duplicates into shared instances; the interner itself is
 * emptied once the table has been built.
 */
@Mixin(value = BlockStateData.class, priority = 2000)
public class BlockStateDataMixin {

    @Unique
    private static ObjectOpenHashSet<Tag> dynamicfix$tagInterner;

    @ModifyExpressionValue(
            method = "parse",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/nbt/TagParser;parseTag(Ljava/lang/String;)Lnet/minecraft/nbt/CompoundTag;"))
    private static CompoundTag dynamicfix$internParsed(CompoundTag parsed) {
        if (dynamicfix$tagInterner == null) {
            dynamicfix$tagInterner = new ObjectOpenHashSet<>();
        }
        Map<String, Tag> compacted = new LinkedHashMap<>();
        for (String key : parsed.getAllKeys()) {
            Tag child = parsed.get(key);
            if (child instanceof CompoundTag nested) {
                child = dynamicfix$internParsed(nested);
            }
            compacted.put(key.intern(), dynamicfix$tagInterner.addOrGet(child));
        }
        return new CompoundTag(Map.copyOf(compacted));
    }

    @Inject(method = "<clinit>", at = @At("RETURN"))
    private static void dynamicfix$releaseInterner(CallbackInfo ci) {
        if (dynamicfix$tagInterner != null) {
            dynamicfix$tagInterner.clear();
            dynamicfix$tagInterner.trim();
        }
    }
}
