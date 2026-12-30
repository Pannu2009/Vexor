package com.arzh.vexor.dynamicfix.core;

import com.arzh.vexor.dynamicfix.annotation.FeatureLevel;
import com.arzh.vexor.dynamicfix.core.config.BuiltInOptions;
import com.arzh.vexor.dynamicfix.core.config.DynamicFixEarlyConfig;
import com.arzh.vexor.dynamicfix.core.config.Option;
import com.arzh.vexor.dynamicfix.core.config.OptionType;
import com.arzh.vexor.dynamicfix.core.launchplugin.CoreLaunchPluginService;
import com.arzh.vexor.dynamicfix.platform.DynamicFixPlatformHooks;
import com.arzh.vexor.dynamicfix.world.ThreadDumper;
import com.google.common.collect.ImmutableSet;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.mixin.transformer.meta.MixinMerged;

import java.io.File;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;

/**
 * Mixin config plugin: loads the early option file once, decides which
 * mixins apply, and runs the blockstate-cache ASM scan after application.
 */
public class DynamicFixMixinPlugin implements IMixinConfigPlugin {
    private static final String MIXIN_PACKAGE_ROOT = "com.arzh.vexor.dynamicfix.mixin.";
    private static final String BLOCKSTATE_CACHE_MIXIN =
            "com.arzh.vexor.dynamicfix.common.mixin.perf.reduce_blockstate_cache_rebuilds.BlockStateBaseMixin";
    private static final Set<String> CACHE_INIT_NAMES =
            ImmutableSet.of("m_60611_", "func_215692_c", "method_26200", "initCache");
    private static final Set<String> CACHE_HOOK_EXEMPT =
            ImmutableSet.of("getFluidState", "method_26227", "m_60819_", "func_204520_s");

    public final Logger logger = LogManager.getLogger("vexor");
    public DynamicFixEarlyConfig config = null;
    public static DynamicFixMixinPlugin instance;

    public DynamicFixMixinPlugin() {
        // Touch platform options first so they are read on a single thread.
        DynamicFixPlatformHooks.INSTANCE.getCustomModOptions();
        if (instance != null) {
            return;
        }
        try {
            this.config = DynamicFixEarlyConfig.load(new File("./config/vexor-fixes-mixins.properties"));
        } catch (Exception failure) {
            throw new RuntimeException("Could not load configuration file for vexor", failure);
        }
        instance = this;
        this.logger.info("Loaded configuration file for vexor {}: {} options available, {} override(s) found",
                DynamicFixPlatformHooks.INSTANCE.getVersionString(),
                this.config.getOptionCount(), this.config.getOptionOverrideCount());
        if (activeFeatureLevel() != FeatureLevel.GA) {
            this.logger.warn("vexor stability level is set to {}. Features at this level may be unstable or cause crashes.",
                    activeFeatureLevel());
        }
        this.reportOverrides();
        if (DynamicFixEarlyConfig.OPTIFINE_PRESENT) {
            this.logger.fatal("OptiFine detected. Use of vexor with OptiFine is not supported due to its impact on launch time and breakage of Forge features.");
        }
        this.applyNashornWorkaroundIfNeeded();
        // The plugin constructor is a safe early point to patch the classloader.
        DynamicFixPlatformHooks.INSTANCE.injectPlatformSpecificHacks();
        this.startThreadDumpLoopIfEnabled();
        if (DynamicFixPlatformHooks.INSTANCE.isClient()
                && this.isOptionEnabled("perf.thread_priorities.AdjustThreadCount")) {
            this.sizeBackgroundPool();
        }
    }

    private void reportOverrides() {
        for (Option<?> option : this.config.getOptionMap().values()) {
            if (!option.isOverridden()) {
                continue;
            }
            String source;
            if (option.isUserDefined()) {
                source = "user configuration";
            } else if (!DynamicFixPlatformHooks.INSTANCE.isEarlyLoadingNormally()) {
                source = "load error";
            } else if (option.isModDefined()) {
                source = "mods [" + String.join(", ", option.getDefiningMods()) + "]";
            } else {
                source = "[unknown]";
            }
            this.logger.warn("Option '{}' overriden (by {}) to '{}'",
                    option.getName(), source, option.getValue());
        }
    }

    private void applyNashornWorkaroundIfNeeded() {
        try {
            Class.forName("sun.misc.Unsafe")
                    .getDeclaredMethod("defineAnonymousClass", Class.class, byte[].class, Object[].class);
        } catch (ReflectiveOperationException | NullPointerException missing) {
            this.logger.info("Applying Nashorn fix");
            Properties properties = System.getProperties();
            properties.setProperty("nashorn.args",
                    properties.getProperty("nashorn.args", "") + " --anonymous-classes=false");
        }
    }

    private void startThreadDumpLoopIfEnabled() {
        if (!this.isOptionEnabled("feature.spam_thread_dump.ThreadDumper")) {
            return;
        }
        ThreadDumper.obtainThreadDump(); // trigger classloading now
        Thread dumper = new Thread(() -> {
            while (true) {
                try {
                    Thread.sleep(60000);
                    this.logger.info("------ DEBUG THREAD DUMP (occurs every 60 seconds) ------");
                    this.logger.info(ThreadDumper.obtainThreadDump());
                } catch (InterruptedException | RuntimeException ignored) {
                }
            }
        });
        dumper.setDaemon(true);
        dumper.start();
    }

    private void sizeBackgroundPool() {
        if (System.getProperty("max.bg.threads") != null) {
            return; // an explicit user setting wins
        }
        // Reserve cores for the server, client and GC threads.
        int cores = Runtime.getRuntime().availableProcessors();
        int backgroundCores = Math.min(cores, Math.max(1, cores - 3));
        this.logger.info("Configuring Minecraft's max.bg.threads option with {} threads", backgroundCores);
        System.setProperty("max.bg.threads", String.valueOf(backgroundCores));
    }

    @Override
    public void onLoad(String mixinPackage) {
        CoreLaunchPluginService.install();
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        String sanitized = DynamicFixEarlyConfig.sanitize(mixinClassName);
        if (!sanitized.startsWith(MIXIN_PACKAGE_ROOT)) {
            this.logger.error("Expected mixin '{}' to start with package root '{}', treating as foreign and disabling!",
                    sanitized, MIXIN_PACKAGE_ROOT);
            return false;
        }
        String mixin = sanitized.substring(MIXIN_PACKAGE_ROOT.length());
        if (!instance.isOptionEnabled(mixin)) {
            this.logger.debug("Skipping mixin {}: disabled by configuration", mixin);
            return false;
        }
        String disabledBecauseMod = instance.config.getPermanentlyDisabledMixins().get(mixin);
        if (disabledBecauseMod != null) {
            this.logger.debug("Skipping mixin {}: disabled for mod compat ({})", mixin, disabledBecauseMod);
            return false;
        }
        this.logger.debug("Applying mixin {}", mixin);
        return true;
    }

    public boolean isOptionEnabled(String mixin) {
        Option<?> option = instance.config.getEffectiveOptionForMixin(mixin);
        if (option == null) {
            String message = "No rules matched mixin '{}', treating as foreign and disabling!";
            if (DynamicFixPlatformHooks.INSTANCE.isDevEnv()) {
                this.logger.error(message, mixin);
            } else {
                this.logger.debug(message, mixin);
            }
            return false;
        }
        return option.getType() == OptionType.BOOLEAN && option.asBoolean().getValue();
    }

    public <T> T getOptionValue(String optionName, Class<T> type) {
        DynamicFixMixinPlugin owner = instance != null ? instance : this;
        return owner.config.getOptionValue(optionName, type);
    }

    public static FeatureLevel activeFeatureLevel() {
        return instance.getOptionValue(BuiltInOptions.STABILITY_LEVEL, FeatureLevel.class);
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
        if (mixinClassName.equals(BLOCKSTATE_CACHE_MIXIN)) {
            try {
                this.injectCachePopulationHooks(targetClass);
            } catch (RuntimeException failure) {
                instance.logger.error("Applying blockstate cache ASM patch failed", failure);
            }
        }
        DynamicFixPlatformHooks.INSTANCE.applyASMTransformers(mixinClassName, targetClass);
    }

    /**
     * Finds fields the cache-init path writes, then prepends a cache-population
     * call to merged injector methods that read those fields, so they never
     * observe an unbuilt cache. Injectors the init path itself calls, and a
     * small whitelist, are left alone to avoid recursion.
     */
    private void injectCachePopulationHooks(ClassNode targetClass) {
        Map<String, MethodNode> methodsByName = new HashMap<>();
        Map<String, MethodNode> injectors = new HashMap<>();
        Map<String, String> injectorOrigin = new HashMap<>();
        String mergedDescriptor = Type.getDescriptor(MixinMerged.class);

        for (MethodNode method : targetClass.methods) {
            if ((method.access & Opcodes.ACC_STATIC) != 0) {
                continue;
            }
            methodsByName.put(method.name, method);
            Set<AnnotationNode> mergedMarks = new HashSet<>();
            collectMergedMarks(method.invisibleAnnotations, mergedDescriptor, mergedMarks);
            collectMergedMarks(method.visibleAnnotations, mergedDescriptor, mergedMarks);
            if (!mergedMarks.isEmpty()) {
                injectors.put(method.name, method);
                for (AnnotationNode mark : mergedMarks) {
                    String origin = annotationValue(mark, "mixin");
                    if (origin != null) {
                        injectorOrigin.put(method.name, origin);
                    }
                }
            }
        }

        Set<String> calledFromCacheInit = injectorsCalledByCacheInit(targetClass, injectors.keySet());
        Set<String> cacheWrittenFields = fieldsWrittenBy(targetClass, methodsByName,
                reachableFrom(targetClass, methodsByName, injectors, calledFromCacheInit));

        injectors.forEach((name, method) -> {
            if (CACHE_HOOK_EXEMPT.contains(name) || calledFromCacheInit.contains(name)) {
                return;
            }
            if (!readsAnyField(method, cacheWrittenFields)) {
                return;
            }
            instance.logger.info("Injecting BlockStateBase cache population hook into {} from {}",
                    name, injectorOrigin.getOrDefault(name, "[unknown mixin]"));
            InsnList hook = new InsnList();
            hook.add(new VarInsnNode(Opcodes.ALOAD, 0));
            hook.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, targetClass.name,
                    "dynamicfix$rebuildIfStale", "()V"));
            method.instructions.insert(hook);
        });
    }

    private static void collectMergedMarks(List<AnnotationNode> annotations, String descriptor,
                                             Set<AnnotationNode> sink) {
        if (annotations == null) {
            return;
        }
        for (AnnotationNode annotation : annotations) {
            if (descriptor.equals(annotation.desc)) {
                sink.add(annotation);
            }
        }
    }

    private static String annotationValue(AnnotationNode annotation, String key) {
        if (annotation.values == null) {
            return null;
        }
        for (int i = 0; i + 1 < annotation.values.size(); i += 2) {
            if (Objects.equals(annotation.values.get(i), key)) {
                return (String) annotation.values.get(i + 1);
            }
        }
        return null;
    }

    private static Set<String> injectorsCalledByCacheInit(ClassNode targetClass, Set<String> injectorNames) {
        Set<String> called = new HashSet<>();
        for (MethodNode method : targetClass.methods) {
            if ((method.access & Opcodes.ACC_STATIC) != 0 || !CACHE_INIT_NAMES.contains(method.name)) {
                continue;
            }
            for (AbstractInsnNode insn : method.instructions) {
                if (insn instanceof MethodInsnNode call
                        && call.owner.equals(targetClass.name)
                        && injectorNames.contains(call.name)) {
                    called.add(call.name);
                }
            }
            break; // only the first cache-init method counts
        }
        return called;
    }

    /** Injectors the cache-init path calls, plus everything they reach on the same class. */
    private static Map<String, MethodNode> reachableFrom(ClassNode targetClass,
                                                           Map<String, MethodNode> methodsByName,
                                                           Map<String, MethodNode> injectors,
                                                           Set<String> seeds) {
        Map<String, MethodNode> reached = new HashMap<>();
        seeds.forEach(name -> reached.put(name, injectors.get(name)));
        ArrayDeque<String> pending = new ArrayDeque<>(reached.keySet());
        Set<String> expanded = new HashSet<>();
        while (!pending.isEmpty()) {
            String name = pending.removeFirst();
            if (!expanded.add(name)) {
                continue;
            }
            MethodNode method = reached.get(name);
            if (method == null) {
                continue;
            }
            for (AbstractInsnNode insn : method.instructions) {
                if (insn instanceof MethodInsnNode call && call.owner.equals(targetClass.name)) {
                    MethodNode callee = methodsByName.get(call.name);
                    if (callee != null && reached.put(call.name, callee) == null) {
                        pending.addLast(call.name);
                    }
                }
            }
        }
        return reached;
    }

    private static Set<String> fieldsWrittenBy(ClassNode targetClass, Map<String, MethodNode> methodsByName,
                                                 Map<String, MethodNode> writers) {
        Set<String> fields = new HashSet<>();
        for (MethodNode method : writers.values()) {
            for (AbstractInsnNode insn : method.instructions) {
                if (insn instanceof FieldInsnNode access
                        && access.getOpcode() == Opcodes.PUTFIELD
                        && access.owner.equals(targetClass.name)) {
                    fields.add(access.name);
                }
            }
        }
        return fields;
    }

    private static boolean readsAnyField(MethodNode method, Set<String> fieldNames) {
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof FieldInsnNode access
                    && access.getOpcode() == Opcodes.GETFIELD
                    && fieldNames.contains(access.name)) {
                return true;
            }
        }
        return false;
    }
}
