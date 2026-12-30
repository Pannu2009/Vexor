package com.arzh.vexor.memoryfix.mixin.config;

import com.arzh.vexor.debugmodule.SafeMode;
import com.arzh.vexor.memoryfix.util.Constants;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.MixinService;

import java.io.IOException;
import java.util.List;
import java.util.Set;

public abstract class MemoryFixMixinConfig implements IMixinConfigPlugin {
    protected static final Logger LOGGER = LogManager.getLogger("vexor-MemoryMixin");

    private static final boolean HAS_CHRONICTICK = hasClass("com.arzh.vexor.chronictick.ChronicTickInit");
    private static final String STATE_HOLDER_MIXIN =
            "com.arzh.vexor.memoryfix.mixin.fastmap.FastMapStateHolderMixin";
    private static final String CONCRETE_MAP = "it/unimi/dsi/fastutil/objects/Reference2ObjectArrayMap";
    private static final String MAP_INTERFACE = "it/unimi/dsi/fastutil/objects/Reference2ObjectMap";

    private final MemoryFixConfig.Option enableOption;
    private final TickSupportState tickState;
    private final boolean optIn;
    private String prefix;

    protected MemoryFixMixinConfig(MemoryFixConfig.Option enableOption,
                                   TickSupportState tickCompat, boolean optIn) {
        this.enableOption = enableOption;
        this.tickState = tickCompat;
        this.optIn = optIn;
    }

    protected MemoryFixMixinConfig(MemoryFixConfig.Option enableOption) {
        this(enableOption, TickSupportState.NO_CONFLICT, false);
    }

    @Override
    public void onLoad(String mixinPackage) {
        this.prefix = mixinPackage + ".";
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (prefix == null || !mixinClassName.startsWith(prefix)) {
            throw new IllegalStateException("Unexpected prefix on " + mixinClassName);
        }
        if (SafeMode.isEnabled()) {
            return false;
        }
        if (!enableOption.isEnabled()) {
            if (!optIn) {
                LOGGER.warn("Mixin " + mixinClassName + " is disabled by config");
            }
            return false;
        }
        if (!tickState.shouldApply()) {
            LOGGER.warn("Mixin " + mixinClassName
                    + " is disabled automatically as the tick engine is present");
            return false;
        }
        if (optIn) {
            LOGGER.warn("Opt-in mixin {} is enabled by config", mixinClassName);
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
    public void preApply(String targetClassName, ClassNode targetClass,
                         String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass,
                          String mixinClassName, IMixinInfo mixinInfo) {
        if (STATE_HOLDER_MIXIN.equals(mixinClassName)) {
            widenValuesFieldType(targetClass);
        }
    }

    private void widenValuesFieldType(ClassNode targetClass) {
        String fieldName = Constants.PLATFORM_HOOKS.computeStateHolderValuesName();
        FieldNode field = findField(targetClass, fieldName);
        field.desc = field.desc.replace(CONCRETE_MAP, MAP_INTERFACE);
        if (field.signature != null) {
            field.signature = field.signature.replace(CONCRETE_MAP, MAP_INTERFACE);
        }
        for (MethodNode method : targetClass.methods) {
            for (AbstractInsnNode insn : method.instructions) {
                if (insn instanceof FieldInsnNode fieldInsn && fieldInsn.name.equals(fieldName)) {
                    fieldInsn.desc = fieldInsn.desc.replace(CONCRETE_MAP, MAP_INTERFACE);
                } else if (insn.getOpcode() == Opcodes.INVOKEVIRTUAL
                        && insn instanceof MethodInsnNode call && call.owner.contains(CONCRETE_MAP)) {
                    call.owner = call.owner.replace(CONCRETE_MAP, MAP_INTERFACE);
                    call.setOpcode(Opcodes.INVOKEINTERFACE);
                    call.itf = true;
                } else if (insn.getOpcode() == Opcodes.CHECKCAST
                        && insn instanceof TypeInsnNode cast) {
                    cast.desc = cast.desc.replace(CONCRETE_MAP, MAP_INTERFACE);
                }
            }
        }
    }

    private FieldNode findField(ClassNode clazz, String fieldName) {
        StringBuilder available = new StringBuilder();
        for (FieldNode field : clazz.fields) {
            if (field.name.equals(fieldName)) {
                return field;
            }
            if (available.length() > 0) {
                available.append(", ");
            }
            available.append(field.name);
        }
        throw new RuntimeException("Failed to find field with name " + fieldName + " in "
                + clazz.name + ", available fields are "
                + (available.length() == 0 ? "[None]" : available.toString()));
    }

    private static boolean hasClass(String name) {
        try {
            MixinService.getService().getBytecodeProvider().getClassNode(name);
            return true;
        } catch (ClassNotFoundException | IOException e) {
            return false;
        }
    }

    protected enum TickSupportState {
        NO_CONFLICT,
        INCOMPATIBLE;

        private boolean shouldApply() {
            return this == NO_CONFLICT || !HAS_CHRONICTICK;
        }
    }
}
