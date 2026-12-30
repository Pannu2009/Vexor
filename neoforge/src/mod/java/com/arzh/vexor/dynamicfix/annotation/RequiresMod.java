package com.arzh.vexor.dynamicfix.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Mod dependency for a mixin or package. A leading {@code !} in the value
 * means the named mod must be absent instead of present.
 */
@Retention(RetentionPolicy.CLASS)
@Target({ElementType.TYPE, ElementType.PACKAGE})
public @interface RequiresMod {
    String value() default "";
}
