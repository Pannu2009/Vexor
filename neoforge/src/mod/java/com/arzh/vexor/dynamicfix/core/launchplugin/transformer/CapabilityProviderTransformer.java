package com.arzh.vexor.dynamicfix.core.launchplugin.transformer;

import com.arzh.vexor.dynamicfix.core.launchplugin.CoreLaunchPluginService;
import cpw.mods.modlauncher.serviceapi.ILaunchPluginService;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.VarInsnNode;

/**
 * Two capability providers that are both still lazy (never initialised), of
 * the same class and carrying equal lazy data are trivially compatible, so
 * the compatibility check can answer immediately instead of forcing both to
 * initialise. A small static helper encoding that test is woven into the
 * provider class and consulted at the head of the check.
 */
public class CapabilityProviderTransformer implements CoreLaunchPluginService.Transformer {
    private static final String PROVIDER = "net/minecraftforge/common/capabilities/CapabilityProvider";
    private static final String HELPER = "dynamicfix$bothStillLazyAndEqual";
    private static final String HELPER_DESC = "(L" + PROVIDER + ";L" + PROVIDER + ";)Z";
    private static final String CHECK_DESC = "(L" + PROVIDER + ";)Z";

    @Override
    public int transform(ClassNode node) {
        for (MethodNode method : node.methods) {
            if (method.name.equals("areCapsCompatible") && method.desc.equals(CHECK_DESC)) {
                method.instructions.insert(shortCircuitPrologue());
                node.methods.add(buildHelper());
                break;
            }
        }
        return ILaunchPluginService.ComputeFlags.COMPUTE_FRAMES;
    }

    /** if (helper(this, other)) return true; */
    private static InsnList shortCircuitPrologue() {
        LabelNode fallThrough = new LabelNode();
        InsnList code = new InsnList();
        code.add(new VarInsnNode(Opcodes.ALOAD, 0));
        code.add(new VarInsnNode(Opcodes.ALOAD, 1));
        code.add(new MethodInsnNode(Opcodes.INVOKESTATIC, PROVIDER, HELPER, HELPER_DESC, false));
        code.add(new JumpInsnNode(Opcodes.IFEQ, fallThrough));
        code.add(new InsnNode(Opcodes.ICONST_1));
        code.add(new InsnNode(Opcodes.IRETURN));
        code.add(fallThrough);
        return code;
    }

    private static MethodNode buildHelper() {
        MethodNode helper = new MethodNode(
                Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC, HELPER, HELPER_DESC, null, null);
        LabelNode reject = new LabelNode();
        InsnList code = helper.instructions;

        // Both sides must be lazy and untouched.
        for (int slot = 0; slot <= 1; slot++) {
            emitFieldLoad(code, slot, "isLazy", "Z");
            code.add(new JumpInsnNode(Opcodes.IFEQ, reject));
            emitFieldLoad(code, slot, "initialized", "Z");
            code.add(new JumpInsnNode(Opcodes.IFNE, reject));
        }
        // Same concrete class...
        emitClassOf(code, 1);
        emitClassOf(code, 0);
        code.add(new JumpInsnNode(Opcodes.IF_ACMPNE, reject));
        // ...and equal lazy data.
        emitFieldLoad(code, 0, "lazyData", "Lnet/minecraft/nbt/CompoundTag;");
        emitFieldLoad(code, 1, "lazyData", "Lnet/minecraft/nbt/CompoundTag;");
        code.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/util/Objects", "equals",
                "(Ljava/lang/Object;Ljava/lang/Object;)Z", false));
        code.add(new JumpInsnNode(Opcodes.IFEQ, reject));

        code.add(new InsnNode(Opcodes.ICONST_1));
        code.add(new InsnNode(Opcodes.IRETURN));
        code.add(reject);
        code.add(new InsnNode(Opcodes.ICONST_0));
        code.add(new InsnNode(Opcodes.IRETURN));

        helper.maxLocals = 2;
        helper.maxStack = 2;
        return helper;
    }

    private static void emitFieldLoad(InsnList code, int slot, String name, String descriptor) {
        code.add(new VarInsnNode(Opcodes.ALOAD, slot));
        code.add(new FieldInsnNode(Opcodes.GETFIELD, PROVIDER, name, descriptor));
    }

    private static void emitClassOf(InsnList code, int slot) {
        code.add(new VarInsnNode(Opcodes.ALOAD, slot));
        code.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Object", "getClass",
                "()Ljava/lang/Class;", false));
    }
}
