package com.arzh.vexor.cullforge.api.config.defaults;

import com.arzh.vexor.cullforge.api.config.ConfigOption;
import com.arzh.vexor.cullforge.api.config.ConfigOptionFlag;
import com.arzh.vexor.cullforge.api.config.ConfigOptionImpact;
import com.arzh.vexor.cullforge.api.config.ConfigSliderOption;
import java.util.function.Consumer;
import java.util.function.Supplier;

public class ConfigFloatOption implements ConfigOption<Float>, ConfigSliderOption<Float> {
    private final String translationKey;
    private final Consumer<Float> setter;
    private final Supplier<Float> getter;
    private final Consumer<Float> changed;
    private final Float defaultValue;
    private final ConfigOptionImpact impact;
    private final ConfigOptionFlag flag;
    private final float min;
    private final float max;
    private final float interval;
    private final String stringFormat;

    public ConfigFloatOption(String translationKey, Consumer<Float> setter, Supplier<Float> getter, Consumer<Float> changed, Float defaultValue, ConfigOptionImpact impact, ConfigOptionFlag flag, float min, float max, float interval, String stringFormat) {
        this.translationKey = translationKey;
        this.setter = setter;
        this.getter = getter;
        this.changed = changed;
        this.defaultValue = defaultValue;
        this.impact = impact;
        this.flag = flag;
        this.min = min;
        this.max = max;
        this.interval = interval;
        this.stringFormat = stringFormat;
    }

    @Override
    public String getTranslationKey() {
        return translationKey;
    }

    @Override
    public Consumer<Float> getSetter() {
        return setter;
    }

    @Override
    public Supplier<Float> getGetter() {
        return getter;
    }

    @Override
    public Consumer<Float> getChanged() {
        return changed;
    }

    @Override
    public Float getDefaultValue() {
        return defaultValue;
    }

    @Override
    public ConfigOptionImpact getImpact() {
        return impact;
    }

    @Override
    public ConfigOptionFlag getFlag() {
        return flag;
    }

    @Override
    public Float getMin() {
        return min;
    }

    @Override
    public Float getMax() {
        return max;
    }

    @Override
    public Float getInterval() {
        return interval;
    }

    @Override
    public String getStringFormat() {
        return stringFormat;
    }
}
