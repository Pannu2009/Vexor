package com.arzh.vexor.cullforge.mixin.models.cullshape;

import com.arzh.vexor.cullforge.api.model.CullShapeElement;
import com.arzh.vexor.cullforge.api.model.ExtendedUnbakedModel;
import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.util.GsonHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;

@Mixin(BlockModel.Deserializer.class)
public class Deserializer_cullShapeMixin {

    @Inject(
            method = "deserialize(Lcom/google/gson/JsonElement;"
                    + "Ljava/lang/reflect/Type;Lcom/google/gson/JsonDeserializationContext;)"
                    + "Lnet/minecraft/client/renderer/block/model/BlockModel;",
            at = @At("RETURN")
    )
    private void cullforge$readCullShapeKeys(JsonElement json, Type type,
                                             JsonDeserializationContext context,
                                             CallbackInfoReturnable<BlockModel> cir) {
        ExtendedUnbakedModel model = (ExtendedUnbakedModel) cir.getReturnValue();
        JsonObject object = json.getAsJsonObject();
        model.cullforge$setCullShapeElements(cullforge$parseCullShapes(context, object));
        if (object.has("useModelShape")) {
            model.cullforge$setUseModelShape(object.get("useModelShape").getAsBoolean());
        }
    }

    @Unique
    private static List<CullShapeElement> cullforge$parseCullShapes(JsonDeserializationContext context,
                                                                    JsonObject object) {
        if (!object.has("cullshapes")) {
            return null;
        }
        List<CullShapeElement> elements = new ArrayList<>();
        for (JsonElement entry : GsonHelper.getAsJsonArray(object, "cullshapes")) {
            elements.add(context.deserialize(entry, CullShapeElement.class));
        }
        return elements;
    }
}
