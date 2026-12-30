package com.arzh.vexor.dynamicfix.entity;

import it.unimi.dsi.fastutil.Hash;
import it.unimi.dsi.fastutil.objects.ObjectOpenCustomHashSet;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;

/**
 * Interns plain attribute instances: two instances for the same attribute
 * with the same base value and modifiers are interchangeable, so only one
 * copy needs to stay alive.
 */
public final class AttributeInstanceTemplates {
    private static final Hash.Strategy<AttributeInstance> IDENTITY_OF_PARTS = new Hash.Strategy<>() {
        @Override
        public int hashCode(AttributeInstance instance) {
            if (instance == null) {
                return 0;
            }
            int hash = System.identityHashCode(instance.getAttribute());
            hash = hash * 31 + Double.hashCode(instance.getBaseValue());
            return hash * 31 + instance.getModifiers().hashCode();
        }

        @Override
        public boolean equals(AttributeInstance left, AttributeInstance right) {
            if (left == right) {
                return true;
            }
            if (left == null || right == null) {
                return false;
            }
            return left.getAttribute() == right.getAttribute()
                    && left.getBaseValue() == right.getBaseValue()
                    && left.getModifiers().equals(right.getModifiers());
        }
    };

    private static final ObjectOpenCustomHashSet<AttributeInstance> INTERNED =
            new ObjectOpenCustomHashSet<>(IDENTITY_OF_PARTS);

    private AttributeInstanceTemplates() {
    }

    public static AttributeInstance intern(AttributeInstance candidate) {
        // Subclasses may carry extra state, so only the exact class is shared.
        if (candidate == null || candidate.getClass() != AttributeInstance.class) {
            return candidate;
        }
        synchronized (INTERNED) {
            return INTERNED.addOrGet(candidate);
        }
    }
}
