package com.arzh.vexor.cullforge.api.model;

import com.google.gson.JsonArray;
import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import net.minecraft.util.GsonHelper;
import org.joml.Vector3f;

import java.lang.reflect.Type;

public class CullShapeElement {
    public final Vector3f from;
    public final Vector3f to;

    public CullShapeElement(Vector3f from, Vector3f to) {
        this.from = from;
        this.to = to;
    }

    public static class Deserializer implements JsonDeserializer<CullShapeElement> {
        public Deserializer() {
        }

        @Override
        public CullShapeElement deserialize(JsonElement jsonElement, Type type,
                                            JsonDeserializationContext jsonContext) throws JsonParseException {
            JsonObject object = jsonElement.getAsJsonObject();
            return new CullShapeElement(readCorner(object, "from"), readCorner(object, "to"));
        }

        private Vector3f readCorner(JsonObject object, String name) {
            JsonArray values = GsonHelper.getAsJsonArray(object, name);
            if (values.size() != 3) {
                throw new JsonParseException("Expected 3 " + name + " values, found: " + values.size());
            }
            Vector3f corner = new Vector3f(
                    GsonHelper.convertToFloat(values.get(0), name + "[0]"),
                    GsonHelper.convertToFloat(values.get(1), name + "[1]"),
                    GsonHelper.convertToFloat(values.get(2), name + "[2]"));
            for (int axis = 0; axis < 3; axis++) {
                float component = corner.get(axis);
                if (component < -16.0F || component > 32.0F) {
                    throw new JsonParseException("'" + name + "' specifier exceeds the allowed boundaries: " + corner);
                }
            }
            return corner;
        }
    }
}
