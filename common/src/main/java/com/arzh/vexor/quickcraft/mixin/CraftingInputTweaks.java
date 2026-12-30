package com.arzh.vexor.quickcraft.mixin;

import java.util.List;
import java.util.StringJoiner;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

import net.minecraft.world.entity.player.StackedContents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeInput;

@Mixin(value = CraftingInput.class, remap = false)
public abstract class CraftingInputTweaks implements RecipeInput {

    @Shadow
    private List<ItemStack> items;

    @Shadow
    public abstract int width();

    @Shadow
    public abstract int height();

    @Override
    public String toString() {
        StringJoiner slots = new StringJoiner(";", "CraftingInput{" + width() + "x" + height() + ": ", ";}");
        for (int slot = 0; slot < size(); slot++) {
            slots.add(slot + "->" + getItem(slot));
        }
        return slots.toString();
    }

    /**
     * @author Arzh (Vexor QuickCraft)
     * @reason Count each occupied slot once, without vanilla's extra work.
     */
    @Overwrite
    public StackedContents stackedContents() {
        StackedContents contents = new StackedContents();
        items.stream()
            .filter(stack -> !stack.isEmpty())
            .forEach(stack -> contents.accountStack(stack, 1));
        return contents;
    }
}
