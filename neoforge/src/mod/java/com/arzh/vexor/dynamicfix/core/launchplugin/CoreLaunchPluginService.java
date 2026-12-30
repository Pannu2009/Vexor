package com.arzh.vexor.dynamicfix.core.launchplugin;

import com.arzh.vexor.dynamicfix.DynamicFix;
import com.arzh.vexor.dynamicfix.core.launchplugin.transformer.CapabilityProviderTransformer;
import cpw.mods.modlauncher.LaunchPluginHandler;
import cpw.mods.modlauncher.Launcher;
import cpw.mods.modlauncher.serviceapi.ILaunchPluginService;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.ClassNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Launch-plugin entry that runs our ASM transformers. It is installed by
 * splicing an instance into ModLauncher's plugin map reflectively, because
 * the service is needed before normal service discovery would find it.
 */
public class CoreLaunchPluginService implements ILaunchPluginService {
    private static final Logger LOGGER = LoggerFactory.getLogger("VexorLaunchPlugin");

    private static final EnumSet<Phase> RUN_AFTER = EnumSet.of(Phase.AFTER);
    private static final EnumSet<Phase> SKIP = EnumSet.noneOf(Phase.class);

    private static final Map<String, Transformer> BY_CLASS_NAME = Map.of(
            "net.minecraftforge.common.capabilities.CapabilityProvider",
            new CapabilityProviderTransformer());

    public static void install() {
        try {
            LaunchPluginHandler handler = (LaunchPluginHandler) readField(
                    Launcher.class, "launchPlugins", Launcher.INSTANCE);
            @SuppressWarnings("unchecked")
            Map<String, ILaunchPluginService> registered = (Map<String, ILaunchPluginService>)
                    readField(LaunchPluginHandler.class, "plugins", handler);

            CoreLaunchPluginService service = new CoreLaunchPluginService();
            Map<String, ILaunchPluginService> updated = new LinkedHashMap<>(registered);
            updated.put(service.name(), service);
            writeField(LaunchPluginHandler.class, "plugins", handler, updated);
        } catch (Exception failure) {
            LOGGER.error("Error installing launch plugin service", failure);
        }
    }

    private static Object readField(Class<?> owner, String name, Object target)
            throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    private static void writeField(Class<?> owner, String name, Object target, Object value)
            throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    @Override
    public String name() {
        return DynamicFix.MODID;
    }

    @Override
    public EnumSet<Phase> handlesClass(Type classType, boolean isEmpty) {
        boolean wanted = !isEmpty && BY_CLASS_NAME.containsKey(classType.getClassName());
        return wanted ? RUN_AFTER : SKIP;
    }

    @Override
    public int processClassWithFlags(Phase phase, ClassNode classNode, Type classType, String reason) {
        if (classNode == null) {
            return 0;
        }
        Transformer transformer = BY_CLASS_NAME.get(classType.getClassName());
        return transformer == null ? 0 : transformer.transform(classNode);
    }

    public interface Transformer {
        int transform(ClassNode node);
    }
}
