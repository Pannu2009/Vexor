package com.arzh.vexor.dynamicfix.common.mixin.bugfix.recipe_book_type_desync;

import com.arzh.vexor.dynamicfix.annotation.ClientOnlyMixin;
import net.minecraft.stats.RecipeBookSettings;
import net.minecraft.world.inventory.RecipeBookType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

/** Records the highest ordinal among the publicly declared recipe book types. */
@Mixin(RecipeBookSettings.class)
@ClientOnlyMixin
public class RecipeBookSettingsMixin {
    @Unique
    private static final int dynamicfix$highestVanillaOrdinal = dynamicfix$scanVanillaOrdinals();

    @Unique
    private static int dynamicfix$scanVanillaOrdinals() {
        int highest = 0;
        for (Field field : RecipeBookType.class.getDeclaredFields()) {
            boolean candidate = Modifier.isStatic(field.getModifiers())
                    && Modifier.isPublic(field.getModifiers())
                    && RecipeBookType.class.isAssignableFrom(field.getType());
            if (!candidate) {
                continue;
            }
            try {
                field.setAccessible(true);
                RecipeBookType type = (RecipeBookType) field.get(null);
                highest = Math.max(highest, type.ordinal());
            } catch (Exception failure) {
                failure.printStackTrace();
                return Integer.MAX_VALUE - 1;
            }
        }
        return highest;
    }
}
