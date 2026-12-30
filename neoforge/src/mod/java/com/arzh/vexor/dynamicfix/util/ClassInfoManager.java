package com.arzh.vexor.dynamicfix.util;

import com.arzh.vexor.dynamicfix.DynamicFix;
import com.arzh.vexor.dynamicfix.core.DynamicFixMixinPlugin;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.logging.ILogger;
import org.spongepowered.asm.logging.LoggerAdapterDefault;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.mixin.transformer.ClassInfo;
import org.spongepowered.asm.service.MixinServiceAbstract;

/**
 * After startup the mixin framework's class-info cache and the class nodes
 * held by mixin metadata are dead weight. This empties both, once, on the
 * reload executor. The audit logger is silenced while doing so (the audit
 * pass itself is what forces lazy class info to materialise) and restored
 * afterwards.
 */
public class ClassInfoManager {
    private static boolean alreadyCleared;

    private static final List<Runnable> LOGGER_RESTORES = new ArrayList<>();

    public static void clear() {
        if (alreadyCleared
                || !DynamicFixMixinPlugin.instance
                        .isOptionEnabled("perf.clear_mixin_classinfo.ClassInfoManager")) {
            return;
        }
        alreadyCleared = true;
        DynamicFix.resourceReloadExecutor().execute(ClassInfoManager::clearNow);
    }

    private static Field openField(Class<?> owner, String name) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void silenceAuditLogger(Map<String, ILogger> loggers) {
        ILogger previous = loggers.put("mixin.audit", new LoggerAdapterDefault("mixin.audit"));
        LOGGER_RESTORES.add(() -> loggers.put("mixin.audit", previous));
    }

    @SuppressWarnings("unchecked")
    private static void silenceAuditLoggers() throws ReflectiveOperationException {
        silenceAuditLogger((Map<String, ILogger>)
                openField(MixinServiceAbstract.class, "loggers").get(null));
        Class<?> fabricLogger;
        try {
            fabricLogger = Class.forName("net.fabricmc.loader.impl.knot.MixinLogger");
        } catch (Throwable notFabric) {
            return;
        }
        silenceAuditLogger((Map<String, ILogger>)
                openField(fabricLogger, "LOGGER_MAP").get(null));
    }

    @SuppressWarnings("unchecked")
    private static void clearNow() {
        Map<String, ClassInfo> classInfoCache;
        Field mixinField;
        Field stateField;
        Field classNodeField;
        try {
            silenceAuditLoggers();
            classInfoCache = (Map<String, ClassInfo>) openField(ClassInfo.class, "cache").get(null);
            mixinField = openField(ClassInfo.class, "mixin");
            Class<?> stateClass =
                    Class.forName("org.spongepowered.asm.mixin.transformer.MixinInfo$State");
            stateField = openField(
                    Class.forName("org.spongepowered.asm.mixin.transformer.MixinInfo"), "state");
            classNodeField = openField(stateClass, "classNode");
        } catch (ReflectiveOperationException | RuntimeException failure) {
            failure.printStackTrace();
            return;
        }

        MixinEnvironment.getDefaultEnvironment().audit();
        try {
            ClassNode blankNode = new ClassNode();
            for (Map.Entry<String, ClassInfo> entry
                    : new ArrayList<>(classInfoCache.entrySet())) {
                if (entry.getKey().equals("java/lang/Object")) {
                    continue; // the one entry later lookups still expect
                }
                ClassInfo info = entry.getValue();
                if (info != null) {
                    try {
                        if (info.isMixin()) {
                            IMixinInfo mixinInfo = (IMixinInfo) mixinField.get(info);
                            Object state = stateField.get(mixinInfo);
                            if (state != null) {
                                classNodeField.set(state, blankNode);
                            }
                        }
                    } catch (ReflectiveOperationException | RuntimeException failure) {
                        failure.printStackTrace();
                    }
                }
                classInfoCache.remove(entry.getKey());
            }
        } catch (RuntimeException failure) {
            failure.printStackTrace();
        }
        LOGGER_RESTORES.forEach(Runnable::run);
        LOGGER_RESTORES.clear();
        DynamicFix.LOGGER.warn("Cleared mixin data structures");
    }
}
