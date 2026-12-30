package com.arzh.vexor.dynamicfix.neoforge.recipe;

/** Ingredients that can drop a cached reference on request. */
public interface ExtendedIngredient {
    void dynamicfix$clearReference();
}
