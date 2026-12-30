package com.arzh.vexor.dynamicfix.common.mixin.perf.smart_ingredient_sync;

import com.arzh.vexor.dynamicfix.neoforge.packet.SmartIngredientSyncPayload;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.crafting.Ingredient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A plain tag ingredient normally syncs as its flattened stack list. When
 * the client understands the compact form, it is sent as a -2 marker plus
 * the tag id instead, and rebuilt from the tag on the other side.
 */
@Mixin(targets = {"net/minecraft/world/item/crafting/Ingredient$1"})
public abstract class IngredientMixin {
    private static final int TAG_MARKER = -2;

    @Inject(method = "encode(Lnet/minecraft/network/RegistryFriendlyByteBuf;Lnet/minecraft/world/item/crafting/Ingredient;)V",
            at = @At(value = "FIELD",
                    target = "Lnet/minecraft/world/item/ItemStack;LIST_STREAM_CODEC:Lnet/minecraft/network/codec/StreamCodec;"),
            cancellable = true)
    private void dynamicfix$encodeAsTag(RegistryFriendlyByteBuf buf, Ingredient ingredient, CallbackInfo ci) {
        if (!SmartIngredientSyncPayload.CLIENT_HAS_SMART_INGREDIENT_SYNC.get() || ingredient.isCustom()) {
            return;
        }
        Ingredient.Value[] values = ingredient.getValues();
        if (values.length != 1 || !(values[0] instanceof Ingredient.TagValue tagValue)) {
            return;
        }
        if (BuiltInRegistries.ITEM.getTag(tagValue.tag()).isEmpty()) {
            return; // unknown tag: keep vanilla flattening
        }
        ci.cancel();
        buf.writeVarInt(TAG_MARKER);
        buf.writeResourceLocation(tagValue.tag().location());
    }

    @Inject(method = "decode(Lnet/minecraft/network/RegistryFriendlyByteBuf;)Lnet/minecraft/world/item/crafting/Ingredient;",
            at = @At("HEAD"), cancellable = true, remap = false)
    private void dynamicfix$decodeTagForm(RegistryFriendlyByteBuf buf,
                                          CallbackInfoReturnable<Ingredient> cir) {
        int start = buf.readerIndex();
        if (buf.readVarInt() != TAG_MARKER) {
            buf.readerIndex(start);
            return;
        }
        cir.setReturnValue(Ingredient.of(TagKey.create(Registries.ITEM, buf.readResourceLocation())));
    }
}
