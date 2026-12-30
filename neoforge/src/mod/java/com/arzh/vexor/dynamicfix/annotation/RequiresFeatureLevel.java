package com.arzh.vexor.dynamicfix.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Minimum {@link FeatureLevel} selection needed for a mixin or package. */
@Retention(RetentionPolicy.CLASS)
@Target({ElementType.TYPE, ElementType.PACKAGE})
public @interface RequiresFeatureLevel {
    FeatureLevel value() default FeatureLevel.GA;
}
