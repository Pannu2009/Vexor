package com.arzh.vexor.cullforge;

import com.arzh.vexor.cullforge.config.ConfigUpdater;
import com.arzh.vexor.cullforge.config.CullForgeConfig;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonSerializationContext;
import com.google.gson.JsonSerializer;
import it.unimi.dsi.fastutil.objects.Object2BooleanOpenHashMap;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.lang.reflect.Type;
import java.util.ArrayList;

public class CullForge {
    public static int CURRENT_VERSION = 1;
    public static ModelManager bakedModelManager = null;
    public static BlockRenderDispatcher blockRenderManager = null;
    public static final String MOD_ID = "cullforge";
    public static final TagKey<Block> DONT_CULL =
            TagKey.create(BuiltInRegistries.BLOCK.key(), ResourceLocation.fromNamespaceAndPath(MOD_ID, "dont_cull"));
    public static Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    public static CullForgeConfig CONFIG = new CullForgeConfig();

    private static final File CONFIG_PATH = new File("./config/vexor-culling.json");
    private static final Gson JSON = new GsonBuilder()
            .setPrettyPrinting()
            .registerTypeAdapter(Object2BooleanOpenHashMap.class, new BooleanMapCodec())
            .create();

    public static void init() {
        CONFIG = readConfig();
        ConfigUpdater.updateConfig(CONFIG);
        CONFIG.modCompatibility.defaultReturnValue(CONFIG.useOnModdedBlocksByDefault);
    }

    private static CullForgeConfig readConfig() {
        if (CONFIG_PATH.isFile()) {
            try (FileReader in = new FileReader(CONFIG_PATH)) {
                CullForgeConfig parsed = JSON.fromJson(in, CullForgeConfig.class);
                if (parsed != null) {
                    if (parsed.modCompatibility == null) parsed.modCompatibility = new Object2BooleanOpenHashMap<>();
                    if (parsed.dontCull == null) parsed.dontCull = new ArrayList<>();
                    parsed.dontCull.removeIf(id -> id == null || ResourceLocation.tryParse(id) == null);
                    if (parsed.leavesCullingMode == null) parsed.leavesCullingMode = com.arzh.vexor.cullforge.config.option.LeavesCullingMode.DEFAULT;
                    return parsed;
                }
            } catch (Exception failure) {
                LOGGER.error("Failed to load config/vexor-culling.json, using defaults", failure);
            }
        }
        CullForgeConfig defaults = new CullForgeConfig();
        writeConfig(defaults);
        return defaults;
    }

    public static void saveConfig() {
        writeConfig(CONFIG);
    }

    private static void writeConfig(CullForgeConfig config) {
        try {
            File parent = CONFIG_PATH.getParentFile();
            if (parent != null) parent.mkdirs();
            try (FileWriter out = new FileWriter(CONFIG_PATH)) {
                JSON.toJson(config, out);
            }
        } catch (Exception failure) {
            LOGGER.error("Failed to save config/vexor-culling.json", failure);
        }
    }

    private static final class BooleanMapCodec
            implements JsonSerializer<Object2BooleanOpenHashMap<String>>,
                       JsonDeserializer<Object2BooleanOpenHashMap<String>> {
        @Override
        public JsonElement serialize(Object2BooleanOpenHashMap<String> map, Type type,
                                     JsonSerializationContext context) {
            JsonObject object = new JsonObject();
            map.object2BooleanEntrySet().forEach(entry -> object.addProperty(entry.getKey(), entry.getBooleanValue()));
            return object;
        }

        @Override
        public Object2BooleanOpenHashMap<String> deserialize(JsonElement json, Type type,
                                                             JsonDeserializationContext context)
                throws JsonParseException {
            Object2BooleanOpenHashMap<String> map = new Object2BooleanOpenHashMap<>();
            if (json.isJsonObject()) {
                json.getAsJsonObject().entrySet()
                        .forEach(entry -> map.put(entry.getKey(), entry.getValue().getAsBoolean()));
            }
            return map;
        }
    }
}
