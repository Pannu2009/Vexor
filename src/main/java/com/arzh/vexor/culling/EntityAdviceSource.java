package com.arzh.vexor.culling;

/**
 * Source of entity skip advice, implemented by the tick part when it
 * lands. Until then callers pass a source returning
 * {@link EntitySkipAdvice#UNKNOWN}, which fails open.
 */
@FunctionalInterface
public interface EntityAdviceSource {

    EntitySkipAdvice adviceFor(long entityId);
}
