package com.arzh.vexor.trimkit.mixin;

import com.arzh.vexor.trimkit.TrimSettings;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameRules;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Optional spawn-chunk suppression: while the default spawn is being set,
 * the spawn-radius rule read reports -1 so no spawn area stays loaded.
 */
@Mixin(ServerLevel.class)
public abstract class SpawnRadiusGateMixin {
    @Redirect(method = "setDefaultSpawnPos",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/level/GameRules;getInt(Lnet/minecraft/world/level/GameRules$Key;)I"))
    private int trimkit$spawnRadius(GameRules rules, GameRules.Key<GameRules.IntegerValue> key) {
        return TrimSettings.performance().disableSpawnChunks ? -1 : rules.getInt(key);
    }
}
