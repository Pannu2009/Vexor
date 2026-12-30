package com.arzh.vexor.orbmerge.mixin;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.UnaryOperator;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.arzh.vexor.orbmerge.OrbMerge;
import com.arzh.vexor.orbmerge.api.events.RepairAmount;
import com.arzh.vexor.orbmerge.api.events.ValueAmount;
import com.arzh.vexor.orbmerge.helper.MergedOrb;
import com.arzh.vexor.orbmerge.platform.OrbServices;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantedItemInUse;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Turns ExperienceOrb into a container: one entity holds a count of orbs
 * per XP value. Merging is unrestricted (any live orb may absorb another),
 * and pickup replays the per-orb value/repair events for every orb held,
 * so other mods see the same event stream as unmerged orbs would produce.
 */
@SuppressWarnings("OptionalUsedAsFieldOrParameterType")
@Mixin(value = ExperienceOrb.class, priority = 1001)
public abstract class ExperienceOrbMergeMixin extends Entity implements MergedOrb {

    @Shadow
    private int count;

    @Shadow
    private int age;

    @Shadow
    private int value;

    @Shadow
    protected abstract int repairPlayerItems(ServerPlayer player, int amount);

    @Shadow
    private static boolean canMerge(ExperienceOrb orb, int id, int value) {
        return false;
    }

    @Unique
    private Map<Integer, Integer> orbmerge$held;

    @Unique
    private Optional<EnchantedItemInUse> orbmerge$repairTarget;

    protected ExperienceOrbMergeMixin(EntityType<?> entityType, Level level) {
        super(entityType, level);
    }

    // ---- merge eligibility: any live orb qualifies ----

    @Inject(method = "canMerge(Lnet/minecraft/world/entity/ExperienceOrb;)Z", at = @At("HEAD"), cancellable = true)
    private void orbmerge$canAbsorb(ExperienceOrb other, CallbackInfoReturnable<Boolean> cir) {
        cir.setReturnValue(other.isAlive() && !is(other));
    }

    @Inject(method = "canMerge(Lnet/minecraft/world/entity/ExperienceOrb;II)Z", at = @At("HEAD"), cancellable = true)
    private static void orbmerge$canAbsorbValue(ExperienceOrb orb, int id, int value,
                                                CallbackInfoReturnable<Boolean> cir) {
        cir.setReturnValue(orb.isAlive());
    }

    // ---- pickup: pay out every held orb, one event round per orb ----

    @Inject(method = "playerTouch(Lnet/minecraft/world/entity/player/Player;)V", at = @At("HEAD"), cancellable = true)
    private void orbmerge$onPlayerTouch(Player rawPlayer, CallbackInfo ci) {
        if (!(rawPlayer instanceof ServerPlayer player)) {
            return;
        }
        if (OrbMerge.pickupCancelled.test(player, (ExperienceOrb) (Entity) this)) {
            // Cancelled by a listener: leave vanilla handling to run.
            return;
        }
        player.takeXpDelay = 0;
        player.take(this, 1);
        if (value != 0 || orbmerge$refreshTotal()) {
            int payout = 0;
            for (Map.Entry<Integer, Integer> entry : orbmerge$values().entrySet()) {
                int perOrb = OrbServices.EVENTS.fireValue(player, entry.getKey())
                    .map(ValueAmount::amount, UnaryOperator.identity());
                for (int i = 0; i < entry.getValue(); i++) {
                    int leftover = OrbServices.EVENTS.fireRepair(player, perOrb)
                        .map(RepairAmount::amount, UnaryOperator.identity());
                    if (leftover == perOrb) {
                        leftover = repairPlayerItems(player, perOrb);
                    }
                    if (leftover > 0) {
                        payout += leftover;
                    }
                }
            }
            if (payout > 0) {
                player.giveExperiencePoints(payout);
            }
        }
        discard();
        ci.cancel();
    }

    // ---- mending repair, driven by the item vanilla picked ----

    @ModifyVariable(index = 3, method = "repairPlayerItems",
        at = @At(value = "INVOKE_ASSIGN",
            target = "Lnet/minecraft/world/item/enchantment/EnchantmentHelper;getRandomItemWith(Lnet/minecraft/core/component/DataComponentType;Lnet/minecraft/world/entity/LivingEntity;Ljava/util/function/Predicate;)Ljava/util/Optional;"))
    private Optional<EnchantedItemInUse> orbmerge$captureRepairTarget(Optional<EnchantedItemInUse> entry) {
        orbmerge$repairTarget = entry;
        return entry;
    }

    @Inject(method = "repairPlayerItems", cancellable = true,
        at = @At(value = "INVOKE_ASSIGN",
            target = "Lnet/minecraft/world/item/enchantment/EnchantmentHelper;getRandomItemWith(Lnet/minecraft/core/component/DataComponentType;Lnet/minecraft/world/entity/LivingEntity;Ljava/util/function/Predicate;)Ljava/util/Optional;"))
    private void orbmerge$repairWithRatio(ServerPlayer player, int amount, CallbackInfoReturnable<Integer> cir) {
        if (orbmerge$repairTarget.isEmpty()) {
            cir.setReturnValue(amount);
            return;
        }
        ItemStack stack = orbmerge$repairTarget.get().itemStack();
        int convertible = EnchantmentHelper.modifyDurabilityToRepairFromXp(player.serverLevel(), stack,
            (int) (amount * OrbServices.PLATFORM.repairRatio(stack)));
        int repaired = Math.min(convertible, stack.getDamageValue());
        stack.setDamageValue(stack.getDamageValue() - repaired);
        if (repaired > 0) {
            int unspent = amount - repaired * amount / convertible;
            if (unspent > 0) {
                cir.setReturnValue(repairPlayerItems(player, unspent));
                return;
            }
        }
        cir.setReturnValue(0);
    }

    // ---- absorbing other orbs ----

    @Inject(method = "merge(Lnet/minecraft/world/entity/ExperienceOrb;)V",
        at = @At(value = "INVOKE", target = "net/minecraft/world/entity/ExperienceOrb.discard()V",
            shift = At.Shift.BEFORE),
        cancellable = true)
    private void orbmerge$absorb(ExperienceOrb other, CallbackInfo ci) {
        Map<Integer, Integer> combined = new HashMap<>(orbmerge$values());
        count = totalOrbs(combined);
        age = Math.min(age, ((OrbFieldsAccess) other).orbmerge$age());
        ((MergedOrb) other).orbmerge$values().forEach(
            (orbValue, amount) -> combined.merge(orbValue, amount, Integer::sum));
        orbmerge$replaceValues(combined);
        other.discard();
        ci.cancel();
    }

    @Inject(method = "tryMergeToExisting(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/phys/Vec3;I)Z",
        at = @At("HEAD"), cancellable = true)
    private static void orbmerge$absorbIntoNearby(ServerLevel level, Vec3 pos, int value,
                                                  CallbackInfoReturnable<Boolean> cir) {
        AABB searchBox = AABB.ofSize(pos, 1.0D, 1.0D, 1.0D);
        int id = level.getRandom().nextInt(40);
        List<ExperienceOrb> nearby = level.getEntities(EntityTypeTest.forClass(ExperienceOrb.class), searchBox,
            orb -> canMerge(orb, id, value));
        if (nearby.isEmpty()) {
            cir.setReturnValue(false);
            return;
        }
        ExperienceOrb host = nearby.getFirst();
        MergedOrb merged = (MergedOrb) host;
        Map<Integer, Integer> before = merged.orbmerge$values();
        Map<Integer, Integer> combined = new HashMap<>(before);
        combined.merge(value, 1, Integer::sum);
        merged.orbmerge$replaceValues(combined);
        OrbFieldsAccess fields = (OrbFieldsAccess) host;
        fields.orbmerge$setCount(totalOrbs(before));
        fields.orbmerge$setAge(0);
        cir.setReturnValue(true);
    }

    @Unique
    private static int totalOrbs(Map<Integer, Integer> values) {
        int total = 0;
        for (int amount : values.values()) {
            total += amount;
        }
        return values.isEmpty() ? 1 : total;
    }

    // ---- persistence; the NBT key predates OrbMerge and stays for world compat ----

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void orbmerge$saveHeld(CompoundTag tag, CallbackInfo ci) {
        if (orbmerge$held == null) {
            return;
        }
        CompoundTag held = new CompoundTag();
        orbmerge$values().forEach((orbValue, amount) -> held.putInt(String.valueOf(orbValue), amount));
        tag.put("clumpedMap", held);
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void orbmerge$loadHeld(CompoundTag tag, CallbackInfo ci) {
        Map<Integer, Integer> loaded = new HashMap<>();
        if (tag.contains("clumpedMap")) {
            CompoundTag held = tag.getCompound("clumpedMap");
            for (String key : held.getAllKeys()) {
                loaded.put(Integer.parseInt(key), held.getInt(key));
            }
        } else {
            loaded.put(value, count);
        }
        orbmerge$replaceValues(loaded);
    }

    // ---- MergedOrb ----

    @Override
    public Map<Integer, Integer> orbmerge$values() {
        if (orbmerge$held == null) {
            orbmerge$held = new HashMap<>();
            orbmerge$held.put(value, 1);
        }
        return orbmerge$held;
    }

    @Override
    public void orbmerge$replaceValues(Map<Integer, Integer> values) {
        orbmerge$held = values;
        orbmerge$refreshTotal();
    }

    @Override
    public boolean orbmerge$refreshTotal() {
        int total = 0;
        for (Map.Entry<Integer, Integer> entry : orbmerge$values().entrySet()) {
            total += entry.getKey() * entry.getValue();
        }
        value = orbmerge$values().isEmpty() ? 1 : total;
        return value > 0;
    }
}
