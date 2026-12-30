package com.arzh.vexor.dynamicfix.core.config;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

/**
 * One toggleable fix. Options form a tree through their parent; a boolean
 * parent switched off disables its whole subtree. A value can come from the
 * defaults, the user, or another mod asking for an override — the last two
 * are tracked so the config screen can explain where a value came from.
 * Writing the value it already holds is a no-op and records nothing.
 */
public class Option<T> {
    private final String name;
    private final OptionType<T> type;

    private T currentValue;
    private boolean setByUser;
    private Set<String> overridingMods;
    private Option<?> parent;

    public Option(String name, OptionType<T> type, T value, boolean userDefined) {
        this.name = name;
        this.type = type;
        this.currentValue = value;
        this.setByUser = userDefined;
    }

    public OptionType<T> getType() {
        return this.type;
    }

    public T getValue() {
        return this.currentValue;
    }

    public void setValue(T value, boolean userDefined) {
        if (!Objects.equals(this.currentValue, value)) {
            this.currentValue = value;
            this.setByUser = userDefined;
        }
    }

    public void addModOverride(T value, String modId) {
        if (Objects.equals(this.currentValue, value)) {
            return;
        }
        this.currentValue = value;
        if (this.overridingMods == null) {
            this.overridingMods = new LinkedHashSet<>();
        }
        this.overridingMods.add(modId);
    }

    public String getSerializedValue() {
        return this.type.serialize(this.currentValue);
    }

    public void setFromString(String value, boolean userDefined) {
        setValue(this.type.parse(value), userDefined);
    }

    @SuppressWarnings("unchecked")
    public <U> Option<U> asType(Class<U> type) {
        if (this.type.type() != type) {
            throw new IllegalStateException(
                    "Option '" + this.name + "' is not an option of type " + type.getName());
        }
        return (Option<U>) this;
    }

    public Option<Boolean> asBoolean() {
        return asType(Boolean.class);
    }

    public void setParent(Option<?> option) {
        this.parent = option;
    }

    public Option<?> getParent() {
        return this.parent;
    }

    public int getDepth() {
        int depth = 0;
        for (Option<?> ancestor = this.parent; ancestor != null; ancestor = ancestor.parent) {
            depth++;
        }
        return depth;
    }

    /**
     * True when some boolean ancestor is off. The walk stops at the first
     * non-boolean ancestor: only a chain of boolean parents can disable.
     */
    public boolean isEffectivelyDisabledByParent() {
        for (Option<?> ancestor = this.parent; ancestor != null; ancestor = ancestor.parent) {
            if (ancestor.type != OptionType.BOOLEAN) {
                return false;
            }
            if (!ancestor.asBoolean().getValue()) {
                return true;
            }
        }
        return false;
    }

    public boolean isOverridden() {
        return isUserDefined() || isModDefined();
    }

    public boolean isUserDefined() {
        return this.setByUser;
    }

    public boolean isModDefined() {
        return this.overridingMods != null;
    }

    public String getName() {
        return this.name;
    }

    /** Name with the parent's dotted prefix stripped. */
    public String getSelfName() {
        return this.parent == null
                ? this.name
                : this.name.substring(this.parent.getName().length() + 1);
    }

    public Collection<String> getDefiningMods() {
        return this.overridingMods == null
                ? Collections.emptyList()
                : Collections.unmodifiableCollection(this.overridingMods);
    }
}
